"""Exercise production Compose with disposable, non-secret inputs (no containers)."""
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
TEST_ENV = {
    "JWT_SECRET": "test-only-0123456789-0123456789-0123456789",
    "S3_SECRET_KEY": "test-only-storage-password",
    "S3_ACCESS_KEY": "test-storage-user", "DB_USER": "testuser",
    "DB_PASSWORD": "test-only-db-password", "DB_NAME": "testdb",
    "APP_DOMAIN": "ecotrace.test", "S3_ENDPOINT": "http://minio:9000",
    "PASSPORT_SIGNER": "vault", "VAULT_ADDR": "https://vault.test:8200",
    "VAULT_TOKEN": "test-only-vault-token",
}


def compose_config(values, json_output=False):
    with tempfile.TemporaryDirectory() as directory:
        env_file = Path(directory) / "production.env"
        env_file.write_text("\n".join(f'{k}="{v}"' for k, v in values.items()), encoding="utf-8")
        # Shell values take precedence over --env-file; isolate every deployment variable.
        env = {k: v for k, v in os.environ.items()
               if not (k.startswith(("DB_", "S3_", "JWT_", "VAULT_", "PASSPORT_", "NGINX_", "TLS_", "ACME_", "COMPOSE_"))
                       or k in ("APP_DOMAIN", "SPRING_PROFILES_ACTIVE"))}
        return subprocess.run(["docker", "compose", "--env-file", str(env_file),
                               "-f", str(ROOT / "docker-compose.prod.yml"), "config",
                               *( ["--format", "json"] if json_output else ["--quiet"])],
                              cwd=ROOT, env=env, text=True, capture_output=True)


class ProductionConfigTest(unittest.TestCase):
    def test_requires_each_secret_when_missing_or_empty(self):
        for name in ("JWT_SECRET", "S3_SECRET_KEY"):
            for value in (None, ""):
                with self.subTest(name=name, value=value):
                    values = TEST_ENV.copy()
                    if value is None:
                        del values[name]
                    else:
                        values[name] = value
                    result = compose_config(values)
                    self.assertNotEqual(result.returncode, 0)
                    self.assertIn(name, result.stderr)

    def test_valid_config_is_internal_and_preserves_signer(self):
        result = compose_config(TEST_ENV, True)
        self.assertEqual(result.returncode, 0, result.stderr)
        services = json.loads(result.stdout)["services"]
        for name in ("backend", "frontend", "postgres", "minio", "minio-init", "ai-service"):
            self.assertFalse(services[name].get("ports"), name)
        backend = services["backend"]["environment"]
        self.assertEqual(backend["SPRING_PROFILES_ACTIVE"], "prod")
        self.assertEqual(backend["JWT_SECRET"], TEST_ENV["JWT_SECRET"])
        self.assertEqual(backend["S3_SECRET_KEY"], TEST_ENV["S3_SECRET_KEY"])
        self.assertEqual(backend["PASSPORT_SIGNER"], "vault")
        self.assertEqual(backend["VAULT_TOKEN"], TEST_ENV["VAULT_TOKEN"])
        self.assertEqual(services["minio-init"]["environment"]["S3_SECRET_KEY"], TEST_ENV["S3_SECRET_KEY"])


if __name__ == "__main__":
    unittest.main(verbosity=2)
