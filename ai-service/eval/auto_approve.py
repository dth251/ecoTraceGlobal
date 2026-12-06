"""A7: tỷ lệ tự duyệt và tỷ lệ sai thực tế trong các trường được tự duyệt, sau mỗi lần chạy eval.

    python eval/auto_approve.py          # gom mọi báo cáo eval có đặc trưng -> eval/reports/auto_approve_history.md

`run_eval.py` gọi `summarize()` để thêm mục này vào báo cáo của từng lần chạy. Báo cáo cũ (trước khi có mô hình A4/A5)
được chấm lại bằng mô hình hiện tại và ghi rõ "chấm lại". Lần chạy nằm trong dữ liệu huấn luyện của mô hình được đánh dấu
"trong mẫu": tỷ lệ sai ở đó lạc quan, không dùng để khẳng định mục tiêu ≤ 1%.
"""
import glob
import json
import sys
from collections import defaultdict
from datetime import datetime
from pathlib import Path
from typing import Optional

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from app.schemas import ExtractionFeatures  # noqa: E402
from app.services.confidence import ConfidenceModel, binom_upper, load_model, score_features  # noqa: E402

WRONG = {"wrong", "missed", "hallucinated"}
DELTA = 0.05


def _rows(documents: list[dict], raw: list[dict], model: Optional[ConfidenceModel]) -> tuple[list[dict], bool]:
    """Mỗi trường có đáp án: tự duyệt hay không, sai hay không. Trả thêm cờ "đã chấm lại bằng mô hình hiện tại"."""
    features = {r["file"]: r.get("features") for r in raw}
    rows, rescored = [], False
    for doc in documents:
        feats = features.get(doc["file"])
        if not feats:
            continue
        by_field = {f["field"]: f for f in feats["fields"]}
        if model is not None and all(f.get("auto_approved") is None for f in feats["fields"]):
            obj = ExtractionFeatures.model_validate(feats)
            score_features(obj, model)
            by_field = {f.field: f.model_dump() for f in obj.fields}
            rescored = True
        for field, status in doc["fields"].items():
            f = by_field.get(field)
            if f is None or f.get("p_error") is None:
                continue  # trường mô hình chưa học (vd. scope) hoặc không có mô hình
            rows.append({"doc_type": doc["doc_type"], "degradation": doc["degradation"], "field": field,
                         "approved": bool(f.get("auto_approved")), "wrong": status in WRONG,
                         "file": doc["file"], "status": status})
    return rows, rescored


def _stats(rows: list[dict]) -> dict:
    n = len(rows)
    approved = [r for r in rows if r["approved"]]
    k = sum(r["wrong"] for r in approved)
    return {"fields": n, "approved": len(approved), "approve_rate": len(approved) / n if n else None,
            "wrong_approved": k, "error_rate": k / len(approved) if approved else None,
            "upper_bound": binom_upper(k, len(approved), DELTA) if approved else None,
            "wrong_total": sum(r["wrong"] for r in rows),
            "wrong_sent_to_review": sum(r["wrong"] and not r["approved"] for r in rows)}


def summarize(documents: list[dict], raw: list[dict], run: str = "",
              model: Optional[ConfidenceModel] = None) -> Optional[dict]:
    model = model or load_model()
    rows, rescored = _rows(documents, raw, model)
    if not rows:
        return None
    by_type, by_quality = defaultdict(list), defaultdict(list)
    for r in rows:
        by_type[r["doc_type"]].append(r)
        by_quality["Ảnh sạch" if r["degradation"] == "clean" else "Ảnh xấu"].append(r)
    spec = model.spec if model else {}
    return {
        "model_version": spec.get("version"), "threshold": spec.get("threshold"), "alpha": spec.get("alpha"),
        "rescored": rescored, "in_sample": run in spec.get("training", {}).get("runs", []),
        "overall": _stats(rows), "by_type": {k: _stats(v) for k, v in sorted(by_type.items())},
        "by_quality": {k: _stats(v) for k, v in by_quality.items()},
        "leaked": [{"file": r["file"], "field": r["field"], "status": r["status"]}
                   for r in rows if r["approved"] and r["wrong"]],
    }


def pct(x: Optional[float], digits: int = 1) -> str:
    return "—" if x is None else f"{x * 100:.{digits}f}%"


def markdown(s: dict) -> list[str]:
    """Mục "Tự duyệt (A7)" trong báo cáo của một lần chạy eval."""
    o = s["overall"]
    alpha = s["alpha"] or 0.01
    ok = o["upper_bound"] is not None and o["upper_bound"] <= alpha
    notes = []
    if s["in_sample"]:
        notes.append("**trong mẫu**: lần chạy này nằm trong dữ liệu huấn luyện mô hình, tỷ lệ sai lạc quan")
    if s["rescored"]:
        notes.append("chấm lại bằng mô hình hiện tại (lần chạy cũ chưa có mô hình)")
    L = ["## Tự duyệt (A7)", "",
         f"Mô hình `{s['model_version']}`, ngưỡng p(sai) ≤ {s['threshold']}, mục tiêu tỷ lệ sai ≤ {pct(alpha)}"
         + (f" — {'; '.join(notes)}" if notes else "") + ".", "",
         "| Nhóm | Trường | Tự duyệt | Tỷ lệ tự duyệt | Sai trong số tự duyệt | Cận trên 95% | Lỗi được giữ lại cho người xem |",
         "|---|---|---|---|---|---|---|"]

    def row(name, st):
        held = f"{st['wrong_sent_to_review']}/{st['wrong_total']}" if st["wrong_total"] else "không có lỗi"
        return (f"| {name} | {st['fields']} | {st['approved']} | {pct(st['approve_rate'])} | "
                f"{st['wrong_approved']} ({pct(st['error_rate'], 2)}) | {pct(st['upper_bound'], 2)} | {held} |")

    L.append(row("**Tất cả**", o))
    L += [row(k, v) for k, v in s["by_type"].items()]
    L += [row(k, v) for k, v in s["by_quality"].items()]
    L += ["", f"Cận trên 95% của tỷ lệ sai trong trường tự duyệt {'≤' if ok else '>'} {pct(alpha)}: "
              f"**{'đạt' if ok else 'chưa đạt'}**" + (" (chỉ tham khảo vì trong mẫu)" if s["in_sample"] else "") + "."]
    if s["leaked"]:
        L += ["", "Trường sai nhưng được tự duyệt: " + ", ".join(f"{x['file']} · {x['field']}" for x in s["leaked"]) + "."]
    return L + [""]


def history(paths: list[Path], model: Optional[ConfidenceModel] = None) -> str:
    """Bảng theo dõi qua các lần chạy eval."""
    model = model or load_model()
    L = ["# Tự duyệt qua các lần chạy eval (A7)", "",
         f"- Cập nhật: {datetime.now():%Y-%m-%d %H:%M} · mô hình `{model.spec.get('version') if model else '—'}`, "
         f"ngưỡng {model.threshold if model else '—'}", "",
         "| Lần chạy | Bộ dữ liệu | Trường | Tỷ lệ tự duyệt | Sai trong số tự duyệt | Cận trên 95% | Ghi chú |",
         "|---|---|---|---|---|---|---|"]
    for p in paths:
        report = json.loads(p.read_text(encoding="utf-8"))
        s = summarize(report["documents"], report.get("raw", []), p.stem, model)
        if s is None:
            continue
        o = s["overall"]
        note = ", ".join(n for n, flag in (("trong mẫu" if s["in_sample"] else "ngoài mẫu", True), ("chấm lại", s["rescored"])) if flag)
        L.append(f"| {p.stem} | {report['meta']['dataset']} | {o['fields']} | {pct(o['approve_rate'])} | "
                 f"{o['wrong_approved']} ({pct(o['error_rate'], 2)}) | {pct(o['upper_bound'], 2)} | {note} |")
    L += ["", "Lần chạy \"trong mẫu\" đã dùng để huấn luyện và chọn ngưỡng nên tỷ lệ sai lạc quan. Chỉ các lần chạy "
              "ngoài mẫu (chứng từ mới, nhất là chứng từ thật) mới kiểm chứng được mục tiêu ≤ 1%."]
    return "\n".join(L) + "\n"


def eval_reports() -> list[Path]:
    out = []
    for p in sorted(Path(x) for x in glob.glob(str(ROOT / "eval" / "reports" / "*.json"))):
        try:
            report = json.loads(p.read_text(encoding="utf-8"))
        except (ValueError, OSError):
            continue
        if "documents" in report and any(r.get("features") for r in report.get("raw", [])):
            out.append(p)
    return out


def main():
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")  # console Windows thường là cp1252
    if load_model() is None:
        sys.exit("Chưa có mô hình: chạy eval/train_confidence.py trước.")
    md = history(eval_reports())
    out = ROOT / "eval" / "reports" / "auto_approve_history.md"
    out.write_text(md, encoding="utf-8")
    print(md)
    print(f"Ghi: {out}")


if __name__ == "__main__":
    main()
