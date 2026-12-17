"""Exercise the complete A3 → A4 path in an isolated DB. Never replace the shipped model."""
import json
from datetime import datetime
from pathlib import Path
import subprocess
import sys

from sqlalchemy import create_engine
from sqlalchemy.orm import sessionmaker

from app import database
from app.models import Base, ExtractionLog, AuditFeedback

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "eval"))
import build_training_set as training  # noqa: E402


def test_training_with_simulated_reviews(tmp_path, monkeypatch):
    engine = create_engine("sqlite://")
    Base.metadata.create_all(engine)
    sessions = sessionmaker(bind=engine)
    monkeypatch.setattr(database, "SessionLocal", sessions)
    with sessions.begin() as db:
        for i in range(4):
            entry = ExtractionLog(file_hash=str(i) * 64, file_name="private.png", mime_type="image/png",
                                  file_size=100, features_json=json.dumps({
                                      "document": {"mime_type": "image/png"},
                                      "fields": [{"field": "quantity", "value": "1000", "present": True,
                                                  "in_review": True, "llm_confidence": 0.6},
                                                 {"field": "unit", "value": "kWh", "present": True}],
                                  }))
            db.add(entry)
            db.flush()
            db.add(AuditFeedback(extraction_id=entry.id, is_correct=True, created_at=datetime(2026, 1, 1)))
            db.add(AuditFeedback(extraction_id=entry.id, is_correct=i < 2, created_at=datetime(2026, 1, 2),
                                 corrections_json=json.dumps({} if i < 2 else {"quantity": 1100 + i})))
    feedback = training.rows_from_feedback()
    assert len(feedback) == 8 and sum(row["wrong"] for row in feedback) == 2
    assert "private.png" not in json.dumps(feedback)
    reports = training.latest_reports()
    assert not any("holdout2" in p.name for p in reports)
    rows = [row for p in reports for row in training.rows_from_report(p)]
    data = tmp_path / "training.jsonl"
    model = tmp_path / "candidate.json"
    data.write_text("".join(json.dumps(r) + "\n" for r in rows + feedback), encoding="utf-8")
    subprocess.run([sys.executable, str(ROOT / "eval/train_confidence.py"), "--require-feedback",
                    "--reports-dir", str(tmp_path), "--data", str(data), "--model-out", str(model)], check=True)
    sources = json.loads(model.read_text(encoding="utf-8"))["training"]["sources"]
    assert sources == {"eval": len(rows), "feedback": 8}
