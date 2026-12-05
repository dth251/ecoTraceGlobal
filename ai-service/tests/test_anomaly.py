"""M2: phát hiện bất thường theo tháng."""
import random
import sys
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

from app.main import app
from app.schemas import AnomalyActivity, AnomalyProduction, AnomalyRequest
from app.services.anomaly import detect, magnitude_hint, robust_z

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "eval"))
from run_anomaly_eval import evaluate, simulate  # noqa: E402

MONTHS = [f"{y}-{m:02d}" for y in (2024, 2025) for m in range(1, 13)]


def history(values: dict[str, float] | None = None, category="ELECTRICITY", unit="kWh", sub=None, base=100_000,
            seed=0) -> list[AnomalyActivity]:
    """Một hóa đơn mỗi tháng, dao động ±5%; `values` ghi đè số của vài tháng."""
    rng = random.Random(seed)
    values = values or {}
    return [AnomalyActivity(id=f"{category}-{m}", category=category, sub_category=sub, unit=unit, date=f"{m}-25",
                            quantity=values.get(m, base * rng.uniform(0.95, 1.05))) for m in MONTHS]


def request(acts, production=()):
    return AnomalyRequest(period_start="2025-01-01", period_end="2025-12-31", activities=acts,
                          production=list(production))


def types(res):
    return [(a.type, a.month, a.hint) for a in res.anomalies]


def test_extra_zero_is_a_spike_with_hint():
    res = detect(request(history({"2025-04": 1_000_000})))
    assert types(res) == [("SPIKE", "2025-04", "EXTRA_ZERO")]
    a = res.anomalies[0]
    assert a.activity_ids == ["ELECTRICITY-2025-04"] and a.severity == "WARNING"
    assert "thừa một số 0" in a.message and "extra zero" in a.message_en


def test_mwh_entered_as_kwh_is_a_drop_with_unit_hint():
    assert types(detect(request(history({"2025-07": 100})))) == [("DROP", "2025-07", "UNIT_1000")]


def test_history_outside_period_is_baseline_only():
    # tháng bất thường nằm trong lịch sử (2024) không được báo cho kỳ 2025
    assert detect(request(history({"2024-03": 1_000_000}))).anomalies == []


def test_normal_seasonality_is_not_flagged():
    acts = history()
    for a in acts:
        a.quantity *= 1 + 0.25 * (int(a.date[5:7]) in (6, 7, 8))  # hè tăng 25%
    assert detect(request(acts)).anomalies == []


def test_too_little_history_is_not_judged():
    acts = [a for a in history({"2025-12": 1_000_000}) if a.date >= "2025-09"]
    res = detect(request(acts))
    assert res.anomalies == [] and "robust_z" not in res.methods


def test_near_duplicate_needs_an_extra_document():
    acts = history()
    copy = acts[15].model_copy(update={"id": "dup", "date": "2025-04-28", "quantity": acts[15].quantity * 1.001})
    res = detect(request(acts + [copy]))
    near = [a for a in res.anomalies if a.type == "NEAR_DUPLICATE"]
    assert len(near) == 1 and set(near[0].activity_ids) == {acts[15].id, "dup"}

    # hai đồng hồ điện số gần nhau tháng nào cũng có: không phải nhập trùng
    meter2 = [a.model_copy(update={"id": a.id + "-m2", "date": a.date[:8] + "26", "quantity": a.quantity * 1.002})
              for a in acts]
    assert not [a for a in detect(request(acts + meter2)).anomalies if a.type == "NEAR_DUPLICATE"]


def test_exact_duplicate_left_to_backend_check():
    acts = history()
    same = acts[15].model_copy(update={"id": "same"})
    assert not [a for a in detect(request(acts + [same])).anomalies if a.type == "NEAR_DUPLICATE"]


def test_electricity_up_material_down_is_a_ratio_shift():
    elec = history({"2025-05": 135_000}, seed=1)
    mat = history({"2025-05": 700_000}, category="PURCHASED_MATERIAL", unit="kg", sub="STEEL", base=1_000_000, seed=2)
    res = detect(request(elec + mat))
    assert ("RATIO_SHIFT", "2025-05", None) in types(res)
    assert not [a for a in res.anomalies if a.type in ("SPIKE", "DROP")]  # từng chuỗi chưa vượt ngưỡng


def test_intensity_against_own_history():
    acts = history()
    production = [AnomalyProduction(period_start=f"{y}-{3 * q + 1:02d}-01",
                                    period_end=f"{y}-{3 * q + 3:02d}-{30 if q in (1, 2) else 31}",
                                    tonnes=150 if (y, q) == (2025, 2) else 300)
                  for y in (2024, 2025) for q in range(4)]
    res = detect(request(acts, production))
    intensity = [a for a in res.anomalies if a.type == "INTENSITY"]
    assert len(intensity) == 1 and "2025-07-01" in intensity[0].message
    assert intensity[0].score == pytest.approx(2.0, rel=0.05)


def test_helpers():
    assert magnitude_hint(9.6) == "EXTRA_ZERO" and magnitude_hint(0.1) == "MISSING_ZERO"
    assert magnitude_hint(0.001) == "UNIT_1000" and magnitude_hint(3) is None
    z, med = robust_z(200, [100] * 10)
    assert med == 100 and z > 3.5  # MAD = 0: dùng sàn 3% trung vị thay vì chia cho 0


def test_api_endpoint():
    body = request(history({"2025-04": 1_000_000})).model_dump()
    r = TestClient(app).post("/ai/anomalies", json=body)
    assert r.status_code == 200 and r.json()["anomalies"][0]["type"] == "SPIKE"
    assert r.json()["months_analyzed"] == 24


def test_simulated_errors_are_mostly_caught():
    """Hồi quy trên bộ giả lập nhỏ: ngưỡng chỉnh bằng seed 1, ở đây kiểm tra seed 3."""
    r = evaluate(simulate(3, 18))
    assert r["recall"] >= 0.8 and r["alarms_per_clean_factory_year"] <= 0.5
