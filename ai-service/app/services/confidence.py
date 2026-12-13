"""Xác suất một trường bị đọc sai (A4) và ngưỡng tự duyệt (A5).

Bộ phân loại là hồi quy logistic trên đặc trưng A1/A2 của từng trường, hiệu chỉnh xác suất bằng Platt trên dự đoán
ngoài fold. Mô hình lưu dạng JSON (hệ số, chuẩn hóa, tham số hiệu chỉnh, ngưỡng) để đọc lại được, không cần pickle
và không cần scikit-learn khi chạy. Huấn luyện: `eval/train_confidence.py`.

Quy tắc tự duyệt (trường "xanh"): trường không bị luật nào đưa vào review_fields và xác suất sai <= ngưỡng.
Ngưỡng chọn bằng conformal (Learn-then-Test) sao cho tỷ lệ sai trong các trường xanh <= alpha với độ tin cậy 1-delta.
"""
import json
import logging
import math
from functools import lru_cache
from pathlib import Path
from typing import Any, Optional

import numpy as np

log = logging.getLogger("ai.confidence")

MODEL_PATH = Path(__file__).resolve().parent.parent / "confidence_model.json"

RULES = ["arithmetic", "price_range", "series_year", "plausible_range", "unit_mismatch", "missing_required",
         "no_factor", "generic_factor", "missing_distance", "out_of_scope", "ambiguous_number"]
SHARPNESS_DEFAULT = 3000.0  # độ nét điển hình của ảnh sạch, dùng khi không đo được


def _num(v: Any, default: float = 0.0) -> float:
    return default if v is None else float(v)


def vectorize(field: dict, doc: dict, fields: list[str]) -> dict[str, float]:
    """Biến đặc trưng thô của một trường (FieldFeatures + DocumentFeatures dạng dict) thành vector số."""
    conf = field.get("llm_confidence")
    agree = field.get("agreement")
    flags = field.get("rule_flags") or []
    sharp = doc.get("sharpness")
    x = {
        "llm_unsure": 1 - _num(conf, 1.0), "llm_conf_missing": float(conf is None),
        "rule_flag_count": float(len(flags)), "in_review": float(bool(field.get("in_review"))),
        "present": float(bool(field.get("present"))), "required": float(bool(field.get("required"))),
        "has_fraction": float(bool(field.get("has_fraction"))),
        "unit_converted": float(bool(field.get("unit_converted"))),
        "trailing_zeros": _num(field.get("trailing_zeros")),
        "log_digits": math.log1p(_num(field.get("digit_count"))), "log_length": math.log1p(_num(field.get("length"))),
        "disagree": 1 - _num(agree, 1.0), "reread_missing": float(agree is None),
        "extra_values": max(_num(field.get("distinct_values"), 1.0) - 1, 0.0),
        "log_sharpness": math.log1p(_num(sharp, SHARPNESS_DEFAULT)), "sharpness_missing": float(sharp is None),
        "contrast": _num(doc.get("contrast"), 40.0) / 255, "brightness": _num(doc.get("brightness"), 240.0) / 255,
        "is_pdf": float(doc.get("mime_type") == "application/pdf"),
        "pdf_has_text": float(bool(doc.get("pdf_has_text"))),
        "doc_min_llm_unsure": 1 - _num(doc.get("min_llm_confidence"), 1.0),
        "doc_review_fields": _num(doc.get("review_field_count")), "doc_rule_flags": _num(doc.get("rule_flag_count")),
    }
    x.update({f"rule_{r}": float(r in flags) for r in RULES})
    x.update({f"field_{f}": float(field.get("field") == f) for f in fields})
    return x


# --- Huấn luyện (dùng trong eval/train_confidence.py) ---

def fit_logistic(X: np.ndarray, y: np.ndarray, l2: float = 1.0, iters: int = 50) -> tuple[np.ndarray, float]:
    """Hồi quy logistic có phạt L2 (không phạt hệ số chặn), giải bằng Newton. y = 1 là trường sai."""
    n, d = X.shape
    A = np.hstack([X, np.ones((n, 1))])
    w = np.zeros(d + 1)
    reg = np.full(d + 1, l2)
    reg[-1] = 1e-6
    for _ in range(iters):
        p = 1 / (1 + np.exp(-np.clip(A @ w, -30, 30)))
        grad = A.T @ (p - y) + reg * w
        H = (A * (p * (1 - p))[:, None]).T @ A + np.diag(reg)
        step = np.linalg.solve(H, grad)
        w -= step
        if np.abs(step).max() < 1e-8:
            break
    return w[:-1], float(w[-1])


def fit_platt(scores: np.ndarray, y: np.ndarray) -> tuple[float, float]:
    """Hiệu chỉnh Platt trên logit, có làm mượt nhãn (Platt 1999) để không bị quá tự tin khi ít lỗi."""
    pos, neg = y.sum(), len(y) - y.sum()
    target = np.where(y == 1, (pos + 1) / (pos + 2), 1 / (neg + 2))
    w, b = fit_logistic(scores[:, None], target, l2=1e-6)
    return float(w[0]), b


class ConfidenceModel:
    def __init__(self, spec: dict):
        self.spec = spec
        self.names: list[str] = spec["features"]
        self.fields: list[str] = spec["fields"]
        self.mean = np.array(spec["mean"])
        self.std = np.array(spec["std"])
        self.w = np.array(spec["weights"])
        self.b = spec["bias"]
        self.platt_a, self.platt_b = spec["platt"]
        self.threshold: Optional[float] = spec.get("threshold")

    def matrix(self, rows: list[dict[str, float]]) -> np.ndarray:
        X = np.array([[r[n] for n in self.names] for r in rows], dtype=float)
        return (X - self.mean) / self.std

    def raw_score(self, X: np.ndarray) -> np.ndarray:
        return X @ self.w + self.b

    def calibrate(self, scores: np.ndarray) -> np.ndarray:
        return 1 / (1 + np.exp(-np.clip(self.platt_a * scores + self.platt_b, -30, 30)))

    def error_probs(self, features: dict) -> dict[str, float]:
        """Xác suất sai của từng trường mô hình biết (các trường có đáp án trong dữ liệu huấn luyện)."""
        known = [f for f in features["fields"] if f["field"] in self.fields]
        if not known:
            return {}
        X = self.matrix([vectorize(f, features["document"], self.fields) for f in known])
        probs = self.calibrate(self.raw_score(X))
        return {f["field"]: round(float(p), 5) for f, p in zip(known, probs)}


def auto_approve(p_error: Optional[float], in_review: bool, threshold: Optional[float]) -> bool:
    return threshold is not None and p_error is not None and not in_review and p_error <= threshold


@lru_cache(maxsize=1)
def load_model(path: Path = MODEL_PATH) -> Optional[ConfidenceModel]:
    if not path.exists():
        return None
    try:
        return ConfidenceModel(json.loads(path.read_text(encoding="utf-8")))
    except (KeyError, ValueError) as e:
        log.error("Không đọc được mô hình độ tin cậy %s: %s", path, e)
        return None


def field_review(data: Any, reasons: dict[str, list[str]], features: Any = None,
                 fields: Optional[list[str]] = None) -> tuple[dict[str, dict], dict]:
    """A6: trạng thái từng trường cho màn hình nhập liệu.

    Chỉ xanh (AUTO_APPROVED) khi không có lý do nào cần xem và mô hình đã chấm p_error <= ngưỡng. Có lý do -> vàng
    (NEEDS_REVIEW, kèm mã lý do); mô hình chấm p_error cao hơn ngưỡng -> vàng với lý do `model_uncertain`; chưa chấm
    được (không có mô hình, chế độ mẫu, trường mô hình không học) -> NOT_SCORED, giao diện hiển thị như vàng.
    Trả kèm thông tin mô hình. Chỉ liệt kê trường có giá trị hoặc có lý do cần xem.
    """
    by_field = {f.field: f for f in (features.fields if features is not None else [])}
    model_version = getattr(features, "model_version", None) if features is not None else None
    model = load_model() if model_version else None
    status: dict[str, dict] = {}
    for name in fields or list(by_field):
        why = list(dict.fromkeys(reasons.get(name, [])))
        if getattr(data, name, None) is None and not why:
            continue
        f = by_field.get(name)
        p = None if f is None or f.p_error is None else round(float(f.p_error), 4)
        if why:
            status[name] = {"status": "NEEDS_REVIEW", "p_error": p, "reasons": why}
        elif f is not None and f.auto_approved:
            status[name] = {"status": "AUTO_APPROVED", "p_error": p, "reasons": []}
        elif p is None:
            status[name] = {"status": "NOT_SCORED", "p_error": None, "reasons": ["not_scored"]}
        else:
            status[name] = {"status": "NEEDS_REVIEW", "p_error": p, "reasons": ["model_uncertain"]}
    info = {"available": model is not None and model.threshold is not None, "model_version": model_version,
            "threshold": model.threshold if model else None,
            "target_error_rate": model.spec.get("alpha") if model else None}
    return status, info


def score_features(features: Any, model: Optional[ConfidenceModel] = None) -> None:
    """Điền p_error và auto_approved vào ExtractionFeatures (tại chỗ). Không có mô hình thì để None."""
    model = model or load_model()
    if model is None or features is None:
        return
    probs = model.error_probs(features.model_dump(mode="json"))
    for f in features.fields:
        f.p_error = probs.get(f.field)
        f.auto_approved = auto_approve(f.p_error, f.in_review, model.threshold) if f.p_error is not None else None
    features.model_version = model.spec.get("version")


# --- A5: chọn ngưỡng tự duyệt bằng conformal (Learn-then-Test, kiểm định theo dãy cố định) ---

def binom_upper(k: int, n: int, delta: float) -> float:
    """Cận trên Clopper-Pearson một phía mức 1-delta cho tỷ lệ lỗi khi thấy k lỗi trong n mẫu."""
    if n == 0:
        return 1.0
    if k >= n:
        return 1.0

    def cdf(p: float) -> float:  # P(X <= k), X ~ Bin(n, p)
        if p <= 0:
            return 1.0
        if p >= 1:
            return 0.0
        logs = [math.lgamma(n + 1) - math.lgamma(i + 1) - math.lgamma(n - i + 1) + i * math.log(p)
                + (n - i) * math.log1p(-p) for i in range(k + 1)]
        m = max(logs)
        return math.exp(m) * sum(math.exp(v - m) for v in logs)

    lo, hi = k / n, 1.0
    for _ in range(100):
        mid = (lo + hi) / 2
        if cdf(mid) > delta:
            lo = mid
        else:
            hi = mid
    return hi


APPROVE_SHARES = tuple(i / 10 for i in range(1, 11))  # lưới tỷ lệ tự duyệt cố định trước: 10%, 20%, ..., 100%


def choose_threshold(p_error: np.ndarray, wrong: np.ndarray, eligible: np.ndarray,
                     alpha: float = 0.01, delta: float = 0.05, shares: tuple = APPROVE_SHARES) -> dict:
    """Ngưỡng lớn nhất sao cho cận trên (1-delta) của tỷ lệ sai trong các trường được tự duyệt <= alpha.

    Learn-then-Test với hiệu chỉnh Bonferroni trên một lưới cố định: mỗi mức tự duyệt trong `shares` cho một ngưỡng
    (phân vị của p(sai), chỉ dựa vào điểm, không nhìn nhãn); kiểm định từng ngưỡng ở mức delta/len(shares) và chọn
    ngưỡng lớn nhất đạt. Bảo đảm: với xác suất >= 1-delta, mọi ngưỡng được chấp nhận đều có tỷ lệ sai <= alpha.
    Không dùng kiểm định theo dãy từ chặt tới lỏng vì một lỗi "rất tự tin" ở vùng p thấp làm dãy dừng ngay
    dù các ngưỡng lỏng hơn vẫn đạt. Giả định: dữ liệu hiệu chỉnh và chứng từ thật sau này hoán đổi được.
    """
    need = math.ceil(math.log(delta / len(shares)) / math.log(1 - alpha))  # 0 lỗi cần ít nhất chừng này trường
    scores = np.sort(p_error[eligible])
    best = None
    for share in shares:
        n_target = int(round(share * len(scores)))
        if n_target < need:
            continue
        t = float(scores[n_target - 1])
        approved = eligible & (p_error <= t)
        n, k = int(approved.sum()), int((approved & wrong).sum())
        upper = binom_upper(k, n, delta / len(shares))
        if upper <= alpha:
            best = {"threshold": t, "approved": n, "errors": k, "upper_bound": upper}
    total = int(eligible.sum())
    if best is None:
        return {"threshold": None, "approved": 0, "errors": 0, "upper_bound": None, "eligible": total,
                "min_samples_needed": need}
    return {**best, "eligible": total, "approve_rate": best["approved"] / total if total else 0.0}
