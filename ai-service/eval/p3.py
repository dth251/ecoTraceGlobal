"""Lập và chấm nhãn P3 trên chứng từ thật đã che thông tin."""

import argparse
import hashlib
import json
import logging
import math
import re
import sys
from collections import Counter
from datetime import date, datetime, timezone
from pathlib import Path
from tempfile import NamedTemporaryFile

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT))

from app.cache import PROMPT_VERSION  # noqa: E402
from app.config import settings  # noqa: E402
from app.factors import FACTOR_SCOPE, activity_value_of_code  # noqa: E402
from app.schemas import ActivityType, TransportMode  # noqa: E402
from app.services.extraction import ALLOWED_MIME, extract_invoice  # noqa: E402
from run_eval import MIME  # noqa: E402
from scoring import CRITICAL, NUMERIC, SCORED_FIELDS, SKIP, field_status  # noqa: E402

KINDS = tuple(kind.value for kind in ActivityType)
SCOPES = {"ELECTRICITY": 2, "FUEL": 1, "MATERIAL": 3, "FREIGHT": 3, "OTHER": None}
QUALITY = {"unreadable", "blur", "glare", "skew", "clean"}
REASONS = ("REDACTED", "ILLEGIBLE", "AMBIGUOUS")
STATUSES = ("correct", "wrong", "missed", "both_null", "hallucinated")
FILE_NAME = re.compile(r"P3-[0-9]{4}\.(?i:pdf|png|jpe?g|webp)")
TAG = re.compile(r"[A-Za-z0-9_-]+")


class P3Error(ValueError):
    pass


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise P3Error("Nhãn JSON có khóa trùng.")
        result[key] = value
    return result


def reject_json_constant(_value):
    raise P3Error("labels.json chỉ chấp nhận số hữu hạn.")


def document_bytes(path: Path) -> bytes:
    mime = MIME[path.suffix.lower()]
    max_bytes = settings.max_file_mb * 1024 * 1024
    with path.open("rb") as stream:
        content = stream.read(max_bytes + 1)
    if len(content) > max_bytes:
        raise P3Error(f"{path.name} vượt giới hạn {settings.max_file_mb} MB.")
    signatures = {
        "application/pdf": b"%PDF-" in content[:1024],
        "image/png": content.startswith(b"\x89PNG\r\n\x1a\n"),
        "image/jpeg": content.startswith(b"\xff\xd8\xff"),
        "image/webp": content.startswith(b"RIFF") and content[8:12] == b"WEBP",
    }
    if mime not in ALLOWED_MIME or not signatures.get(mime):
        raise P3Error(f"{path.name} có nội dung sai định dạng.")
    return content


def scan(dataset: Path) -> dict[str, str]:
    files = {}
    by_hash = {}
    ids = set()
    for path in sorted(dataset.iterdir()):
        if not path.resolve().is_relative_to(dataset):
            raise P3Error("Dataset chứa liên kết ra ngoài thư mục.")
        if path.is_dir() or path.name == "labels.json" or path.match(".p3-labels-*.tmp"):
            continue
        if not FILE_NAME.fullmatch(path.name) or not path.is_file():
            raise P3Error("Tệp dữ liệu phải có tên trung tính P3-0001 và phần mở rộng được hỗ trợ.")
        if path.stem in ids:
            raise P3Error(f"Mã chứng từ trùng: {path.stem}.")
        digest = hashlib.sha256(document_bytes(path)).hexdigest()
        if digest in by_hash:
            raise P3Error(f"Tệp trùng nội dung: {by_hash[digest]} và {path.name}.")
        files[path.name] = digest
        by_hash[digest] = path.name
        ids.add(path.stem)
    return files


def read_labels(path: Path, initializing: bool) -> list:
    if initializing and not path.exists():
        return []
    if not path.is_file() or path.is_symlink():
        raise P3Error("Cần có labels.json dạng tệp thông thường trong dataset.")
    try:
        labels = json.loads(path.read_text(encoding="utf-8-sig"), object_pairs_hook=unique_object,
                            parse_constant=reject_json_constant)
    except (UnicodeError, json.JSONDecodeError) as exc:
        raise P3Error("labels.json phải chứa JSON hợp lệ, mã hóa UTF-8.") from exc
    if not isinstance(labels, list):
        raise P3Error("labels.json phải là một danh sách.")
    return labels


def valid_date(value: str) -> bool:
    try:
        return date.fromisoformat(value).isoformat() == value
    except ValueError:
        return False


def finite_number(value) -> bool:
    try:
        return type(value) in (int, float) and math.isfinite(value)
    except OverflowError:
        return False


def validate_verified(label: dict) -> None:
    name = label["file"]
    doc_type, values = label.get("doc_type"), label.get("expected")
    if not isinstance(doc_type, str) or doc_type not in KINDS:
        raise P3Error(f"{name} thiếu loại chứng từ hợp lệ.")
    reviewer = label.get("reviewer")
    if not isinstance(reviewer, str) or not reviewer.strip():
        raise P3Error(f"{name} thiếu mã người duyệt.")
    degradation = label.get("degradation")
    if (label.get("layout") != f"real_{doc_type.lower()}"
            or not isinstance(degradation, str) or degradation not in QUALITY):
        raise P3Error(f"{name} có layout hoặc degradation sai.")
    if not isinstance(values, dict) or set(SCORED_FIELDS).difference(values):
        raise P3Error(f"{name} thiếu trường expected.")
    if values["activity_type"] != doc_type:
        raise P3Error(f"{name} có activity_type khác doc_type.")
    if label.get("keywords") != {} or label.get("expected_review") != []:
        raise P3Error(f"{name} cần keywords rỗng và expected_review rỗng.")

    for field in SCORED_FIELDS:
        value = values[field]
        if value is None:
            continue
        if field == "scope":
            valid = type(value) is int and value == SCOPES[doc_type]
        elif field in NUMERIC:
            valid = finite_number(value)
        else:
            valid = isinstance(value, str) and bool(value.strip())
        if not valid:
            raise P3Error(f"{name} có giá trị không hợp lệ cho {field}.")
    if values["invoice_date"] is not None and not valid_date(values["invoice_date"]):
        raise P3Error(f"{name} cần invoice_date hợp lệ dạng YYYY-MM-DD.")
    if values["transport_mode"] is not None and values["transport_mode"] not in {m.value for m in TransportMode}:
        raise P3Error(f"{name} có transport_mode ngoài danh mục.")
    code = values["factor_code"]
    if code is not None and (code not in FACTOR_SCOPE or activity_value_of_code(code) != doc_type):
        raise P3Error(f"{name} có factor_code sai mã nhóm hoặc sai loại.")
    exclusions = label.get("excluded_fields")
    if not isinstance(exclusions, dict):
        raise P3Error(f"{name} cần excluded_fields dạng object.")
    for field, reason in exclusions.items():
        if field not in SCORED_FIELDS or reason not in REASONS or values[field] is not None:
            raise P3Error(f"{name} có khai báo loại trường không hợp lệ.")


def draft(name: str, digest: str) -> dict:
    return {
        "file": name,
        "sha256": digest,
        "doc_type": None,
        "layout": None,
        "degradation": None,
        "review_status": "DRAFT",
        "reviewer": None,
        "expected": dict.fromkeys(SCORED_FIELDS),
        "excluded_fields": {},
        "expected_review": [],
        "keywords": {},
    }


def write_labels(path: Path, labels: list) -> None:
    temporary = None
    try:
        with NamedTemporaryFile(mode="w", dir=path.parent, prefix=".p3-labels-", suffix=".tmp",
                                delete=False, encoding="utf-8") as stream:
            temporary = Path(stream.name)
            json.dump(labels, stream, ensure_ascii=False, indent=2, allow_nan=False)
            stream.write("\n")
        temporary.replace(path)
    finally:
        if temporary:
            temporary.unlink(missing_ok=True)


def validate_dataset(dataset: Path, *, initializing: bool = False) -> list[dict]:
    dataset = dataset.resolve()
    path = dataset / "labels.json"
    labels = read_labels(path, initializing)
    files = scan(dataset)
    seen = set()
    for label in labels:
        name = label.get("file") if isinstance(label, dict) else None
        if not isinstance(name, str) or not FILE_NAME.fullmatch(name):
            raise P3Error("Bản ghi chứa tên tệp không hợp lệ.")
        if name in seen or name not in files:
            raise P3Error(f"{name} có nhãn trùng hoặc không tìm thấy tệp.")
        if label.get("sha256") != files[name]:
            raise P3Error(f"SHA-256 đã đổi cho tệp {name}. Kiểm tra lại bản chứng từ và nhãn.")
        status = label.get("review_status")
        if status not in ("DRAFT", "VERIFIED"):
            raise P3Error(f"{name} cần review_status là DRAFT hoặc VERIFIED.")
        if status == "VERIFIED":
            validate_verified(label)
        seen.add(name)
    missing = sorted(files.keys() - seen)
    if initializing:
        labels.extend(draft(name, files[name]) for name in missing)
        if missing or not path.exists():
            write_labels(path, labels)
    elif missing:
        raise P3Error(f"{missing[0]} chưa có nhãn. Hãy chạy init.")
    return labels


def score_one(label: dict, prediction: dict | None) -> dict:
    kind = label["doc_type"]
    excluded = label["excluded_fields"]
    fields = {}
    for field in SCORED_FIELDS:
        if field in SKIP.get(kind, ()) or field in excluded:
            continue
        expected = label["expected"][field]
        if prediction is None and expected is None:
            continue
        predicted = prediction.get(field) if prediction is not None else None
        fields[field] = {
            "expected": expected,
            "predicted": predicted,
            "status": field_status(field, expected, predicted),
        }
    critical = set(CRITICAL[kind]).difference(SKIP.get(kind, ()), excluded)
    critical_ok = None
    if critical:
        critical_ok = prediction is not None and all(
            fields[field]["status"] in ("correct", "both_null") for field in critical
        )
    return {
        "file": label["file"],
        "doc_type": kind,
        "degradation": label["degradation"],
        "status": "CALL_ERROR" if prediction is None else "OK",
        "critical_ok": critical_ok,
        "excluded_fields": excluded,
        "fields": fields,
    }


def rate(numerator: int, denominator: int) -> dict:
    return {
        "numerator": numerator,
        "denominator": denominator,
        "percent": numerator / denominator * 100 if denominator else None,
    }


def aggregate_scores(documents: list[dict]) -> dict:
    scored = {field: Counter() for field in SCORED_FIELDS}
    excluded = Counter()
    for document in documents:
        excluded.update(document["excluded_fields"].values())
        for field, result in document["fields"].items():
            scored[field][result["status"]] += 1

    def metrics(count):
        return {
            **{status: count[status] for status in STATUSES},
            "accuracy": rate(count["correct"], count["correct"] + count["wrong"] + count["missed"]),
            "hallucination_rate": rate(count["hallucinated"], count["both_null"] + count["hallucinated"]),
        }

    overall = sum(scored.values(), Counter())
    call_errors = sum(document["status"] == "CALL_ERROR" for document in documents)
    without_critical = sum(document["critical_ok"] is None for document in documents)
    return {
        "attempted": len(documents),
        "successful": len(documents) - call_errors,
        "call_errors": call_errors,
        "excluded_fields": {reason: excluded[reason] for reason in REASONS},
        "without_critical_fields": without_critical,
        "document_accuracy": rate(
            sum(document["critical_ok"] is True for document in documents), len(documents) - without_critical
        ),
        "field_metrics": metrics(overall),
        "per_field": {field: metrics(count) for field, count in scored.items()},
    }


def fmt(value: dict) -> str:
    fraction = f'{value["numerator"]}/{value["denominator"]}'
    percent = value["percent"]
    return f"{fraction} ({percent:.1f}%)" if percent is not None else f"{fraction} (không đủ dữ liệu)"


def write_report(out: Path, tag: str, labels: list[dict], documents: list[dict]) -> int:
    timestamp = datetime.now(timezone.utc)
    directory = out / f"{timestamp:%Y%m%dT%H%M%S_%fZ}_{tag}"
    directory.mkdir(parents=True)
    verified = [label for label in labels if label["review_status"] == "VERIFIED"]
    data = {
        "source": "REAL_REDACTED",
        "time_utc": timestamp.isoformat(),
        "model": settings.gemini_model,
        "prompt_version": PROMPT_VERSION,
        "cache_enabled": False,
        "received": len(labels),
        "verified": len(verified),
        "draft": len(labels) - len(verified),
    }
    overall = aggregate_scores(documents)
    by_type = {
        kind: {
            "received": sum(label.get("doc_type") == kind for label in labels),
            "verified": sum(label["doc_type"] == kind for label in verified),
            **aggregate_scores([document for document in documents if document["doc_type"] == kind]),
        }
        for kind in KINDS
    }
    fields = overall["field_metrics"]
    lines = [
        f"# Báo cáo P3 · {tag}", "",
        f"- Thời điểm UTC {data['time_utc']}",
        f"- Nguồn REAL_REDACTED · Model {data['model']} · Prompt {PROMPT_VERSION} · Cache tắt",
        f"- Đã nhận {data['received']} · Đã duyệt {data['verified']} · Chờ duyệt {data['draft']}",
        f"- Đã thử {overall['attempted']} · Thành công {overall['successful']} · Lỗi API {overall['call_errors']}",
        f"- Chứng từ thật đã chấm {overall['successful']}/30 tối thiểu",
        f"- Chứng từ đúng {fmt(overall['document_accuracy'])} · Không có trường quan trọng {overall['without_critical_fields']}",
        f"- Trường đúng {fmt(fields['accuracy'])} · Tự điền {fmt(fields['hallucination_rate'])}",
        "- Trường bị loại " + ", ".join(f"{reason}={n}" for reason, n in overall["excluded_fields"].items()),
        "", "| Loại | Đã nhận | Đã duyệt | Đã thử | Thành công | Lỗi API |",
        "|---|---:|---:|---:|---:|---:|",
    ]
    for kind, counts in by_type.items():
        lines.append(f"| {kind} | {counts['received']} | {counts['verified']} | {counts['attempted']} "
                     f"| {counts['successful']} | {counts['call_errors']} |")
    unclassified = len(labels) - sum(counts["received"] for counts in by_type.values())
    if unclassified:
        lines.append(f"| Chưa xác định | {unclassified} | 0 | 0 | 0 | 0 |")
    lines += ["", "| Trường | Độ đúng | Tỷ lệ tự điền |", "|---|---|---|"]
    for field, counts in overall["per_field"].items():
        lines.append(f"| {field} | {fmt(counts['accuracy'])} | {fmt(counts['hallucination_rate'])} |")
    (directory / "summary.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    report = {"meta": data, "overall": overall, "by_type": by_type, "documents": documents}
    (directory / "details.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"Báo cáo P3: {directory / 'summary.md'}")
    return int(overall["call_errors"] > 0)


def score_dataset(dataset: Path, out: Path, tag: str, limit: int | None) -> int:
    labels = validate_dataset(dataset)
    verified = sorted((label for label in labels if label["review_status"] == "VERIFIED"),
                      key=lambda label: label["file"])[:limit]
    if not verified:
        raise P3Error("Chưa có nhãn VERIFIED để chấm P3.")
    if settings.mock_mode or not settings.gemini_api_key.strip():
        raise P3Error("P3 cần GEMINI_API_KEY và MOCK_MODE=false.")
    documents = []
    cache_was_enabled = settings.cache_enabled
    gemini_log = logging.getLogger("ai.gemini")
    log_was_disabled = gemini_log.disabled
    settings.cache_enabled = False
    gemini_log.disabled = True
    try:
        for label in verified:
            path = dataset / label["file"]
            payload = document_bytes(path)
            if hashlib.sha256(payload).hexdigest() != label["sha256"]:
                raise P3Error(f"{path.name} đã thay đổi sau khi kiểm tra nhãn.")
            try:
                result = extract_invoice(payload, MIME[path.suffix.lower()])
            except Exception:
                print(f"{path.name}: CALL_ERROR", file=sys.stderr)
                documents.append(score_one(label, None))
                continue
            if result.mock:
                raise P3Error("Cấu hình sai: luồng trích xuất trả về MOCK.")
            documents.append(score_one(label, result.data.model_dump(mode="json")))
    finally:
        settings.cache_enabled = cache_was_enabled
        gemini_log.disabled = log_was_disabled
    return write_report(out, tag, labels, documents)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    subcommands = parser.add_subparsers(dest="command", required=True)
    for name in ("init", "validate", "acceptance", "score"):
        command = subcommands.add_parser(name)
        command.add_argument("--dataset", type=Path, required=True)
    command.add_argument("--out", type=Path, required=True)
    command.add_argument("--tag", required=True)
    command.add_argument("--limit", type=int)
    args = parser.parse_args(argv)
    try:
        if args.command == "score":
            if not TAG.fullmatch(args.tag):
                raise P3Error("Tag chỉ gồm chữ, số, gạch ngang hoặc gạch dưới.")
            if args.limit is not None and args.limit < 1:
                raise P3Error("--limit phải là số nguyên dương.")
            return score_dataset(args.dataset, args.out, args.tag, args.limit)
        labels = validate_dataset(args.dataset, initializing=args.command == "init")
        verified = sum(label["review_status"] == "VERIFIED" for label in labels)
        print(f"P3 · Nhận {len(labels)} · Đã duyệt {verified} · Chờ duyệt {len(labels) - verified}")
        if args.command == "acceptance" and not (30 <= verified == len(labels) <= 50):
            raise P3Error("Cần 30–50 chứng từ khác nhau và tất cả nhãn đã duyệt.")
        return 0
    except P3Error as exc:
        print(str(exc), file=sys.stderr)
    except (OSError, ValueError):
        print("P3 không đọc hoặc ghi được dữ liệu theo cấu hình.", file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.stderr.reconfigure(encoding="utf-8")
    raise SystemExit(main())
