from types import SimpleNamespace

from eval import verify_gemini


def test_live_check_never_counts_fallback_or_offline_as_gemini():
    summary = {"mode": "gemini", "labeled": 2, "ambiguous": 1, "retrieval_methods": {"GEMINI_EMBEDDING": 3},
               "rerank_methods": {"GEMINI_LLM": 3}, "fallback_stages": {}}
    ok = SimpleNamespace(source="GEMINI")
    assert verify_gemini.verified(summary, ok)
    assert not verify_gemini.verified(summary, SimpleNamespace(source="TEMPLATE"))
    for bad in [{"mode": "offline"}, {"retrieval_methods": {"LEXICAL": 3}},
                {"rerank_methods": {"NONE": 1, "GEMINI_LLM": 2}}, {"fallback_stages": {"RERANK": 1}}]:
        assert not verify_gemini.verified({**summary, **bad}, ok)
