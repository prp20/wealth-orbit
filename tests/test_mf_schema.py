"""MF Alembic track creates fund tables without stock/index FKs."""
from __future__ import annotations

import inspect
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MF_VERSIONS = ROOT / "migrations" / "mf_alembic" / "versions"
MF_INI = ROOT / "migrations" / "mf_alembic.ini"


def test_mf_alembic_ini_points_at_mf_script_location():
    text = MF_INI.read_text(encoding="utf-8")
    assert "script_location = migrations/mf_alembic" in text


def test_mf_schema_creates_fund_tables_without_index_foreign_keys():
    files = sorted(MF_VERSIONS.glob("*.py"))
    assert files, "MF Alembic versions are missing"
    source = "\n".join(path.read_text(encoding="utf-8") for path in files)
    for table in (
        "amc_reference",
        "mutual_fund_categories",
        "mutual_fund_subcategories",
        "mutual_fund_reference",
        "mutual_fund_nav_history",
        "mutual_fund_metric_snapshots",
        "mutual_fund_enrichment",
        "mutual_fund_portfolio_disclosures",
        "mutual_fund_portfolio_holdings",
        "mutual_fund_manager_assignments",
        "data_sources",
        "sync_jobs",
        "ingestion_runs",
        "ingestion_errors",
    ):
        assert f"market_data.{table}" in source
    assert "benchmark_index_id uuid" in source
    assert "REFERENCES market_data.index_reference" not in source
    assert "CREATE TABLE IF NOT EXISTS market_data.index_reference" not in source
    assert "CREATE TABLE IF NOT EXISTS market_data.index_daily_history" not in source
    assert "CREATE TABLE IF NOT EXISTS market_data.stock_reference" not in source
    assert "idx_scheme_benchmark" in source


def test_mf_env_uses_mf_migration_url():
    env_path = ROOT / "migrations" / "mf_alembic" / "env.py"
    source = env_path.read_text(encoding="utf-8")
    assert "mf_migration_url" in source
    assert "DATABASE_URL" not in source or "MF_DATABASE_URL" in source
