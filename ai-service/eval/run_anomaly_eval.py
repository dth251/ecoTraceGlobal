"""M2: đánh giá phát hiện bất thường trên dữ liệu giả lập có cài lỗi sẵn.

    python eval/run_anomaly_eval.py                 # 60 nhà máy, seed 1 (bộ chỉnh) và seed 2 (bộ kiểm chứng)
    python eval/run_anomaly_eval.py --factories 200

Mỗi nhà máy có 36 tháng (2023–2025), kỳ đang xét là năm 2025; 2023–2024 là lịch sử. Số liệu có mùa vụ, xu hướng,
nhiễu và sản lượng tương quan với điện/nguyên liệu. Lỗi chỉ cài vào năm 2025:

| Lỗi | Cách cài | Dự kiến bắt bằng |
|---|---|---|
| EXTRA_ZERO | một chứng từ x10 | SPIKE (gợi ý thừa số 0) |
| MISSING_ZERO | một chứng từ ÷10 | DROP (dễ sót nếu tháng có nhiều chứng từ cùng loại) |
| UNIT_1000 | hóa đơn điện ghi MWh nhưng nhập là kWh (÷1000) | DROP (gợi ý nhầm đơn vị) |
| NEAR_DUPLICATE | chép lại một chứng từ, lệch 1–7 ngày, số lượng lệch ≤0,2% | NEAR_DUPLICATE |
| PRODUCTION_HALF | sản lượng một quý nhập thiếu một nửa | INTENSITY |
| MIXED_SHIFT | điện +40% và nguyên liệu −35% cùng tháng | UNUSUAL_MONTH (từng chuỗi chưa vượt ngưỡng) |

Ngưỡng trong `app/services/anomaly.py` được đặt trước khi chạy đánh giá; seed 2 không dùng để chỉnh gì.
"""
import argparse
import json
import random
import sys
from collections import Counter, defaultdict
from datetime import date, datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from app.schemas import AnomalyActivity, AnomalyProduction, AnomalyRequest  # noqa: E402
from app.services.anomaly import detect  # noqa: E402

ERRORS = ["EXTRA_ZERO", "MISSING_ZERO", "UNIT_1000", "NEAR_DUPLICATE", "PRODUCTION_HALF", "MIXED_SHIFT"]
MONTHS = [(y, m) for y in (2023, 2024, 2025) for m in range(1, 13)]
PERIOD = ("2025-01-01", "2025-12-31")


def _day(rng: random.Random, y: int, m: int) -> str:
    return date(y, m, rng.randint(1, 28)).isoformat()


def simulate_factory(rng: random.Random, fid: int, errors: list[str]) -> tuple[AnomalyRequest, list[dict]]:
    """Một nhà máy 36 tháng; trả yêu cầu phát hiện và danh sách lỗi đã cài (đáp án)."""
    prod_base = rng.uniform(200, 5000)  # tấn/tháng
    season = rng.uniform(0, 0.25)
    phase = rng.uniform(0, 6.28)
    trend = rng.uniform(-0.08, 0.12)  # mỗi năm
    kwh_per_t = rng.uniform(150, 900)
    mat_per_t = rng.uniform(1000, 1150)  # kg nguyên liệu/tấn sản phẩm
    meters = rng.choice([1, 1, 1, 2])
    fuel = rng.random() < 0.6
    fuel_base = rng.uniform(2_000, 40_000)
    invoices = rng.randint(2, 4)

    acts: list[AnomalyActivity] = []
    production_by_month = {}
    n = 0

    def add(category, sub, qty, unit, d):
        nonlocal n
        n += 1
        a = AnomalyActivity(id=f"f{fid}-a{n}", category=category, sub_category=sub, quantity=round(qty, 2),
                            unit=unit, date=d)
        acts.append(a)
        return a

    import math
    for i, (y, m) in enumerate(MONTHS):
        level = (1 + trend * i / 12) * (1 + season * math.sin(phase + 2 * math.pi * m / 12))
        prod = prod_base * level * rng.lognormvariate(0, 0.05)
        production_by_month[(y, m)] = prod
        kwh = prod * kwh_per_t * rng.lognormvariate(0, 0.05)
        for k in range(meters):
            add("ELECTRICITY", None, kwh / meters * rng.uniform(0.9, 1.1), "kWh", date(y, m, 25 + k).isoformat())
        mat = prod * mat_per_t * rng.lognormvariate(0, 0.08)
        shares = [rng.uniform(0.5, 1.5) for _ in range(invoices)]
        for s in shares:
            add("PURCHASED_MATERIAL", "STEEL", mat * s / sum(shares), "kg", _day(rng, y, m))
        if fuel:
            add("STATIONARY_FUEL", "DIESEL", fuel_base * level * rng.lognormvariate(0, 0.12), "litre",
                _day(rng, y, m))

    def in_year(a):
        return a.date >= PERIOD[0]

    seeded = []
    taken_months = set()
    for err in errors:
        months = [mm for mm in range(1, 13) if mm not in taken_months]
        month = rng.choice(months)
        taken_months.add(month)
        mstr = f"2025-{month:02d}"
        pool = [a for a in acts if in_year(a) and a.date.startswith(mstr)]
        if err in ("EXTRA_ZERO", "MISSING_ZERO"):
            a = rng.choice([a for a in pool if a.category != "ELECTRICITY" or meters == 1] or pool)
            a.quantity = round(a.quantity * (10 if err == "EXTRA_ZERO" else 0.1), 2)
            seeded.append({"type": err, "month": mstr, "series": a.category, "ids": [a.id]})
        elif err == "UNIT_1000":
            a = rng.choice([a for a in pool if a.category == "ELECTRICITY"])
            a.quantity = round(a.quantity / 1000, 3)
            seeded.append({"type": err, "month": mstr, "series": a.category, "ids": [a.id]})
        elif err == "NEAR_DUPLICATE":
            a = rng.choice(pool)
            d = date.fromisoformat(a.date)
            shift = rng.randint(1, 7)
            d2 = date.fromordinal(d.toordinal() + (shift if d.day <= 21 else -shift))
            b = add(a.category, a.sub_category, a.quantity * rng.uniform(0.998, 1.002), a.unit, d2.isoformat())
            seeded.append({"type": err, "month": mstr, "series": a.category, "ids": [a.id, b.id]})
        elif err == "MIXED_SHIFT":
            for a in pool:
                if a.category == "ELECTRICITY":
                    a.quantity = round(a.quantity * 1.4, 2)
                elif a.category == "PURCHASED_MATERIAL":
                    a.quantity = round(a.quantity * 0.65, 2)
            seeded.append({"type": err, "month": mstr, "series": "ELECTRICITY+PURCHASED_MATERIAL",
                           "ids": [a.id for a in pool]})
        elif err == "PRODUCTION_HALF":
            seeded.append({"type": err, "quarter": (month - 1) // 3, "month": None, "series": "PRODUCTION",
                           "ids": [a.id for a in acts if a.category == "ELECTRICITY" and in_year(a)
                                   and (int(a.date[5:7]) - 1) // 3 == (month - 1) // 3]})

    production = []
    for y in (2023, 2024, 2025):
        for q in range(4):
            tonnes = sum(production_by_month[(y, m)] for m in range(3 * q + 1, 3 * q + 4))
            if y == 2025 and any(s["type"] == "PRODUCTION_HALF" and s["quarter"] == q for s in seeded):
                tonnes /= 2
            end_month = 3 * q + 3
            end_day = 31 if end_month in (3, 12) else 30
            production.append(AnomalyProduction(period_start=f"{y}-{3 * q + 1:02d}-01",
                                                period_end=f"{y}-{end_month:02d}-{end_day}", tonnes=round(tonnes, 2)))
    req = AnomalyRequest(period_start=PERIOD[0], period_end=PERIOD[1], activities=acts, production=production)
    return req, seeded


def simulate(seed: int, factories: int) -> list[tuple[AnomalyRequest, list[dict]]]:
    rng = random.Random(seed)
    cases = []
    for fid in range(factories):
        # khoảng 1/3 nhà máy sạch để đo cảnh báo thừa; còn lại 1–2 lỗi
        k = 0 if fid % 3 == 0 else rng.choice([1, 1, 2])
        cases.append(simulate_factory(rng, fid, rng.sample(ERRORS, k)))
    return cases


def matches(anomaly, err) -> bool:
    if set(anomaly.activity_ids) & set(err["ids"]):
        return True
    return err["month"] is not None and anomaly.month == err["month"] and anomaly.series.startswith(err["series"][:5])


def evaluate(cases) -> dict:
    caught = Counter()
    total = Counter()
    by_method = defaultdict(Counter)
    false_alarms = 0
    false_by_type = Counter()
    clean_alarms, clean_factories = 0, 0
    reported = 0
    for req, seeded in cases:
        res = detect(req)
        reported += len(res.anomalies)
        for err in seeded:
            total[err["type"]] += 1
            hits = [a for a in res.anomalies if matches(a, err)]
            if hits:
                caught[err["type"]] += 1
                for h in hits:
                    by_method[err["type"]][h.type] += 1
        for a in res.anomalies:
            if not any(matches(a, e) for e in seeded):
                false_alarms += 1
                false_by_type[a.type] += 1
        if not seeded:
            clean_factories += 1
            clean_alarms += len(res.anomalies)
    errors = sum(total.values())
    true_reports = reported - false_alarms
    return {
        "factories": len(cases), "errors": errors, "caught": sum(caught.values()),
        "recall": sum(caught.values()) / errors if errors else None,
        "precision": true_reports / reported if reported else None,
        "reported": reported, "false_alarms": false_alarms, "false_by_type": dict(false_by_type),
        "clean_factories": clean_factories,
        "alarms_per_clean_factory_year": clean_alarms / clean_factories if clean_factories else None,
        "by_type": {t: {"caught": caught[t], "total": total[t], "methods": dict(by_method[t])} for t in ERRORS},
    }


def pct(x):
    return "—" if x is None else f"{x * 100:.1f}%"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--factories", type=int, default=60)
    args = ap.parse_args()

    results = {name: evaluate(simulate(seed, args.factories)) for name, seed in (("chỉnh (seed 1)", 1),
                                                                                 ("kiểm chứng (seed 2)", 2))}
    L = ["# M2: phát hiện bất thường trên dữ liệu giả lập có cài lỗi", "",
         f"- Thời điểm: {datetime.now():%Y-%m-%d %H:%M}  ",
         f"- {args.factories} nhà máy mỗi bộ, 36 tháng (2023–2025), kỳ xét 2025; khoảng 1/3 nhà máy không cài lỗi", "",
         "| Bộ | Lỗi cài | Bắt được | Cảnh báo | Cảnh báo đúng | Cảnh báo thừa | Thừa trên mỗi nhà máy sạch/năm |",
         "|---|---|---|---|---|---|---|"]
    for name, r in results.items():
        L.append(f"| {name} | {r['errors']} | {r['caught']} ({pct(r['recall'])}) | {r['reported']} | "
                 f"{pct(r['precision'])} | {r['false_alarms']} {r['false_by_type'] or ''} | "
                 f"{r['alarms_per_clean_factory_year']:.2f} |")
    L += ["", "## Theo loại lỗi (bộ kiểm chứng)", "", "| Lỗi | Bắt được | Phương pháp bắt |", "|---|---|---|"]
    r = results["kiểm chứng (seed 2)"]
    for t, v in r["by_type"].items():
        L.append(f"| {t} | {v['caught']}/{v['total']} ({pct(v['caught'] / v['total'] if v['total'] else None)}) | "
                 f"{', '.join(f'{k} ×{n}' for k, n in v['methods'].items()) or '—'} |")
    L += ["", "> Dữ liệu giả lập: mùa vụ hình sin, nhiễu log-normal 5–12%, không có ngừng máy, mở rộng nhà xưởng hay "
              "thay đổi sản phẩm. Dữ liệu thật biến động mạnh hơn nên cảnh báo thừa sẽ nhiều hơn; cần đo lại khi có "
              "dữ liệu nhiều tháng của nhà máy thật."]
    md = "\n".join(L) + "\n"
    out = ROOT / "eval" / "reports"
    stem = f"{datetime.now():%Y%m%d_%H%M}_m2_anomaly"
    (out / f"{stem}.md").write_text(md, encoding="utf-8")
    (out / f"{stem}.json").write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding="utf-8")
    print(md)
    print(f"Báo cáo: {out / (stem + '.md')}")


if __name__ == "__main__":
    main()
