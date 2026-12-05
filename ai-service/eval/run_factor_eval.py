"""Evaluate M1 catalog retrieval and reranking on labeled descriptions."""
import argparse
import hashlib
import json
import sys
from collections import Counter, defaultdict
from pathlib import Path

EVAL_DIR = Path(__file__).resolve().parent
sys.path.insert(0, str(EVAL_DIR.parent))

from app.config import settings
from app.schemas import ClassifyRequest
from app.services.factor_matching import CATALOG, CATALOG_FILE, FACTORS, match_factors


def read_samples(path: Path) -> list[dict]:
    return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]


def label_subset(samples: list[dict], limit: int | None) -> list[dict]:
    if limit is None:
        return samples
    groups = defaultdict(list)
    for sample in samples:
        groups[sample["expected_code"]].append(sample)
    balanced = [group[i] for i in range(max(map(len, groups.values()))) for group in groups.values() if i < len(group)]
    return balanced[:limit]


def rank(codes: list[str], code: str) -> int | None:
    return codes.index(code) + 1 if code in codes else None


def evaluate_sample(sample: dict) -> dict:
    request = ClassifyRequest(
        description=sample["description"], unit=sample.get("unit"),
        activity_type=sample.get("activity_type"),
    )
    match = match_factors(request)
    final_codes = [candidate.code for candidate in match.candidates]
    result = {
        **sample, "retrieved_codes": match.retrieved_codes, "ranked_codes": final_codes,
        "retrieval": match.retrieval, "reranker": match.reranker, "fallback_stages": match.fallback_stages,
        "needs_review": match.needs_review, "recommended_code": match.recommended_code, "reason": match.reason,
    }
    if "expected_code" in sample:
        expected = sample["expected_code"]
        initial_rank = rank(match.retrieved_codes, expected)
        final_rank = rank(final_codes, expected)
        result.update(
            in_initial_top5=initial_rank is not None, initial_rank=initial_rank, final_rank=final_rank,
            top1=final_rank == 1, top3=final_rank in (1, 2, 3),
            diagnosis="correct" if final_rank == 1 else "ranking" if initial_rank else "retrieval_miss",
        )
    else:
        result["ambiguous_ok"] = (
            match.needs_review and match.recommended_code is None
            and set(sample["expected_candidates"]).issubset(final_codes)
        )
    return result


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--mode", choices=["offline", "gemini"], default="offline")
    parser.add_argument("--limit", type=int, help="Giới hạn số nhãn rõ, lấy luân phiên các mã")
    parser.add_argument("--ambiguous-limit", type=int, help="Giới hạn số mẫu mơ hồ")
    parser.add_argument("--output", type=Path, default=Path("output/m1_eval.json"))
    args = parser.parse_args()
    if args.limit is not None and args.limit <= 0:
        parser.error("--limit phải lớn hơn 0")
    if args.ambiguous_limit is not None and args.ambiguous_limit < 0:
        parser.error("--ambiguous-limit phải từ 0 trở lên")
    if args.mode == "gemini" and (not settings.gemini_api_key or settings.mock_mode):
        parser.error("Chế độ Gemini cần GEMINI_API_KEY và MOCK_MODE=false")
    if args.mode == "offline":
        settings.mock_mode = True

    labels = label_subset(read_samples(EVAL_DIR / "m1_labels.jsonl"), args.limit)
    ambiguous = read_samples(EVAL_DIR / "m1_ambiguous.jsonl")[:args.ambiguous_limit]
    unknown = (
        {sample["expected_code"] for sample in labels}
        | {code for sample in ambiguous for code in sample["expected_candidates"]}
    ) - FACTORS.keys()
    if unknown:
        parser.error("Nhãn ngoài danh mục: " + ", ".join(sorted(unknown)))

    scored = [evaluate_sample(sample) for sample in labels]
    reviewed = [evaluate_sample(sample) for sample in ambiguous]
    summary = {
        "mode": args.mode, "catalog_version": CATALOG["version"],
        "catalog_sha256": hashlib.sha256(CATALOG_FILE.read_bytes()).hexdigest(),
        "embedding_model": settings.gemini_embedding_model if args.mode == "gemini" else None,
        "rerank_model": settings.gemini_model if args.mode == "gemini" else None,
        "labeled": len(scored), "label_status": dict(Counter(row["label_status"] for row in scored)),
        "top1": sum(row["top1"] for row in scored), "top3": sum(row["top3"] for row in scored),
        "retrieved_at_5": sum(row["in_initial_top5"] for row in scored),
        "ambiguous": len(reviewed), "ambiguous_ok": sum(row["ambiguous_ok"] for row in reviewed),
        "retrieval_methods": dict(Counter(row["retrieval"] for row in scored + reviewed)),
        "rerank_methods": dict(Counter(row["reranker"] for row in scored + reviewed)),
        "fallback_stages": dict(Counter(stage for row in scored + reviewed for stage in row["fallback_stages"])),
    }
    summary["top1_pct"] = round(100 * summary["top1"] / len(scored), 2)
    summary["top3_pct"] = round(100 * summary["top3"] / len(scored), 2)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(
        json.dumps({"summary": summary, "samples": scored, "ambiguous_samples": reviewed}, ensure_ascii=False, indent=2)
        + "\n", encoding="utf-8",
    )
    print(json.dumps(summary, ensure_ascii=True, indent=2))
    print(f"Report: {args.output}")


if __name__ == "__main__":
    main()
