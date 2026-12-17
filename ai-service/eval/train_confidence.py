"""A4 + A5: huấn luyện bộ phân loại "trường đúng hay sai", hiệu chỉnh xác suất, chọn ngưỡng tự duyệt.

    python eval/build_training_set.py      # A3: tạo eval/training/fields.jsonl
    python eval/train_confidence.py        # ghi app/confidence_model.json + eval/reports/<thời_điểm>_confidence.md

- A4: hồi quy logistic (L2) trên đặc trưng A1/A2. Đánh giá và hiệu chỉnh Platt trên dự đoán ngoài fold, chia fold
  theo nhóm (bố cục) để không chấm điểm trên chính bố cục đã học.
- A5: chọn ngưỡng trên xác suất ngoài fold bằng Learn-then-Test (Bonferroni trên lưới 10 mức tự duyệt): cận trên
  (1-delta) của tỷ lệ sai trong các trường tự duyệt <= alpha.
"""
import argparse
import json
import sys
import zlib
from collections import Counter
from datetime import datetime
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from app.services.confidence import (  # noqa: E402
    MODEL_PATH,
    ConfidenceModel,
    binom_upper,
    choose_threshold,
    fit_logistic,
    fit_platt,
    vectorize,
)

TRAINING = ROOT / "eval" / "training" / "fields.jsonl"
L2_GRID = [0.3, 1.0, 3.0, 10.0, 30.0]
MODEL_VERSION = "a5-v1"


def load(path: Path) -> list[dict]:
    return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]


def folds_by_group(groups: list[str], k: int) -> np.ndarray:
    """Gán fold theo nhóm, ổn định giữa các lần chạy (băm tên nhóm)."""
    names = sorted(set(groups))
    k = min(k, len(names))
    order = sorted(names, key=lambda g: zlib.crc32(g.encode()))
    fold_of = {g: i % k for i, g in enumerate(order)}
    return np.array([fold_of[g] for g in groups])


def standardize(X: np.ndarray) -> tuple[np.ndarray, np.ndarray]:
    mean = X.mean(axis=0)
    std = X.std(axis=0)
    std[std < 1e-9] = 1.0
    return mean, std


def train(X: np.ndarray, y: np.ndarray, l2: float) -> tuple[np.ndarray, np.ndarray, np.ndarray, float]:
    mean, std = standardize(X)
    w, b = fit_logistic((X - mean) / std, y, l2=l2)
    return mean, std, w, b


def oof_scores(X: np.ndarray, y: np.ndarray, folds: np.ndarray, l2: float) -> np.ndarray:
    scores = np.zeros(len(y))
    for f in np.unique(folds):
        tr, te = folds != f, folds == f
        mean, std, w, b = train(X[tr], y[tr], l2)
        scores[te] = ((X[te] - mean) / std) @ w + b
    return scores


def sigmoid(z: np.ndarray) -> np.ndarray:
    return 1 / (1 + np.exp(-np.clip(z, -30, 30)))


def auc(score: np.ndarray, y: np.ndarray) -> float | None:
    pos, neg = score[y == 1], score[y == 0]
    if not len(pos) or not len(neg):
        return None
    greater = (pos[:, None] > neg[None, :]).sum() + 0.5 * (pos[:, None] == neg[None, :]).sum()
    return float(greater / (len(pos) * len(neg)))


def log_loss(p: np.ndarray, y: np.ndarray) -> float:
    p = np.clip(p, 1e-6, 1 - 1e-6)
    return float(-(y * np.log(p) + (1 - y) * np.log(1 - p)).mean())


def reliability(p: np.ndarray, y: np.ndarray, bins: int = 10) -> tuple[float, list[dict]]:
    """ECE và bảng độ tin cậy theo khoảng xác suất (chia theo phân vị để mỗi khoảng có đủ mẫu)."""
    edges = np.unique(np.quantile(p, np.linspace(0, 1, bins + 1)))
    idx = np.clip(np.searchsorted(edges, p, side="right") - 1, 0, len(edges) - 2)
    table, ece = [], 0.0
    for i in range(len(edges) - 1):
        m = idx == i
        if m.any():
            table.append({"range": f"{edges[i]:.4f}–{edges[i + 1]:.4f}", "n": int(m.sum()),
                          "predicted": float(p[m].mean()), "observed": float(y[m].mean())})
            ece += m.sum() / len(p) * abs(p[m].mean() - y[m].mean())
    return float(ece), table


def num(x: float | None) -> str:
    return "—" if x is None else f"{x:.3f}"


def pct(x: float | None, digits: int = 1) -> str:
    return "—" if x is None else f"{x * 100:.{digits}f}%"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--data", default=str(TRAINING))
    ap.add_argument("--alpha", type=float, default=0.01, help="tỷ lệ sai tối đa trong các trường tự duyệt")
    ap.add_argument("--delta", type=float, default=0.05, help="xác suất bảo đảm bị vi phạm (độ tin cậy 1-delta)")
    ap.add_argument("--folds", type=int, default=5)
    ap.add_argument("--model-out", default=str(MODEL_PATH))
    ap.add_argument("--reports-dir", type=Path, default=ROOT / "eval" / "reports")
    ap.add_argument("--require-feedback", action="store_true")
    args = ap.parse_args()

    rows = load(Path(args.data))
    if args.require_feedback and not any(row["source"] == "feedback" for row in rows):
        ap.error("A3 cần ít nhất một phản hồi đã gắn nhãn.")
    if any(row.get("dataset") == "dataset_holdout2" for row in rows):
        ap.error("dataset_holdout2 được giữ riêng để nghiệm thu A7.")
    fields = sorted({r["field"] for r in rows})
    vecs = [vectorize(r["features"], r["document"], fields) for r in rows]
    names = list(vecs[0])
    X = np.array([[v[n] for n in names] for v in vecs])
    y = np.array([r["wrong"] for r in rows], dtype=float)
    groups = [r["group"] for r in rows]
    in_review = np.array([bool(r["features"].get("in_review")) for r in rows])
    if y.sum() < 2:
        sys.exit(f"Chỉ có {int(y.sum())} trường sai trong {len(rows)} dòng: chưa đủ để học. Cần thêm dữ liệu.")

    folds = folds_by_group(groups, args.folds)
    # A4: chọn mức phạt theo log loss ngoài fold (sau Platt), rồi huấn luyện lại trên toàn bộ
    trials = {}
    for l2 in L2_GRID:
        s = oof_scores(X, y, folds, l2)
        a, b = fit_platt(s, y)
        trials[l2] = (log_loss(sigmoid(a * s + b), y), s, (a, b))
    l2 = min(trials, key=lambda k: trials[k][0])
    _, oof, (pa, pb) = trials[l2]
    p_oof = sigmoid(pa * oof + pb)
    mean, std, w, b = train(X, y, l2)

    # A5: ngưỡng trên xác suất ngoài fold, chỉ xét trường không bị luật đưa vào review
    eligible = ~in_review
    a5 = choose_threshold(p_oof, y.astype(bool), eligible, args.alpha, args.delta)
    base_n, base_k = int(eligible.sum()), int((eligible & (y == 1)).sum())

    spec = {
        "version": MODEL_VERSION, "trained_at": datetime.now().isoformat(timespec="seconds"),
        "features": names, "fields": fields, "mean": mean.tolist(), "std": std.tolist(),
        "weights": w.tolist(), "bias": b, "platt": [pa, pb], "l2": l2,
        "threshold": a5["threshold"], "alpha": args.alpha, "delta": args.delta,
        "training": {"rows": len(rows), "wrong": int(y.sum()), "groups": len(set(groups)),
                     "sources": dict(Counter(r["source"] for r in rows)),
                     "runs": sorted({r["run"] for r in rows if r["source"] == "eval"})},
    }
    ConfidenceModel(spec)  # kiểm tra đọc lại được
    Path(args.model_out).write_text(json.dumps(spec, ensure_ascii=False, indent=1), encoding="utf-8")

    # --- báo cáo ---
    conf_only = np.array([1 - (r["features"].get("llm_confidence") if r["features"].get("llm_confidence")
                               is not None else 1.0) for r in rows])
    ece, table = reliability(p_oof, y)
    metrics = {"auc": auc(p_oof, y), "auc_llm_confidence_only": auc(conf_only, y),
               "auc_rules_only": auc(in_review.astype(float), y), "brier": float(((p_oof - y) ** 2).mean()),
               "log_loss": log_loss(p_oof, y), "log_loss_base_rate": log_loss(np.full(len(y), y.mean()), y),
               "ece": ece}
    top = sorted(zip(names, w), key=lambda t: -abs(t[1]))[:12]
    wrong_rows = [r for r, p in zip(rows, p_oof) if r["wrong"]]
    p_wrong = [float(p) for r, p in zip(rows, p_oof) if r["wrong"]]

    L = [f"# A4/A5: độ tin cậy từng trường và ngưỡng tự duyệt — {MODEL_VERSION}", "",
         f"- Thời điểm: {spec['trained_at']}  ",
         f"- Dữ liệu: {len(rows)} trường, **{int(y.sum())} trường sai** ({pct(y.mean(), 2)}), "
         f"{len(set(groups))} nhóm bố cục; nguồn {spec['training']['sources']}  ",
         f"- Lần chạy eval: {', '.join(spec['training']['runs'])}  ",
         f"- Mô hình: hồi quy logistic L2 (λ={l2}), hiệu chỉnh Platt; {len(set(folds.tolist()))} fold chia theo bố cục",
         "", "## A4: phân biệt trường đúng/sai (dự đoán ngoài fold)", "",
         "| Chỉ số | Giá trị |", "|---|---|",
         f"| AUC bộ phân loại | {num(metrics['auc'])} |",
         f"| AUC chỉ dùng độ tin cậy Gemini tự báo | {num(metrics['auc_llm_confidence_only'])} |",
         f"| AUC chỉ dùng luật hiện tại (trường bị gắn cờ) | {num(metrics['auc_rules_only'])} |",
         f"| Brier | {metrics['brier']:.4f} |",
         f"| Log loss (so với chỉ đoán tỷ lệ nền) | {metrics['log_loss']:.4f} ({metrics['log_loss_base_rate']:.4f}) |",
         f"| ECE (sai số hiệu chỉnh) | {metrics['ece']:.4f} |", "",
         "### Độ tin cậy theo khoảng xác suất", "", "| Khoảng p(sai) | Số trường | Dự đoán TB | Thực tế sai |",
         "|---|---|---|---|"]
    L += [f"| {t['range']} | {t['n']} | {pct(t['predicted'], 2)} | {pct(t['observed'], 2)} |" for t in table]
    L += ["", "### Các trường sai và xác suất mô hình gán (ngoài fold)", "",
          "| Chứng từ | Trường | Lỗi | p(sai) | Đã bị luật gắn cờ |", "|---|---|---|---|---|"]
    L += [f"| {r['file']} | {r['field']} | {r['status']} | {p:.3f} | {'✔' if r['features'].get('in_review') else ''} |"
          for r, p in sorted(zip(wrong_rows, p_wrong), key=lambda t: t[1])]
    L += ["", "### Hệ số lớn nhất (đã chuẩn hóa; dương = dễ sai)", "", "| Đặc trưng | Hệ số |", "|---|---|"]
    L += [f"| {n} | {v:+.3f} |" for n, v in top]

    L += ["", f"## A5: ngưỡng tự duyệt (α = {pct(args.alpha)}, độ tin cậy {pct(1 - args.delta, 0)})", ""]
    L += [f"Hiện tại (chỉ luật): {base_n} trường không bị gắn cờ, {base_k} trường sai lọt "
          f"→ tỷ lệ {pct(base_k / base_n if base_n else None, 2)}, cận trên {pct(binom_upper(base_k, base_n, args.delta), 2)}.", ""]
    if a5["threshold"] is None:
        L += [f"**Chưa chọn được ngưỡng**: với {a5['eligible']} trường đủ điều kiện, không ngưỡng nào đạt. "
              f"Cần tối thiểu {a5['min_samples_needed']} trường xanh không lỗi để khẳng định ≤ {pct(args.alpha)}. "
              "Mô hình vẫn được ghi nhưng không tự duyệt trường nào."]
    else:
        L += ["| Ngưỡng p(sai) | Trường tự duyệt | Tỷ lệ tự duyệt | Sai trong số tự duyệt | Cận trên tỷ lệ sai |",
              "|---|---|---|---|---|",
              f"| {a5['threshold']:.4f} | {a5['approved']}/{a5['eligible']} | {pct(a5['approve_rate'])} | "
              f"{a5['errors']} ({pct(a5['errors'] / a5['approved'], 2)}) | {pct(a5['upper_bound'], 2)} |"]
    order = np.argsort(p_oof[eligible])
    p_el, y_el = p_oof[eligible][order], y[eligible][order]
    L += ["", "### Đánh đổi tỷ lệ tự duyệt và tỷ lệ sai (để tham khảo, chưa phải bảo đảm)", "",
          "| Tự duyệt | Ngưỡng p(sai) | Số trường | Sai | Tỷ lệ sai | Cận trên 95% |", "|---|---|---|---|---|---|"]
    for share in (0.1, 0.25, 0.5, 0.75, 0.9, 1.0):
        n = max(1, int(round(share * len(p_el))))
        k = int(y_el[:n].sum())
        L.append(f"| {pct(share, 0)} | {p_el[n - 1]:.4f} | {n} | {k} | {pct(k / n, 2)} | "
                 f"{pct(binom_upper(k, n, args.delta), 2)} |")
    L += ["", "## Giới hạn", "",
          "- Dữ liệu là chứng từ **giả lập** cùng một bộ sinh; các trường cùng bố cục không độc lập. Bảo đảm ≤ α "
          "chỉ đúng khi chứng từ thật có cùng phân phối với dữ liệu hiệu chỉnh — cần hiệu chỉnh lại trên chứng từ "
          "thật (phản hồi kiểm toán viên, A3) trước khi tin con số này.",
          "- Ngưỡng chọn bằng Learn-then-Test, Bonferroni trên lưới 10 mức tự duyệt (10%…100%). Phương pháp này được "
          "chọn SAU khi thấy kiểm định theo dãy (từ chặt tới lỏng) không ra ngưỡng vì 2 lỗi ngày tháng rất tự tin nằm "
          "ở vùng p thấp nhất; vì đã nhìn dữ liệu trước khi chọn phương pháp, bảo đảm danh nghĩa 95% chỉ nên coi là "
          "tham khảo cho tới khi hiệu chỉnh lại trên dữ liệu mới.",
          "- Ngưỡng chọn trên dự đoán ngoài fold rồi áp cho mô hình huấn luyện trên toàn bộ dữ liệu (cross-conformal); "
          "Platt được khớp trên chính các dự đoán ngoài fold đó.",
          "- Ít trường sai nên hệ số và AUC dao động mạnh; xem bảng các trường sai ở trên thay vì chỉ nhìn AUC."]

    out = args.reports_dir
    out.mkdir(parents=True, exist_ok=True)
    stem = f"{datetime.now():%Y%m%d_%H%M}_confidence"
    (out / f"{stem}.md").write_text("\n".join(L) + "\n", encoding="utf-8")
    (out / f"{stem}.json").write_text(json.dumps({"metrics": metrics, "a5": a5, "reliability": table,
                                                   "model": {k: spec[k] for k in ("version", "l2", "threshold",
                                                                                   "training")}},
                                                  ensure_ascii=False, indent=2), encoding="utf-8")
    print("\n".join(L))
    print(f"\nMô hình: {args.model_out}\nBáo cáo: {out / (stem + '.md')}")
    if a5["threshold"] is None:
        print(f"Cảnh báo: chưa chọn được ngưỡng (cần ≥ {a5['min_samples_needed']} trường).", file=sys.stderr)


if __name__ == "__main__":
    main()
