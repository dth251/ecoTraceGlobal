import json
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

from app import gemini_client
from app.config import settings
from app.main import app
from app.services import planner


FIXTURES = Path(__file__).parent / "fixtures" / "d3"
REQUEST = json.loads((FIXTURES / "solve-request.json").read_text(encoding="utf-8"))
RESPONSE = json.loads((FIXTURES / "solve-response.json").read_text(encoding="utf-8"))
FIRST = REQUEST["options"][0]

client = TestClient(app)


@pytest.mark.parametrize("mock_mode", [False, True])
def test_plan_uses_the_solver_without_a_gemini_key(monkeypatch, mock_mode):
    def unexpected_gemini_call(*args, **kwargs):
        pytest.fail("D3 must not call Gemini")

    monkeypatch.setattr(gemini_client, "_get_client", unexpected_gemini_call)
    monkeypatch.setattr(settings, "gemini_api_key", "")
    monkeypatch.setattr(settings, "mock_mode", mock_mode)
    reply = client.post("/ai/plan", json=REQUEST)
    assert reply.status_code == 200
    assert reply.json() == RESPONSE


@pytest.mark.parametrize("overrides", [
    {"extra": True},
    {"mode": "MIN_PAYBACK"},
    {"budget_milli_vnd": "100000000000"},
    {"budget_milli_vnd": True},
    {"budget_milli_vnd": 100000000000.0},
    {"budget_milli_vnd": 10**18 + 1},
    {"budget_milli_vnd": None},
    {"target_micro_kg": 1},
    {"mode": "MIN_COST"},
    {"mode": "MIN_COST", "target_micro_kg": 1, "caps_micro_kg": None},
    {"mode": "MIN_COST", "target_micro_kg": 0},
    {"caps_micro_kg": {"GRID": 1}},
    {"caps_micro_kg": {"GRID": 0, "DIESEL": 0, "STEAM": 0}},
    {"caps_micro_kg": {"GRID": 0, "DIESEL": -1}},
    {"caps_micro_kg": {"GRID": 10**18 + 1, "DIESEL": 0}},
    {"options": []},
    {"options": [FIRST] * 5},
    {"options": [FIRST] * 2},
    {"options": [{**FIRST, "code": "OTHER"}]},
    {"options": [{**FIRST, "pool": "DIESEL"}]},
    {"options": [{**FIRST, "code": "BIOMASS_BOILER"}]},
    {"options": [{**FIRST, "unexpected": 1}]},
    {"options": [{**FIRST, "limit": True}]},
    {"options": [{**FIRST, "limit": 0}]},
    {"options": [{**FIRST, "limit": 1_000_001}]},
    {"options": [{**FIRST, "cost_milli_vnd": -1}]},
    {"options": [{**FIRST, "reduction_micro_kg": 0}]},
    {"options": [{**FIRST, "limit": 2, "cost_milli_vnd": 10**18}]},
    {"options": [{**FIRST, "limit": 2, "reduction_micro_kg": 10**18}]},
])
def test_rejects_invalid_inputs(overrides):
    assert client.post("/ai/plan", json={**REQUEST, **overrides}).status_code == 422


def test_rejects_nonfinite_numbers():
    response = client.post(
        "/ai/plan",
        content=json.dumps({**REQUEST, "budget_milli_vnd": float("inf")}),
        headers={"Content-Type": "application/json"},
    )
    assert response.status_code == 422


def test_explicit_null_caps_mean_equipment_only():
    reply = client.post("/ai/plan", json={**REQUEST, "caps_micro_kg": None, "target_micro_kg": None})
    assert reply.status_code == 200
    assert reply.json() == RESPONSE


def test_minimum_cost_has_an_optional_budget():
    body = {key: value for key, value in REQUEST.items() if key != "budget_milli_vnd"}
    body.update(mode="MIN_COST", target_micro_kg=24_748_000_000)
    reply = client.post("/ai/plan", json=body)
    assert reply.status_code == 200
    assert reply.json() == {
        "status": "OPTIMAL",
        "selection": [RESPONSE["selection"][0], {"code": "SOLAR_ROOFTOP", "lots": 4}, RESPONSE["selection"][2]],
    }
    reply = client.post("/ai/plan", json={**body, "budget_milli_vnd": REQUEST["budget_milli_vnd"]})
    assert reply.status_code == 200
    assert reply.json() == {"status": "INFEASIBLE", "selection": []}


@pytest.mark.parametrize(("exception", "status", "code"), [
    (planner.PlannerTimeout, 504, "PLANNER_TIMEOUT"),
    (planner.PlannerModelError, 500, "PLANNER_MODEL_ERROR"),
])
def test_returns_stable_error_details(monkeypatch, exception, status, code):
    def fail(request):
        raise exception("Internal details")

    monkeypatch.setattr(planner, "solve", fail)
    reply = client.post("/ai/plan", json=REQUEST)
    assert reply.status_code == status
    assert reply.json() == {"detail": {"code": code}}
