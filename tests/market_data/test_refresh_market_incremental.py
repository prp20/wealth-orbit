"""Unit tests for CI incremental market refresh helpers (no network)."""

from __future__ import annotations

import importlib.util
from datetime import date, timedelta
from pathlib import Path

import pytest


def _import_helpers():
    path = (
        Path(__file__).resolve().parents[2]
        / "portfolio-service"
        / "scripts"
        / "ci"
        / "refresh_market_incremental.py"
    )
    spec = importlib.util.spec_from_file_location("refresh_market_incremental", path)
    assert spec and spec.loader
    mod = importlib.util.module_from_spec(spec)
    # Avoid executing dotenv side effects against a missing DATABASE_URL during import
    # by loading only after we patch env in tests that need the module.
    spec.loader.exec_module(mod)
    return mod


@pytest.fixture(scope="module")
def refresh_mod():
    return _import_helpers()


def test_stock_from_date_looks_back_from_watermark(refresh_mod):
    wm = date(2026, 11, 20)
    assert refresh_mod.stock_from_date(wm) == wm - timedelta(days=7)


def test_stock_from_date_without_watermark(refresh_mod):
    assert refresh_mod.stock_from_date(None) == date.today() - timedelta(days=14)


def test_assert_no_vault_secrets_blocks_ci(refresh_mod, monkeypatch):
    monkeypatch.setenv("CI", "true")
    monkeypatch.setenv("PORTFOLIO_ENCRYPTION_SECRET", "should-not-be-here")
    with pytest.raises(SystemExit, match="PORTFOLIO_ENCRYPTION_SECRET"):
        refresh_mod.assert_no_vault_secrets()


def test_assert_no_vault_secrets_allows_local(refresh_mod, monkeypatch):
    monkeypatch.delenv("CI", raising=False)
    monkeypatch.setenv("PORTFOLIO_ENCRYPTION_SECRET", "ok-locally")
    refresh_mod.assert_no_vault_secrets()


def test_require_database_url(refresh_mod, monkeypatch):
    monkeypatch.delenv("DATABASE_URL", raising=False)
    with pytest.raises(SystemExit, match="DATABASE_URL"):
        refresh_mod.require_database_url()
    monkeypatch.setenv("DATABASE_URL", "postgresql://x")
    assert refresh_mod.require_database_url() == "postgresql://x"


def test_require_mf_database_url(refresh_mod, monkeypatch):
    monkeypatch.delenv("MF_DATABASE_URL", raising=False)
    with pytest.raises(SystemExit, match="MF_DATABASE_URL"):
        refresh_mod.require_mf_database_url()
    monkeypatch.setenv("MF_DATABASE_URL", "postgresql://mf")
    assert refresh_mod.require_mf_database_url() == "postgresql://mf"


def test_fund_only_refresh_does_not_require_stock_database_url(refresh_mod, monkeypatch):
    monkeypatch.delenv("CI", raising=False)
    monkeypatch.delenv("DATABASE_URL", raising=False)
    monkeypatch.setenv("MF_DATABASE_URL", "postgresql://mf")
    monkeypatch.setattr(
        refresh_mod,
        "refresh_funds",
        lambda **kwargs: {"kind": "funds", "status": "dry-run", "count": 0, "codes": []},
    )
    assert refresh_mod.main(["--dry-run", "--skip-stocks", "--skip-indexes"]) == 0


class _FakeCursor:
    def __init__(self, rows):
        self.rows = rows
        self.executed: list[tuple[str, tuple]] = []

    def __enter__(self):
        return self

    def __exit__(self, *args):
        return False

    def execute(self, sql, params=()):
        self.executed.append((sql, params))

    def fetchall(self):
        return self.rows


class _FakeConn:
    def __init__(self, rows):
        self.cur = _FakeCursor(rows)

    def cursor(self):
        return self.cur


def test_list_seeded_stock_symbols_unlimited_by_default(refresh_mod):
    assert refresh_mod.DEFAULT_STOCK_LIMIT == 0
    conn = _FakeConn([("INFY", date(2026, 11, 20)), ("TCS", date(2026, 11, 20))])
    rows = refresh_mod.list_seeded_stock_symbols(conn, limit=0)
    assert len(rows) == 2
    sql, params = conn.cur.executed[0]
    assert "LIMIT" not in sql
    assert params == ()


def test_list_seeded_stock_symbols_with_positive_limit(refresh_mod):
    conn = _FakeConn([("INFY", date(2026, 11, 20))])
    rows = refresh_mod.list_seeded_stock_symbols(conn, limit=5)
    assert len(rows) == 1
    sql, params = conn.cur.executed[0]
    assert "LIMIT %s" in sql
    assert params == (5,)


def test_main_skip_funds_does_not_refresh_nav(refresh_mod, monkeypatch):
    called = {"funds": 0}

    monkeypatch.setattr(refresh_mod, "assert_no_vault_secrets", lambda: None)
    monkeypatch.setattr(refresh_mod, "require_database_url", lambda: "postgresql://x")
    monkeypatch.setattr(refresh_mod, "refresh_indexes", lambda dry_run: {"kind": "indexes", "status": "ok"})
    monkeypatch.setattr(
        refresh_mod,
        "refresh_stocks",
        lambda dry_run, limit: {"kind": "stocks", "ok": 1, "failed": []},
    )

    def boom(*, dry_run, limit):
        called["funds"] += 1
        return {"kind": "funds"}

    monkeypatch.setattr(refresh_mod, "refresh_funds", boom)
    assert refresh_mod.main(["--skip-funds"]) == 0
    assert called["funds"] == 0


def test_main_refreshes_funds_without_skip_flag(refresh_mod, monkeypatch):
    called = {"funds": 0}

    monkeypatch.setattr(refresh_mod, "assert_no_vault_secrets", lambda: None)
    monkeypatch.setattr(refresh_mod, "require_database_url", lambda: "postgresql://x")
    monkeypatch.setattr(refresh_mod, "require_mf_database_url", lambda: "postgresql://mf")
    monkeypatch.setattr(refresh_mod, "refresh_indexes", lambda dry_run: {"kind": "indexes", "status": "ok"})
    monkeypatch.setattr(
        refresh_mod,
        "refresh_stocks",
        lambda dry_run, limit: {"kind": "stocks", "ok": 1, "failed": []},
    )

    def funds(*, dry_run, limit):
        called["funds"] += 1
        return {"kind": "funds", "status": "ok"}

    monkeypatch.setattr(refresh_mod, "refresh_funds", funds)
    assert refresh_mod.main([]) == 0
    assert called["funds"] == 1


def test_list_seeded_fund_codes_unlimited_by_default(refresh_mod):
    assert refresh_mod.DEFAULT_FUND_LIMIT == 0
    conn = _FakeConn([("119551",), ("120503",)])
    rows = refresh_mod.list_seeded_fund_codes(conn, limit=0)
    assert rows == ["119551", "120503"]
    sql, params = conn.cur.executed[0]
    assert "LIMIT" not in sql
    assert params == ()
