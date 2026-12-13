import re

import pytest

from app.schemas import ExplanationItemInput
from app.services.reconciliation_templates import allowed_actions, render_item


# Expected phrases transcribed from section 6 of the B7 specification.
_EXPECTED_NEXT = {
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
_IDS = ["00000000-0000-4000-8000-000000000007", "00000000-0000-4000-8000-000000000001",
        "00000000-0000-4000-8000-000000000002"]


def render_and_compare(code, status, reason, facts, actions, expected_vi, expected_en):
    ids = [] if status == "SKIPPED" else _IDS
    item = ExplanationItemInput(key=f"{code}:0", code=code, status=status, reason=reason,
                                facts=facts, document_ids=ids)
    assert allowed_actions(item) == actions
    for index, action in enumerate(actions):
        source = "GEMINI" if index else "TEMPLATE"
        rendered = render_item(item, action, source)
        assert (rendered.text_vi, rendered.text_en) == (expected_vi, expected_en)
        assert (rendered.next_vi, rendered.next_en) == _EXPECTED_NEXT[action]
        assert rendered.document_ids == ids
        assert (rendered.code, rendered.status, rendered.reason) == (code, status, reason)
        assert (rendered.action, rendered.source, rendered.key) == (action, source, item.key)
        assert not re.search(r"[{}\r\n]", rendered.text_vi + rendered.text_en)
        assert not re.search(r"\d", rendered.next_vi + rendered.next_en)


@pytest.mark.parametrize("status", ["PASSED", "WARNING", "FAILED"])
def test_mass_in_all_completed_statuses(status):
    choices = ("DONE",) if status == "PASSED" else ("CHECK_MATERIAL", "CHECK_OUTPUT")
    render_and_compare(
        "MASS_BALANCE", status, "MASS",
        {"actual_kg": "950.00", "expected_kg": "1000.00", "deviation_pct": "-5.00"},
        choices,
        "Lượng nguyên liệu mua vào là 950 kg. Mức dự kiến theo sản lượng và hao hụt là 1000 kg. Độ lệch là -5%.",
        "Purchased materials total 950 kg. The expected input based on output and loss is 1000 kg. The deviation is -5%.",
    )


def test_decimal_representation_keeps_precision_and_normalizes_negative_zero():
    render_and_compare(
        "MASS_BALANCE", "PASSED", "MASS",
        {"actual_kg": "9007199254740991.400", "expected_kg": "9007199254740991.400", "deviation_pct": "-0.00"},
        ("DONE",),
        "Lượng nguyên liệu mua vào là 9007199254740991,4 kg. Mức dự kiến theo sản lượng và hao hụt là "
        "9007199254740991,4 kg. Độ lệch là 0%.",
        "Purchased materials total 9007199254740991.4 kg. The expected input based on output and loss is "
        "9007199254740991.4 kg. The deviation is 0%.",
    )


@pytest.mark.parametrize("status", ["PASSED", "WARNING", "FAILED"])
def test_energy_in_all_completed_statuses(status):
    choices = ("DONE",) if status == "PASSED" else ("CHECK_ELECTRICITY", "CHECK_OUTPUT")
    render_and_compare(
        "ENERGY_INTENSITY", status, "ENERGY",
        {"actual_kwh_t": "1250.50", "norm_min": "800", "norm_max": "1200"}, choices,
        "Mức điện tiêu thụ là 1250,5 kWh/tấn. Khoảng định mức là 800–1200 kWh/tấn.",
        "Electricity use is 1250.5 kWh/t. The reference range is 800–1200 kWh/t.",
    )


@pytest.mark.parametrize(("reason", "count", "actions", "vi", "en"), [
    (
        "CONTEXT_MATCH", None, ("DONE",),
        "Vận đơn và hóa đơn khớp theo số liệu và có thêm bằng chứng về bên giao dịch hoặc nhóm hàng. Độ lệch khối lượng là 0%. Số ngày chênh lệch là 0.",
        "The shipment and invoice match numerically, with additional evidence from the parties or cargo group. Weight deviation is 0%. Days between documents — 0.",
    ),
    (
        "NUMERIC_MATCH", None, ("DONE",),
        "Vận đơn và hóa đơn được ghép theo khối lượng và ngày chứng từ. Độ lệch khối lượng là 0%. Số ngày chênh lệch là 0.",
        "The shipment and invoice were paired using weight and document dates. Weight deviation is 0%. Days between documents — 0.",
    ),
    (
        "NO_ELIGIBLE_CANDIDATE", "0", ("CHECK_WEIGHT_DATE", "CHECK_MATERIAL",),
        "Chưa tìm thấy hóa đơn nguyên liệu đáp ứng điều kiện ghép với vận đơn này.",
        "No material invoice met the matching criteria for this shipment.",
    ),
    (
        "ALREADY_USED", "1", ("CHECK_ALLOCATION", "CHECK_WEIGHT_DATE",),
        "Các hóa đơn phù hợp đã được ghép với vận đơn khác.",
        "The matching invoices have already been paired with other shipments.",
    ),
    (
        "TOO_MANY_CANDIDATES", "33", ("CHECK_WEIGHT_DATE", "COMPARE_PARTIES",),
        "Số hóa đơn phù hợp ban đầu vượt giới hạn so sánh tự động.",
        "The initial number of eligible invoices exceeds the automatic comparison limit.",
    ),
    (
        "EVIDENCE_UNAVAILABLE", "1", ("RETRY_COMPARE", "COMPARE_PARTIES",),
        "Chưa có kết quả so sánh đáng tin cậy về bên giao dịch hoặc nhóm hàng.",
        "A reliable comparison of the parties or cargo group is unavailable.",
    ),
    (
        "CONFLICTING_EVIDENCE", "2", ("COMPARE_PARTIES", "CHECK_CARGO",),
        "Thông tin bên giao dịch hoặc nhóm hàng mâu thuẫn ở các hóa đơn còn có thể ghép.",
        "The remaining invoices have conflicting party or cargo information.",
    ),
    (
        "AMBIGUOUS", "3", ("COMPARE_PARTIES", "CHECK_CARGO",),
        "Có nhiều hóa đơn cùng xếp hạng cao nhất nên chưa thể chọn một hóa đơn cho vận đơn này.",
        "Several invoices share the highest rank, so no single invoice has been selected for this shipment.",
    ),
])
def test_every_shipment_reason(reason, count, actions, vi, en):
    facts = {"weight_deviation_pct": "0.000", "days_apart": "0"} if count is None else {"candidate_count": count}
    render_and_compare("SHIPMENT_MATCH", "PASSED" if count is None else "WARNING", reason, facts, actions, vi, en)


@pytest.mark.parametrize("months", ["0", "12"])
def test_continuity_without_problems(months):
    render_and_compare(
        "PERIOD_CONTINUITY", "PASSED", "CONTINUOUS",
        dict(months_checked=months, duplicate_groups="0", missing_count="0", multiple_count="0",
             missing="", multiple=""), ("DONE",),
        f"Số tháng đã kiểm tra là {months}. Chưa phát hiện khoảng trống hoặc dữ liệu trùng trong phần đã kiểm tra.",
        f"Months checked — {months}. No gaps or duplicate records were found within the checked scope.",
    )


@pytest.mark.parametrize(("duplicates", "missing_count", "multiple_count", "actions"), [
    (0, 1, 0, ("CHECK_MISSING",)),
    (0, 0, 1, ("CHECK_METERS",)),
    (0, 1, 1, ("CHECK_MISSING", "CHECK_METERS")),
    (2, 0, 0, ("CHECK_DUPLICATES", "CHECK_SOURCE")),
    (2, 1, 1, ("CHECK_DUPLICATES", "CHECK_SOURCE")),
    (2, 4, 0, ("CHECK_DUPLICATES", "CHECK_SOURCE")),
    (0, 4, 1, ("CHECK_MISSING", "CHECK_METERS")),
])
def test_continuity_combines_only_applicable_sentences(duplicates, missing_count, multiple_count, actions):
    missing = "2026-01, 2026-02, 2026-03" if missing_count > 3 else "2026-01" if missing_count else ""
    multiple = "2026-04" if multiple_count else ""
    vi, en = [], []
    if duplicates:
        vi.append("Số nhóm hoạt động trùng loại, ngày và số lượng là 2.")
        en.append("Groups of activity records with the same type, date and quantity — 2.")
    if missing_count == 1:
        vi.append("Chưa thấy hóa đơn điện cho các tháng sau — 2026-01.")
        en.append("Electricity bills are missing for the following months — 2026-01.")
    if missing_count == 4:
        vi.append("Chưa thấy hóa đơn điện cho các tháng sau — 2026-01, 2026-02, 2026-03, ….")
        en.append("Electricity bills are missing for the following months — 2026-01, 2026-02, 2026-03, ….")
    if multiple_count:
        vi.append("Có nhiều hóa đơn điện khác nhau trong các tháng sau — 2026-04.")
        en.append("Several distinct electricity bills were found for these months — 2026-04.")
    render_and_compare(
        "PERIOD_CONTINUITY", "FAILED" if duplicates else "WARNING", "DUPLICATES" if duplicates else "MONTH_REVIEW",
        dict(months_checked="12", duplicate_groups=str(duplicates), missing_count=str(missing_count),
             multiple_count=str(multiple_count), missing=missing, multiple=multiple),
        actions, " ".join(vi), " ".join(en),
    )


@pytest.mark.parametrize(("code", "action"), [
    ("MASS_BALANCE", "INPUT_MASS"), ("ENERGY_INTENSITY", "INPUT_ENERGY"),
    ("SHIPMENT_MATCH", "INPUT_SHIPMENT"), ("PERIOD_CONTINUITY", "INPUT_PERIOD"),
])
def test_skipped_keeps_no_references(code, action):
    render_and_compare(
        code, "SKIPPED", "SKIPPED", {}, (action,),
        "Chưa đủ dữ liệu để kết luận.",
        "There is insufficient information to reach a conclusion for this check.",
    )
