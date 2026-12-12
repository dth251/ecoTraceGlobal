import csv
import json
from pathlib import Path
from unittest.mock import Mock

import pytest
from fastapi.testclient import TestClient

from app.main import app
from app.schemas import ClassifyRequest, LlmFactorRanking
from app.services import factor_matching as m1


@pytest.fixture
def offline(monkeypatch):
    monkeypatch.setattr(m1.settings, "mock_mode", False)
    monkeypatch.setattr(m1.settings, "gemini_api_key", "")
    monkeypatch.setattr(m1, "embed_texts", Mock(side_effect=AssertionError("unexpected Gemini call")))
    monkeypatch.setattr(m1, "generate_structured", Mock(side_effect=AssertionError("unexpected Gemini call")))


@pytest.mark.parametrize(("description", "expected", "review"), [
    ("100 lít dầu DO cho máy phát điện tại xưởng", "DIESEL_STATIONARY", False),
    ("100 lít dầu DO cho xe tải", "DIESEL_MOBILE", False),
    ("100 lít dầu DO", None, True),
])
def test_classification_http_keeps_group_and_returns_catalog_rows(monkeypatch, offline, description, expected, review):
    monkeypatch.setattr("app.main.save_classification_record", Mock())
    response = TestClient(app).post("/ai/classify-activity", json={"description": description})

    assert response.status_code == 200
    result = response.json()
    assert result["factor_code"] == "FUEL_DIESEL"
    assert result["method"] == "RULE"
    match = result["factor_match"]
    assert match["recommended_code"] == expected
    assert match["needs_review"] is review
    assert match["retrieval"] == "LEXICAL"
    assert set(match["retrieved_codes"]) == {"DIESEL_STATIONARY", "DIESEL_MOBILE"}
    if expected:
        assert match["candidates"][0]["code"] == expected
        assert match["candidates"][0]["backend_code"] == {
            "DIESEL_STATIONARY": "FUEL_DIESEL_STAT", "DIESEL_MOBILE": "FUEL_DIESEL_MOB",
        }[expected]
    else:
        assert "mục đích" in match["reason"]


def test_live_rerank_receives_only_retrieved_candidates(monkeypatch):
    monkeypatch.setattr(m1.settings, "mock_mode", False)
    monkeypatch.setattr(m1.settings, "gemini_api_key", "test")
    def vector(i):
        return [1.0 if i == j else 0.0 for j in range(len(m1.FACTORS))]

    # Give each catalog row a distinct direction. The query exactly matches the first row.
    embeddings = Mock(side_effect=[
        [vector(i) for i in range(len(m1.FACTORS))], [vector(0)],
    ])
    monkeypatch.setattr(m1, "embed_texts", embeddings)
    m1._catalog_embeddings.cache_clear()

    def reverse_candidates(prompt, schema, retries):
        data = json.loads(prompt.split("\n", 1)[1])
        assert set(data) == {"description", "unit", "activity_type", "candidates"}
        codes = [row["code"] for row in data["candidates"]]
        assert codes[0] == "VN_GRID_2025"
        assert len(codes) == 5
        return LlmFactorRanking(codes=[codes[-1]], needs_review=False)

    monkeypatch.setattr(m1, "generate_structured", reverse_candidates)
    try:
        match = m1.match_factors(ClassifyRequest(description="Mô tả cần tìm"))
    finally:
        m1._catalog_embeddings.cache_clear()
    assert embeddings.call_args_list[0].args[-1] == "RETRIEVAL_DOCUMENT"
    assert embeddings.call_args_list[1].args[-1] == "RETRIEVAL_QUERY"
    assert match.retrieval == "GEMINI_EMBEDDING"
    assert match.reranker == "GEMINI_LLM"
    assert [row.code for row in match.candidates] == [match.retrieved_codes[-1], *match.retrieved_codes[:-1]]


@pytest.mark.parametrize("bad_codes", [
    ["MA_LA", "DIESEL_MOBILE"], ["DIESEL_MOBILE", "DIESEL_MOBILE"],
])
def test_invalid_rerank_falls_back(monkeypatch, bad_codes):
    monkeypatch.setattr(m1.settings, "mock_mode", False)
    monkeypatch.setattr(m1.settings, "gemini_api_key", "test")
    monkeypatch.setattr(m1, "_semantic_order", lambda query, pool: list(reversed(pool)))
    monkeypatch.setattr(
        m1, "generate_structured", lambda *args, **kwargs: LlmFactorRanking(codes=bad_codes, needs_review=False),
    )

    match = m1.match_factors(ClassifyRequest(description="dầu DO cho máy phát điện", unit="L"))

    assert match.retrieved_codes == ["DIESEL_MOBILE", "DIESEL_STATIONARY"]
    assert match.recommended_code == "DIESEL_STATIONARY"
    assert match.fallback_stages == ["RERANK"]


def test_model_errors_fall_back_and_unit_mismatch_requires_review(monkeypatch):
    monkeypatch.setattr(m1.settings, "mock_mode", False)
    monkeypatch.setattr(m1.settings, "gemini_api_key", "test")
    monkeypatch.setattr(m1, "_semantic_order", Mock(side_effect=m1.GeminiError("offline")))
    monkeypatch.setattr(m1, "generate_structured", Mock(side_effect=m1.GeminiError("offline")))

    match = m1.match_factors(ClassifyRequest(description="Khí LPG cho lò sấy", activity_type="FUEL", unit="kg"))

    assert match.retrieval == "LEXICAL"
    assert match.fallback_stages == ["EMBEDDING", "RERANK"]
    assert match.candidates[0].code == "LPG_STATIONARY"
    assert match.recommended_code is None and match.needs_review


def test_boiler_fuel_and_purchased_steam_are_separate(offline):
    fuel = m1.match_factors(ClassifyRequest(description="LPG mua theo lít cho lò hơi xưởng", unit="L"))
    steam = m1.match_factors(ClassifyRequest(description="Hơi mua từ lò dầu", unit="kg"))
    assert "STEAM_OIL_BOILER" not in fuel.retrieved_codes
    assert steam.recommended_code == "STEAM_OIL_BOILER"


def test_catalog_matches_csv_and_backend_migrations():
    repo = Path(__file__).resolve().parents[2]
    with (repo / "data/emission_factors_sample.csv").open(encoding="utf-8", newline="") as stream:
        csv_rows = {row["code"]: (row["category"], row["unit_denominator"]) for row in csv.DictReader(stream)}
    assert {code: (factor.category, factor.unit) for code, factor in m1.FACTORS.items()} == csv_rows
    migrations = repo / "backend/src/main/resources/db/migration"
    sql = "\n".join(file.read_text(encoding="utf-8") for file in migrations.glob("V*__*.sql"))
    for factor in m1.FACTORS.values():
        if factor.backend_code:
            assert f"'{factor.backend_code}'" in sql
