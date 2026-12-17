"""Smoke test or full M1 benchmark and D6 provider check using synthetic fixtures only."""
import argparse
import json
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from app.config import settings  # noqa: E402
from app.schemas import ExplainPlanRequest  # noqa: E402
from app.services.optimization import explain_plan  # noqa: E402


def verified(summary, choice):
    n = summary["labeled"] + summary["ambiguous"]
    return (
        n > 0 and summary["mode"] == "gemini" and choice.source == "GEMINI"
        and summary["retrieval_methods"] == {"GEMINI_EMBEDDING": n}
        and summary["rerank_methods"] == {"GEMINI_LLM": n}
        and not summary["fallback_stages"]
    )


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--full", action="store_true", help="Use all 112 labels and six ambiguous items")
    args = parser.parse_args()
    if settings.mock_mode or not settings.gemini_api_key.strip():
        parser.error("Cần GEMINI_API_KEY và MOCK_MODE=false. Chưa chạy kiểm thử thật.")
    req = json.loads((ROOT / "tests/fixtures/d6/choice-request.json").read_text(encoding="utf-8"))
    choice = explain_plan(ExplainPlanRequest.model_validate(req))
    print("D6", choice.source, choice.layout, choice.focus)
    if choice.source != "GEMINI" or choice.focus not in req["focus_choices"]:
        return 2
    report = ROOT / "output" / ("m1-live-full.json" if args.full else "m1-live-smoke.json")
    argv = [sys.executable, str(ROOT / "eval/run_factor_eval.py"), "--mode", "gemini", "--output", str(report)]
    if not args.full:
        argv.extend(["--limit", "2", "--ambiguous-limit", "1"])
    subprocess.run(argv, check=True)
    summary = json.loads(report.read_text(encoding="utf-8"))["summary"]
    if not verified(summary, choice):
        print("M1 dùng kết quả dự phòng hoặc thiếu lượt gọi thật.", file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())
