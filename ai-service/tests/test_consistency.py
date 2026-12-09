"""A2: đọc lại chứng từ và đo độ nhất quán giữa các lần đọc."""
import io
import os

os.environ["MOCK_MODE"] = "true"

import pytest  # noqa: E402
from PIL import Image  # noqa: E402

from app import cache  # noqa: E402
from app.config import settings  # noqa: E402
from app.schemas import ActivityType, RawExtraction  # noqa: E402
from app.services import extraction  # noqa: E402
from app.services.consistency import same_value  # noqa: E402

# Hóa đơn điện đọc đúng: không bị gắn cờ
CLEAN = RawExtraction(
    activity_type=ActivityType.ELECTRICITY, quantity=9880, unit="kWh", unit_price=2365.5, line_amount=23_371_140,
    amount=25_708_254, currency="VND", invoice_date="2025-02-28", supplier="Điện lực Demo",
)
# Cùng hóa đơn nhưng thiếu ngày lập -> bị gắn cờ
FLAGGED = CLEAN.model_copy(update={"invoice_date": None})


def png() -> bytes:
    buf = io.BytesIO()
    Image.new("RGB", (60, 40), "white").save(buf, format="PNG")
    return buf.getvalue()


@pytest.fixture
def gemini(monkeypatch, tmp_path):
    """Gemini giả: lần đọc chính trả `primary`, các lần đọc lại lần lượt trả `rereads`."""
    state = {"primary": FLAGGED, "rereads": [], "calls": []}

    def fake(prompt, schema, file_bytes=None, mime_type=None, temperature=0.1, **_):
        state["calls"].append(temperature)
        if temperature == settings.reread_temperature:
            return state["rereads"][len(state["calls"]) - 2]
        return state["primary"]

    monkeypatch.setattr(settings, "mock_mode", False)
    monkeypatch.setattr(settings, "gemini_api_key", "test-key")
    monkeypatch.setattr(settings, "cache_enabled", True)
    monkeypatch.setattr(settings, "reread_mode", "flagged")
    monkeypatch.setattr(settings, "reread_count", 2)
    monkeypatch.setattr(cache, "CACHE_DIR", tmp_path)
    monkeypatch.setattr(extraction, "generate_structured", fake)
    return state


def fields(res):
    return {f.field: f for f in res.features.fields}


def test_flagged_document_is_reread_and_disagreement_is_measured(gemini):
    gemini["rereads"] = [FLAGGED, FLAGGED.model_copy(update={"quantity": 988})]
    res = extraction.extract_invoice(png(), "image/png")

    assert gemini["calls"] == [0.1, settings.reread_temperature, settings.reread_temperature]
    f = fields(res)
    assert f["quantity"].agreement == 0.5 and f["quantity"].distinct_values == 2
    assert f["supplier"].agreement == 1.0 and f["supplier"].distinct_values == 1
    assert res.features.document.rereads == 2
    assert "quantity" in res.data.review_fields and res.status == "NEEDS_REVIEW"
    assert f["quantity"].rule_flags == []  # đọc lệch có đặc trưng riêng, không lẫn vào kiểm tra xác định


def test_clean_document_is_not_reread_in_flagged_mode(gemini):
    gemini["primary"] = CLEAN
    res = extraction.extract_invoice(png(), "image/png")
    assert gemini["calls"] == [0.1] and res.status == "OK"
    assert fields(res)["quantity"].agreement is None and res.features.document.rereads == 0


def test_all_mode_rereads_clean_documents(gemini, monkeypatch):
    monkeypatch.setattr(settings, "reread_mode", "all")
    gemini["primary"] = CLEAN
    gemini["rereads"] = [CLEAN, CLEAN]
    res = extraction.extract_invoice(png(), "image/png")
    assert len(gemini["calls"]) == 3 and res.status == "OK"
    assert all(f.agreement == 1.0 for f in res.features.fields)


def test_rereads_are_cached(gemini):
    gemini["rereads"] = [FLAGGED, FLAGGED]
    file = png()
    first = extraction.extract_invoice(file, "image/png")
    second = extraction.extract_invoice(file, "image/png")
    assert len(gemini["calls"]) == 3  # lần hai lấy cả lần đọc chính và các lần đọc lại từ cache
    assert second.features == first.features


def test_off_mode_never_rereads(gemini, monkeypatch):
    monkeypatch.setattr(settings, "reread_mode", "off")
    extraction.extract_invoice(png(), "image/png")
    assert gemini["calls"] == [0.1]


def test_same_value_tolerates_rounding_only():
    assert same_value(9880, 9880.4) and not same_value(9880, 988)
    assert same_value(" Điện  lực ", "điện lực") and same_value(None, None) and not same_value(None, 0)
