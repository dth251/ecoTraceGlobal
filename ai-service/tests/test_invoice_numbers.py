from io import BytesIO

import pytest
from fastapi.testclient import TestClient
from PIL import Image, ImageDraw

from app.main import app
from app.schemas import RawExtraction
from app.services import extraction


def fuel_invoice(**fields):
    return RawExtraction(
        activity_type="FUEL", description="Diesel", unit="L", invoice_date="2026-12-05",
        currency="VND", **fields,
    )


@pytest.mark.parametrize(
    ("quantity_text", "unit_price_text", "line_amount_text"),
    [("1.250,5", "20.000", "25.010.000"), ("1,250.5", "20,000", "25,010,000")],
)
def test_printed_numbers_correct_wrong_model_values(quantity_text, unit_price_text, line_amount_text):
    result = extraction.build_result(fuel_invoice(
        quantity=12505, unit_price=20, line_amount=25010,
        quantity_text=quantity_text, unit_price_text=unit_price_text, line_amount_text=line_amount_text,
    ))

    assert result.quantity == 1250.5
    assert result.unit_price == 20000
    assert result.line_amount == 25010000
    assert not result.needs_review


@pytest.mark.parametrize(("line_amount", "quantity"), [(25_000_000, 1250), (25_000, 1.25)])
def test_same_line_money_resolves_single_separator(line_amount, quantity):
    result = extraction.build_result(fuel_invoice(
        quantity_text="1.250", unit_price=20_000, line_amount=line_amount,
    ))

    assert result.quantity == quantity
    assert not result.needs_review


@pytest.mark.parametrize(
    "money_fields",
    [
        {},
        {"unit_price": 0, "line_amount": 25_000_000},
        {"line_amount": 25_000_000},
        {"unit_price": 20_000, "amount": 25_000_000},
        {"unit_price_text": "20.000", "line_amount_text": "25.000"},
    ],
    ids=["no-context", "zero-price", "no-price", "invoice-total", "multiple-matching-rows"],
)
def test_ambiguous_quantity_requires_review(money_fields):
    result = extraction.build_result(fuel_invoice(
        quantity=1.25, quantity_text="1.250", **money_fields,
    ))

    assert result.quantity is None
    assert result.needs_review
    assert "quantity" in result.review_fields


def test_normalized_quantity_without_printed_text_keeps_working():
    result = extraction.build_result(fuel_invoice(
        quantity=1250.5, unit_price=20_000, line_amount=25_010_000,
    ))

    assert result.quantity == 1250.5
    assert not result.needs_review


def test_unambiguous_quantity_does_not_need_price():
    result = extraction.build_result(fuel_invoice(
        quantity_text="1.250,5", amount=100_000_000,
    ))

    assert result.quantity == 1250.5
    assert result.unit_price is None
    assert not result.needs_review


def test_cross_check_uses_original_unit_and_discounted_line_amount():
    result = extraction.build_result(RawExtraction(
        activity_type="MATERIAL", description="Thép", material_type="thép", unit="tấn",
        quantity_text="2,500", unit_price_text="2.000.000", line_amount_text="4.900.000",
        amount=5_292_000, currency="VND",
    ))

    assert result.quantity == 2500 and result.unit == "kg"
    assert result.line_amount == 4_900_000
    assert not result.needs_review


@pytest.mark.parametrize(
    ("printed_line", "model_fields", "quantity", "status"),
    [
        (
            "Diesel: 1.250,5 L x 20.000 VND/L = 25.010.000 VND",
            dict(quantity=12505, quantity_text="1.250,5", unit_price=20000, line_amount=25010000),
            1250.5, "OK",
        ),
        ("Diesel: 1.250 L", dict(quantity=1.25, quantity_text="1.250"), None, "NEEDS_REVIEW"),
    ],
)
def test_invoice_number_through_upload_endpoint(monkeypatch, printed_line, model_fields, quantity, status):
    image = Image.new("RGB", (450, 64), "white")
    ImageDraw.Draw(image).text((10, 20), printed_line, fill="black")
    file = BytesIO()
    image.save(file, format="PNG")

    def fake_gemini(prompt, schema, *, file_bytes, mime_type, **_):
        assert schema is RawExtraction
        assert "quantity_text" in prompt
        assert file_bytes == file.getvalue() and mime_type == "image/png"
        return fuel_invoice(**model_fields)

    monkeypatch.setattr(extraction.settings, "mock_mode", False)
    monkeypatch.setattr(extraction.settings, "gemini_api_key", "test")
    monkeypatch.setattr(extraction.settings, "cache_enabled", False)
    monkeypatch.setattr(extraction, "generate_structured", fake_gemini)
    monkeypatch.setattr("app.main.save_extraction_record", lambda **_: None)

    response = TestClient(app).post(
        "/ai/extract-invoice", files={"file": ("invoice.png", file.getvalue(), "image/png")},
    )

    assert response.status_code == 200
    body = response.json()
    assert body["status"] == status
    assert body["data"]["quantity"] == body["lines"][0]["quantity"] == quantity
    assert ("quantity" in body["data"]["review_fields"]) == (status == "NEEDS_REVIEW")
