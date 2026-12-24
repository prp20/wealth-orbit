"""Mutual-fund reads use MF_DATABASE_URL; stock reads stay on DATABASE_URL."""
from __future__ import annotations

import sys
from pathlib import Path

import pandas as pd

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "portfolio-service"))

from backend import reference_service


class _FakeCursor:
    def __init__(self, rows, columns):
        self._rows = rows
        self.description = [(name,) for name in columns]

    def execute(self, sql, params=()):
        self.sql = sql
        self.params = params

    def fetchall(self):
        return self._rows

    def __enter__(self):
        return self

    def __exit__(self, *args):
        return False


class _FakeConn:
    def __init__(self, url, rows, columns):
        self.url = url
        self._rows = rows
        self._columns = columns

    def cursor(self):
        return _FakeCursor(self._rows, self._columns)

    def __enter__(self):
        return self

    def __exit__(self, *args):
        return False


def test_mutual_funds_query_opens_mf_database_url(monkeypatch):
    opened = []

    def fake_connect(url, connect_timeout=15):
        opened.append(url)
        return _FakeConn(url, [], ["scheme_code"])

    monkeypatch.setenv("DATABASE_URL", "postgresql://stock-host/db")
    monkeypatch.setenv("MF_DATABASE_URL", "postgresql://mf-host/db")
    monkeypatch.setattr(reference_service.psycopg2, "connect", fake_connect)
    monkeypatch.setattr(
        "backend.db.psycopg2.connect",
        fake_connect,
    )
    frame = reference_service.mutual_funds()
    assert isinstance(frame, pd.DataFrame)
    assert opened == ["postgresql://mf-host/db"]


def test_stocks_query_opens_database_url(monkeypatch):
    opened = []

    def fake_connect(url, connect_timeout=15):
        opened.append(url)
        return _FakeConn(url, [], ["trading_symbol"])

    monkeypatch.setenv("DATABASE_URL", "postgresql://stock-host/db")
    monkeypatch.setenv("MF_DATABASE_URL", "postgresql://mf-host/db")
    monkeypatch.setattr(reference_service.psycopg2, "connect", fake_connect)
    monkeypatch.setattr("backend.db.psycopg2.connect", fake_connect)
    reference_service.stocks()
    assert opened == ["postgresql://stock-host/db"]
