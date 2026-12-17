"""A3: tạo tập huấn luyện "trường đúng hay sai" từ báo cáo eval và phản hồi của kiểm toán viên.

Mỗi dòng là một trường của một lần đọc: đặc trưng A1/A2 lúc đọc + nhãn sai/đúng so với đáp án.

    python eval/build_training_set.py                          # lấy báo cáo mới nhất có đặc trưng của mỗi bộ
    python eval/build_training_set.py --reports eval/reports/*_a2_*.json --no-feedback

Nguồn:
- Báo cáo eval (`run_eval.py`, từ A1 trở đi có `raw[].features`): nhãn từ chấm điểm so với labels.json.
- Bảng `ai_audit_feedbacks` (kiểm toán viên sửa kết quả): trường có trong `corrections` và khác giá trị AI là sai,
  các trường còn lại của chứng từ đã được xem là đúng.

Nhóm (`group`) là bố cục chứng từ (eval) hoặc file (phản hồi): các dòng cùng nhóm không độc lập, nên chia fold
theo nhóm khi huấn luyện và hiệu chỉnh.
"""
import argparse
import glob
import json
import sys
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))
sys.path.insert(0, str(ROOT / "eval"))

from scoring import SCORED_FIELDS, match  # noqa: E402

from app.services.features import FEATURE_FIELDS  # noqa: E402

LABELED_FIELDS = [f for f in FEATURE_FIELDS if f in SCORED_FIELDS]
WRONG = {"wrong", "missed", "hallucinated"}
OUT = ROOT / "eval" / "training" / "fields.jsonl"


def rows_from_report(path: Path) -> list[dict]:
    report = json.loads(path.read_text(encoding="utf-8"))
    features = {r["file"]: r.get("features") for r in report.get("raw", [])}
    dataset = report["meta"]["dataset"]
    rows = []
    for doc in report["documents"]:
        feats = features.get(doc["file"])
        if not feats:  # báo cáo trước A1 hoặc gọi API lỗi
            continue
        by_field = {f["field"]: f for f in feats["fields"]}
        for field, status in doc["fields"].items():
            if field not in LABELED_FIELDS:
                continue
            rows.append({
                "source": "eval", "run": path.stem, "dataset": dataset, "file": doc["file"],
                "group": f"{dataset}:{doc['layout'].split('_')[0]}", "layout": doc["layout"],
                "degradation": doc["degradation"], "field": field, "status": status,
                "wrong": int(status in WRONG), "features": by_field[field], "document": feats["document"],
            })
    return rows


def rows_from_feedback() -> list[dict]:
    from app.database import SessionLocal
    from app.models import AuditFeedback, ExtractionLog

    rows = []
    with SessionLocal() as db:
        q = db.query(AuditFeedback, ExtractionLog).join(ExtractionLog, AuditFeedback.extraction_id == ExtractionLog.id)
        seen = set()
        for fb, ex in q.filter(ExtractionLog.features_json.isnot(None)).order_by(
            AuditFeedback.created_at.desc(), AuditFeedback.id.desc()
        ):
            if ex.id in seen:
                continue
            seen.add(ex.id)
            feats = json.loads(ex.features_json)
            corrections = json.loads(fb.corrections_json) if fb.corrections_json else {}
            if not fb.is_correct and not set(LABELED_FIELDS).intersection(corrections):
                continue  # báo sai nhưng không nói trường nào: không gán nhãn được
            for f in feats["fields"]:
                if f["field"] not in LABELED_FIELDS:
                    continue
                fixed = f["field"] in corrections and not match(f["field"], corrections[f["field"]], f.get("value"))
                rows.append({
                    "source": "feedback", "run": fb.id, "dataset": "feedback", "file": ex.file_hash,
                    "group": f"feedback:{ex.file_hash}", "layout": None, "degradation": None,
                    "field": f["field"], "status": "corrected" if fixed else "confirmed",
                    "wrong": int(fixed), "features": f, "document": feats["document"],
                })
    return rows


def latest_reports() -> list[Path]:
    """Báo cáo mới nhất có đặc trưng cho mỗi bộ dữ liệu."""
    best: dict[str, Path] = {}
    for p in sorted(Path(x) for x in glob.glob(str(ROOT / "eval" / "reports" / "*.json"))):
        try:
            report = json.loads(p.read_text(encoding="utf-8"))
        except (ValueError, OSError):
            continue
        if report.get("meta", {}).get("dataset") == "dataset_holdout2":
            continue  # Reserve this independent evaluation set for A7.
        if "meta" in report and any(r.get("features") for r in report.get("raw", [])):
            best[report["meta"]["dataset"]] = p
    return sorted(best.values())


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--reports", nargs="*", help="báo cáo eval .json (mặc định: mới nhất của mỗi bộ)")
    ap.add_argument("--no-feedback", action="store_true", help="không đọc bảng ai_audit_feedbacks")
    ap.add_argument("--out", default=str(OUT))
    args = ap.parse_args()

    reports = [Path(p) for pat in args.reports for p in glob.glob(pat)] if args.reports else latest_reports()
    rows = [r for p in reports for r in rows_from_report(p)]
    if not args.no_feedback:
        rows += rows_from_feedback()
    if not rows:
        sys.exit("Không có dòng nào: chạy eval/run_eval.py (từ A1 trở đi) trước.")

    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text("".join(json.dumps(r, ensure_ascii=False) + "\n" for r in rows), encoding="utf-8")

    by_source = Counter(r["source"] for r in rows)
    wrong = Counter(r["field"] for r in rows if r["wrong"])
    print(f"Báo cáo: {', '.join(p.name for p in reports) or '—'}")
    print(f"{len(rows)} dòng ({dict(by_source)}), {sum(r['wrong'] for r in rows)} trường sai, "
          f"{len({r['group'] for r in rows})} nhóm độc lập")
    print("Trường sai theo trường:", dict(wrong.most_common()))
    print(f"Ghi: {out}")


if __name__ == "__main__":
    main()
