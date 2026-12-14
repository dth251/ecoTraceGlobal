import logging
import re
from itertools import product
from typing import Optional

from app import cache
from app.config import settings
from app.factors import (
    ACTIVITY_DEFAULT_CODE,
    FACTOR_SCOPE,
    FACTOR_UNIT,
    FREIGHT_MODE_TO_CODE,
    MATERIAL_PRICE_RANGE_VND,
    PRICE_RANGE_VND,
)
from app.gemini_client import generate_structured
from app.mock_data import mock_extraction
from app.normalize import invoice_number_candidates, normalize_currency, normalize_date, normalize_unit
from app.prompts import EXTRACT_PROMPT
from app.schemas import (
    ActivityType,
    AutoApproveInfo,
    ExtractedInvoice,
    ExtractionResponse,
    FieldReview,
    LineItem,
    RawExtraction,
)
from app.services.classification import classify_by_rule
from app.services.confidence import field_review, score_features
from app.services.consistency import field_agreement, unstable_fields
from app.services.features import FEATURE_FIELDS, extraction_features

log = logging.getLogger("ai.extract")

ALLOWED_MIME = {
    "application/pdf", "image/png", "image/jpeg", "image/webp",
}

# Trường bắt buộc phải có theo từng loại hoạt động
REQUIRED = {
    ActivityType.ELECTRICITY: ["quantity", "unit", "invoice_date"],
    ActivityType.FUEL: ["quantity", "unit", "invoice_date"],
    ActivityType.MATERIAL: ["quantity", "unit", "material_type"],
    ActivityType.FREIGHT: ["weight_kg", "origin", "destination", "transport_mode"],
    ActivityType.OTHER: [],
}


# Khoảng giá trị hợp lý (đơn vị chuẩn) cho một chứng từ; ngoài khoảng -> nghi đọc sai số
PLAUSIBLE = {
    ActivityType.ELECTRICITY: ("quantity", 10, 10_000_000),
    ActivityType.FUEL: ("quantity", 1, 1_000_000),
    ActivityType.MATERIAL: ("quantity", 1, 10_000_000),
    ActivityType.FREIGHT: ("weight_kg", 10, 500_000),
}
DISTANCE_RANGE = (1, 25_000)
# thành tiền / (số lượng x đơn giá) nằm trong khoảng này là bình thường (chiết khấu tới ~15%, VAT tới ~10%)
ARITH_RATIO = (0.85, 1.12)
PRICE_SLACK = (0.6, 1.5)  # nới khoảng giá vì tổng tiền có thể gồm VAT và dòng phí phụ
TRANSPORT_FIELDS = ("origin", "destination", "transport_mode", "weight_kg", "distance_km",
                    "shipper_name", "cargo_group")


class ExtractionInputError(Exception):
    pass


def _resolve_factor(raw: RawExtraction) -> Optional[str]:
    act = raw.activity_type
    if act == ActivityType.ELECTRICITY:
        return ACTIVITY_DEFAULT_CODE["ELECTRICITY"]
    if act == ActivityType.FREIGHT and raw.transport_mode:
        return FREIGHT_MODE_TO_CODE[raw.transport_mode.value]
    # Ưu tiên mô tả hàng hóa; tên nhà cung cấp chỉ là phương án cuối
    # (vd. "Công ty Xăng dầu ..." bán LPG không được gắn mã xăng)
    code = classify_by_rule(f"{raw.material_type or ''} {raw.description or ''}", act)
    if code is None and act == ActivityType.FUEL:
        code = classify_by_rule(raw.supplier or "", act)
    if code is None and act == ActivityType.MATERIAL:
        code = ACTIVITY_DEFAULT_CODE["MATERIAL"]
    return code


def _line_amount_matches(
    quantity: Optional[float], unit_price: Optional[float], line_amount: Optional[float]
) -> Optional[bool]:
    """Đối chiếu các giá trị của cùng dòng, trước khi chuẩn hóa đơn vị."""
    if not quantity or not unit_price or not line_amount:
        return None
    subtotal = quantity * unit_price
    if not subtotal:
        return None
    return ARITH_RATIO[0] <= line_amount / subtotal <= ARITH_RATIO[1]


def _resolve_line_numbers(raw: RawExtraction) -> tuple[RawExtraction, bool]:
    """Chọn cách đọc có căn cứ và báo khi cần xem lại số lượng."""
    fields = ("quantity", "unit_price", "line_amount")
    printed = [(getattr(raw, f"{field}_text") or "").strip() for field in fields]
    if not any(printed):
        return raw, False

    candidates = [
        invoice_number_candidates(text) if text else (getattr(raw, field),)
        for field, text in zip(fields, printed)
    ]
    checked = [(row, _line_amount_matches(*row)) for row in product(*candidates)]
    matching_rows = [row for row, matches in checked if matches is True]
    if matching_rows:
        candidates = [tuple(set(values)) for values in zip(*matching_rows)]

    resolved = {
        field: values[0] if len(values) == 1 else None
        for field, values in zip(fields, candidates)
    }
    unresolved_quantity = bool(printed[0]) and resolved["quantity"] is None
    inconsistent_row = not matching_rows and any(matches is False for _, matches in checked)
    return raw.model_copy(update=resolved), unresolved_quantity or inconsistent_row


def consistency_checks(raw: RawExtraction, data: ExtractedInvoice) -> list[tuple[str, str]]:
    """Kiểm tra xác định, không dựa vào confidence do LLM tự báo. Trả các cặp (trường bị gắn cờ, tên kiểm tra)."""
    flags: list[tuple[str, str]] = []
    act = data.activity_type
    # 1. Số học: số lượng x đơn giá phải khớp thành tiền dòng hàng (dùng số lượng gốc, trước khi đổi đơn vị)
    if _line_amount_matches(raw.quantity, raw.unit_price, raw.line_amount) is False:
        flags.append(("quantity", "arithmetic"))
    # 1b. Đơn giá suy ra từ tiền cùng dòng phải nằm trong khoảng giá thị trường
    price_range = PRICE_RANGE_VND.get(data.factor_code or "") or (
        MATERIAL_PRICE_RANGE_VND if act == ActivityType.MATERIAL else None)
    money = raw.line_amount
    if (price_range and data.currency == "VND" and money and data.quantity
            and data.unit == FACTOR_UNIT.get(data.factor_code or "")):
        implied = money / data.quantity
        if not price_range[0] * PRICE_SLACK[0] <= implied <= price_range[1] * PRICE_SLACK[1]:
            flags.append(("quantity", "price_range"))
    # 1c. Ký hiệu hóa đơn điện tử (vd. 1C25TAA) chứa 2 chữ số năm lập hóa đơn -> đối chiếu với ngày lập
    m = re.match(r"^\d?[CK](\d{2})[A-Z]", (data.invoice_series or "").upper().replace(" ", ""))
    if m and data.invoice_date and int(data.invoice_date[:4]) != 2000 + int(m.group(1)):
        flags.append(("invoice_date", "series_year"))
    # 2. Khoảng giá trị hợp lý
    if act in PLAUSIBLE:
        field, lo, hi = PLAUSIBLE[act]
        v = getattr(data, field)
        if v is not None and not lo <= v <= hi:
            flags.append((field, "plausible_range"))
    if data.distance_km is not None and not DISTANCE_RANGE[0] <= data.distance_km <= DISTANCE_RANGE[1]:
        flags.append(("distance_km", "plausible_range"))
    # 3. Đơn vị phải khớp đơn vị mã hệ số yêu cầu
    need = FACTOR_UNIT.get(data.factor_code or "")
    if need and data.unit and data.unit != need:
        flags.append(("unit", "unit_mismatch"))  # vd. vải tính theo mét: cần quy đổi ra kg
        if act == ActivityType.FUEL:
            # nhiên liệu: đơn vị lệch thường do gắn nhầm loại (LPG kg vs xăng lít)
            flags.append(("factor_code", "unit_mismatch"))
    return flags


def review_reasons(
    raw: RawExtraction, data: ExtractedInvoice, ambiguous_numbers: bool = False,
) -> dict[str, list[str]]:
    """Lý do từng trường phải nhờ người xem lại: thiếu, LLM tự báo thấp, hoặc tên kiểm tra xác định đã gắn cờ.

    raw là bản đã chọn cách đọc số (_resolve_line_numbers); ambiguous_numbers báo số trên dòng hàng chưa chốt được.
    """
    reasons: dict[str, list[str]] = {}

    def add(field: str, reason: str) -> None:
        reasons.setdefault(field, []).append(reason)

    if ambiguous_numbers:
        add("quantity", "ambiguous_number")

    for field in REQUIRED[data.activity_type]:
        if getattr(data, field) is None:
            add(field, "missing_required")
        elif data.confidence.get(field, 1.0) < settings.review_threshold:
            add(field, "low_llm_confidence")
    code = data.factor_code
    if data.activity_type != ActivityType.OTHER and (code is None or code == ACTIVITY_DEFAULT_CODE["MATERIAL"]):
        # không xác định được loại hoặc chỉ gắn được mã nguyên liệu chung
        add("factor_code", "no_factor" if code is None else "generic_factor")
    # Cước vận chuyển cần quãng đường để tính tấn·km; thiếu thì nhờ người dùng/backend bổ sung
    if data.activity_type == ActivityType.FREIGHT and data.distance_km is None:
        add("distance_km", "missing_distance")
    if data.activity_type == ActivityType.OTHER:
        add("activity_type", "out_of_scope")  # ngoài phạm vi kiểm kê: người dùng quyết định bỏ qua hay chọn loại
    for field, check in consistency_checks(raw, data):
        add(field, check)
    return reasons


def analyze(raw: RawExtraction) -> tuple[RawExtraction, ExtractedInvoice, dict[str, list[str]]]:
    """Dựng kết quả từ đầu ra thô; trả thêm bản thô đã chốt số và lý do xem lại từng trường (cho đặc trưng A1)."""
    raw, ambiguous_numbers = _resolve_line_numbers(raw)
    qty, unit = normalize_unit(raw.quantity, raw.unit)
    conf = {c.field: c.confidence for c in raw.confidences}

    transport = {f: getattr(raw, f) for f in TRANSPORT_FIELDS}
    if raw.activity_type == ActivityType.FREIGHT:
        transport["shipper_name"] = (raw.shipper_name or "").strip() or None
        if transport["weight_kg"] is None and unit == "kg":
            transport["weight_kg"] = qty
    else:
        # Các trường vận chuyển chỉ có nghĩa với cước vận chuyển (tránh lấy "xuất xứ hàng" làm nơi đi)
        transport = dict.fromkeys(TRANSPORT_FIELDS)

    code = _resolve_factor(raw)
    scope = FACTOR_SCOPE.get(code) if code else None

    data = ExtractedInvoice(
        activity_type=raw.activity_type, scope=scope, factor_code=code,
        supplier=raw.supplier, invoice_date=normalize_date(raw.invoice_date),
        invoice_series=raw.invoice_series, invoice_no=raw.invoice_no,
        description=raw.description, quantity=qty, unit=unit,
        unit_price=raw.unit_price, line_amount=raw.line_amount,
        amount=raw.amount, currency=normalize_currency(raw.currency),
        material_type=raw.material_type, confidence=conf, **transport,
    )

    reasons = review_reasons(raw, data, ambiguous_numbers)
    data.review_fields = sorted(reasons)
    data.needs_review = bool(data.review_fields)
    return raw, data, reasons


def build_result(raw: RawExtraction) -> ExtractedInvoice:
    return analyze(raw)[1]


DOC_TYPE_COMPAT = {
    ActivityType.ELECTRICITY: "ELECTRICITY_BILL", ActivityType.FUEL: "FUEL_INVOICE",
    ActivityType.MATERIAL: "MATERIAL_INVOICE", ActivityType.FREIGHT: "BILL_OF_LADING", ActivityType.OTHER: "OTHER",
}
REVIEW_CONFIDENCE_CAP = 0.79  # trần độ tin cậy tổng thể khi còn trường cần xem lại (giao diện coi >0.8 là "tốt")


def overall_confidence(d: ExtractedInvoice) -> float:
    """Mức thấp nhất trong các trường quan trọng (không lấy trung bình để không báo cao giả).
    Đánh giá cho thấy confidence do LLM tự báo không đáng tin, nên bị chặn trần khi các kiểm tra xác định gắn cờ."""
    values = [d.confidence[f] for f in REQUIRED[d.activity_type] if f in d.confidence] or list(d.confidence.values())
    overall = min(values) if values else 0.0
    if d.needs_review:
        overall = min(overall, REVIEW_CONFIDENCE_CAP)
    return round(overall, 2)


def add_compat_fields(resp: ExtractionResponse) -> ExtractionResponse:
    """Điền các trường cấp ngoài mà backend/frontend đang chờ (AiDtos.ExtractionResponse) từ `data`."""
    d = resp.data
    overall = overall_confidence(d)
    freight = d.activity_type == ActivityType.FREIGHT
    resp.doc_type = DOC_TYPE_COMPAT[d.activity_type]
    resp.supplier_name = d.supplier
    resp.invoice_no = d.invoice_no
    resp.invoice_date = d.invoice_date
    resp.total_amount = d.amount
    resp.currency = d.currency
    resp.overall_confidence = overall
    if d.activity_type == ActivityType.OTHER:
        resp.lines = []
    else:
        resp.lines = [LineItem(
            description=d.description or (f"{d.origin} -> {d.destination}" if freight and d.origin else None),
            quantity=d.weight_kg if freight else d.quantity, unit="kg" if freight else d.unit,
            factor_code=d.factor_code, confidence=overall)]
    return resp


def extract_invoice(
    file_bytes: bytes, mime_type: str, doc_type_hint: Optional[str] = None
) -> ExtractionResponse:
    if mime_type not in ALLOWED_MIME:
        raise ExtractionInputError(f"Định dạng không hỗ trợ: {mime_type}")
    if len(file_bytes) > settings.max_file_mb * 1024 * 1024:
        raise ExtractionInputError(f"File vượt quá {settings.max_file_mb}MB")

    if settings.mock_mode or not settings.gemini_api_key:
        act = ActivityType(doc_type_hint) if doc_type_hint in ActivityType._value2member_map_ else ActivityType.ELECTRICITY
        resp = add_compat_fields(ExtractionResponse(status="OK", mock=True, data=mock_extraction(act)))
        # dữ liệu mẫu không được chấm: mọi trường NOT_SCORED để giao diện mặc định cho người dùng kiểm tra
        _set_field_status(resp, {}, None)
        return resp

    key = cache.file_key(file_bytes, doc_type_hint)
    cached = cache.get(key)
    hint = f"\nGợi ý từ người dùng: loại tài liệu có thể là {doc_type_hint}." if doc_type_hint else ""
    prompt = EXTRACT_PROMPT.format(hint=hint)
    # Cache lưu đầu ra thô của Gemini để dựng lại kết quả và đặc trưng; bản cache cũ (chỉ có kết quả) coi như chưa có
    if cached and "raw" in cached:
        log.info("Cache hit %s", key[-12:])
        raw = RawExtraction.model_validate(cached["raw"])
    else:
        cached = {"raw": None, "rereads": []}
        raw = generate_structured(prompt, RawExtraction, file_bytes=file_bytes, mime_type=mime_type)
        cached["raw"] = raw.model_dump(mode="json")
        cache.put(key, cached)
    resolved, data, reasons = analyze(raw)

    agreement, rereads = None, []
    if _should_reread(data):
        rereads = _rereads(key, cached, prompt, file_bytes, mime_type)
        agreement = field_agreement(data, [analyze(r)[1] for r in rereads])
        for field in unstable_fields(agreement):
            reasons.setdefault(field, []).append("unstable_reads")
        data.review_fields = sorted(reasons)
        data.needs_review = bool(data.review_fields)

    result = add_compat_fields(ExtractionResponse(
        status="NEEDS_REVIEW" if data.needs_review else "OK", mock=False, data=data
    ))
    result.features = extraction_features(
        resolved, data, reasons, REQUIRED[data.activity_type], file_bytes, mime_type, agreement, len(rereads))
    score_features(result.features)
    _set_field_status(result, reasons, result.features)
    return result


def _set_field_status(resp: ExtractionResponse, reasons: dict[str, list[str]], features) -> None:
    status, info = field_review(resp.data, reasons, features, FEATURE_FIELDS)
    resp.field_status = {k: FieldReview(**v) for k, v in status.items()}
    resp.auto_approve = AutoApproveInfo(**info)


def _should_reread(data: ExtractedInvoice) -> bool:
    mode = settings.reread_mode
    return settings.reread_count > 0 and (mode == "all" or (mode == "flagged" and data.needs_review))


def _rereads(key: str, cached: dict, prompt: str, file_bytes: bytes, mime_type: str) -> list[RawExtraction]:
    """Các lần đọc lại (A2); lấy từ cache, chỉ gọi Gemini cho phần còn thiếu."""
    stored = [RawExtraction.model_validate(r) for r in cached.get("rereads", [])][:settings.reread_count]
    missing = settings.reread_count - len(stored)
    for _ in range(missing):
        stored.append(generate_structured(prompt, RawExtraction, file_bytes=file_bytes, mime_type=mime_type,
                                          temperature=settings.reread_temperature))
    if missing > 0:
        cache.put(key, {**cached, "rereads": [r.model_dump(mode="json") for r in stored]})
    return stored
