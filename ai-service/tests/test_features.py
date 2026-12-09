"""A1: đặc trưng của từng trường khi đọc chứng từ."""
import io
import json
import os

os.environ["MOCK_MODE"] = "true"

import pytest  # noqa: E402
from fastapi.testclient import TestClient  # noqa: E402
from PIL import Image, ImageDraw, ImageFilter  # noqa: E402
from sqlalchemy import create_engine, inspect, text  # noqa: E402
from sqlalchemy.orm import sessionmaker  # noqa: E402

from app import cache, database, db_service  # noqa: E402
from app.config import settings  # noqa: E402
from app.main import app  # noqa: E402
from app.models import Base, ExtractionLog  # noqa: E402
from app.schemas import ActivityType, FieldConfidence, RawExtraction  # noqa: E402
from app.services import extraction  # noqa: E402
from app.services.extraction import analyze, build_result, review_reasons  # noqa: E402
from app.services.features import FEATURE_FIELDS, FEATURES_VERSION, image_quality, pdf_info  # noqa: E402

# 75.280 kWh đọc thành 75,28: đơn giá AI tự suy ra nên phép nhân vẫn khớp, chỉ kiểm tra khoảng giá bắt được;
# Gemini vẫn tự báo tin cậy cao
WRONG_QTY = RawExtraction(
    activity_type=ActivityType.ELECTRICITY, quantity=75.28, unit="kWh", unit_price=2195899.28,
    line_amount=165297460, amount=178521257, currency="VND", invoice_date="2025-11-02",
    confidences=[FieldConfidence(field="quantity", confidence=0.97), FieldConfidence(field="unit", confidence=0.4)],
)


def invoice_png(blur: float = 0) -> bytes:
    img = Image.new("RGB", (800, 600), "white")
    draw = ImageDraw.Draw(img)
    for y in range(40, 560, 24):
        draw.text((40, y), "HOA DON GTGT  Dien nang tieu thu 75.280 kWh  Thanh tien 165.297.460", fill="black")
    if blur:
        img = img.filter(ImageFilter.GaussianBlur(blur))
    buf = io.BytesIO()
    img.save(buf, format="PNG")
    return buf.getvalue()


@pytest.fixture
def live_gemini(monkeypatch, tmp_path):
    """Giả lập chế độ gọi Gemini thật, đếm số lần gọi; cache ghi vào thư mục tạm."""
    calls = []

    def fake_generate(prompt, schema, file_bytes=None, mime_type=None, **_):
        calls.append(file_bytes)
        return WRONG_QTY

    monkeypatch.setattr(settings, "mock_mode", False)
    monkeypatch.setattr(settings, "gemini_api_key", "test-key")
    monkeypatch.setattr(settings, "cache_enabled", True)
    monkeypatch.setattr(settings, "reread_mode", "off")  # A2 có test riêng
    monkeypatch.setattr(cache, "CACHE_DIR", tmp_path)
    monkeypatch.setattr(extraction, "generate_structured", fake_generate)
    return calls


def by_field(features):
    return {f.field: f for f in features.fields}


def test_review_reasons_name_each_check():
    data = build_result(WRONG_QTY)
    reasons = review_reasons(WRONG_QTY, data)
    assert reasons["quantity"] == ["price_range"]
    assert reasons["unit"] == ["low_llm_confidence"]
    assert sorted(reasons) == data.review_fields  # review_fields chính là các trường có lý do


def test_ambiguous_printed_quantity_has_its_own_reason():
    # "1.250" không có tiền cùng dòng để chốt là 1250 hay 1,25 (P4)
    raw = RawExtraction(activity_type=ActivityType.FUEL, description="Diesel", quantity=1.25, quantity_text="1.250",
                        unit="L", invoice_date="2026-12-05", currency="VND")
    _, data, reasons = analyze(raw)
    assert reasons["quantity"] == ["ambiguous_number", "missing_required"]  # chưa chốt thì để trống


def test_field_features_from_extraction(live_gemini):
    res = extraction.extract_invoice(invoice_png(), "image/png")
    f = by_field(res.features)
    assert [x.field for x in res.features.fields] == FEATURE_FIELDS

    qty = f["quantity"]
    assert qty.llm_confidence == 0.97 and qty.rule_flags == ["price_range"] and qty.in_review
    assert qty.value_kind == "number" and qty.has_fraction and qty.required
    assert f["unit"].rule_flags == [] and f["unit"].llm_confidence == 0.4  # tự báo thấp không phải kiểm tra xác định
    assert f["invoice_date"].value_kind == "date" and not f["invoice_date"].in_review
    assert f["amount"].trailing_zeros == 0 and f["line_amount"].trailing_zeros == 1
    assert not f["origin"].present and f["origin"].value_kind == "none"

    doc = res.features.document
    assert doc.activity_type == "ELECTRICITY" and doc.width == 800 and doc.height == 600
    assert doc.confidences_reported == 2 and doc.min_llm_confidence == 0.4
    assert doc.review_field_count == len(res.data.review_fields)


def test_unit_conversion_is_recorded(live_gemini, monkeypatch):
    mwh = WRONG_QTY.model_copy(update={"quantity": 75.28, "unit": "MWh", "unit_price": 2_195_900})
    monkeypatch.setattr(extraction, "generate_structured", lambda *a, **k: mwh)
    f = by_field(extraction.extract_invoice(invoice_png(), "image/png").features)
    assert f["quantity"].unit_converted and f["quantity"].value == "75280.0"


def test_blurred_image_has_lower_sharpness():
    sharp, blurred = image_quality(invoice_png()), image_quality(invoice_png(blur=3))
    assert blurred["sharpness"] < sharp["sharpness"] / 5
    assert 0 < sharp["contrast"] <= 255 and 0 < sharp["brightness"] <= 255
    assert image_quality(b"not an image") == {}


def test_pdf_info_counts_pages_and_text_layer():
    pdf = b"%PDF-1.4 1 0 obj <</Type /Pages /Kids [2 0 R 3 0 R]>> 2 0 obj <</Type /Page /Resources <</Font <<>> >> >>" \
          b" 3 0 obj <</Type/Page>>"
    assert pdf_info(pdf) == {"pdf_pages": 2, "pdf_has_text": True}
    assert pdf_info(b"%PDF-1.4 <</Type /Page /XObject>>")["pdf_has_text"] is False


def test_cache_keeps_raw_output_and_rebuilds_features(live_gemini):
    png = invoice_png()
    first = extraction.extract_invoice(png, "image/png")
    second = extraction.extract_invoice(png, "image/png")
    assert len(live_gemini) == 1  # lần hai lấy từ cache
    assert second.features == first.features and second.data == first.data


def test_legacy_cache_entry_is_ignored(live_gemini):
    png = invoice_png()
    key = cache.file_key(png, None)
    cache.put(key, {"status": "OK", "data": {"activity_type": "ELECTRICITY"}})  # định dạng cache cũ
    res = extraction.extract_invoice(png, "image/png")
    assert len(live_gemini) == 1 and res.features is not None


def test_features_not_returned_by_api(live_gemini):
    r = TestClient(app).post("/ai/extract-invoice", files={"file": ("a.png", invoice_png(), "image/png")})
    assert r.status_code == 200
    assert "features" not in r.json() and r.json()["data"]["quantity"] == 75.28


@pytest.fixture
def temp_db(monkeypatch, tmp_path):
    engine = create_engine(f"sqlite:///{(tmp_path / 'ai.db').as_posix()}")
    monkeypatch.setattr(database, "engine", engine)
    monkeypatch.setattr(db_service, "SessionLocal", sessionmaker(bind=engine))
    return engine


def test_features_saved_with_extraction_record(live_gemini, temp_db):
    Base.metadata.create_all(bind=temp_db)
    png = invoice_png()
    res = extraction.extract_invoice(png, "image/png")
    rec_id = db_service.save_extraction_record(png, "image/png", "a.png", None, res, 10, "test-model")
    with temp_db.connect() as conn:
        stored = conn.execute(text("SELECT features_json FROM ai_extraction_logs WHERE id = :id"), {"id": rec_id}).scalar()
    saved = json.loads(stored)
    assert saved["version"] == FEATURES_VERSION and len(saved["fields"]) == len(FEATURE_FIELDS)


def test_init_db_adds_features_column_to_old_table(temp_db):
    with temp_db.begin() as conn:  # bảng tạo trước A1, chưa có cột features_json
        conn.execute(text("CREATE TABLE ai_extraction_logs (id VARCHAR(36) PRIMARY KEY, file_hash VARCHAR(64))"))
    database.init_db()
    columns = {c["name"] for c in inspect(temp_db).get_columns(ExtractionLog.__tablename__)}
    assert "features_json" in columns


def invoice_pdf(blur: float = 0) -> bytes:
    """PDF quét: chỉ có một ảnh JPEG đặt trong trang, không có lớp chữ."""
    buf = io.BytesIO()
    Image.open(io.BytesIO(invoice_png(blur))).convert("RGB").save(buf, format="PDF")
    return buf.getvalue()


def test_scanned_pdf_measures_embedded_image():
    sharp, blurred = pdf_info(invoice_pdf()), pdf_info(invoice_pdf(blur=3))
    assert sharp["pdf_has_text"] is False and sharp["width"] == 800 and sharp["height"] == 600
    assert blurred["sharpness"] < sharp["sharpness"] / 5
