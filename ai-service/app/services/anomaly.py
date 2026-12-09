"""Phát hiện bất thường theo tháng (M2).

Bổ sung cho các kiểm tra xác định của backend (B4 điện/tấn theo định mức ngành, B6 thiếu tháng và trùng hẳn nhau):
ở đây so mỗi tháng với chính lịch sử của doanh nghiệp.

- SPIKE/DROP: tổng tháng của một chuỗi (vd. điện kWh) lệch xa trung vị các tháng khác (robust z theo MAD) và
  lệch đủ lớn về tỷ lệ. Lệch đúng 10x hoặc 1000x được gợi ý là thừa/thiếu số 0 hoặc nhầm đơn vị.
- INTENSITY: điện trên mỗi tấn sản phẩm của kỳ lệch xa các kỳ trước của chính doanh nghiệp.
- NEAR_DUPLICATE: hai chứng từ cùng loại, số lượng gần như bằng nhau, cách nhau vài ngày (B6 chỉ bắt trùng hẳn).
- RATIO_SHIFT: tỷ lệ điện / nguyên liệu (hoặc nhiên liệu) của tháng lệch xa lịch sử, kể cả khi từng chuỗi chưa
  vượt ngưỡng (điện tăng 40% trong khi nguyên liệu giảm 35%).
- UNUSUAL_MONTH: Isolation Forest học các tháng trước kỳ; tháng trong kỳ "lạ" hơn mọi tháng đã thấy (thường là
  tổ hợp bất thường, vd. điện tăng nhưng nguyên liệu giảm) mà từng chuỗi riêng lẻ chưa vượt ngưỡng.

Mọi kết quả chỉ là cảnh báo để người dùng xem lại, không chặn cấp hộ chiếu.
"""
import math
from collections import defaultdict
from datetime import date

import numpy as np

from app.schemas import Anomaly, AnomalyActivity, AnomalyRequest, AnomalyResponse

MIN_MONTHS = 6  # cần ít nhất chừng này tháng khác để có trung vị/MAD đáng tin
MIN_MONTHS_IFOREST = 12  # Isolation Forest học trên ít nhất 12 tháng trước kỳ
MIN_PERIODS = 3  # điện/tấn: cần ít nhất 3 kỳ khác có sản lượng
Z_THRESHOLD = 3.5  # ngưỡng robust z hay dùng (Iglewicz & Hoaglin)
RATIO_HIGH, RATIO_LOW = 1.5, 1 / 1.5  # và phải lệch ít nhất 50% để bỏ qua dao động mùa vụ nhỏ
SCALE_FLOOR = 0.03  # MAD quá nhỏ (dữ liệu đều đặn) thì lấy tối thiểu 3% trung vị làm thang đo
NEAR_DUP_DAYS = 10
NEAR_DUP_REL = 0.005
IFOREST_MARGIN = 1.0  # phải lạ hơn tháng lạ nhất lịch sử thêm 100% khoảng (trung vị - lạ nhất) điểm lịch sử
MAGNITUDES = [(10, "EXTRA_ZERO"), (0.1, "MISSING_ZERO"), (1000, "UNIT_1000"), (0.001, "UNIT_1000")]

LABELS = {
    "ELECTRICITY": ("điện", "electricity"), "STATIONARY_FUEL": ("nhiên liệu đốt tại chỗ", "stationary fuel"),
    "MOBILE_FUEL": ("nhiên liệu xe", "mobile fuel"), "PURCHASED_MATERIAL": ("nguyên liệu", "materials"),
    "UPSTREAM_TRANSPORT": ("vận chuyển đầu vào", "inbound freight"),
    "DOWNSTREAM_TRANSPORT": ("vận chuyển đầu ra", "outbound freight"), "PROCESS": ("phát thải quá trình", "process"),
    "WASTE": ("chất thải", "waste"),
}
HINTS = {
    "EXTRA_ZERO": ("gấp khoảng 10 lần: có thể thừa một số 0", "about 10x: possibly an extra zero"),
    "MISSING_ZERO": ("bằng khoảng 1/10: có thể thiếu một số 0", "about 1/10: possibly a missing zero"),
    "UNIT_1000": ("lệch khoảng 1000 lần: có thể nhầm đơn vị (vd. MWh và kWh)",
                  "about 1000x off: possibly a unit mix-up (e.g. MWh vs kWh)"),
}


def _month(d: str) -> str:
    return d[:7]


def _series(a: AnomalyActivity) -> str:
    return "/".join(p for p in (a.category, a.sub_category, a.unit) if p)


def _label(series: str) -> tuple[str, str]:
    category, *rest = series.split("/")
    vi, en = LABELS.get(category, (category.lower(), category.lower()))
    if len(rest) > 1:  # có loại con, vd. DIESEL
        vi, en = f"{vi} {rest[0].lower()}", f"{en} {rest[0].lower()}"
    return vi, en


def _unit(series: str) -> str:
    return series.split("/")[-1]


def _fmt(x: float) -> str:
    return f"{x:,.0f}" if abs(x) >= 100 else f"{x:,.2f}"


def robust_z(value: float, others: list[float]) -> tuple[float, float]:
    """(robust z, trung vị) của value so với các giá trị khác."""
    med = float(np.median(others))
    mad = float(np.median(np.abs(np.array(others) - med)))
    scale = max(1.4826 * mad, SCALE_FLOOR * abs(med), 1e-9)
    return (value - med) / scale, med


def magnitude_hint(ratio: float) -> str | None:
    if ratio <= 0:
        return None
    for k, name in MAGNITUDES:
        if abs(math.log10(ratio) - math.log10(k)) < math.log10(1.3):
            return name
    return None


def monthly_totals(activities: list[AnomalyActivity]) -> dict[str, dict[str, tuple[float, list[str]]]]:
    acc: dict[str, dict[str, list]] = defaultdict(lambda: defaultdict(lambda: [0.0, []]))
    for a in activities:
        cell = acc[_series(a)][_month(a.date)]
        cell[0] += a.quantity
        cell[1].append(a.id)
    return {s: {m: (v, ids) for m, (v, ids) in months.items()} for s, months in acc.items()}


def detect_spikes(totals: dict, period_months: set[str]) -> list[Anomaly]:
    found = []
    for series, months in totals.items():
        for month in sorted(m for m in months if m in period_months):
            value, ids = months[month]
            others = [v for m, (v, _) in months.items() if m != month]
            if len(others) < MIN_MONTHS:
                continue
            z, med = robust_z(value, others)
            ratio = value / med if med > 0 else math.inf
            if abs(z) < Z_THRESHOLD or RATIO_LOW < ratio < RATIO_HIGH:
                continue
            hint = magnitude_hint(ratio)
            vi, en = _label(series)
            unit = _unit(series)
            up = value > med
            extra_vi = f"; {HINTS[hint][0]}" if hint else ""
            extra_en = f"; {HINTS[hint][1]}" if hint else ""
            found.append(Anomaly(
                type="SPIKE" if up else "DROP", series=series, month=month, value=round(value, 3),
                baseline=round(med, 3), score=round(z, 2), hint=hint, activity_ids=ids,
                message=f"Lượng {vi} tháng {month} là {_fmt(value)} {unit}, {'cao' if up else 'thấp'} bất thường so "
                        f"với mức thường gặp {_fmt(med)} {unit}{extra_vi}. Kiểm tra lại chứng từ của tháng này.",
                message_en=f"{en.capitalize()} in {month} is {_fmt(value)} {unit}, unusually {'high' if up else 'low'} "
                           f"compared with the usual {_fmt(med)} {unit}{extra_en}. Review this month's documents.",
            ))
    return found


def detect_ratio_shifts(totals: dict, period_months: set[str], already: set[str]) -> list[Anomaly]:
    """Tỷ lệ điện / từng chuỗi khác (log) lệch xa lịch sử: điện tăng trong khi nguyên liệu giảm và ngược lại.

    Bắt được trường hợp mỗi chuỗi lệch vừa phải (dưới ngưỡng SPIKE) nhưng ngược chiều nhau.
    """
    base = next((s for s in totals if s.startswith("ELECTRICITY/") and _unit(s).lower() == "kwh"), None)
    if base is None:
        return []
    found = []
    for other, months in totals.items():
        if other == base:
            continue
        common = [m for m in months if m in totals[base] and months[m][0] > 0 and totals[base][m][0] > 0]
        ratios = {m: math.log(totals[base][m][0] / months[m][0]) for m in common}
        for month in sorted(m for m in ratios if m in period_months and m not in already):
            others = [r for m, r in ratios.items() if m != month]
            if len(others) < MIN_MONTHS:
                continue
            med = float(np.median(others))
            scale = max(1.4826 * float(np.median(np.abs(np.array(others) - med))), math.log(1 + SCALE_FLOOR))
            z = (ratios[month] - med) / scale
            change = math.exp(ratios[month] - med)
            if abs(z) < Z_THRESHOLD or RATIO_LOW < change < RATIO_HIGH:
                continue
            (bvi, ben), (ovi, oen) = _label(base), _label(other)
            up = change > 1
            found.append(Anomaly(
                type="RATIO_SHIFT", series=f"{base}÷{other}", month=month, value=round(change, 3), baseline=1.0,
                score=round(z, 2), activity_ids=totals[base][month][1] + months[month][1],
                message=f"Tháng {month}, tỷ lệ {bvi} so với {ovi} {'cao' if up else 'thấp'} gấp {max(change, 1 / change):.1f} "
                        f"lần mức thường gặp: một trong hai số liệu có thể sai. Kiểm tra chứng từ của tháng này.",
                message_en=f"In {month}, the ratio of {ben} to {oen} is {max(change, 1 / change):.1f}x "
                           f"{'above' if up else 'below'} usual: one of the two figures may be wrong. "
                           "Review this month's documents.",
            ))
            already = already | {month}
    return found


def _overlaps(start: str, end: str, p_start: str, p_end: str) -> bool:
    return start <= p_end and end >= p_start


def detect_intensity(req: AnomalyRequest) -> list[Anomaly]:
    """Điện trên mỗi tấn của các kỳ sản lượng nằm trong kỳ đang xét, so với các kỳ khác của chính doanh nghiệp."""
    elec = [a for a in req.activities if a.category == "ELECTRICITY" and a.unit.lower() == "kwh"]
    rows = []
    for p in req.production:
        if p.tonnes <= 0:
            continue
        acts = [a for a in elec if p.period_start <= a.date <= p.period_end]
        if acts:
            rows.append((p, sum(a.quantity for a in acts) / p.tonnes, [a.id for a in acts]))
    found = []
    for p, intensity, ids in rows:
        if not _overlaps(p.period_start, p.period_end, req.period_start, req.period_end):
            continue
        others = [i for q, i, _ in rows if q is not p and not _overlaps(q.period_start, q.period_end,
                                                                         req.period_start, req.period_end)]
        if len(others) < MIN_PERIODS:
            continue
        med = float(np.median(others))
        ratio = intensity / med
        if RATIO_LOW < ratio < RATIO_HIGH:
            continue
        hint = magnitude_hint(ratio)
        up = ratio > 1
        found.append(Anomaly(
            type="INTENSITY", series="ELECTRICITY/kWh per t", month=None, value=round(intensity, 2),
            baseline=round(med, 2), score=round(ratio, 2), hint=hint, activity_ids=ids,
            message=f"Điện trên mỗi tấn sản phẩm từ {p.period_start} đến {p.period_end} là {_fmt(intensity)} kWh/tấn, "
                    f"{'cao' if up else 'thấp'} hơn nhiều so với các kỳ trước ({_fmt(med)} kWh/tấn). "
                    "Kiểm tra hóa đơn điện và sản lượng.",
            message_en=f"Electricity per tonne from {p.period_start} to {p.period_end} is {_fmt(intensity)} kWh/t, "
                       f"much {'higher' if up else 'lower'} than in earlier periods ({_fmt(med)} kWh/t). "
                       "Check electricity bills and output.",
        ))
    return found


def detect_near_duplicates(req: AnomalyRequest) -> list[Anomaly]:
    """Hai chứng từ gần như giống nhau, và tháng đó có nhiều chứng từ loại này hơn thường lệ.

    Điều kiện thứ hai loại các trường hợp hợp lệ như hai đồng hồ điện có số gần nhau: tháng nào cũng có hai hóa đơn,
    còn nhập trùng thì thêm một chứng từ so với thường lệ.
    """
    by_series: dict[str, list[AnomalyActivity]] = defaultdict(list)
    for a in req.activities:
        by_series[_series(a)].append(a)
    found = []
    for series, acts in by_series.items():
        acts.sort(key=lambda a: a.date)
        per_month = defaultdict(int)
        for a in acts:
            per_month[_month(a.date)] += 1
        usual = float(np.median(list(per_month.values())))
        for i, a in enumerate(acts):
            for b in acts[i + 1:]:
                gap = (date.fromisoformat(b.date) - date.fromisoformat(a.date)).days
                if gap > NEAR_DUP_DAYS:
                    break
                if a.quantity <= 0 or b.quantity <= 0:
                    continue
                if gap == 0 and a.quantity == b.quantity:
                    continue  # trùng hẳn nhau: B6 đã bắt
                if abs(a.quantity - b.quantity) / max(a.quantity, b.quantity) > NEAR_DUP_REL:
                    continue
                if not (req.period_start <= a.date <= req.period_end or req.period_start <= b.date <= req.period_end):
                    continue
                if max(per_month[_month(a.date)], per_month[_month(b.date)]) <= usual:
                    continue
                vi, en = _label(series)
                unit = _unit(series)
                found.append(Anomaly(
                    type="NEAR_DUPLICATE", series=series, month=_month(b.date), value=b.quantity, baseline=a.quantity,
                    score=float(gap), activity_ids=[a.id, b.id],
                    message=f"Hai chứng từ {vi} ngày {a.date} và {b.date} có số lượng gần như bằng nhau "
                            f"({_fmt(a.quantity)} và {_fmt(b.quantity)} {unit}): có thể một chứng từ bị nhập hai lần.",
                    message_en=f"Two {en} entries on {a.date} and {b.date} have almost the same quantity "
                               f"({_fmt(a.quantity)} and {_fmt(b.quantity)} {unit}): one document may have been "
                               "entered twice.",
                ))
    return found


def detect_unusual_months(totals: dict, period_start: str, period_months: set[str],
                          already: set[str]) -> list[Anomaly]:
    """Isolation Forest học các tháng trước kỳ; báo tháng trong kỳ lạ hơn mọi tháng đã học."""
    from sklearn.ensemble import IsolationForest  # nạp chậm: chỉ cần khi đủ dữ liệu

    history_start = _month(period_start)
    series = [s for s, months in totals.items()
              if sum(m < history_start for m in months) >= MIN_MONTHS_IFOREST]
    if not series:
        return []
    months = sorted({m for s in series for m in totals[s]})
    hist = [m for m in months if m < history_start]
    target = [m for m in months if m in period_months]
    if len(hist) < MIN_MONTHS_IFOREST or not target:
        return []

    def row(m):
        return [math.log1p(totals[s][m][0]) if m in totals[s] else math.nan for s in series]

    X = np.array([row(m) for m in months])
    med = np.nanmedian(X[[months.index(m) for m in hist]], axis=0)
    X = np.where(np.isnan(X), med, X)
    # tỷ lệ giữa các chuỗi (log) so với chuỗi đầu: điện tăng mà nguyên liệu giảm lộ ra ở đây dù từng chuỗi chưa lệch nhiều
    F = np.hstack([X, X[:, 1:] - X[:, :1]]) if len(series) > 1 else X
    H = F[[months.index(m) for m in hist]]
    model = IsolationForest(n_estimators=300, random_state=0).fit(H)
    hist_scores = model.score_samples(H)
    # tháng trong kỳ phải lạ hơn hẳn tháng lạ nhất lịch sử (có 12 tháng để so, nếu chỉ cần "lạ hơn" thì ngẫu nhiên
    # cũng hay vượt)
    floor = hist_scores.min() - IFOREST_MARGIN * (np.median(hist_scores) - hist_scores.min())
    found = []
    for m in target:
        if m in already:
            continue
        x = X[months.index(m)]
        score = float(model.score_samples(F[months.index(m)][None, :])[0])
        if score >= floor:
            continue
        deltas = sorted(((x[j] - med[j], s) for j, s in enumerate(series)), key=lambda t: -abs(t[0]))[:2]
        parts_vi = [f"{_label(s)[0]} {'tăng' if d > 0 else 'giảm'} {abs(math.expm1(d)) * 100:.0f}%" for d, s in deltas]
        parts_en = [f"{_label(s)[1]} {'up' if d > 0 else 'down'} {abs(math.expm1(d)) * 100:.0f}%" for d, s in deltas]
        ids = [i for s in series if m in totals[s] for i in totals[s][m][1]]
        found.append(Anomaly(
            type="UNUSUAL_MONTH", series="+".join(series), month=m, score=round(score, 3), activity_ids=ids,
            message=f"Tháng {m} có tổ hợp số liệu khác hẳn các tháng trước ({', '.join(parts_vi)} so với trung vị). "
                    "Xác nhận số liệu tháng này.",
            message_en=f"{m} has an unusual combination of figures compared with earlier months "
                       f"({', '.join(parts_en)} vs median). Confirm this month's data.",
        ))
    return found


def _months_between(start: str, end: str) -> set[str]:
    y, m = int(start[:4]), int(start[5:7])
    out = set()
    while f"{y:04d}-{m:02d}" <= end[:7]:
        out.add(f"{y:04d}-{m:02d}")
        y, m = (y + 1, 1) if m == 12 else (y, m + 1)
    return out


def detect(req: AnomalyRequest) -> AnomalyResponse:
    acts = [a for a in req.activities if a.quantity is not None and a.quantity >= 0]
    req = req.model_copy(update={"activities": acts})
    totals = monthly_totals(acts)
    period_months = _months_between(req.period_start, req.period_end)
    history_start = _month(req.period_start)
    longest = max((len(months) for months in totals.values()), default=0)
    longest_history = max((sum(m < history_start for m in months) for months in totals.values()), default=0)
    outside = [p for p in req.production
               if not _overlaps(p.period_start, p.period_end, req.period_start, req.period_end)]

    # phương pháp nào chạy được với lượng dữ liệu hiện có (để giao diện nói rõ vì sao chưa có cảnh báo)
    methods = ["near_duplicate"]
    if longest > MIN_MONTHS:
        methods += ["robust_z", "ratio_shift"]
    if len(outside) >= MIN_PERIODS:
        methods.append("intensity_history")
    if longest_history >= MIN_MONTHS_IFOREST:
        methods.append("isolation_forest")

    spikes = detect_spikes(totals, period_months)
    flagged_months = {a.month for a in spikes if a.month}
    ratio = detect_ratio_shifts(totals, period_months, flagged_months)
    flagged_months |= {a.month for a in ratio}
    unusual = detect_unusual_months(totals, req.period_start, period_months, flagged_months)
    intensity = detect_intensity(req)
    near = detect_near_duplicates(req)

    all_months = {m for months in totals.values() for m in months}
    return AnomalyResponse(anomalies=spikes + ratio + intensity + near + unusual, months_analyzed=len(all_months),
                           series_analyzed=len(totals), methods=methods)
