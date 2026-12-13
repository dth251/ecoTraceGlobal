import json
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock

import httpx
import pytest
from fastapi.testclient import TestClient
from google import genai
from google.genai import types

from app import gemini_client
from app.config import settings
from app.main import app


_URI = "/ai/explain-reconciliation"
_FIXTURES = Path(__file__).parent / "fixtures" / "b7"
_PRIVATE = "private-vendor-instruction-84523"


def _fixture(name):
    return json.loads((_FIXTURES / name).read_text(encoding="utf-8"))


def _ambiguous():
    return _fixture("ambiguous.request.json")["items"][0]


def _mass(status="WARNING"):
    return dict(
        key="MASS_BALANCE:0", code="MASS_BALANCE", status=status, reason="MASS",
        document_ids=[], facts={"actual_kg": "950.00", "expected_kg": "1000.00", "deviation_pct": "-5.00"},
    )


def _energy():
    return dict(
        key="ENERGY_INTENSITY:0", code="ENERGY_INTENSITY", status="PASSED", reason="ENERGY",
        document_ids=[], facts={"actual_kwh_t": "1000.00", "norm_min": "800", "norm_max": "1200"},
    )


def _continuity():
    return dict(
        key="PERIOD_CONTINUITY:0", code="PERIOD_CONTINUITY", status="WARNING", reason="MONTH_REVIEW",
        document_ids=[], facts={
            "months_checked": "7", "duplicate_groups": "0", "missing": "2026-01, 2026-02",
            "multiple": "2026-03", "missing_count": "2", "multiple_count": "1",
        },
    )


@pytest.fixture(autouse=True)
def isolate_gemini(monkeypatch):
    monkeypatch.setattr(settings, "gemini_api_key", "fake-b7-key")
    monkeypatch.setattr(settings, "mock_mode", False)
    monkeypatch.setattr(gemini_client, "_get_client", Mock(side_effect=AssertionError("unexpected SDK call")))
    monkeypatch.setattr(gemini_client.time, "sleep", Mock(side_effect=AssertionError("unexpected sleep")))
    yield
    gemini_client.time.sleep.assert_not_called()


@pytest.fixture
def sdk(monkeypatch):
    generate = Mock()
    record = Mock()
    monkeypatch.setattr(gemini_client, "_get_client", lambda: SimpleNamespace(
        models=SimpleNamespace(generate_content=generate),
    ))
    monkeypatch.setattr(gemini_client.usage, "record", record)
    return generate, record


def _post(items):
    return TestClient(app).post(_URI, json={"items": items})


@pytest.mark.parametrize(("mock_mode", "key"), [(True, "fake-key"), (False, ""), (False, "   ")])
def test_b7_internal_fixture_without_gemini(monkeypatch, mock_mode, key):
    monkeypatch.setattr(settings, "mock_mode", mock_mode)
    monkeypatch.setattr(settings, "gemini_api_key", key)
    response = _post([_ambiguous()])
    assert response.status_code == 200
    assert response.json() == _fixture("ambiguous.response.json")
    gemini_client._get_client.assert_not_called()


def test_single_actions_do_not_call_gemini():
    response = _post([_mass("PASSED"), _energy()])
    assert response.status_code == 200
    assert [i["source"] for i in response.json()["items"]] == ["TEMPLATE", "TEMPLATE"]
    gemini_client._get_client.assert_not_called()


def test_gemini_selects_batched_choices_and_receives_only_signals(sdk):
    generate, record = sdk
    items = [_mass(), _energy(), _continuity()] + [
        _ambiguous() | {"key": f"SHIPMENT_MATCH:{i}"} for i in range(5)
    ]
    chosen = ["CHECK_OUTPUT", "CHECK_METERS", *["CHECK_CARGO"] * 5]
    generate.return_value = SimpleNamespace(
        text=json.dumps({"items": [
            {"slot": f"I{i}", "action": action} for i, action in reversed(list(enumerate(chosen)))
        ]}),
        parsed={"items": [{"slot": "bogus", "action": "DONE"}]},
    )
    response = _post(items)
    assert response.status_code == 200
    results = response.json()["items"]
    assert [i["key"] for i in results] == [i["key"] for i in items]
    assert [i["status"] for i in results] == [i["status"] for i in items]
    assert [i["document_ids"] for i in results] == [i["document_ids"] for i in items]
    assert [i["action"] for i in results] == [chosen[0], "DONE", *chosen[1:]]
    assert [i["source"] for i in results] == ["GEMINI", "TEMPLATE", *(["GEMINI"] * 6)]
    assert "-5%" in results[0]["text_vi"] and "-5%" in results[0]["text_en"]
    assert results[2]["next_en"] == "Check whether there are multiple meters or billing periods."
    call = generate.call_args.kwargs
    prompt = call["contents"]
    for secret in [*_ambiguous()["document_ids"], "950.00", "2026-01", "SHIPMENT_MATCH:4", "VD-07"]:
        assert secret not in prompt
    request_items = json.loads(prompt.split("\n", 1)[1])["items"]
    assert set(request_items[0]) == {"slot", "code", "status", "reason", "signals", "choices"}
    assert request_items[0]["signals"] == ["INPUT_BELOW"]
    assert request_items[1]["signals"] == ["HAS_MISSING", "HAS_MULTIPLE", "MORE_MISSING"]
    assert request_items[2]["signals"] == ["MANY_CANDIDATES", "HAS_REFERENCES"]
    assert call["config"].http_options.timeout == 4000
    assert call["config"].http_options.retry_options.attempts == 1
    assert call["config"].temperature == 0
    generate.assert_called_once()
    record.assert_called_once()
    assert record.call_args.args[1] == "B7_RECONCILIATION"
    assert record.call_args.args[2] is generate.return_value
    assert record.call_args.kwargs == {"ok": True, "error": None}


@pytest.mark.parametrize("raw", [
    None,
    "invalid json",
    '{"items":[]}',
    '{"items":[{"slot":"I0","action":"COMPARE_PARTIES"}]}',
    '{"items":[{"slot":"I0","action":"COMPARE_PARTIES"},{"slot":"I0","action":"COMPARE_PARTIES"}]}',
    '{"items":[{"slot":"I0","action":"COMPARE_PARTIES"},{"slot":"I1","action":"CHECK_OUTPUT"},{"slot":"I2","action":"DONE"}]}',
    '{"items":[{"slot":"I0","action":"DONE"},{"slot":"I1","action":"CHECK_OUTPUT"}]}',
    '{"items":[{"slot":"I0","action":"CHECK_OUTPUT"},{"slot":"I1","action":"COMPARE_PARTIES"}]}',
    '{"items":[{"slot":"I0","slot":"I0","action":"COMPARE_PARTIES"},{"slot":"I1","action":"CHECK_OUTPUT"}]}',
    *[
        json.dumps({"items": [
            {"slot": "I0", "action": "COMPARE_PARTIES", field: _PRIVATE},
            {"slot": "I1", "action": "CHECK_OUTPUT"},
        ]})
        for field in ("document_id", "status", "text")
    ],
])
def test_invalid_choice_falls_back_without_affecting_template_items(sdk, raw, caplog):
    generate, record = sdk
    generate.return_value = SimpleNamespace(text=raw)
    response = _post([_ambiguous(), _energy(), _mass()])
    assert response.status_code == 200
    assert [i["source"] for i in response.json()["items"]] == ["BACKEND", "TEMPLATE", "BACKEND"]
    assert response.json()["items"][0] == {
        k: v for k, v in (_ambiguous() | {"source": "BACKEND"}).items() if k != "facts"
    }
    generate.assert_called_once()
    record.assert_called_once()
    assert record.call_args.kwargs == {"ok": False, "error": "INVALID_CHOICE"}
    assert _PRIVATE not in response.text
    assert _PRIVATE not in caplog.text


@pytest.mark.parametrize(("error", "code"), [
    (TimeoutError(_PRIVATE), "TIMEOUT"),
    (httpx.ReadTimeout(_PRIVATE), "TIMEOUT"),
    (OSError(_PRIVATE), "PROVIDER_ERROR"),
    (RuntimeError("429 " + _PRIVATE), "PROVIDER_ERROR"),
])
def test_provider_errors_fall_back_in_one_attempt(sdk, error, code, caplog):
    generate, record = sdk
    generate.side_effect = error
    response = _post([_ambiguous(), _energy(), _mass()])
    assert response.status_code == 200
    assert [i["source"] for i in response.json()["items"]] == ["BACKEND", "TEMPLATE", "BACKEND"]
    assert _PRIVATE not in response.text
    assert _PRIVATE not in caplog.text
    generate.assert_called_once()
    record.assert_called_once()
    assert record.call_args.kwargs == {"ok": False, "error": code}


def test_refusal_cannot_supply_choices_even_with_valid_json(sdk):
    generate, record = sdk
    generate.return_value = SimpleNamespace(
        candidates=[SimpleNamespace(finish_reason=types.FinishReason.SAFETY)],
        text='{"items":[{"slot":"I0","action":"COMPARE_PARTIES"}]}',
    )
    response = _post([_ambiguous()])
    assert response.status_code == 200
    assert response.json()["items"][0]["source"] == "BACKEND"
    record.assert_called_once()
    assert record.call_args.kwargs == {"ok": False, "error": "INVALID_CHOICE"}


@pytest.mark.parametrize(("actual", "signal"), [
    ("799.99", "DISPLAY_BELOW"), ("1200", "DISPLAY_IN_RANGE"), ("1200.01", "DISPLAY_ABOVE"),
])
def test_energy_signals_do_not_rejudge_status(sdk, actual, signal):
    generate, _ = sdk
    generate.return_value = SimpleNamespace(text='{"items":[{"slot":"I0","action":"CHECK_OUTPUT"}]}')
    energy = _energy()
    energy["status"] = "WARNING"
    energy["facts"]["actual_kwh_t"] = actual
    response = _post([energy])
    assert response.status_code == 200
    assert response.json()["items"][0]["status"] == "WARNING"
    payload = json.loads(generate.call_args.kwargs["contents"].split("\n", 1)[1])
    assert payload["items"][0]["signals"] == [signal]


@pytest.mark.parametrize("items", [
    [],
    [_mass(), _energy(), _continuity()] + [_ambiguous() | {"key": f"SHIPMENT_MATCH:{i}"} for i in range(6)],
    [_ambiguous() | {"key": f"SHIPMENT_MATCH:{i}"} for i in range(6)],
    [_ambiguous() | {"document_ids": [_ambiguous()["document_ids"][0]] * 2}],
    [_ambiguous() | {"document_ids": [f"00000000-0000-4000-8000-{i:012d}" for i in range(7)]}],
    [_ambiguous() | {"document_ids": [_PRIVATE]}],
    [_ambiguous() | {"key": "SHIPMENT_MATCH:1"}],
    [_ambiguous() | {"key": "MASS_BALANCE:0"}],
    [_ambiguous() | {"status": "PASSED"}],
    [_continuity() | {"facts": _continuity()["facts"] | {"multiple": "2026-13"}}],
    [_continuity() | {"facts": _continuity()["facts"] | {"multiple": "0000-01"}}],
    [_continuity() | {"facts": _continuity()["facts"] | {"missing_count": "4"}}],
    [_mass() | {"facts": _mass()["facts"] | {"deviation_pct": "1e3"}}],
    [_mass() | {"facts": _mass()["facts"] | {"deviation_pct": -5.0}}],
    [_mass() | {"facts": _mass()["facts"] | {"deviation_pct": _PRIVATE}}],
    [_mass() | {_PRIVATE: "bad"}],
    [_ambiguous() | {"facts": {"candidate_count": "1"}}],
    [_ambiguous() | {"facts": {"candidate_count": "2", "extra": "4"}}],
])
def test_rejects_invalid_evidence_without_echo(items):
    response = _post(items)
    assert response.status_code == 422
    assert response.json()["detail"]
    assert all(set(issue) == {"loc", "type"} for issue in response.json()["detail"])
    assert _PRIVATE not in response.text
    gemini_client._get_client.assert_not_called()


def test_invalid_b5_request_retains_its_existing_handler():
    response = TestClient(app).post("/ai/match-shipments", json={"shipments": "bad"})
    assert response.status_code == 422
    assert response.json()["detail"][0]["input"] == "bad"


def test_gemini_sdk_wire_request_uses_structured_output_and_does_not_retry(monkeypatch):
    transport_requests = []

    def reject_request(request):
        transport_requests.append(request)
        return httpx.Response(429, json={"error": {"code": 429, "status": "RESOURCE_EXHAUSTED"}})

    with httpx.Client(transport=httpx.MockTransport(reject_request)) as http_client:
        with genai.Client(api_key="fake-b7-key", http_options=types.HttpOptions(httpx_client=http_client)) as client:
            monkeypatch.setattr(gemini_client, "_get_client", lambda: client)
            record = Mock()
            monkeypatch.setattr(gemini_client.usage, "record", record)
            response = _post([_ambiguous()])

    assert response.status_code == 200
    assert response.json()["items"][0]["source"] == "BACKEND"
    assert len(transport_requests) == 1
    assert transport_requests[0].extensions["timeout"]["read"] == 4
    assert transport_requests[0].headers["X-Server-Timeout"] == "10"
    wire_config = json.loads(transport_requests[0].content)["generationConfig"]
    assert wire_config["responseMimeType"] == "application/json"
    assert wire_config["responseSchema"]["properties"]["items"]["items"]["properties"].keys() == {"slot", "action"}
    record.assert_called_once()
