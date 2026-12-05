"""Local TLS smoke tests. Creates only a uniquely named disposable Docker project."""
import http.client
from pathlib import Path
import shutil
import socket
import ssl
import subprocess
import tempfile
import unittest
import uuid

ROOT = Path(__file__).resolve().parents[1]
IMAGE = "nginx:1.28-alpine"


def run(*args):
    result = subprocess.run(args, text=True, capture_output=True, timeout=180)
    if result.returncode:
        raise RuntimeError(result.stderr + result.stdout)
    return result.stdout


class HttpsProxyTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.temp = tempfile.TemporaryDirectory()
        cls.directory = Path(cls.temp.name)
        cls.project = "ecotrace-tls-test-" + uuid.uuid4().hex[:10]
        cls.compose_file = cls.directory / "compose.yml"
        try:
            for template in ("nginx.bootstrap.conf", "nginx.prod.conf"):
                shutil.copyfile(ROOT / "infra" / template, cls.directory / template)
            (cls.directory / "challenge").mkdir()
            (cls.directory / "challenge" / "test-token").write_text("challenge-ok", encoding="utf-8")
            certs = cls.directory / "certs" / "live" / "ecotrace.test"
            certs.mkdir(parents=True)
            openssl = shutil.which("openssl") or "C:/Program Files/Git/usr/bin/openssl.exe"
            run(openssl, "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "1",
                "-subj", "/CN=ecotrace.test", "-addext", "subjectAltName=DNS:ecotrace.test",
                "-keyout", str(certs / "privkey.pem"), "-out", str(certs / "fullchain.pem"))
            (cls.directory / "backend.conf").write_text('''server {
                listen 8080;
                location /api/ { return 200 "api:$request_uri:$http_x_forwarded_proto"; }
                location / { return 404; }
            }''', encoding="utf-8")
            (cls.directory / "frontend.conf").write_text('''server {
                listen 80;
                root /usr/share/nginx/html;
                location /api/ { return 404; }
                location / { try_files $uri $uri/ /index.html; }
            }''', encoding="utf-8")
            (cls.directory / "index.html").write_text("spa-ok", encoding="utf-8")
            root = cls.directory.as_posix()
            # JSON is also YAML; absolute paths are safe on Docker Desktop.
            import json
            cls.compose_file.write_text(json.dumps({"services": {
                "backend": {"image": IMAGE, "volumes": [f"{root}/backend.conf:/etc/nginx/conf.d/default.conf:ro"]},
                "frontend": {"image": IMAGE, "volumes": [f"{root}/frontend.conf:/etc/nginx/conf.d/default.conf:ro",
                                                          f"{root}/index.html:/usr/share/nginx/html/index.html:ro"]},
                "frontend-app": {"image": IMAGE, "depends_on": ["backend"], "ports": ["127.0.0.1::80"],
                                 "volumes": [f"{ROOT.as_posix()}/frontend/nginx.conf:/etc/nginx/conf.d/default.conf:ro",
                                             f"{root}/index.html:/usr/share/nginx/html/index.html:ro"]},
                "proxy": {"image": IMAGE, "depends_on": ["backend", "frontend"],
                          "environment": {"APP_DOMAIN": "ecotrace.test", "NGINX_ENVSUBST_FILTER": "^APP_DOMAIN$"},
                          "ports": ["127.0.0.1::80", "127.0.0.1::443"],
                          "volumes": [f"{root}/nginx.prod.conf:/etc/nginx/templates/default.conf.template:ro",
                                      f"{root}/certs:/etc/letsencrypt:ro",
                                      f"{root}/challenge:/var/www/certbot/.well-known/acme-challenge:ro"]},
                "bootstrap": {"image": IMAGE,
                              "environment": {"APP_DOMAIN": "ecotrace.test", "NGINX_ENVSUBST_FILTER": "^APP_DOMAIN$"},
                              "ports": ["127.0.0.1::80"],
                              "volumes": [f"{root}/nginx.bootstrap.conf:/etc/nginx/templates/default.conf.template:ro",
                                          f"{root}/challenge:/var/www/certbot/.well-known/acme-challenge:ro"]}
            }}), encoding="utf-8")
            cls.command("up", "-d", "--wait", "--wait-timeout", "60")
            cls.http_port = cls.port("proxy", "80")
            cls.tls_port = cls.port("proxy", "443")
            cls.bootstrap_port = cls.port("bootstrap", "80")
            cls.frontend_app_port = cls.port("frontend-app", "80")
            cls.context = ssl.create_default_context(cafile=str(certs / "fullchain.pem"))
        except BaseException:
            cls.cleanup()
            raise

    @classmethod
    def command(cls, *args):
        return run("docker", "compose", "-p", cls.project, "-f", str(cls.compose_file), *args)

    @classmethod
    def port(cls, service, port):
        return int(cls.command("port", service, port).strip().rsplit(":", 1)[1])

    @classmethod
    def cleanup(cls):
        try:
            if cls.compose_file.exists():
                cls.command("down", "--volumes", "--remove-orphans")
        finally:
            cls.temp.cleanup()

    @classmethod
    def tearDownClass(cls):
        cls.cleanup()

    def request(self, port, path, tls=False, host="ecotrace.test"):
        connection = http.client.HTTPConnection("127.0.0.1", port, timeout=10)
        if tls:
            connection.sock = self.context.wrap_socket(socket.create_connection(("127.0.0.1", port), timeout=10),
                                                       server_hostname="ecotrace.test")
        try:
            connection.request("GET", path, headers={"Host": host})
            response = connection.getresponse()
            return response.status, dict(response.getheaders()), response.read().decode()
        finally:
            connection.close()

    def test_bootstrap_without_certificate_serves_only_challenges(self):
        self.assertEqual(self.request(self.bootstrap_port, "/.well-known/acme-challenge/test-token")[2], "challenge-ok")
        self.assertEqual(self.request(self.bootstrap_port, "/dashboard")[0], 503)
        self.command("exec", "-T", "bootstrap", "nginx", "-t")

    def test_redirect_ignores_host_and_keeps_path_query(self):
        status, headers, _ = self.request(self.http_port, "/verify/a%20b?x=1&y=2", host="attacker.test")
        self.assertEqual(status, 308)
        self.assertEqual(headers["Location"], "https://ecotrace.test/verify/a%20b?x=1&y=2")
        self.assertEqual(self.request(self.http_port, "/.well-known/acme-challenge/test-token")[2], "challenge-ok")

    def test_tls_routes_and_rendered_variables(self):
        self.command("exec", "-T", "proxy", "nginx", "-t")
        self.assertEqual(self.request(self.tls_port, "/dashboard/deep-link", True)[2], "spa-ok")
        self.assertEqual(self.request(self.tls_port, "/api/v1/health?probe=1", True)[2],
                         "api:/api/v1/health?probe=1:https")
        self.assertNotIn("Strict-Transport-Security", self.request(self.http_port, "/")[1])

    def test_z_enabling_hsts_adds_header_only_on_tls(self):
        template = self.directory / "nginx.prod.conf"
        template.write_text(template.read_text(encoding="utf-8").replace(
            '# add_header Strict-Transport-Security', 'add_header Strict-Transport-Security'), encoding="utf-8")
        self.command("up", "-d", "--force-recreate", "--no-deps", "--wait", "proxy")
        self.__class__.http_port = self.port("proxy", "80")
        self.__class__.tls_port = self.port("proxy", "443")
        self.assertEqual(self.request(self.tls_port, "/", True)[1]["Strict-Transport-Security"], "max-age=31536000")
        self.assertNotIn("Strict-Transport-Security", self.request(self.http_port, "/")[1])

    def test_proof_hash_not_retained_in_proxy_access_logs(self):
        digest = "cafe1234" * 8
        path = "/api/v1/public/verify/ET-LOG/proof?sha256=" + digest
        self.assertEqual(self.request(self.tls_port, path, True)[0], 200)
        self.assertEqual(self.request(self.http_port, path)[0], 308)
        self.assertEqual(self.request(self.frontend_app_port, path)[0], 200)
        for service in ("proxy", "frontend-app"):
            logs = self.command("logs", "--no-color", service)
            self.assertIn("/api/v1/public/verify/ET-LOG/proof", logs)
            self.assertNotIn(digest, logs)


if __name__ == "__main__":
    unittest.main(verbosity=2)
