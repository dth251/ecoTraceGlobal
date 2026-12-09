"""A7: báo cáo tỷ lệ tự duyệt và tỷ lệ sai thực tế sau mỗi lần chạy eval."""
import json
import sys
from pathlib import Path

from app.schemas import DocumentFeatures, ExtractionFeatures, FieldFeatures
from app.services.confidence import ConfidenceModel, vectorize

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "eval"))
from auto_approve import history, markdown, summarize  # noqa: E402


def model(runs=()) -> ConfidenceModel:
    """p(sai) chỉ phụ thuộc số luật gắn cờ: không cờ -> ~0,7%, có cờ -> cao; ngưỡng 0,01."""
    names = list(vectorize({"field": "quantity"}, {}, ["quantity", "unit"]))
    w = [0.0] * len(names)
    w[names.index("rule_flag_count")] = 3.0
    return ConfidenceModel({"version": "test", "features": names, "fields": ["quantity", "unit"],
                            "mean": [0.0] * len(names), "std": [1.0] * len(names), "weights": w, "bias": -5.0,
                            "platt": [1.0, 0.0], "threshold": 0.01, "alpha": 0.01,
                            "training": {"runs": list(runs)}})


def feats(flagged: bool) -> dict:
    return ExtractionFeatures(
        version="t", document=DocumentFeatures(mime_type="image/png", file_size_kb=1, activity_type="ELECTRICITY"),
        fields=[FieldFeatures(field="quantity", present=True, required=True, in_review=flagged,
                              rule_flags=["arithmetic"] if flagged else []),
                FieldFeatures(field="unit", present=True, required=True)],
    ).model_dump(mode="json")


def doc(file, quantity="correct", unit="correct", doc_type="ELECTRICITY", degradation="clean"):
    return {"file": file, "doc_type": doc_type, "degradation": degradation,
            "fields": {"quantity": quantity, "unit": unit, "scope": "correct"}}


def test_counts_approved_fields_and_leaks():
    docs = [doc("a.pdf"), doc("b.pdf", quantity="wrong"), doc("c.jpg", quantity="wrong", degradation="blur")]
    raw = [{"file": "a.pdf", "features": feats(False)}, {"file": "b.pdf", "features": feats(False)},
           {"file": "c.jpg", "features": feats(True)}]
    s = summarize(docs, raw, "run1", model())
    o = s["overall"]
    # scope không có trong mô hình -> không tính; c.jpg quantity bị luật gắn cờ -> không tự duyệt
    assert o["fields"] == 6 and o["approved"] == 5 and o["wrong_approved"] == 1
    assert o["wrong_total"] == 2 and o["wrong_sent_to_review"] == 1
    assert s["leaked"] == [{"file": "b.pdf", "field": "quantity", "status": "wrong"}]
    assert s["rescored"] and not s["in_sample"]
    assert s["by_quality"]["Ảnh xấu"]["approved"] == 1

    md = "\n".join(markdown(s))
    assert "chưa đạt" in md and "b.pdf · quantity" in md and "chấm lại" in md


def test_in_sample_runs_are_marked():
    s = summarize([doc("a.pdf")], [{"file": "a.pdf", "features": feats(False)}], "run1", model(runs=["run1"]))
    assert s["in_sample"] and "trong mẫu" in "\n".join(markdown(s))


def test_scores_saved_at_extraction_time_are_kept():
    f = feats(False)
    for x in f["fields"]:
        x["p_error"], x["auto_approved"] = 0.5, False  # đã chấm lúc đọc: không chấm lại
    s = summarize([doc("a.pdf")], [{"file": "a.pdf", "features": f}], "run", model())
    assert s["overall"]["approved"] == 0 and not s["rescored"]


def test_reports_without_features_are_skipped():
    assert summarize([doc("a.pdf")], [{"file": "a.pdf", "features": None}], "run", model()) is None


def test_history_table(tmp_path):
    report = {"meta": {"dataset": "dataset"}, "documents": [doc("a.pdf")],
              "raw": [{"file": "a.pdf", "features": feats(False)}]}
    p = tmp_path / "20261206_0000_x.json"
    p.write_text(json.dumps(report), encoding="utf-8")
    md = history([p], model(runs=["20261206_0000_x"]))
    assert "| 20261206_0000_x | dataset | 2 | 100.0% |" in md and "trong mẫu, chấm lại" in md
