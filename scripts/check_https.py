"""K1: verify HTTPS and the HTTP redirect on the deployment host, without credentials."""
import argparse
from datetime import datetime, timezone
from http.client import HTTPConnection, HTTPSConnection
import re
import ssl


def check(domain: str) -> None:
    if not re.fullmatch(r"(?:[A-Za-z0-9-]+\.)+[A-Za-z]{2,63}", domain) or domain.endswith(".invalid"):
        raise ValueError("Cần tên miền triển khai thực tế, không gồm giao thức hay đường dẫn.")
    path = "/verify/test?check=1"
    http = HTTPConnection(domain, 80, timeout=10)
    try:
        http.request("GET", path)
        res = http.getresponse()
        if res.status != 308 or res.getheader("Location") != "https://" + domain + path:
            raise RuntimeError("HTTP không chuyển hướng đúng 308 hoặc mất đường dẫn.")
    finally:
        http.close()
    https = HTTPSConnection(domain, 443, context=ssl.create_default_context(), timeout=10)
    try:
        https.connect()
        cert = https.sock.getpeercert()
        expiry = ssl.cert_time_to_seconds(cert["notAfter"])
        days = int((expiry - datetime.now(timezone.utc).timestamp()) / 86400)
        print(domain, https.sock.version(), "ngày còn lại", days)
        if days < 14:
            raise RuntimeError("Cần kiểm tra gia hạn chứng chỉ.")
        https.request("GET", path)
        res = https.getresponse()
        if res.status != 200 or "text/html" not in res.getheader("Content-Type", ""):
            raise RuntimeError("Trang xác minh không trả HTML qua HTTPS.")
    finally:
        https.close()


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("domain")
    check(cli.parse_args().domain)
