"""P3 được kiểm thử cục bộ, không chuyển chứng từ tới dịch vụ bên ngoài."""

import json
import sys
from pathlib import Path
from unittest.mock import Mock

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "eval"))

import p3  # noqa: E402
from app.schemas import ExtractedInvoice, ExtractionResponse  # noqa: E402

PNG_PREFIX = b"\x89PNG\r\n\x1a\n"


def fixture_dataset(tmp_path, count=1):
    dataset = tmp_path / "dataset"
    dataset.mkdir()
    for index in range(1, count + 1):
        (dataset / f"P3-{index:04}.png").write_bytes(PNG_PREFIX + bytes([index]))
    return dataset, p3.validate_dataset(dataset, initializing=True)


def verify(label):
    label.update(doc_type="MATERIAL", layout="real_material", degradation="clean",
                 review_status="VERIFIED", reviewer="HOANG")
    label["expected"].update(activity_type="MATERIAL", scope=3, factor_code="MAT_COTTON",
                             invoice_date="2026-12-14", quantity=1250, unit="kg",
                             amount=50000000, currency="VND")
    label["excluded_fields"] = {"supplier": "REDACTED", "origin": "ILLEGIBLE", "destination": "AMBIGUOUS"}
    return label


def write(dataset, labels):
    (dataset / "labels.json").write_text(json.dumps(labels), encoding="utf-8")


def test_acceptance_requires_complete_batch(tmp_path):
    dataset, labels = fixture_dataset(tmp_path, count=30)
    args = ["acceptance", "--dataset", str(dataset)]
    assert p3.main(args) == 2
    for label in labels:
        verify(label)
    write(dataset, labels)
    assert p3.main(args) == 0
    (dataset / labels.pop()["file"]).unlink()
    write(dataset, labels)
    assert p3.main(args) == 2


def invoke_score(dataset, out, *extra):
    return p3.main(["score", "--dataset", str(dataset), "--out", str(out), "--tag", "p3", *extra])


def test_init_preserves_edits_and_detects_changed_or_duplicate_files(tmp_path):
    dataset, labels = fixture_dataset(tmp_path)
    labels[0]["degradation"] = "blur"
    write(dataset, labels)
    assert p3.validate_dataset(dataset, initializing=True) == labels
    (dataset / "P3-0002.png").write_bytes(PNG_PREFIX + b"\x02")
    assert p3.validate_dataset(dataset, initializing=True)[0] == labels[0]
    before = (dataset / "labels.json").read_bytes()
    (dataset / "P3-0002.png").write_bytes(PNG_PREFIX + b"\x01")
    with pytest.raises(p3.P3Error, match="P3-0001.png.*P3-0002.png"):
        p3.validate_dataset(dataset, initializing=True)
    (dataset / "P3-0002.png").write_bytes(PNG_PREFIX + b"\x03")
    with pytest.raises(p3.P3Error, match="SHA-256.*P3-0002.png"):
        p3.validate_dataset(dataset, initializing=True)
    assert (dataset / "labels.json").read_bytes() == before


@pytest.mark.parametrize(
    ("invalid", "message"),
    [
        (lambda lb: lb.update(reviewer=None), "người duyệt"),
        (lambda lb: lb["expected"].pop("quantity"), "thiếu trường"),
        (lambda lb: lb["expected"].update(invoice_date="2025-02-29"), "YYYY-MM-DD"),
        (lambda lb: lb["expected"].update(amount=True), "amount"),
        (lambda lb: lb["expected"].update(factor_code="FUEL_DIESEL"), "factor_code"),
        (lambda lb: lb["expected"].update(supplier="đã che"), "loại trường"),
        (lambda lb: lb.update(file="../P3-0001.png"), "tên tệp"),
    ],
)
def test_rejects_invalid_verified_labels(tmp_path, invalid, message):
    dataset, labels = fixture_dataset(tmp_path)
    invalid(verify(labels[0]))
    write(dataset, labels)
    with pytest.raises(p3.P3Error, match=message):
        p3.validate_dataset(dataset)


def test_validates_mime_size_and_missing_file(tmp_path, monkeypatch):
    dataset, _ = fixture_dataset(tmp_path)
    path = dataset / "P3-0001.png"
    path.unlink()
    with pytest.raises(p3.P3Error, match="không tìm thấy"):
        p3.validate_dataset(dataset)
    path.write_bytes(b"%PDF-")
    with pytest.raises(p3.P3Error, match="sai định dạng"):
        p3.validate_dataset(dataset)
    path.write_bytes(PNG_PREFIX)
    monkeypatch.setattr(p3.settings, "max_file_mb", 0)
    with pytest.raises(p3.P3Error, match="vượt giới hạn"):
        p3.validate_dataset(dataset)


def test_metrics_exclusions_and_api_failure(tmp_path, monkeypatch, capsys):
    dataset, labels = fixture_dataset(tmp_path, 3)
    first = verify(labels[0])
    verify(labels[1])
    write(dataset, list(reversed(labels)))
    pred = ExtractedInvoice(**{**first["expected"], "supplier": "tên do mô hình đoán", "quantity": 1.25,
                              "amount": None, "distance_km": 50})
    calls = []

    def extract(payload, mime):
        assert not p3.settings.cache_enabled
        calls.append((payload, mime))
        if payload.endswith(b"\x02"):
            raise RuntimeError("private key or raw server body")
        return ExtractionResponse(data=pred)

    monkeypatch.setattr(p3, "extract_invoice", extract)
    monkeypatch.setattr(p3.settings, "mock_mode", False)
    monkeypatch.setattr(p3.settings, "gemini_api_key", "unused-test-value")
    monkeypatch.setattr(p3.settings, "cache_enabled", True)
    out = tmp_path / "reports"
    assert invoke_score(dataset, out) == 1
    assert calls == [(PNG_PREFIX + bytes([index]), "image/png") for index in (1, 2)]
    assert p3.settings.cache_enabled
    assert "private key" not in capsys.readouterr().err
    report_path = next(out.glob("*/details.json"))
    assert "private key" not in report_path.read_text(encoding="utf-8")
    data = json.loads(report_path.read_text(encoding="utf-8"))
    assert data["meta"]["source"] == "REAL_REDACTED"
    assert data["meta"]["cache_enabled"] is False
    assert [data["meta"][k] for k in ("received", "verified", "draft")] == [3, 2, 1]
    overall = data["overall"]
    assert [overall[k] for k in ("attempted", "successful", "call_errors")] == [2, 1, 1]
    assert overall["document_accuracy"] == p3.rate(0, 2)
    assert overall["excluded_fields"] == {"REDACTED": 2, "ILLEGIBLE": 2, "AMBIGUOUS": 2}
    assert overall["per_field"]["quantity"]["wrong"] == 1
    assert overall["per_field"]["quantity"]["missed"] == 1
    assert overall["per_field"]["amount"]["accuracy"] == p3.rate(0, 2)
    assert overall["per_field"]["unit"]["accuracy"] == p3.rate(1, 2)
    assert overall["per_field"]["distance_km"]["hallucination_rate"] == p3.rate(1, 1)
    assert overall["per_field"]["supplier"]["hallucination_rate"] == p3.rate(0, 0)
    assert data["documents"][1]["status"] == "CALL_ERROR"
    assert "không đủ dữ liệu" in report_path.with_name("summary.md").read_text(encoding="utf-8")
    assert invoke_score(dataset, out, "--limit", "1") == 0
    assert calls[-1][0] == PNG_PREFIX + b"\x01"


def test_no_scores_for_empty_drafts_or_mock(tmp_path, monkeypatch):
    dataset, labels = fixture_dataset(tmp_path, 0)
    out = tmp_path / "reports"
    extract = Mock()
    monkeypatch.setattr(p3, "extract_invoice", extract)
    assert invoke_score(dataset, out) == 2
    (dataset / "P3-0001.png").write_bytes(PNG_PREFIX)
    labels = p3.validate_dataset(dataset, initializing=True)
    assert invoke_score(dataset, out) == 2
    extract.assert_not_called()
    assert not out.exists()
    write(dataset, [verify(labels[0])])
    monkeypatch.setattr(p3.settings, "mock_mode", True)
    assert invoke_score(dataset, out) == 2
    extract.assert_not_called()
    monkeypatch.setattr(p3.settings, "mock_mode", False)
    monkeypatch.setattr(p3.settings, "gemini_api_key", "unused-test-value")
    extract.return_value = ExtractionResponse(mock=True, data=ExtractedInvoice(activity_type="OTHER"))
    assert invoke_score(dataset, out) == 2
    assert not out.exists()
