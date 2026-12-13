from copy import deepcopy
from uuid import UUID

import pytest
from fastapi.testclient import TestClient
from pydantic import ValidationError

from app import cache
from app.config import settings
from app.main import app
from app.schemas import RawExtraction
from app.services import extraction, shipment_matching


SHIPMENT = {
    "shipment_id": str(UUID(int=1)),
    "shipper_name": "Công ty TNHH An Phú",
    "cargo_group": "COTTON",
    "candidates": [
        {"material_id": str(UUID(int=11)), "seller_name": "CTY TNHH AN PHÚ", "material_group": "COTTON"},
        {"material_id": str(UUID(int=12)), "seller_name": "Minh Long", "material_group": "COTTON"},
    ],
}


@pytest.mark.parametrize(("shipper", "seller", "expected"), [
    ("  CÔNG TY CỔ PHẦN ĐẠI-AN  ", "Cty CP Dai An", "MATCH"),
    ("TNHH Đại An", "Trách nhiệm hữu hạn ĐẠI AN", "MATCH"),
    ("Công ty TNHH An Phú", "An Phú", "UNKNOWN"),
    ("TNHH An Phú", "CP An Phú", "UNKNOWN"),
    ("An Phú", "An Bình", "UNKNOWN"),
    ("Công ty TNHH", "Minh Long", "UNKNOWN"),
    ("An", "B", "DIFFERENT"),
    ("", "Minh Long", "UNKNOWN"),
    (None, None, "UNKNOWN"),
])
def test_party_evidence(shipper, seller, expected):
    assert shipment_matching.compare_parties(shipper, seller) == expected


def test_returns_exactly_one_result_per_pair_in_request_order():
    first = deepcopy(SHIPMENT)
    first["candidates"].reverse()
    second = deepcopy(SHIPMENT)
    second.update(shipment_id=str(UUID(int=2)), shipper_name=None, cargo_group="STEEL_EAF")
    second["candidates"][0]["material_group"] = "STEEL"
    second["candidates"].append({"material_id": str(UUID(int=13)), "seller_name": None, "material_group": None})

    response = TestClient(app).post("/ai/match-shipments", json={"shipments": [second, first]})

    assert response.status_code == 200
    assert response.json() == {"shipments": [
        {"shipment_id": second["shipment_id"], "comparisons": [
            {"material_id": str(UUID(int=11)), "party": "UNKNOWN", "cargo": "UNKNOWN"},
            {"material_id": str(UUID(int=12)), "party": "UNKNOWN", "cargo": "DIFFERENT"},
            {"material_id": str(UUID(int=13)), "party": "UNKNOWN", "cargo": "UNKNOWN"},
        ]},
        {"shipment_id": first["shipment_id"], "comparisons": [
            {"material_id": str(UUID(int=12)), "party": "DIFFERENT", "cargo": "MATCH"},
            {"material_id": str(UUID(int=11)), "party": "MATCH", "cargo": "MATCH"},
        ]},
    ]}


@pytest.mark.parametrize("invalid", [
    {"shipments": [SHIPMENT, SHIPMENT]},
    {"shipments": [{**SHIPMENT, "shipment_id": "not a uuid"}]},
    {"shipments": [{**SHIPMENT, "candidates": []}]},
    {"shipments": [{**SHIPMENT, "candidates": [SHIPMENT["candidates"][0]] * 2}]},
    {"shipments": [{**SHIPMENT, "candidates": [{"material_id": str(UUID(int=11)), "material_group": None}]}]},
    {"shipments": [{**SHIPMENT, "shipper_name": "a" * 257}]},
    {"shipments": [{**SHIPMENT, "cargo_group": "GENERIC"}]},
    {"shipments": [{**SHIPMENT, "extra": True}]},
    {"shipments": [SHIPMENT], "extra": True},
    {"shipments": [{**SHIPMENT, "shipment_id": str(UUID(int=i))} for i in range(1, 34)]},
    {"shipments": [{**SHIPMENT, "candidates": [
        {**SHIPMENT["candidates"][0], "material_id": str(UUID(int=i))} for i in range(1, 34)
    ]}]},
])
def test_invalid_match_request_returns_422(invalid):
    assert TestClient(app).post("/ai/match-shipments", json=invalid).status_code == 422


def test_extraction_returns_only_role_specific_evidence_on_freight():
    freight = RawExtraction(
        activity_type="FREIGHT", supplier="Vận tải Sao Mai", shipper_name="  Công ty An Phú  ",
        cargo_group="COTTON", transport_mode="ROAD", weight_kg=1250,
    )
    data = extraction.build_result(freight)
    assert data.supplier == "Vận tải Sao Mai"
    assert data.shipper_name == "Công ty An Phú"
    assert data.cargo_group == "COTTON"
    assert data.weight_kg == 1250

    data = extraction.build_result(freight.model_copy(update={"shipper_name": None}))
    assert data.shipper_name is None

    data = extraction.build_result(RawExtraction(
        activity_type="MATERIAL", shipper_name="An Phú", cargo_group="COTTON", quantity=1.25, unit="tấn"
    ))
    assert data.shipper_name is None and data.cargo_group is None
    assert data.quantity == 1250 and data.unit == "kg"

    with pytest.raises(ValidationError):
        RawExtraction(activity_type="FREIGHT", cargo_group="GENERIC")


def test_extraction_does_not_reuse_cached_result_without_shipper(monkeypatch, tmp_path):
    monkeypatch.setattr(settings, "gemini_api_key", "test")
    monkeypatch.setattr(settings, "mock_mode", False)
    monkeypatch.setattr(settings, "cache_enabled", True)
    # Isolate cache reuse from the extra reads triggered by incomplete documents.
    monkeypatch.setattr(settings, "reread_count", 0)
    monkeypatch.setattr(cache, "CACHE_DIR", tmp_path)
    document = b"%PDF-1.4 fixture"
    current_version = cache.PROMPT_VERSION
    monkeypatch.setattr(cache, "PROMPT_VERSION", "v8")
    cache.put(cache.file_key(document, "FREIGHT"), {"raw": {"activity_type": "FREIGHT"}, "rereads": []})
    monkeypatch.setattr(cache, "PROMPT_VERSION", current_version)

    calls = []

    def read_document(prompt, schema, **kwargs):
        calls.append(prompt)
        assert schema is RawExtraction
        assert kwargs["file_bytes"] == document
        assert "Shipper" in prompt and "Consignor" in prompt and "Carrier" in prompt
        assert "cotton yarn" in prompt.casefold() and "STEEL_EAF" in prompt
        return RawExtraction(activity_type="FREIGHT", shipper_name="An Phú", cargo_group="COTTON")

    monkeypatch.setattr(extraction, "generate_structured", read_document)
    for _ in range(2):
        result = extraction.extract_invoice(document, "application/pdf", "FREIGHT")
        assert result.doc_type == "BILL_OF_LADING"
        assert result.data.shipper_name == "An Phú"
        assert result.data.cargo_group == "COTTON"
    assert len(calls) == 1
