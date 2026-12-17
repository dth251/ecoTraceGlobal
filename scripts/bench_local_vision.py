"""Compare OCR and a preinstalled vision model on invented JPEGs only, via local Ollama."""
import argparse
import base64
from http.client import HTTPConnection
import json
from pathlib import Path
import sys
import time

DIR = Path(__file__).resolve().parents[1] / "frontend" / "scope2-samples"


def request(route, payload):
    conn = HTTPConnection("127.0.0.1", 11434, timeout=180)
    try:
        conn.request("POST", route, json.dumps(payload), {"Content-Type": "application/json"})
        res = conn.getresponse()
        if res.status != 200:
            raise RuntimeError(f"Ollama HTTP {res.status}")
        return json.loads(res.read())
    finally:
        conn.close()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--model", default="gemma3:4b")
    model = parser.parse_args().model
    manifest = json.loads((DIR / "manifest.json").read_text(encoding="utf-8"))
    results = json.loads((DIR / "results.json").read_text(encoding="utf-8"))
    if manifest.get("source") != "EcoTrace synthetic, test use" or "cloud" in model.lower():
        sys.exit("Chỉ dùng mô hình ngoại tuyến với mẫu giả lập.")
    report = {"machine": results["summary"], "model": model, "samples": []}
    try:
        info = request("/api/show", {"model": model})
        if "vision" not in info.get("capabilities", []):
            raise RuntimeError("Thiếu khả năng đọc ảnh.")
        for letter in ("A", "B"):
            for kind in ("skew", "blur", "glare", "compressed"):
                name = f"{letter}-{kind}.jpg"
                truth = next(s["expected"] for s in manifest["samples"] if s["name"] == name)
                ocr = next(s["values"] for s in results["results"] if s["name"] == name)
                start = time.monotonic()
                response = request("/api/generate", {
                    "model": model, "stream": False, "format": "json", "options": {"temperature": 0},
                    "prompt": "Read invoice. Return JSON fields startDate and endDate (YYYY-MM-DD), "
                              "quantity (consumed energy, not meter reading), unit (kWh or MWh). Null if unclear.",
                    "images": [base64.b64encode((DIR / name).read_bytes()).decode("ascii")],
                })
                predicted = json.loads(response["response"])
                fields = ["startDate", "endDate", "quantity", "unit"]
                direct = [str(predicted.get(k, "")) for k in fields]
                hybrid = [o or v for o, v in zip(ocr, direct)]
                errors = {key: [k for k, v in zip(fields, values) if str(truth[k]) != v]
                          for key, values in (("ocr", ocr), ("vision", direct), ("hybrid", hybrid))}
                report["samples"].append({"file": name, "errors": errors, "seconds": round(time.monotonic()-start, 3)})
    except (OSError, RuntimeError, ValueError) as exc:
        report["unavailable"] = str(exc)
    (DIR / "vision.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(json.dumps(report, ensure_ascii=True))
    return int("unavailable" in report)


if __name__ == "__main__":
    sys.exit(main())
