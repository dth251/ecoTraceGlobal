"""A3–A5: tập huấn luyện, bộ phân loại trường đúng/sai, ngưỡng tự duyệt conformal."""
import json
import sys
from pathlib import Path

import numpy as np
import pytest

from app.schemas import DocumentFeatures, ExtractionFeatures, FieldFeatures
from app.services.confidence import (
    ConfidenceModel,
    auto_approve,
    binom_upper,
    choose_threshold,
    fit_logistic,
    fit_platt,
    score_features,
    vectorize,
)

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "eval"))
from build_training_set import rows_from_report  # noqa: E402


def test_binomial_upper_bound_matches_rule_of_three():
    # 0 lỗi: cần n >= ln(0,05)/ln(0,99) ≈ 299 mới khẳng định được tỷ lệ sai <= 1%
    assert binom_upper(0, 299, 0.05) <= 0.01 < binom_upper(0, 298, 0.05)
    assert binom_upper(5, 100, 0.05) > 0.05 and binom_upper(3, 3, 0.05) == 1.0


def test_threshold_picks_largest_share_whose_bound_holds():
    rng = np.random.default_rng(0)
    p = np.sort(rng.uniform(0, 1, 2000))
    wrong = np.zeros(2000, bool)
    wrong[1500:] = rng.uniform(size=500) < 0.3  # lỗi chỉ xuất hiện khi p lớn
    res = choose_threshold(p, wrong, np.ones(2000, bool), alpha=0.01, delta=0.05)
    assert res["approved"] == 1400 and res["errors"] == 0 and res["upper_bound"] <= 0.01  # mức 70%
    assert res["threshold"] == p[1399]


def test_confident_early_errors_do_not_block_looser_thresholds():
    # hai lỗi nằm ở vùng p thấp nhất (Gemini rất tự tin nhưng sai) - kiểm định theo dãy sẽ dừng ngay ở đây
    p = np.linspace(0, 1, 1000)
    wrong = np.zeros(1000, bool)
    wrong[[3, 7]] = True
    res = choose_threshold(p, wrong, np.ones(1000, bool), alpha=0.01, delta=0.05)
    assert res["approved"] == 1000 and res["errors"] == 2 and res["upper_bound"] <= 0.01


def test_no_threshold_when_too_few_samples():
    res = choose_threshold(np.linspace(0, 0.1, 100), np.zeros(100, bool), np.ones(100, bool))
    # Bonferroni trên 10 mức: 0 lỗi cần n >= ln(0,005)/ln(0,99) = 528 trường
    assert res["threshold"] is None and res["min_samples_needed"] == 528


def test_review_fields_are_never_eligible():
    p = np.zeros(700)
    wrong = np.zeros(700, bool)
    wrong[:50] = True
    eligible = ~wrong  # các trường sai đều đã bị luật gắn cờ
    res = choose_threshold(p, wrong, eligible)
    assert res["approved"] == 650 and res["errors"] == 0
    assert not auto_approve(0.0, in_review=True, threshold=0.5) and auto_approve(0.1, False, 0.5)


def test_logistic_and_platt_learn_a_simple_signal():
    rng = np.random.default_rng(1)
    X = rng.normal(size=(600, 2))
    y = (rng.uniform(size=600) < 1 / (1 + np.exp(-(3 * X[:, 0] - 2)))).astype(float)
    w, b = fit_logistic(X, y, l2=0.1)
    assert w[0] > 2 and abs(w[1]) < 0.5
    a, c = fit_platt(X @ w + b, y)
    assert 0.7 < a < 1.3 and abs(c) < 0.5


def features(in_review: bool = False, conf: float = 0.99, flags: list[str] | None = None) -> ExtractionFeatures:
    return ExtractionFeatures(
        version="test",
        document=DocumentFeatures(mime_type="image/png", file_size_kb=10, activity_type="ELECTRICITY"),
        fields=[
            FieldFeatures(field="quantity", present=True, required=True, llm_confidence=conf, in_review=in_review,
                          rule_flags=flags or []),
            FieldFeatures(field="invoice_no", present=True, required=False),  # mô hình chưa học trường này
        ],
    )


def tiny_model(threshold: float | None) -> ConfidenceModel:
    names = list(vectorize({"field": "quantity"}, {}, ["quantity"]))
    w = [0.0] * len(names)
    w[names.index("rule_flag_count")] = 3.0
    return ConfidenceModel({"version": "t", "features": names, "fields": ["quantity"], "mean": [0.0] * len(names),
                            "std": [1.0] * len(names), "weights": w, "bias": -5.0, "platt": [1.0, 0.0],
                            "threshold": threshold})


def test_score_features_marks_green_fields():
    f = features()
    score_features(f, tiny_model(0.01))
    qty, inv = f.fields
    assert qty.p_error == pytest.approx(1 / (1 + np.exp(5)), abs=1e-5) and qty.auto_approved is True
    assert inv.p_error is None and inv.auto_approved is None and f.model_version == "t"

    flagged = features(in_review=True, flags=["arithmetic"])
    score_features(flagged, tiny_model(0.01))
    assert flagged.fields[0].p_error > 0.1 and flagged.fields[0].auto_approved is False


def test_without_threshold_nothing_is_auto_approved():
    f = features()
    score_features(f, tiny_model(None))
    assert f.fields[0].p_error is not None and f.fields[0].auto_approved is False


def test_training_rows_from_eval_report(tmp_path):
    feats = features().model_dump(mode="json")
    report = {
        "meta": {"dataset": "dataset"},
        "documents": [{"file": "a.pdf", "layout": "E0_bang_gio", "degradation": "clean",
                       "fields": {"quantity": "wrong", "scope": "correct"}},
                      {"file": "b.pdf", "layout": "E0_bang_gio", "degradation": "blur", "fields": {"quantity": "correct"}}],
        "raw": [{"file": "a.pdf", "features": feats}, {"file": "b.pdf", "features": None}],
    }
    path = tmp_path / "r.json"
    path.write_text(json.dumps(report), encoding="utf-8")
    rows = rows_from_report(path)
    # scope không phải trường AI đọc; b.pdf không có đặc trưng (gọi lỗi/báo cáo cũ) -> bỏ
    assert [(r["file"], r["field"], r["wrong"], r["group"]) for r in rows] == [("a.pdf", "quantity", 1, "dataset:E0")]
    assert rows[0]["features"]["llm_confidence"] == 0.99
