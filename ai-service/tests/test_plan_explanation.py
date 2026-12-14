import json
from types import SimpleNamespace
from unittest.mock import Mock

import httpx
import pytest
from google import genai
from google.genai import types

from app import gemini_client
from app.config import settings
from app.prompts import PLAN_EXPLANATION_PROMPT
from app.schemas import ExplainPlanRequest
from app.services.optimization import explain_plan


_TEST_MARKER = "private-d6-error-test"
_DEFAULT = {"layout": "OUTCOME_FIRST", "focus": "PAYBACK"}


@pytest.fixture
def request_model():
    return ExplainPlanRequest(
        mode="MAX_REDUCTION", basis="INVENTORY", status="OPTIMAL", target_state="MISSED",
        assumption=True, focus_choices=["MAIN_REDUCTION", "PAYBACK", "ROOF_USE"],
    )


@pytest.fixture(autouse=True)
def block_real_provider(monkeypatch):
    monkeypatch.setattr(settings, "gemini_api_key", "d6-test-sdk")
    monkeypatch.setattr(settings, "mock_mode", False)
    get_client = Mock(side_effect=AssertionError("unexpected SDK access"))
    monkeypatch.setattr(gemini_client, "_get_client", get_client)
    return get_client


@pytest.fixture
def sdk(monkeypatch):
    generate = Mock()
    record = Mock()
    monkeypatch.setattr(gemini_client, "_get_client", lambda: SimpleNamespace(
        models=SimpleNamespace(generate_content=generate),
    ))
    monkeypatch.setattr(gemini_client.usage, "record", record)
    return generate, record


def _response(text, finish_reason=types.FinishReason.STOP):
    return SimpleNamespace(
        candidates=[SimpleNamespace(finish_reason=finish_reason)],
        text=text,
        parsed=_DEFAULT,
    )


@pytest.mark.parametrize(("mock_mode", "key"), [(True, "d6-sdk"), (False, ""), (False, "  \t")])
def test_template_selection_skips_sdk_and_usage(
    monkeypatch, request_model, block_real_provider, mock_mode, key,
):
    record = Mock()
    monkeypatch.setattr(gemini_client.usage, "record", record)
    monkeypatch.setattr(settings, "mock_mode", mock_mode)
    monkeypatch.setattr(settings, "gemini_api_key", key)

    assert explain_plan(request_model).model_dump() == {"source": "TEMPLATE", **_DEFAULT}
    block_real_provider.assert_not_called()
    record.assert_not_called()


@pytest.mark.parametrize(("choices", "focus"), [
    (["MAIN_REDUCTION", "PAYBACK", "ROOF_USE", "UNSPENT"], "PAYBACK"),
    (["MAIN_REDUCTION", "ROOF_USE", "UNSPENT"], "MAIN_REDUCTION"),
    (["ROOF_USE", "UNSPENT"], "ROOF_USE"),
    (["UNSPENT"], "UNSPENT"),
    (["NONE"], "NONE"),
])
def test_default_selection_precedence(monkeypatch, request_model, block_real_provider, choices, focus):
    monkeypatch.setattr(settings, "mock_mode", True)
    request = request_model.model_copy(update={"focus_choices": choices})
    assert explain_plan(request).model_dump() == {"source": "TEMPLATE", "layout": "OUTCOME_FIRST", "focus": focus}
    block_real_provider.assert_not_called()


@pytest.mark.parametrize(("layout", "focus"), [
    ("OUTCOME_FIRST", "PAYBACK"),
    ("ACTIONS_FIRST", "MAIN_REDUCTION"),
    ("OUTCOME_FIRST", "ROOF_USE"),
    ("ACTIONS_FIRST", "UNSPENT"),
    ("OUTCOME_FIRST", "NONE"),
])
def test_gemini_applies_both_codes_without_plan_figures(sdk, request_model, layout, focus):
    generate, record = sdk
    if focus in ("NONE", "UNSPENT"):
        request_model = request_model.model_copy(update={"focus_choices": [focus]})
    choice = {"layout": layout, "focus": focus}
    generate.return_value = _response(json.dumps(choice))

    assert explain_plan(request_model).model_dump() == {"source": "GEMINI", **choice}
    generate.assert_called_once()
    call = generate.call_args.kwargs
    assert call["model"] == settings.gemini_model
    instruction, payload = call["contents"].rsplit("\n", 1)
    assert instruction == PLAN_EXPLANATION_PROMPT
    assert payload == json.dumps(request_model.model_dump(mode="json"), sort_keys=True, separators=(",", ":"))
    assert set(json.loads(payload)) == {"mode", "basis", "status", "target_state", "assumption", "focus_choices"}
    config = call["config"]
    assert config.response_mime_type == "application/json"
    assert set(config.response_schema.properties) == {"layout", "focus"}
    assert config.response_schema.properties["focus"].enum == request_model.focus_choices
    assert config.http_options.timeout == 4000
    assert config.http_options.headers == {"X-Server-Timeout": "10"}
    assert config.http_options.retry_options.attempts == 1
    assert config.temperature == 0
    record.assert_called_once()
    assert record.call_args.args[:3] == (settings.gemini_model, "D6_PLAN_EXPLANATION", generate.return_value)
    assert record.call_args.args[3] >= 0
    assert record.call_args.kwargs == {"ok": True, "error": None}


@pytest.mark.parametrize("raw", [
    None, "", _TEST_MARKER, "[]", "{}", '{"layout":"ACTIONS_FIRST","focus":["PAYBACK"]}',
    '{"layout":"OUTCOME_FIRST","focus":"MAIN_REDUCTION"}{}',
    '```json\n{"layout":"OUTCOME_FIRST","focus":"PAYBACK"}\n```',
    '{"layout":"ACTIONS_FIRST","focus":"PAYBACK","focus":"PAYBACK"}',
    '{"layout":"ACTIONS_FIRST","focus":"UNSPENT"}',
    '{"layout":"NOTICE","focus":"PAYBACK"}',
    '{"layout":"actions_first","focus":"PAYBACK"}',
    '{"layout":"ACTIONS_FIRST","focus":"PAYBACK","investmentVnd":100000000}',
    json.dumps({"layout": "ACTIONS_FIRST", "focus": "PAYBACK", "text": _TEST_MARKER}),
])
def test_invalid_gemini_choices_fall_back(sdk, request_model, raw, caplog):
    generate, record = sdk
    generate.return_value = _response(raw)

    assert explain_plan(request_model).model_dump() == {"source": "FALLBACK", **_DEFAULT}
    assert _TEST_MARKER not in caplog.text
    generate.assert_called_once()
    record.assert_called_once()
    assert record.call_args.kwargs == {"ok": False, "error": "INVALID_CHOICE"}


@pytest.mark.parametrize(("finishes", "blocked"), [
    ([], None),
    ([types.FinishReason.STOP, types.FinishReason.STOP], None),
    ([types.FinishReason.SAFETY], None),
    ([types.FinishReason.MAX_TOKENS], None),
    ([None], None),
    ([types.FinishReason.STOP], types.BlockedReason.SAFETY),
])
def test_rejects_absent_multiple_blocked_or_incomplete_candidates(sdk, request_model, finishes, blocked):
    generate, record = sdk
    generate.return_value = SimpleNamespace(
        candidates=[SimpleNamespace(finish_reason=finish) for finish in finishes],
        text=json.dumps(_DEFAULT),
        prompt_feedback=SimpleNamespace(block_reason=blocked),
    )
    assert explain_plan(request_model).model_dump() == {"source": "FALLBACK", **_DEFAULT}
    record.assert_called_once()
    assert record.call_args.kwargs == {"ok": False, "error": "INVALID_CHOICE"}


@pytest.mark.parametrize(("failure", "code"), [
    (TimeoutError(_TEST_MARKER), "TIMEOUT"),
    (httpx.ReadTimeout(_TEST_MARKER), "TIMEOUT"),
    (OSError(_TEST_MARKER), "PROVIDER_ERROR"),
    (RuntimeError("429 " + _TEST_MARKER), "PROVIDER_ERROR"),
])
def test_provider_errors_record_safe_reason_and_return_default(sdk, request_model, failure, code, caplog):
    generate, record = sdk
    generate.side_effect = failure
    assert explain_plan(request_model).model_dump() == {"source": "FALLBACK", **_DEFAULT}
    assert _TEST_MARKER not in caplog.text
    generate.assert_called_once()
    record.assert_called_once()
    assert record.call_args.args[2] is None
    assert record.call_args.kwargs == {"ok": False, "error": code}


def test_client_creation_failure_has_no_usage(monkeypatch, request_model, block_real_provider, caplog):
    record = Mock()
    monkeypatch.setattr(gemini_client.usage, "record", record)
    block_real_provider.side_effect = ValueError(_TEST_MARKER)
    assert explain_plan(request_model).model_dump() == {"source": "FALLBACK", **_DEFAULT}
    block_real_provider.assert_called_once()
    record.assert_not_called()
    assert "D6_PLAN_EXPLANATION PROVIDER_ERROR" in caplog.text
    assert _TEST_MARKER not in caplog.text


def test_telemetry_failure_does_not_hide_valid_choice(sdk, request_model, caplog):
    generate, record = sdk
    generate.return_value = _response('{"layout":"ACTIONS_FIRST","focus":"ROOF_USE"}')
    record.side_effect = ValueError(_TEST_MARKER)
    assert explain_plan(request_model).model_dump() == {
        "source": "GEMINI", "layout": "ACTIONS_FIRST", "focus": "ROOF_USE",
    }
    assert _TEST_MARKER not in caplog.text


def test_sdk_sends_enum_schema_over_mock_transport(request_model, monkeypatch):
    calls = []

    def respond(request):
        calls.append(json.loads(request.content)["generationConfig"])
        assert request.headers["X-Server-Timeout"] == "10"
        return httpx.Response(200, json={
            "candidates": [{
                "content": {"role": "model", "parts": [{"text": '{"layout":"ACTIONS_FIRST","focus":"ROOF_USE"}'}]},
                "finishReason": "STOP",
            }],
        })

    transport = httpx.MockTransport(respond)
    with genai.Client(api_key="d6-local-transport", http_options=types.HttpOptions(
        client_args={"transport": transport},
    )) as client:
        monkeypatch.setattr(gemini_client, "_get_client", lambda: client)
        monkeypatch.setattr(gemini_client.usage, "record", Mock())
        assert explain_plan(request_model).model_dump() == {
            "source": "GEMINI", "layout": "ACTIONS_FIRST", "focus": "ROOF_USE",
        }
    assert len(calls) == 1
    schema = calls[0]["responseSchema"]
    assert set(schema["required"]) == {"layout", "focus"}
    assert schema["properties"]["focus"]["enum"] == request_model.focus_choices
