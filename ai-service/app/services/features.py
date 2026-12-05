"""Đặc trưng của từng trường khi đọc chứng từ (A1).

Ghi lại mọi tín hiệu có được tại thời điểm đọc: độ tin cậy Gemini tự báo, kiểm tra xác định nào gắn cờ,
định dạng giá trị và chất lượng ảnh. Bộ phân loại "trường đúng hay sai" (A4) học trên các đặc trưng này,
nên chỉ dùng thông tin có sẵn lúc đọc, không dùng đáp án.
"""
import io
import logging
import re
import zlib
from typing import Any, Optional

import numpy as np
from PIL import Image, UnidentifiedImageError

from app.normalize import normalize_unit
from app.schemas import DocumentFeatures, ExtractedInvoice, ExtractionFeatures, FieldFeatures, RawExtraction

log = logging.getLogger("ai.features")

FEATURES_VERSION = "a2-v1"

# Các trường AI đọc ra (không gồm scope vì suy từ factor_code)
FEATURE_FIELDS = [
    "activity_type", "factor_code", "supplier", "invoice_date", "invoice_series", "invoice_no", "description",
    "quantity", "unit", "unit_price", "line_amount", "amount", "currency", "origin", "destination",
    "transport_mode", "weight_kg", "distance_km", "material_type",
]
NOT_RULES = {"low_llm_confidence", "unstable_reads"}  # lý do có đặc trưng riêng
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
        llm_confidence=llm_conf, rule_flags=[r for r in reasons.get(field, []) if r not in NOT_RULES],
        in_review=field in data.review_fields, value_kind=kind, length=len(text),
        digit_count=sum(c.isdigit() for c in text),
    )
    if kind == "number":
        f.trailing_zeros = _trailing_zeros(value)
        f.has_fraction = float(value) != int(value)
    if field in ("quantity", "unit") and raw.quantity is not None and raw.unit:
        f.unit_converted = normalize_unit(raw.quantity, raw.unit)[0] != raw.quantity
    return f


def image_quality(file: "bytes | Image.Image") -> dict[str, Any]:
    """Kích thước, độ nét (phương sai Laplacian), độ tương phản và độ sáng của ảnh xám."""
    try:
        img = file if isinstance(file, Image.Image) else Image.open(io.BytesIO(file))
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


def _int_key(header: bytes, key: bytes) -> Optional[int]:
    m = re.search(rb"/" + key + rb"\s+(\d+)(?!\s+\d+\s+R)", header)
    return int(m.group(1)) if m else None


def pdf_images(file_bytes: bytes) -> list[Image.Image]:
    """Ảnh nhúng trong PDF (JPEG hoặc ảnh nén Flate 8 bit), đọc thẳng từ cấu trúc file.

    PDF quét hay PDF xuất từ máy chụp chỉ là ảnh đặt trong trang; đo chất lượng trên chính ảnh đó.
    """
    images = []
    for m in re.finditer(rb"\bobj\b(.{0,2000}?)\bstream\r?\n", file_bytes, re.S):
        header = m.group(1)
        if not re.search(rb"/Subtype\s*/Image", header):
            continue
        start = m.end()
        length = _int_key(header, b"Length")
        end = start + length if length else file_bytes.find(b"endstream", start)
        data = file_bytes[start:end]
        try:
            if b"/DCTDecode" in header:
                img = Image.open(io.BytesIO(data))
                img.load()
            elif b"/FlateDecode" in header and _int_key(header, b"BitsPerComponent") == 8:
                width, height = _int_key(header, b"Width"), _int_key(header, b"Height")
                mode = "L" if b"/DeviceGray" in header else "RGB" if b"/DeviceRGB" in header else None
                if not (width and height and mode) or b"/Predictor" in header:
                    continue
                img = Image.frombytes(mode, (width, height), zlib.decompress(data))
            else:
                continue
        except (UnidentifiedImageError, OSError, ValueError, zlib.error) as e:
            log.debug("Bỏ qua ảnh PDF không đọc được: %s", e)
            continue
        images.append(img)
    return images


def pdf_info(file_bytes: bytes) -> dict[str, Any]:
    """Số trang, có lớp chữ hay không, và chất lượng ảnh lớn nhất nhúng trong PDF (nếu có)."""
    pages = len(re.findall(rb"/Type\s*/Page(?![a-zA-Z])", file_bytes))
    info: dict[str, Any] = {"pdf_pages": pages or None, "pdf_has_text": b"/Font" in file_bytes}
    images = pdf_images(file_bytes)
    if images:
        info.update(image_quality(max(images, key=lambda im: im.size[0] * im.size[1])))
    return info


def extraction_features(
    raw: RawExtraction, data: ExtractedInvoice, reasons: dict[str, list[str]], required: list[str],
    file_bytes: bytes, mime_type: str, agreement: Optional[dict[str, tuple[float, int]]] = None, rereads: int = 0,
) -> ExtractionFeatures:
    fields = [field_features(f, raw, data, reasons, required) for f in FEATURE_FIELDS]
    for f in fields:
        if agreement and f.field in agreement:
            f.agreement, f.distinct_values = agreement[f.field]
    source = pdf_info(file_bytes) if mime_type == "application/pdf" else image_quality(file_bytes)
    confidences = list(data.confidence.values())
    doc = DocumentFeatures(
        mime_type=mime_type, file_size_kb=round(len(file_bytes) / 1024, 1), activity_type=data.activity_type.value,
        confidences_reported=len(confidences), min_llm_confidence=min(confidences) if confidences else None,
        review_field_count=len(data.review_fields), rule_flag_count=sum(len(f.rule_flags) for f in fields),
        rereads=rereads,
        **source,
    )
    return ExtractionFeatures(version=FEATURES_VERSION, document=doc, fields=fields)


def features_of(resp: Any) -> Optional[dict]:
    """Đặc trưng dạng dict để ghi CSDL/báo cáo; None với kết quả mock."""
    features = getattr(resp, "features", None)
    return features.model_dump(mode="json") if features else None
