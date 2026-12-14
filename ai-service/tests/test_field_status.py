"""A6: trạng thái từng trường (xanh/vàng) trả qua /ai/extract-invoice."""
import io
import os

os.environ["MOCK_MODE"] = "true"

import numpy as np  # noqa: E402
import pytest  # noqa: E402
from fastapi.testclient import TestClient  # noqa: E402
from PIL import Image  # noqa: E402

from app.config import settings  # noqa: E402
from app.main import app  # noqa: E402
from app.schemas import ActivityType, DocumentFeatures, ExtractionFeatures, FieldFeatures, RawExtraction  # noqa: E402
from app.services import confidence, extraction  # noqa: E402
from app.services.confidence import field_review  # noqa: E402

CLEAN = RawExtraction(
    activity_type=ActivityType.ELECTRICITY, quantity=9880, unit="kWh", unit_price=2365.5, line_amount=23_371_140,
    amount=25_708_254, currency="VND", invoice_date="2025-02-28", supplier="Điện lực Demo",
    invoice_series="1K25TAA", invoice_no="0001234",
)
STATUSES = {"AUTO_APPROVED", "NEEDS_REVIEW", "NOT_SCORED"}


def png() -> bytes:
    buf = io.BytesIO()
    Image.new("RGB", (60, 40), "white").save(buf, format="PNG")
    return buf.getvalue()


@pytest.fixture
def read(monkeypatch):
    """Đọc một chứng từ với Gemini giả trả `raw` (không cache, không đọc lại)."""
    monkeypatch.setattr(settings, "mock_mode", False)
    monkeypatch.setattr(settings, "gemini_api_key", "test-key")
    monkeypatch.setattr(settings, "cache_enabled", False)
    monkeypatch.setattr(settings, "reread_count", 0)

    def run(raw: RawExtraction):
        monkeypatch.setattr(extraction, "generate_structured", lambda *a, **k: raw)
        return extraction.extract_invoice(png(), "image/png")
    return run


def test_clean_document_has_green_fields_with_model_info(read):
    res = read(CLEAN)
    fs = res.field_status
    assert res.auto_approve.available and res.auto_approve.model_version == "a5-v1"
    assert res.auto_approve.target_error_rate == 0.01 and res.auto_approve.threshold > 0
    for name in ("quantity", "unit", "invoice_date", "supplier"):
        assert fs[name].status == "AUTO_APPROVED" and fs[name].reasons == []
        assert fs[name].p_error <= res.auto_approve.threshold
    # trường mô hình chưa học: chưa chấm, giao diện hiển thị như cần xem
    assert fs["unit_price"].status == "NOT_SCORED" and fs["unit_price"].reasons == ["not_scored"]
    # chỉ liệt kê trường có giá trị hoặc có lý do: hóa đơn điện không có nơi đi/nơi đến
    assert "origin" not in fs and "distance_km" not in fs


def test_flagged_fields_are_yellow_with_reasons(read):
    res = read(CLEAN.model_copy(update={"invoice_date": None, "line_amount": 2_000_000}))
    fs = res.field_status
    assert fs["invoice_date"].status == "NEEDS_REVIEW" and fs["invoice_date"].reasons == ["missing_required"]
    assert fs["quantity"].status == "NEEDS_REVIEW" and "arithmetic" in fs["quantity"].reasons
    # mọi trường trong review_fields đều vàng (không bao giờ xanh khi luật đã gắn cờ)
    assert all(fs[f].status == "NEEDS_REVIEW" for f in res.data.review_fields)


def test_without_model_everything_is_not_scored(read, monkeypatch):
    monkeypatch.setattr(extraction, "score_features", lambda features: None)
    res = read(CLEAN)
    assert res.auto_approve.available is False and res.auto_approve.model_version is None
    assert {s.status for s in res.field_status.values()} == {"NOT_SCORED"}


def tiny_features(p_quantity, p_unit, approved_q, approved_u):
    doc = DocumentFeatures(mime_type="image/png", file_size_kb=1, activity_type="ELECTRICITY")
    return ExtractionFeatures(version="t", model_version="a5-v1", document=doc, fields=[
        FieldFeatures(field="quantity", present=True, required=True, p_error=p_quantity, auto_approved=approved_q),
        FieldFeatures(field="unit", present=True, required=True, p_error=p_unit, auto_approved=approved_u),
    ])


def test_model_above_threshold_is_yellow_model_uncertain():
    data = extraction.build_result(CLEAN)
    status, info = field_review(data, {}, tiny_features(0.2, 0.001, False, True))
    assert status["quantity"] == {"status": "NEEDS_REVIEW", "p_error": 0.2, "reasons": ["model_uncertain"]}
    assert status["unit"]["status"] == "AUTO_APPROVED" and info["available"]


def test_reasons_win_over_a_low_p_error():
    data = extraction.build_result(CLEAN)
    status, _ = field_review(data, {"unit": ["unit_mismatch", "unit_mismatch"]}, tiny_features(0.001, 0.001, True, True))
    assert status["unit"] == {"status": "NEEDS_REVIEW", "p_error": 0.001, "reasons": ["unit_mismatch"]}


def test_api_returns_field_status_but_not_internal_features():
    body = TestClient(app).post("/ai/extract-invoice", files={"file": ("a.png", png(), "image/png")},
                                data={"doc_type": "FUEL"}).json()
    assert body["auto_approve"]["available"] is False  # chế độ mẫu
    assert body["field_status"] and {v["status"] for v in body["field_status"].values()} <= STATUSES
    assert "features" not in body


def test_p_error_is_rounded_and_json_safe(read):
    res = read(CLEAN)
    for v in res.model_dump(mode="json")["field_status"].values():
        assert v["p_error"] is None or (isinstance(v["p_error"], float) and np.isfinite(v["p_error"]))


def test_auto_approve_model_threshold_matches_loaded_model():
    model = confidence.load_model()
    assert model is not None and model.spec["alpha"] == 0.01
