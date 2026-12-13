"""Prepare B7 templates and let Gemini choose a next step when there are two options."""

import json
from decimal import Decimal

from app.config import settings
from app.gemini_client import GeminiError, generate_explanation_choices
from app.schemas import (
    BackendExplanation,
    ExplainReconciliationRequest,
    ExplainReconciliationResponse,
    ExplanationItemInput,
    RenderedExplanation,
)
from app.services.reconciliation_templates import ACTION_TEXT, allowed_actions, backend_fallback, render_item


_INSTRUCTIONS = (
    "Bạn hỗ trợ người kiểm tra hồ sơ phát thải. Hãy chọn bước kiểm tra tiếp theo hữu ích nhất để giải thích "
    "và xử lý từng kết quả đã được backend xác định. Chỉ chọn một action có trong choices của chính slot đó. "
    "Ưu tiên kiểm tra có chứng từ đối chiếu được, ưu tiên nhóm tháng có nhiều vấn đề hơn khi cả hai nhóm cùng "
    "có dữ liệu. Nếu không đủ căn cứ phân biệt, chọn action đầu tiên. Không quyết định lại trạng thái, không tạo "
    "nguyên nhân, mã chứng từ, con số hoặc văn bản tự do. Trả đúng một lần mỗi slot theo JSON schema."
)


def _signals(item: ExplanationItemInput) -> list[str]:
    facts = item.facts
    if item.code == "MASS_BALANCE":
        deviation = Decimal(facts["deviation_pct"])
        if deviation == 0:
            return ["DISPLAY_EQUAL"]
        return ["INPUT_ABOVE" if deviation > 0 else "INPUT_BELOW"]
    if item.code == "ENERGY_INTENSITY":
        actual = Decimal(facts["actual_kwh_t"])
        if actual > Decimal(facts["norm_max"]):
            return ["DISPLAY_ABOVE"]
        if actual < Decimal(facts["norm_min"]):
            return ["DISPLAY_BELOW"]
        return ["DISPLAY_IN_RANGE"]
    if item.code == "SHIPMENT_MATCH":
        count = int(facts["candidate_count"])
        signals = [("ZERO_CANDIDATES", "ONE_CANDIDATE", "MANY_CANDIDATES")[min(count, 2)]]
        if item.document_ids:
            signals.append("HAS_REFERENCES")
        return signals

    missing = int(facts["missing_count"])
    multiple = int(facts["multiple_count"])
    signals = []
    if int(facts["duplicate_groups"]) > 0:
        signals.append("HAS_DUPLICATES")
    if missing:
        signals.append("HAS_MISSING")
    if multiple:
        signals.append("HAS_MULTIPLE")
    if missing and multiple:
        if missing == multiple:
            signals.append("EQUAL_MONTH_COUNTS")
        else:
            signals.append("MORE_MISSING" if missing > multiple else "MORE_MULTIPLE")
    return signals


def explain_reconciliation(req: ExplainReconciliationRequest) -> ExplainReconciliationResponse:
    actions = [allowed_actions(item) for item in req.items]
    results: list[RenderedExplanation | BackendExplanation] = [
        render_item(item, choices[0], "TEMPLATE") for item, choices in zip(req.items, actions, strict=True)
    ]
    if settings.mock_mode or not settings.gemini_api_key.strip():
        return ExplainReconciliationResponse(items=results)

    eligible = [i for i, choices in enumerate(actions) if len(choices) == 2]
    if not eligible:
        return ExplainReconciliationResponse(items=results)

    slots = {f"I{slot}": i for slot, i in enumerate(eligible)}
    allowed = {slot: actions[i] for slot, i in slots.items()}
    prompt_rows = []
    for slot, i in slots.items():
        item = req.items[i]
        prompt_rows.append({
            "slot": slot,
            "code": item.code,
            "status": item.status,
            "reason": item.reason,
            "signals": _signals(item),
            "choices": [{"action": action, "label": ACTION_TEXT[action][0]} for action in allowed[slot]],
        })
    prompt = _INSTRUCTIONS + "\n" + json.dumps({"items": prompt_rows}, ensure_ascii=False, sort_keys=True)

    try:
        choices = generate_explanation_choices(prompt, allowed)
    except GeminiError:
        for i in eligible:
            results[i] = backend_fallback(req.items[i])
    else:
        for slot, i in slots.items():
            results[i] = render_item(req.items[i], choices[slot], "GEMINI")
    return ExplainReconciliationResponse(items=results)
