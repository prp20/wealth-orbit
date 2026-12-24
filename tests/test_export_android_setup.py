"""Android setup export includes a second MF pooler URL."""
from __future__ import annotations

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "portfolio-service" / "scripts"))

from export_android_setup import main


def test_export_writes_mf_pooler_url(tmp_path, monkeypatch):
    monkeypatch.setenv("ANDROID_DATABASE_URL", "postgresql://android-stock@host/db")
    monkeypatch.setenv("ANDROID_MF_DATABASE_URL", "postgresql://android-mf@host/db")
    monkeypatch.setenv("PORTFOLIO_ENCRYPTION_SECRET", "secret")
    monkeypatch.setenv("VAULT_USER_ID", "11111111-1111-1111-1111-111111111111")
    monkeypatch.setenv("GROQ_API_KEY", "")
    monkeypatch.setenv("DATABASE_URL", "postgresql://pc-stock@host/db")
    monkeypatch.setenv("MF_DATABASE_URL", "postgresql://pc-mf@host/db")
    out = tmp_path / "setup.json"
    assert main(["-o", str(out)]) == 0
    payload = json.loads(out.read_text(encoding="utf-8"))
    assert payload["pooler_url"] == "postgresql://android-stock@host/db"
    assert payload["mf_pooler_url"] == "postgresql://android-mf@host/db"


def test_export_requires_android_mf_database_url(tmp_path, monkeypatch, capsys):
    monkeypatch.setenv("ANDROID_DATABASE_URL", "postgresql://android-stock@host/db")
    monkeypatch.delenv("ANDROID_MF_DATABASE_URL", raising=False)
    monkeypatch.setenv("PORTFOLIO_ENCRYPTION_SECRET", "secret")
    monkeypatch.setenv("VAULT_USER_ID", "11111111-1111-1111-1111-111111111111")
    out = tmp_path / "setup.json"
    assert main(["-o", str(out)]) == 1
    err = capsys.readouterr().err
    assert "ANDROID_MF_DATABASE_URL" in err
