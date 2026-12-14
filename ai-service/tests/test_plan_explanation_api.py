import json
from pathlib import Path
from unittest.mock import Mock

import pytest
from fastapi.testclient import TestClient

from app import gemini_client
from app.config import settings
from app.main import app


_URL = "/ai/explain-plan"
_PRIVATE = "do-not-echo-test-input-d6"
_FIXTURES = Path(__file__).resolve().parent / "fixtures" / "d6"


def _load_fixture(name):
    return json.loads((_FIXTURES / name).read_text(encoding="utf-8"))


@pytest.fixture
def payload():
    return _load_fixture("choice-request.json")


@pytest.fixture(autouse=True)
def isolate_sdk(monkeypatch):
    monkeypatch.setattr(settings, "mock_mode", True)
    monkeypatch.setattr(gemini_client, "_get_client", Mock(side_effect=AssertionError("unexpected SDK access")))
    yield
    gemini_client._get_client.assert_not_called()


def test_template_response_matches_shared_fixture(payload):
    response = TestClient(app).post(_URL, json=payload)
    assert response.status_code == 200
    assert response.json() == _load_fixture("choice-template.json")


@pytest.mark.parametrize("patch", [
    {"mode": "UNKNOWN"},
    {"basis": "UNKNOWN"},
    {"status": "INFEASIBLE"},
    {"target_state": False},
    {"target_state": "NO_DATA"},
    {"mode": "MIN_COST", "target_state": "NONE"},
    {"mode": "MIN_COST", "basis": "EQUIPMENT_ONLY", "target_state": "MET"},
    {"basis": "EQUIPMENT_ONLY", "target_state": "MISSED"},
    {"assumption": "true"},
    {"assumption": 1},
    {"focus_choices": []},
    {"focus_choices": ["PAYBACK", "PAYBACK"]},
    {"focus_choices": ["PAYBACK", "MAIN_REDUCTION"]},
    {"focus_choices": ["PAYBACK", "NONE"]},
    {"focus_choices": ["UNKNOWN"]},
    {"prompt": _PRIVATE},
    {"factoryName": _PRIVATE},
    {_PRIVATE: 1234567890},
])
def test_contract_rejects_invalid_values_without_echo(payload, patch, caplog):
    response = TestClient(app).post(_URL, json=payload | patch)
    assert response.status_code == 422
    assert response.json() == {"detail": {"code": "INVALID_PLAN_EXPLANATION_REQUEST"}}
    assert _PRIVATE not in response.text
    assert _PRIVATE not in caplog.text


@pytest.mark.parametrize("raw", ['{"mode": "' + _PRIVATE, "null", "[]", "{}"])
def test_contract_rejects_invalid_bodies(raw):
    response = TestClient(app).post(_URL, content=raw, headers={"Content-Type": "application/json"})
    assert response.status_code == 422
    assert response.json() == {"detail": {"code": "INVALID_PLAN_EXPLANATION_REQUEST"}}


@pytest.mark.parametrize("patch", [
    {"mode": "MIN_COST", "target_state": "MET", "status": "FEASIBLE"},
    {"basis": "PROJECT_MONTHS", "target_state": "NONE"},
    {"basis": "EQUIPMENT_ONLY", "target_state": "NONE", "focus_choices": ["NONE"]},
])
def test_contract_accepts_supported_contexts(payload, patch):
    response = TestClient(app).post(_URL, json=payload | patch)
    assert response.status_code == 200
    assert response.json()["source"] == "TEMPLATE"


def test_legacy_optimize_keeps_its_own_contract():
    response = TestClient(app).post("/ai/optimize", json={"sources": []})
    assert response.status_code == 200
    assert response.json()["suggestions"] == []
    assert response.json()["mock"] is True
