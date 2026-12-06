"""B10 (phần ai-service): bộ dữ liệu có lỗi cài sẵn cho từng kiểm tra.

Mỗi kiểm tra có một chứng từ (hoặc chuỗi tháng) sạch phải đi qua không bị gắn cờ, và một bản đã cài đúng một lỗi phải
bị bắt đúng trường/loại. Dữ liệu hư cấu, dựng tại chỗ; không gọi Gemini.
"""
import random

import pytest

from app.schemas import ActivityType, AnomalyActivity, AnomalyRequest, FieldConfidence, RawExtraction
from app.services.anomaly import detect
from app.services.extraction import build_result

# ---------- Đọc chứng từ: các kiểm tra xác định trong build_result ----------

CLEAN = {
    "ELECTRICITY": dict(activity_type=ActivityType.ELECTRICITY, supplier="Điện lực Thử nghiệm", invoice_date="2025-03-31",
                        invoice_series="1K25TAA", invoice_no="0001234", description="Điện năng tiêu thụ tháng 3",
                        quantity=17_800, unit="kWh", unit_price=2_000, line_amount=35_600_000, amount=39_160_000,
                        currency="VND"),
    "FUEL": dict(activity_type=ActivityType.FUEL, supplier="Cửa hàng xăng dầu số 9", invoice_date="2025-05-12",
                 invoice_series="1C25TBB", invoice_no="0000456", description="Dầu diesel DO 0,05S",
                 quantity=1_000, unit="lít", unit_price=20_000, line_amount=20_000_000, amount=22_000_000,
                 currency="VNĐ"),
    "MATERIAL": dict(activity_type=ActivityType.MATERIAL, supplier="Công ty Thép Thử", invoice_date="2025-06-02",
                     invoice_series="1C25TCC", invoice_no="0000789", description="Thép cuộn cán nóng",
                     material_type="thép", quantity=5, unit="tấn", unit_price=15_000_000, line_amount=75_000_000,
                     amount=82_500_000, currency="VND"),
    "FREIGHT": dict(activity_type=ActivityType.FREIGHT, supplier="Vận tải Thử", invoice_date="2025-07-20",
                    invoice_no="VD-001", description="Cước vận chuyển hàng", origin="Hải Phòng",
                    destination="Bình Dương", transport_mode="ROAD", weight_kg=12_000, distance_km=1_600,
                    amount=30_000_000, currency="VND"),
}

# (tên kiểm tra, loại chứng từ sạch, lỗi cài vào, các trường phải bị gắn cờ)
SEEDED = [
    ("arithmetic: thành tiền không khớp số lượng x đơn giá", "FUEL", {"line_amount": 2_000_000}, {"quantity"}),
    ("price_range: số lượng điện thiếu ba số 0", "ELECTRICITY",
     {"quantity": 17.8, "unit_price": None}, {"quantity"}),
    ("price_range: nguyên liệu đơn giá vô lý", "MATERIAL",
     {"quantity": 5_000, "unit": "kg", "unit_price": None, "line_amount": 1_000}, {"quantity"}),
    ("series_year: ký hiệu năm 2024, ngày lập 2025", "ELECTRICITY", {"invoice_series": "1K24TAA"}, {"invoice_date"}),
    ("plausible_range: điện vượt khoảng hợp lý", "ELECTRICITY",
     {"quantity": 50_000_000, "unit_price": None, "line_amount": None}, {"quantity"}),
    ("plausible_range: hàng vận chuyển quá nhẹ", "FREIGHT", {"weight_kg": 2}, {"weight_kg"}),
    ("distance_range: quãng đường vô lý", "FREIGHT", {"distance_km": 100_000}, {"distance_km"}),
    ("unit_mismatch: vải tính theo mét", "MATERIAL",
     {"unit": "m", "quantity": 500, "unit_price": 150_000, "line_amount": 75_000_000}, {"unit"}),
    ("unit_mismatch: LPG ghi theo lít -> nghi gắn nhầm loại", "FUEL",
     {"description": "Khí hóa lỏng LPG", "unit_price": 20_000}, {"unit", "factor_code"}),
    ("required: thiếu ngày hóa đơn điện", "ELECTRICITY", {"invoice_date": None, "invoice_series": None},
     {"invoice_date"}),
    ("required: thiếu nơi đến của vận đơn", "FREIGHT", {"destination": None}, {"destination"}),
    ("required: cước vận chuyển thiếu quãng đường", "FREIGHT", {"distance_km": None}, {"distance_km"}),
    ("low_confidence: Gemini tự báo không chắc", "FUEL",
     {"confidences": [FieldConfidence(field="quantity", confidence=0.3)]}, {"quantity"}),
    ("factor_code: không xác định được loại nhiên liệu", "FUEL",
     {"description": "Hàng hóa theo hợp đồng", "supplier": "Công ty TNHH ABC"}, {"factor_code"}),
    ("out_of_scope: chứng từ không thuộc phạm vi kiểm kê", "FUEL",
     {"activity_type": ActivityType.OTHER}, {"activity_type"}),
]


def read(doc: dict, **changes):
    return build_result(RawExtraction(**{**doc, **changes}))


@pytest.mark.parametrize("kind", CLEAN)
def test_clean_document_passes_every_check(kind):
    data = read(CLEAN[kind])
    assert data.review_fields == [], data.review_fields
    assert data.factor_code and not data.needs_review


@pytest.mark.parametrize("name, kind, error, expected", SEEDED, ids=[s[0].split(":")[0] + "-" + str(i)
                                                                     for i, s in enumerate(SEEDED)])
def test_seeded_error_is_caught(name, kind, error, expected):
    data = read(CLEAN[kind], **error)
    assert expected <= set(data.review_fields), f"{name}: {data.review_fields}"
    assert data.needs_review


def test_each_seeded_error_changes_only_what_it_should():
    """Lỗi cài vào chỉ làm gắn cờ trường liên quan, không kéo theo trường khác (để biết kiểm tra nào bắt được)."""
    extra = {}
    for name, kind, error, expected in SEEDED:
        flagged = set(read(CLEAN[kind], **error).review_fields) - expected
        if flagged:
            extra[name] = flagged
    # thiếu loại/mã kéo theo việc không xác định được hoạt động là chấp nhận được; còn lại phải gọn
    assert all(f <= {"factor_code", "quantity"} for f in extra.values()), extra


# ---------- Bất thường theo tháng (M2) ----------

MONTHS = [f"{y}-{m:02d}" for y in (2024, 2025) for m in range(1, 13)]
SERIES = {  # hạng mục backend -> (đơn vị chuẩn, mức hằng tháng)
    "ELECTRICITY": ("kWh", 100_000),
    "STATIONARY_FUEL": ("litre", 8_000),
    "PURCHASED_MATERIAL": ("kg", 1_000_000),
}


def monthly(category: str, seed: int, override: dict[str, float] | None = None) -> list[AnomalyActivity]:
    unit, base = SERIES[category]
    rng = random.Random(seed)
    override = override or {}
    return [AnomalyActivity(id=f"{category}-{m}", category=category, unit=unit, date=f"{m}-20",
                            quantity=override.get(m, base * rng.uniform(0.94, 1.06))) for m in MONTHS]


def anomalies(acts):
    return detect(AnomalyRequest(period_start="2025-01-01", period_end="2025-12-31", activities=acts)).anomalies


@pytest.mark.parametrize("category", SERIES)
def test_clean_monthly_series_has_no_alarm(category):
    assert anomalies(monthly(category, seed=5)) == []


@pytest.mark.parametrize("category", SERIES)
@pytest.mark.parametrize("factor, kind, hint", [(10, "SPIKE", "EXTRA_ZERO"), (0.1, "DROP", "MISSING_ZERO"),
                                                (0.001, "DROP", "UNIT_1000")])
def test_seeded_entry_error_is_caught(category, factor, kind, hint):
    _, base = SERIES[category]
    found = [(a.type, a.month, a.hint) for a in anomalies(monthly(category, seed=5, override={"2025-08": base * factor}))]
    assert (kind, "2025-08", hint) in found
