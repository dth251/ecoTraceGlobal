import json
import logging
import time
from typing import Optional, Sequence, Type, TypeVar, get_args

import httpx
from google import genai
from google.genai import types
from pydantic import BaseModel

from app import usage
from app.config import settings
from app.schemas import (
    ExplanationAction,
    ExplanationChoices,
    PlanNarrativeChoice,
    PlanNarrativeFocus,
    PlanNarrativeLayout,
)

log = logging.getLogger("ai.gemini")
T = TypeVar("T", bound=BaseModel)


class GeminiError(Exception):
    pass


class _GeminiExplanationChoice(BaseModel):
    slot: str
    action: str


class _GeminiExplanationChoices(BaseModel):
    items: list[_GeminiExplanationChoice]


_client: Optional[genai.Client] = None


def _get_client() -> genai.Client:
    global _client
    if _client is None:
        if not settings.gemini_api_key:
            raise GeminiError("Thiếu GEMINI_API_KEY")
        _client = genai.Client(api_key=settings.gemini_api_key)
    return _client


def embed_texts(texts: list[str], model: str, task_type: str) -> list[list[float]]:
    """Embed one query or a batch of catalog descriptions."""
    start = time.perf_counter()
    try:
        result = _get_client().models.embed_content(
            model=model, contents=texts,
            config=types.EmbedContentConfig(task_type=task_type, output_dimensionality=768),
        )
        # API embedding không trả số token: ước tính ~4 ký tự/token để theo dõi chi phí
        usage.record(model, "embed", result, (time.perf_counter() - start) * 1000,
                     prompt_tokens=sum(len(t) for t in texts) // 4)
        vectors = [item.values or [] for item in result.embeddings or []]
        if len(vectors) != len(texts) or any(len(vector) != 768 for vector in vectors):
            raise GeminiError("Gemini trả embedding thiếu hoặc sai số chiều")
        return vectors
    except GeminiError:
        raise
    except Exception as exc:
        usage.record(model, "embed", None, (time.perf_counter() - start) * 1000, ok=False, error=str(exc))
        raise GeminiError("Không lấy được embedding từ Gemini") from exc


def generate_structured(
    prompt: str,
    schema: Type[T],
    file_bytes: Optional[bytes] = None,
    mime_type: Optional[str] = None,
    retries: int = 2,
    temperature: float = 0.1,
) -> T:
    """Gọi Gemini và ép đầu ra theo schema pydantic."""
    contents: list = []
    if file_bytes is not None:
        contents.append(types.Part.from_bytes(data=file_bytes, mime_type=mime_type))
    contents.append(prompt)

    config = types.GenerateContentConfig(
        response_mime_type="application/json",
        response_schema=schema,
        temperature=temperature,
    )
    last_err: Optional[Exception] = None
    for attempt in range(retries + 1):
        start = time.perf_counter()
        try:
            resp = _get_client().models.generate_content(
                model=settings.gemini_model, contents=contents, config=config
            )
            usage.record(settings.gemini_model, schema.__name__, resp, (time.perf_counter() - start) * 1000)
            if resp.parsed is not None:
                return resp.parsed
            return schema.model_validate_json(resp.text)
        except GeminiError:
            raise
        except Exception as e:  # lỗi mạng, quota, JSON hỏng
            last_err = e
            usage.record(settings.gemini_model, schema.__name__, None, (time.perf_counter() - start) * 1000,
                         ok=False, error=str(e))
            log.warning("Gemini lỗi lần %d: %s", attempt + 1, e)
            rate_limited = "429" in str(e) or "RESOURCE_EXHAUSTED" in str(e)
            time.sleep((20 if rate_limited else 1.5) * (attempt + 1))
    raise GeminiError(f"Gemini thất bại: {last_err}")


def _unique_json_object(pairs: list[tuple[str, object]]) -> dict[str, object]:
    result: dict[str, object] = {}
    for key, value in pairs:
        if key in result:
            raise ValueError("duplicate JSON key")
        result[key] = value
    return result


def generate_explanation_choices(
    prompt: str, allowed: dict[str, tuple[ExplanationAction, ...]],
) -> dict[str, ExplanationAction]:
    """Ask Gemini once, validate the entire batch, and record its usage."""
    try:
        client = _get_client()
        config = types.GenerateContentConfig(
            temperature=0,
            response_mime_type="application/json",
            response_schema=_GeminiExplanationChoices,
            # Gemini v1 rejects server deadlines below ten seconds. Keep the local HTTP timeout at four.
            http_options=types.HttpOptions(
                timeout=4000, headers={"X-Server-Timeout": "10"},
                retry_options=types.HttpRetryOptions(attempts=1),
            ),
        )
    except Exception:
        log.warning("B7_RECONCILIATION PROVIDER_ERROR")
        raise GeminiError("PROVIDER_ERROR") from None
    start = time.monotonic()
    response = None
    error = None
    result: dict[str, ExplanationAction] = {}
    try:
        response = client.models.generate_content(
            model=settings.gemini_model, contents=prompt, config=config,
        )
    except (TimeoutError, httpx.TimeoutException):
        error = "TIMEOUT"
    except Exception:
        error = "PROVIDER_ERROR"
    if error is None:
        try:
            candidates = getattr(response, "candidates", None) or []
            if len(candidates) > 1 or (
                candidates and candidates[0].finish_reason not in (None, types.FinishReason.STOP)
            ):
                raise ValueError("unfinished Gemini result")
            decoded = json.loads(response.text, object_pairs_hook=_unique_json_object)
            choices = ExplanationChoices.model_validate(decoded)
            result = {item.slot: item.action for item in choices.items}
            if (len(choices.items) != len(result) or result.keys() != allowed.keys()
                    or any(action not in allowed[slot] for slot, action in result.items())):
                raise ValueError("choices do not match the request")
        except (AttributeError, TypeError, ValueError):
            error = "INVALID_CHOICE"
    usage.record(settings.gemini_model, "B7_RECONCILIATION", response,
                 (time.monotonic() - start) * 1000, ok=error is None, error=error)
    if error is not None:
        raise GeminiError(error)
    return result


def generate_plan_choice(prompt: str, allowed: Sequence[PlanNarrativeFocus]) -> PlanNarrativeChoice:
    """Request and validate exactly one layout and one focus for D6."""
    try:
        schema = types.Schema(
            type=types.Type.OBJECT,
            properties={
                "layout": types.Schema(type=types.Type.STRING, enum=list(get_args(PlanNarrativeLayout))),
                "focus": types.Schema(type=types.Type.STRING, enum=list(allowed)),
            },
            required=["layout", "focus"],
        )
        config = types.GenerateContentConfig(
            temperature=0,
            response_mime_type="application/json",
            response_schema=schema,
            http_options=types.HttpOptions(
                timeout=4000,
                headers={"X-Server-Timeout": "10"},
                retry_options=types.HttpRetryOptions(attempts=1),
            ),
        )
        generate = _get_client().models.generate_content
    except Exception:
        log.warning("D6_PLAN_EXPLANATION PROVIDER_ERROR")
        raise GeminiError("PROVIDER_ERROR") from None

    start = time.monotonic()
    response = None
    error = None
    choice = None
    try:
        response = generate(model=settings.gemini_model, contents=prompt, config=config)
    except (TimeoutError, httpx.TimeoutException):
        error = "TIMEOUT"
    except Exception:
        error = "PROVIDER_ERROR"
    else:
        try:
            candidates = response.candidates or []
            feedback = getattr(response, "prompt_feedback", None)
            blocked = getattr(feedback, "block_reason", None) not in (None, "BLOCKED_REASON_UNSPECIFIED")
            if blocked or len(candidates) != 1 or candidates[0].finish_reason != types.FinishReason.STOP:
                raise ValueError("unfinished Gemini result")
            decoded = json.loads(response.text, object_pairs_hook=_unique_json_object)
            choice = PlanNarrativeChoice.model_validate(decoded)
            if choice.focus not in allowed:
                raise ValueError("focus is outside the allowed choices")
        except (AttributeError, TypeError, ValueError, RecursionError):
            error = "INVALID_CHOICE"

    try:
        usage.record(
            settings.gemini_model, "D6_PLAN_EXPLANATION", response,
            (time.monotonic() - start) * 1000, ok=error is None, error=error,
        )
    except Exception:
        log.warning("D6_PLAN_EXPLANATION USAGE_RECORD_ERROR")
    if error is not None:
        raise GeminiError(error)
    return choice
