"""K5: log có cấu trúc, mã request, đếm lỗi, token và chi phí Gemini."""
import json
import logging
import os
from types import SimpleNamespace

os.environ["MOCK_MODE"] = "true"

import pytest  # noqa: E402
from fastapi.testclient import TestClient  # noqa: E402
from pydantic import BaseModel  # noqa: E402
from sqlalchemy import create_engine  # noqa: E402
from sqlalchemy.orm import sessionmaker  # noqa: E402

from app import database, gemini_client, usage  # noqa: E402
from app.config import settings  # noqa: E402
from app.main import app  # noqa: E402
from app.models import Base, GeminiUsage  # noqa: E402
from app.observability import JsonFormatter, metrics, request_id  # noqa: E402


@pytest.fixture
def db(monkeypatch, tmp_path):
    engine = create_engine(f"sqlite:///{(tmp_path / 'ai.db').as_posix()}")
    Base.metadata.create_all(bind=engine)
    session = sessionmaker(bind=engine)
    monkeypatch.setattr(database, "SessionLocal", session)
    return session


def fake_response(prompt=1200, output=150, thinking=300, parsed=None):
    meta = SimpleNamespace(prompt_token_count=prompt, candidates_token_count=output, thoughts_token_count=thinking)
    return SimpleNamespace(usage_metadata=meta, parsed=parsed, text="{}")


class Answer(BaseModel):
    value: int = 1


def test_json_log_line_has_request_id_and_extra_fields():
    record = logging.LogRecord("ai.test", logging.INFO, __file__, 1, "xong %s", ("việc",), None)
    record.duration_ms = 12.5
    token = request_id.set("abc123")
    try:
        line = json.loads(JsonFormatter().format(record))
    finally:
        request_id.reset(token)
    assert line["msg"] == "xong việc" and line["request_id"] == "abc123" and line["duration_ms"] == 12.5
    assert line["level"] == "INFO" and line["logger"] == "ai.test"


def test_request_id_is_returned_and_reused_from_backend():
    client = TestClient(app)
    assert len(client.get("/health").headers["X-Request-ID"]) == 16
    assert client.get("/health", headers={"X-Request-ID": "be-42"}).headers["X-Request-ID"] == "be-42"


def test_unhandled_errors_are_counted_and_answered_with_request_id(monkeypatch):
    metrics.reset()

    def boom():
        raise RuntimeError("hỏng")

    monkeypatch.setattr("app.main.optimization.optimize", lambda req: boom())
    client = TestClient(app, raise_server_exceptions=False)
    r = client.post("/ai/optimize", json={"inventory_summary": {"ELEC_GRID": 1}, "language": "vi"},
                    headers={"X-Request-ID": "req-1"})
    assert r.status_code == 500 and r.json()["request_id"] == "req-1"
    client.get("/health")
    snap = client.get("/ai/metrics").json()
    assert snap["errors_5xx"] == 1 and snap["paths"]["/ai/optimize"]["errors_5xx"] == 1
    assert snap["paths"]["/health"]["requests"] == 1
    assert snap["last_errors"][0]["request_id"] == "req-1" and "hỏng" in snap["last_errors"][0]["error"]


def test_cost_counts_thinking_tokens_as_output():
    assert usage.tokens_of(fake_response()) == {"prompt_tokens": 1200, "output_tokens": 150, "thinking_tokens": 300}
    assert usage.cost_usd("gemini-2.5-flash", 1_000_000, 0, 0) == pytest.approx(0.30)
    assert usage.cost_usd("gemini-2.5-flash", 0, 500_000, 500_000) == pytest.approx(2.50)
    assert usage.cost_usd("gemini-embedding-001", 1_000_000, 0, 0) == pytest.approx(0.15)
    assert usage.tokens_of(None) == {"prompt_tokens": 0, "output_tokens": 0, "thinking_tokens": 0}


def test_each_gemini_call_is_recorded(db, monkeypatch):
    calls = iter([RuntimeError("503 UNAVAILABLE"), fake_response(parsed=Answer(value=7))])

    def generate_content(**_):
        nxt = next(calls)
        if isinstance(nxt, Exception):
            raise nxt
        return nxt

    client = SimpleNamespace(models=SimpleNamespace(generate_content=generate_content))
    monkeypatch.setattr(gemini_client, "_get_client", lambda: client)
    monkeypatch.setattr(gemini_client.time, "sleep", lambda s: None)
    assert gemini_client.generate_structured("p", Answer).value == 7

    with db() as s:
        rows = s.query(GeminiUsage).order_by(GeminiUsage.created_at).all()
    assert [(r.operation, r.ok) for r in rows] == [("Answer", False), ("Answer", True)]
    assert rows[1].prompt_tokens == 1200 and rows[1].thinking_tokens == 300
    assert rows[1].cost_usd == pytest.approx((1200 * 0.30 + 450 * 2.50) / 1e6)
    assert "503" in rows[0].error


def test_usage_summary_and_budget_warning(db, monkeypatch, caplog):
    monkeypatch.setattr(settings, "gemini_daily_budget_usd", 0.001)
    with caplog.at_level(logging.WARNING, logger="ai.usage"):
        for _ in range(3):
            usage.record("gemini-2.5-flash", "RawExtraction", fake_response(), 900)
        usage.record("gemini-embedding-001", "embed", None, 50, prompt_tokens=400)
    assert any("vượt ngân sách" in r.getMessage() for r in caplog.records)

    s = TestClient(app).get("/ai/usage?days=7").json()
    assert s["calls"] == 4 and s["errors"] == 0
    assert s["by_operation"]["RawExtraction"]["calls"] == 3
    assert s["by_operation"]["embed"]["prompt_tokens"] == 400
    expected = 3 * (1200 * 0.30 + 450 * 2.50) / 1e6 + 400 * 0.15 / 1e6
    assert s["cost_usd"] == pytest.approx(expected, rel=1e-4)


def test_recording_failure_never_breaks_the_call(monkeypatch):
    def broken():
        raise RuntimeError("db down")

    monkeypatch.setattr(database, "SessionLocal", broken)
    usage.record("gemini-2.5-flash", "RawExtraction", fake_response(), 10)  # không ném lỗi
