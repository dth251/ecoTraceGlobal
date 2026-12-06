"""K5: theo dõi token và chi phí mỗi lần gọi Gemini.

Mỗi lần gọi ghi một dòng vào bảng `ai_gemini_usage` (model, thao tác, token vào/ra/suy nghĩ, chi phí ước tính,
thời gian, thành công hay lỗi, request_id) và một dòng log có cấu trúc. Ghi lỗi không làm hỏng lần gọi.
Giá lấy từ cấu hình (USD / 1 triệu token) vì bảng giá có thể đổi; vượt ngân sách ngày thì log cảnh báo.
"""
import logging
from datetime import datetime, timedelta, timezone
from typing import Any, Optional

from sqlalchemy import func

from app.config import settings
from app.models import GeminiUsage
from app.observability import request_id

log = logging.getLogger("ai.usage")


def _count(meta: Any, name: str) -> int:
    return int(getattr(meta, name, None) or 0)


def tokens_of(response: Any) -> dict[str, int]:
    """Số token từ `usage_metadata` của phản hồi Gemini (thiếu thì 0)."""
    meta = getattr(response, "usage_metadata", None)
    return {"prompt_tokens": _count(meta, "prompt_token_count"),
            "output_tokens": _count(meta, "candidates_token_count"),
            "thinking_tokens": _count(meta, "thoughts_token_count")}


def cost_usd(model: str, prompt_tokens: int, output_tokens: int, thinking_tokens: int) -> float:
    """Chi phí ước tính; token suy nghĩ tính giá như token ra (cách Google tính với dòng 2.5)."""
    if "embedding" in model:
        return prompt_tokens * settings.gemini_embed_price_per_mtok / 1e6
    return (prompt_tokens * settings.gemini_input_price_per_mtok
            + (output_tokens + thinking_tokens) * settings.gemini_output_price_per_mtok) / 1e6


def record(model: str, operation: str, response: Any = None, latency_ms: float = 0.0, ok: bool = True,
           error: Optional[str] = None, prompt_tokens: Optional[int] = None) -> None:
    t = tokens_of(response)
    if prompt_tokens is not None and not t["prompt_tokens"]:
        t["prompt_tokens"] = prompt_tokens
    cost = cost_usd(model, **t)
    log.info("gemini %s %s", operation, "ok" if ok else "lỗi",
             extra={"gemini_model": model, "operation": operation, **t, "cost_usd": round(cost, 6),
                    "latency_ms": round(latency_ms, 1), "ok": ok, **({"error": error[:200]} if error else {})})
    try:
        from app.database import SessionLocal

        with SessionLocal() as db:
            db.add(GeminiUsage(model=model, operation=operation, cost_usd=cost, latency_ms=latency_ms, ok=ok,
                               error=(error or None) and error[:500], request_id=request_id.get(), **t))
            db.commit()
            if settings.gemini_daily_budget_usd > 0:
                spent = today_cost(db)
                if spent > settings.gemini_daily_budget_usd:
                    log.warning("Chi phí Gemini hôm nay %.4f USD vượt ngân sách %.2f USD", spent,
                                settings.gemini_daily_budget_usd, extra={"spent_usd": round(spent, 4)})
    except Exception as e:  # không để việc ghi số liệu làm hỏng lần gọi AI
        log.warning("Không ghi được số liệu Gemini: %s", e)


def today_cost(db) -> float:
    start = datetime.now(timezone.utc).replace(hour=0, minute=0, second=0, microsecond=0)
    return float(db.query(func.coalesce(func.sum(GeminiUsage.cost_usd), 0.0))
                 .filter(GeminiUsage.created_at >= start).scalar() or 0.0)


def summary(days: int = 30) -> dict:
    """Tổng hợp N ngày gần nhất: theo ngày và theo thao tác."""
    from app.database import SessionLocal

    since = datetime.now(timezone.utc) - timedelta(days=days)
    with SessionLocal() as db:
        rows = db.query(GeminiUsage).filter(GeminiUsage.created_at >= since).all()
    by_day: dict[str, dict] = {}
    by_op: dict[str, dict] = {}
    for r in rows:
        for key, bucket in ((r.created_at.date().isoformat(), by_day), (r.operation, by_op)):
            b = bucket.setdefault(key, {"calls": 0, "errors": 0, "prompt_tokens": 0, "output_tokens": 0,
                                        "thinking_tokens": 0, "cost_usd": 0.0})
            b["calls"] += 1
            b["errors"] += 0 if r.ok else 1
            b["prompt_tokens"] += r.prompt_tokens
            b["output_tokens"] += r.output_tokens
            b["thinking_tokens"] += r.thinking_tokens
            b["cost_usd"] += r.cost_usd
    for bucket in (by_day, by_op):
        for b in bucket.values():
            b["cost_usd"] = round(b["cost_usd"], 6)
    total = sum(r.cost_usd for r in rows)
    return {
        "days": days, "calls": len(rows), "errors": sum(not r.ok for r in rows), "cost_usd": round(total, 6),
        "avg_cost_per_call_usd": round(total / len(rows), 6) if rows else 0.0,
        "prices_per_mtok_usd": {"input": settings.gemini_input_price_per_mtok,
                                "output": settings.gemini_output_price_per_mtok,
                                "embedding": settings.gemini_embed_price_per_mtok},
        "daily_budget_usd": settings.gemini_daily_budget_usd,
        "by_day": dict(sorted(by_day.items())), "by_operation": by_op,
    }
