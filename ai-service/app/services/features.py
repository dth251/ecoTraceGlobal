"""Đặc trưng của từng trường khi đọc chứng từ (A1).

Ghi lại mọi tín hiệu có được tại thời điểm đọc: độ tin cậy Gemini tự báo, kiểm tra xác định nào gắn cờ,
định dạng giá trị và chất lượng ảnh. Bộ phân loại "trường đúng hay sai" (A4) học trên các đặc trưng này,
nên chỉ dùng thông tin có sẵn lúc đọc, không dùng đáp án.
"""
import io
import logging
import re
from typing import Any, Optional

import numpy as np
from PIL import Image, UnidentifiedImageError

from app.normalize import normalize_unit
from app.schemas import DocumentFeatures, ExtractedInvoice, ExtractionFeatures, FieldFeatures, RawExtraction

log = logging.getLogger("ai.features")

FEATURES_VERSION = "a1-v1"

# Các trường AI đọc ra (không gồm scope vì suy từ factor_code)
FEATURE_FIELDS = [
    "activity_type", "factor_code", "supplier", "invoice_date", "invoice_series", "invoice_no", "description",
    "quantity", "unit", "unit_price", "line_amount", "amount", "currency", "origin", "destination",
    "transport_mode", "weight_kg", "distance_km", "material_type",
]
ENUM_FIELDS = {"activity_type", "factor_code", "transport_mode", "currency"}
QUALITY_MAX_SIDE = 1024  # thu nhỏ ảnh trước khi đo chất lượng cho nhanh và so sánh được giữa các ảnh


def _value_kind(field: str, value: Any) -> str:
    if value is None or value == "":
        return "none"
    if field in ENUM_FIELDS:
        return "enum"
    if isinstance(value, (int, float)):
        return "number"
    if field == "invoice_date":
        return "date"
    return "text"


def _trailing_zeros(value: float) -> int:
    n = int(abs(value))
    if n == 0:
        return 0
    count = 0
    while n % 10 == 0:
        n //= 10
        count += 1
    return count


def field_features(
    field: str, raw: RawExtraction, data: ExtractedInvoice, reasons: dict[str, list[str]], required: list[str],
) -> FieldFeatures:
    value = getattr(data, field)
    value = value.value if hasattr(value, "value") else value
    kind = _value_kind(field, value)
    text = "" if value is None else str(value)
    llm_conf = data.confidence.get(field)
    f = FieldFeatures(
        field=field, value=text or None, present=kind != "none", required=field in required,
        llm_confidence=llm_conf, rule_flags=[r for r in reasons.get(field, []) if r != "low_llm_confidence"],
        in_review=field in data.review_fields, value_kind=kind, length=len(text),
        digit_count=sum(c.isdigit() for c in text),
    )
    if kind == "number":
        f.trailing_zeros = _trailing_zeros(value)
        f.has_fraction = float(value) != int(value)
    if field in ("quantity", "unit") and raw.quantity is not None and raw.unit:
        f.unit_converted = normalize_unit(raw.quantity, raw.unit)[0] != raw.quantity
    return f


def image_quality(file_bytes: bytes) -> dict[str, Any]:
    """Kích thước, độ nét (phương sai Laplacian), độ tương phản và độ sáng của ảnh xám."""
    try:
        img = Image.open(io.BytesIO(file_bytes))
        width, height = img.size
        gray = img.convert("L")
        gray.thumbnail((QUALITY_MAX_SIDE, QUALITY_MAX_SIDE))
    except (UnidentifiedImageError, OSError) as e:
        log.warning("Không đọc được ảnh để đo chất lượng: %s", e)
        return {}
    a = np.asarray(gray, dtype=np.float64)
    if min(a.shape) < 3:
        return {"width": width, "height": height}
    lap = a[:-2, 1:-1] + a[2:, 1:-1] + a[1:-1, :-2] + a[1:-1, 2:] - 4 * a[1:-1, 1:-1]
    return {
        "width": width, "height": height, "megapixels": round(width * height / 1e6, 3),
        "sharpness": round(float(lap.var()), 2), "contrast": round(float(a.std()), 2),
        "brightness": round(float(a.mean()), 2),
    }


def pdf_info(file_bytes: bytes) -> dict[str, Any]:
    """Số trang và có lớp chữ hay không, đọc thẳng từ cấu trúc PDF (không cần thư viện dựng trang)."""
    pages = len(re.findall(rb"/Type\s*/Page(?![a-zA-Z])", file_bytes))
    return {"pdf_pages": pages or None, "pdf_has_text": b"/Font" in file_bytes}


def extraction_features(
    raw: RawExtraction, data: ExtractedInvoice, reasons: dict[str, list[str]], required: list[str],
    file_bytes: bytes, mime_type: str,
) -> ExtractionFeatures:
    fields = [field_features(f, raw, data, reasons, required) for f in FEATURE_FIELDS]
    source = pdf_info(file_bytes) if mime_type == "application/pdf" else image_quality(file_bytes)
    confidences = list(data.confidence.values())
    doc = DocumentFeatures(
        mime_type=mime_type, file_size_kb=round(len(file_bytes) / 1024, 1), activity_type=data.activity_type.value,
        confidences_reported=len(confidences), min_llm_confidence=min(confidences) if confidences else None,
        review_field_count=len(data.review_fields), rule_flag_count=sum(len(f.rule_flags) for f in fields),
        **source,
    )
    return ExtractionFeatures(version=FEATURES_VERSION, document=doc, fields=fields)


def features_of(resp: Any) -> Optional[dict]:
    """Đặc trưng dạng dict để ghi CSDL/báo cáo; None với kết quả mock."""
    features = getattr(resp, "features", None)
    return features.model_dump(mode="json") if features else None
