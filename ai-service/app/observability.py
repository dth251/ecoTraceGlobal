"""K5: log có cấu trúc, mã request, đếm lỗi để giám sát.

- `LOG_FORMAT=json`: mỗi dòng log là một JSON (thời điểm, mức, logger, thông điệp, request_id và trường bổ sung) để
  gom bằng công cụ log; mặc định `text` cho dễ đọc khi phát triển.
- Mỗi request có `request_id` (lấy từ header `X-Request-ID` của backend nếu có), trả lại trong header và gắn vào mọi
  dòng log trong request đó, nên lần ra được một lỗi từ backend sang ai-service.
- Đếm request, lỗi 5xx và thời gian xử lý theo đường dẫn; xem ở `GET /ai/metrics`.
"""
import json
import logging
import time
import uuid
from collections import defaultdict
from contextvars import ContextVar
from datetime import datetime, timezone
from threading import Lock
from typing import Any

from fastapi import Request
from fastapi.responses import JSONResponse

request_id: ContextVar[str | None] = ContextVar("request_id", default=None)
log = logging.getLogger("ai.http")

# thuộc tính có sẵn của LogRecord, không đưa vào phần "trường bổ sung"
_STANDARD = set(vars(logging.LogRecord("", 0, "", 0, "", None, None))) | {"message", "asctime"}


class JsonFormatter(logging.Formatter):
    def format(self, record: logging.LogRecord) -> str:
        out: dict[str, Any] = {
            "ts": datetime.fromtimestamp(record.created, timezone.utc).isoformat(timespec="milliseconds"),
            "level": record.levelname, "logger": record.name, "msg": record.getMessage(),
        }
        rid = request_id.get()
        if rid:
            out["request_id"] = rid
        out.update({k: v for k, v in vars(record).items() if k not in _STANDARD and not k.startswith("_")})
        if record.exc_info:
            out["exc"] = self.formatException(record.exc_info)
        return json.dumps(out, ensure_ascii=False, default=str)


class RequestIdFilter(logging.Filter):
    """Thêm request_id vào log dạng chữ."""

    def filter(self, record: logging.LogRecord) -> bool:
        record.rid = request_id.get() or "-"
        return True


def setup_logging(fmt: str = "text", level: str = "INFO") -> None:
    handler = logging.StreamHandler()
    if fmt == "json":
        handler.setFormatter(JsonFormatter())
    else:
        handler.setFormatter(logging.Formatter("%(asctime)s %(levelname)s %(name)s [%(rid)s]: %(message)s"))
        handler.addFilter(RequestIdFilter())
    root = logging.getLogger()
    root.handlers[:] = [handler]
    root.setLevel(level.upper())
    for noisy in ("httpx", "httpcore", "google_genai"):
        logging.getLogger(noisy).setLevel(logging.WARNING)


class Metrics:
    """Bộ đếm trong bộ nhớ (mất khi khởi động lại); đủ để xem nhanh tình trạng, không thay hệ thống giám sát."""

    def __init__(self):
        self._lock = Lock()
        self.started = datetime.now(timezone.utc)
        self.reset()

    def reset(self):
        self.by_path: dict[str, dict[str, float]] = defaultdict(
            lambda: {"requests": 0, "errors_4xx": 0, "errors_5xx": 0, "total_ms": 0.0, "max_ms": 0.0})
        self.last_errors: list[dict] = []

    def record(self, path: str, status: int, ms: float, error: str | None = None) -> None:
        with self._lock:
            m = self.by_path[path]
            m["requests"] += 1
            m["total_ms"] += ms
            m["max_ms"] = max(m["max_ms"], ms)
            if 400 <= status < 500:
                m["errors_4xx"] += 1
            elif status >= 500:
                m["errors_5xx"] += 1
                self.last_errors = (self.last_errors + [{
                    "at": datetime.now(timezone.utc).isoformat(timespec="seconds"), "path": path, "status": status,
                    "request_id": request_id.get(), "error": (error or "")[:300]}])[-20:]

    def snapshot(self) -> dict:
        with self._lock:
            paths = {p: {**m, "avg_ms": round(m["total_ms"] / m["requests"], 1) if m["requests"] else 0.0}
                     for p, m in self.by_path.items()}
            return {"since": self.started.isoformat(timespec="seconds"),
                    "requests": int(sum(m["requests"] for m in paths.values())),
                    "errors_5xx": int(sum(m["errors_5xx"] for m in paths.values())),
                    "paths": paths, "last_errors": list(self.last_errors)}


metrics = Metrics()


def _route(request: Request) -> str:
    """Đường dẫn theo mẫu route (vd. /ai/extraction-history/{id}) để không tách bộ đếm theo từng id."""
    route = request.scope.get("route")
    return getattr(route, "path", None) or request.url.path


async def request_middleware(request: Request, call_next):
    rid = request.headers.get("x-request-id") or uuid.uuid4().hex[:16]
    token = request_id.set(rid)
    start = time.perf_counter()
    try:
        response = await call_next(request)
    except Exception as e:  # lỗi chưa được xử lý: ghi đủ ngữ cảnh rồi trả 500 có request_id
        ms = (time.perf_counter() - start) * 1000
        log.exception("Lỗi chưa xử lý", extra={"method": request.method, "path": request.url.path})
        metrics.record(_route(request), 500, ms, f"{type(e).__name__}: {e}")
        response = JSONResponse({"detail": "Lỗi nội bộ của AI service", "request_id": rid}, status_code=500)
    else:
        ms = (time.perf_counter() - start) * 1000
        metrics.record(_route(request), response.status_code, ms)
        level = logging.WARNING if response.status_code >= 500 else logging.INFO
        log.log(level, "%s %s %d %.0fms", request.method, request.url.path, response.status_code, ms,
                extra={"method": request.method, "path": request.url.path, "status": response.status_code,
                       "duration_ms": round(ms, 1)})
    finally:
        request_id.reset(token)
    response.headers["X-Request-ID"] = rid
    return response
