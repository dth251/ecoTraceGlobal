"""Render B7 explanations using the report facts and reviewed bilingual templates."""

from typing import Literal

from app.schemas import (
    BackendExplanation,
    ExplanationAction,
    ExplanationCode,
    ExplanationItemInput,
    ExplanationReason,
    RenderedExplanation,
)


FACT_TEXT: dict[ExplanationReason, tuple[str, str]] = {
    "MASS": (
        "Lượng nguyên liệu mua vào là {actual_kg} kg. Mức dự kiến theo sản lượng và hao hụt là {expected_kg} kg. Độ lệch là {deviation_pct}%.",
        "Purchased materials total {actual_kg} kg. The expected input based on output and loss is {expected_kg} kg. The deviation is {deviation_pct}%.",
    ),
    "ENERGY": (
        "Mức điện tiêu thụ là {actual_kwh_t} kWh/tấn. Khoảng định mức là {norm_min}–{norm_max} kWh/tấn.",
        "Electricity use is {actual_kwh_t} kWh/t. The reference range is {norm_min}–{norm_max} kWh/t.",
    ),
    "CONTEXT_MATCH": (
        "Vận đơn và hóa đơn khớp theo số liệu và có thêm bằng chứng về bên giao dịch hoặc nhóm hàng.",
        "The shipment and invoice match numerically, with additional evidence from the parties or cargo group.",
    ),
    "NUMERIC_MATCH": (
        "Vận đơn và hóa đơn được ghép theo khối lượng và ngày chứng từ.",
        "The shipment and invoice were paired using weight and document dates.",
    ),
    "NO_ELIGIBLE_CANDIDATE": (
        "Chưa tìm thấy hóa đơn nguyên liệu đáp ứng điều kiện ghép với vận đơn này.",
        "No material invoice met the matching criteria for this shipment.",
    ),
    "ALREADY_USED": (
        "Các hóa đơn phù hợp đã được ghép với vận đơn khác.",
        "The matching invoices have already been paired with other shipments.",
    ),
    "TOO_MANY_CANDIDATES": (
        "Số hóa đơn phù hợp ban đầu vượt giới hạn so sánh tự động.",
        "The initial number of eligible invoices exceeds the automatic comparison limit.",
    ),
    "EVIDENCE_UNAVAILABLE": (
        "Chưa có kết quả so sánh đáng tin cậy về bên giao dịch hoặc nhóm hàng.",
        "A reliable comparison of the parties or cargo group is unavailable.",
    ),
    "CONFLICTING_EVIDENCE": (
        "Thông tin bên giao dịch hoặc nhóm hàng mâu thuẫn ở các hóa đơn còn có thể ghép.",
        "The remaining invoices have conflicting party or cargo information.",
    ),
    "AMBIGUOUS": (
        "Có nhiều hóa đơn cùng xếp hạng cao nhất nên chưa thể chọn một hóa đơn cho vận đơn này.",
        "Several invoices share the highest rank, so no single invoice has been selected for this shipment.",
    ),
    "CONTINUOUS": (
        "Số tháng đã kiểm tra là {months_checked}. Chưa phát hiện khoảng trống hoặc dữ liệu trùng trong phần đã kiểm tra.",
        "Months checked — {months_checked}. No gaps or duplicate records were found within the checked scope.",
    ),
    "DUPLICATES": (
        "Số nhóm hoạt động trùng loại, ngày và số lượng là {duplicate_groups}.",
        "Groups of activity records with the same type, date and quantity — {duplicate_groups}.",
    ),
    "SKIPPED": (
        "Chưa đủ dữ liệu để kết luận.",
        "There is insufficient information to reach a conclusion for this check.",
    ),
}

ACTION_TEXT: dict[ExplanationAction, tuple[str, str]] = {
    "DONE": (
        "Mục này chưa cần xử lý thêm.",
        "No further action is required for this check.",
    ),
    "CHECK_MATERIAL": (
        "Đối chiếu hóa đơn nguyên liệu với lượng nhập kho và tồn kho trong kỳ.",
        "Compare material invoices with receipts and inventory for the period.",
    ),
    "CHECK_OUTPUT": (
        "Kiểm tra sản lượng đã khai và đơn vị khối lượng.",
        "Review the reported output and its unit of mass.",
    ),
    "CHECK_ELECTRICITY": (
        "Kiểm tra số điện và khoảng thời gian trên từng hóa đơn điện.",
        "Review consumption and billing dates on each electricity bill.",
    ),
    "CHECK_WEIGHT_DATE": (
        "Đối chiếu khối lượng và ngày giao hàng với hóa đơn nguyên liệu.",
        "Compare weight and delivery dates with the material invoices.",
    ),
    "CHECK_ALLOCATION": (
        "Kiểm tra xem lô hàng có được chia cho nhiều vận đơn hay không.",
        "Check whether the shipment was split across bills of lading.",
    ),
    "COMPARE_PARTIES": (
        "Đối chiếu bên gửi trên vận đơn với bên bán trên từng hóa đơn.",
        "Compare the shipper on the bill of lading with the seller on each invoice.",
    ),
    "RETRY_COMPARE": (
        "Thử kiểm tra lại rồi đối chiếu thủ công nếu vẫn thiếu kết quả.",
        "Run the check again and compare manually if the result is still unavailable.",
    ),
    "CHECK_CARGO": (
        "So sánh nhóm hàng trên vận đơn với nguyên liệu ghi trên hóa đơn.",
        "Compare the cargo group with the material listed on the invoice.",
    ),
    "CHECK_MISSING": (
        "Kiểm tra hóa đơn điện của các tháng còn thiếu và kỳ ghi nhận.",
        "Review the missing months’ bills and their reporting periods.",
    ),
    "CHECK_METERS": (
        "Xác nhận có nhiều đồng hồ hoặc kỳ thanh toán khác nhau hay không.",
        "Check whether there are multiple meters or billing periods.",
    ),
    "CHECK_DUPLICATES": (
        "Mở các hoạt động liên quan và đối chiếu loại, ngày, số lượng.",
        "Open the related activities and compare type, date and quantity.",
    ),
    "CHECK_SOURCE": (
        "So sánh từng bản ghi với chứng từ gốc trước khi điều chỉnh.",
        "Compare each record with its source document before making changes.",
    ),
    "INPUT_MASS": (
        "Kiểm tra hóa đơn nguyên liệu, sản lượng theo khối lượng và định mức hao hụt.",
        "Review material invoices, output by mass and the material loss rate.",
    ),
    "INPUT_ENERGY": (
        "Kiểm tra hóa đơn điện, sản lượng theo khối lượng và định mức điện.",
        "Review electricity bills, output by mass and the electricity norm.",
    ),
    "INPUT_SHIPMENT": (
        "Kiểm tra vận đơn đầu vào và trường khối lượng hàng.",
        "Review inbound bills of lading and their cargo weights.",
    ),
    "INPUT_PERIOD": (
        "Kiểm tra dữ liệu hoạt động đã nhập cho kỳ này.",
        "Review the activity records entered for this period.",
    ),
}

FOLLOW_UPS: dict[ExplanationReason, tuple[ExplanationAction, ...]] = {
    "MASS": ("CHECK_MATERIAL", "CHECK_OUTPUT"),
    "ENERGY": ("CHECK_ELECTRICITY", "CHECK_OUTPUT"),
    "NO_ELIGIBLE_CANDIDATE": ("CHECK_WEIGHT_DATE", "CHECK_MATERIAL"),
    "ALREADY_USED": ("CHECK_ALLOCATION", "CHECK_WEIGHT_DATE"),
    "TOO_MANY_CANDIDATES": ("CHECK_WEIGHT_DATE", "COMPARE_PARTIES"),
    "EVIDENCE_UNAVAILABLE": ("RETRY_COMPARE", "COMPARE_PARTIES"),
    "CONFLICTING_EVIDENCE": ("COMPARE_PARTIES", "CHECK_CARGO"),
    "AMBIGUOUS": ("COMPARE_PARTIES", "CHECK_CARGO"),
    "DUPLICATES": ("CHECK_DUPLICATES", "CHECK_SOURCE"),
}
SKIPPED_ACTION: dict[ExplanationCode, ExplanationAction] = {
    "MASS_BALANCE": "INPUT_MASS",
    "ENERGY_INTENSITY": "INPUT_ENERGY",
    "SHIPMENT_MATCH": "INPUT_SHIPMENT",
    "PERIOD_CONTINUITY": "INPUT_PERIOD",
}
SHIPMENT_DETAILS = (
    "Độ lệch khối lượng là {weight_deviation_pct}%. Số ngày chênh lệch là {days_apart}.",
    "Weight deviation is {weight_deviation_pct}%. Days between documents — {days_apart}.",
)
MONTH_DETAILS = {
    "missing": (
        "Chưa thấy hóa đơn điện cho các tháng sau — {months}.",
        "Electricity bills are missing for the following months — {months}.",
    ),
    "multiple": (
        "Có nhiều hóa đơn điện khác nhau trong các tháng sau — {months}.",
        "Several distinct electricity bills were found for these months — {months}.",
    ),
}


def allowed_actions(item: ExplanationItemInput) -> tuple[ExplanationAction, ...]:
    if item.status == "PASSED":
        return ("DONE",)
    if item.status == "SKIPPED":
        return (SKIPPED_ACTION[item.code],)
    if item.reason == "MONTH_REVIEW":
        if not item.facts["missing"]:
            return ("CHECK_METERS",)
        return ("CHECK_MISSING", "CHECK_METERS") if item.facts["multiple"] else ("CHECK_MISSING",)
    return FOLLOW_UPS[item.reason]


def _number(value: str, language: int) -> str:
    if "." in value:
        value = value.rstrip("0").rstrip(".")
    if value == "-0":
        return "0"
    return value.replace(".", ",") if language == 0 else value


def _render_facts(item: ExplanationItemInput, language: int) -> str:
    numbers = {
        field: _number(value, language)
        for field, value in item.facts.items()
        if field not in MONTH_DETAILS
    }
    sentences = []
    if item.reason != "MONTH_REVIEW":
        sentences.append(FACT_TEXT[item.reason][language].format_map(numbers))
    if item.reason in ("CONTEXT_MATCH", "NUMERIC_MATCH"):
        sentences.append(SHIPMENT_DETAILS[language].format_map(numbers))
    if item.reason in ("MONTH_REVIEW", "DUPLICATES"):
        for field, templates in MONTH_DETAILS.items():
            months = item.facts[field]
            if months:
                suffix = ", …" if int(item.facts[f"{field}_count"]) > 3 else ""
                sentences.append(templates[language].format(months=months + suffix))
    return " ".join(sentences)


def render_item(
    item: ExplanationItemInput, action: ExplanationAction, source: Literal["TEMPLATE", "GEMINI"]
) -> RenderedExplanation:
    if action not in allowed_actions(item):
        raise ValueError("action is not allowed for this explanation")
    next_vi, next_en = ACTION_TEXT[action]
    return RenderedExplanation(
        **item.model_dump(exclude={"facts"}), source=source, action=action,
        text_vi=_render_facts(item, 0), text_en=_render_facts(item, 1),
        next_vi=next_vi, next_en=next_en,
    )


def backend_fallback(item: ExplanationItemInput) -> BackendExplanation:
    return BackendExplanation(**item.model_dump(exclude={"facts"}))
