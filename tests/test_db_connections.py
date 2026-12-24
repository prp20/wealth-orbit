"""Connection helpers split stocks and mutual funds onto two Postgres URLs."""
from __future__ import annotations

import sys
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))

from scripts.database_url import mf_migration_url, migration_url

sys.path.insert(0, str(ROOT / "portfolio-service"))

from backend.db import mf_connect, mf_database_url, stock_connect, stock_database_url


def test_stock_and_mf_urls_come_from_separate_env(monkeypatch):
    monkeypatch.setenv("DATABASE_URL", "postgresql://stock-host/db")
    monkeypatch.setenv("MF_DATABASE_URL", "postgresql://mf-host/db")
    assert stock_database_url() == "postgresql://stock-host/db"
    assert mf_database_url() == "postgresql://mf-host/db"


def test_mf_database_url_fails_clearly_when_missing(monkeypatch):
    monkeypatch.delenv("MF_DATABASE_URL", raising=False)
    with pytest.raises(RuntimeError, match="MF_DATABASE_URL"):
        mf_database_url()


def test_stock_connect_uses_database_url(monkeypatch):
    captured = {}

    def fake_connect(url, connect_timeout=15):
        captured["url"] = url
        captured["timeout"] = connect_timeout
        return object()

    monkeypatch.setenv("DATABASE_URL", "postgresql://stock-host/db")
    monkeypatch.setenv("MF_DATABASE_URL", "postgresql://mf-host/db")
    monkeypatch.setattr("backend.db.psycopg2.connect", fake_connect)
    stock_connect()
    assert captured["url"] == "postgresql://stock-host/db"


def test_mf_connect_uses_mf_database_url(monkeypatch):
    captured = {}

    def fake_connect(url, connect_timeout=15):
        captured["url"] = url
        return object()

    monkeypatch.setenv("DATABASE_URL", "postgresql://stock-host/db")
    monkeypatch.setenv("MF_DATABASE_URL", "postgresql://mf-host/db")
    monkeypatch.setattr("backend.db.psycopg2.connect", fake_connect)
    mf_connect()
    assert captured["url"] == "postgresql://mf-host/db"


def test_mf_migration_url_prefers_alembic_mf_then_mf_database_url():
    preferred = mf_migration_url(
        {
            "ALEMBIC_MF_DATABASE_URL": "postgresql://alembic-mf/db",
            "MF_DATABASE_URL": "postgresql://mf/db",
            "DATABASE_URL": "postgresql://stock/db",
        }
    )
    fallback = mf_migration_url({"MF_DATABASE_URL": "postgresql://mf/db"})
    assert "alembic-mf" in preferred
    assert "postgresql+psycopg2://" in preferred
    assert "mf/db" in fallback
    assert "stock" not in fallback


def test_stock_migration_url_does_not_use_mf_database_url():
    url = migration_url(
        {
            "DATABASE_URL": "postgresql://stock/db",
            "MF_DATABASE_URL": "postgresql://mf/db",
        }
    )
    assert "stock/db" in url
    assert "mf/db" not in url
