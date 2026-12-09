"""Độ nhất quán giữa các lần đọc cùng một chứng từ (A2).

Gemini không hoàn toàn tất định: đọc lại cùng file với nhiệt độ cao hơn, trường nào ra giá trị khác nhau giữa
các lần là trường mô hình "không chắc", dù nó tự báo tin cậy cao. Đây là tín hiệu độc lập với độ tin cậy tự báo
và với các kiểm tra xác định, nên là đặc trưng mạnh cho bộ phân loại đúng/sai (A4).
"""
from typing import Any

from app.schemas import ExtractedInvoice
from app.services.features import FEATURE_FIELDS

NUM_REL_TOL = 0.001  # hai số lệch dưới 0,1% coi như cùng một cách đọc


def _plain(value: Any) -> Any:
    value = value.value if hasattr(value, "value") else value
    if isinstance(value, str):
        value = " ".join(value.split()).casefold() or None
    return value


def same_value(a: Any, b: Any) -> bool:
    a, b = _plain(a), _plain(b)
    if isinstance(a, (int, float)) and isinstance(b, (int, float)):
        return abs(a - b) <= NUM_REL_TOL * max(abs(a), abs(b))
    return a == b


def field_agreement(primary: ExtractedInvoice, others: list[ExtractedInvoice]) -> dict[str, tuple[float, int]]:
    """Mỗi trường: (tỷ lệ lần đọc lại khớp lần đọc chính, số giá trị khác nhau qua mọi lần đọc)."""
    result = {}
    for field in FEATURE_FIELDS:
        main = getattr(primary, field)
        values = [getattr(o, field) for o in others]
        agree = sum(same_value(main, v) for v in values) / len(values)
        distinct: list[Any] = []
        for v in [main, *values]:
            if not any(same_value(v, d) for d in distinct):
                distinct.append(v)
        result[field] = (round(agree, 3), len(distinct))
    return result


def unstable_fields(agreement: dict[str, tuple[float, int]]) -> list[str]:
    return [field for field, (agree, _) in agreement.items() if agree < 1]
