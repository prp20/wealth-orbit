"""Shared database helpers for market-data seed scripts."""
from __future__ import annotations

import os
import sys
import uuid
from pathlib import Path

import psycopg2
from dotenv import load_dotenv
from psycopg2.extras import register_uuid

ROOT = Path(__file__).resolve().parents[3]
DEFAULT_DATA_DIR = ROOT / "data" / "seed"
SEED_DIR = Path(__file__).resolve().parent

load_dotenv(ROOT / ".env")
register_uuid()


def ensure_project_paths() -> None:
    """Make portfolio-service importable as ``backend.*`` and seed helpers as siblings."""
    portfolio_root = ROOT / "portfolio-service"
    for path in (str(ROOT), str(portfolio_root), str(SEED_DIR)):
        if path not in sys.path:
            sys.path.insert(0, path)


ensure_project_paths()


def database_url() -> str:
    url = os.environ.get("DATABASE_URL")
    if not url:
        raise SystemExit("ERROR: DATABASE_URL environment variable is not set.")
    return url.replace("postgresql+asyncpg://", "postgresql://").replace("+asyncpg", "")


def mf_database_url() -> str:
    url = os.environ.get("MF_DATABASE_URL")
    if not url:
        raise SystemExit("ERROR: MF_DATABASE_URL environment variable is not set.")
    return url.replace("postgresql+asyncpg://", "postgresql://").replace("+asyncpg", "")


def normalize_limit(limit: int | None) -> int | None:
    """Return a non-negative row cap, or None when unlimited."""
    if limit is None:
        return None
    return max(0, int(limit))


def sanitize_seed_error(exc: BaseException) -> str:
    """Short seed failure reason with no password / URL material."""
    text = str(exc).strip()
    lower = text.lower()
    if "read-only" in lower:
        return "database is read-only (check Supabase disk quota / project status)"
    if "password authentication failed" in lower or "authentication failed" in lower:
        return "authentication failed"
    if "timed out" in lower or "timeout" in lower:
        return "connection timed out"
    if any(
        token in lower
        for token in (
            "could not translate host",
            "name or service not known",
            "getaddrinfo failed",
            "no such host is known",
            "temporary failure in name resolution",
        )
    ):
        return "host not found"
    if "connection refused" in lower:
        return "connection refused"
    # Redact credential/URL material; do not treat a lone "@" (e.g. "batch@3") as secret.
    if "://" in text or "password" in lower:
        return "database connection failed"
    if "@" in text and any(token in lower for token in ("postgres", "mysql", "dsn", "uri", "user=", "jdbc")):
        return "database connection failed"
    cleaned = text.split("\n", 1)[0].strip()
    return cleaned[:160] if cleaned else "seed failed"


def connect():
    try:
        return psycopg2.connect(database_url(), connect_timeout=30)
    except Exception as exc:
        raise SystemExit(f"ERROR: could not connect for seed ({sanitize_seed_error(exc)})") from None


def mf_connect():
    try:
        return psycopg2.connect(mf_database_url(), connect_timeout=30)
    except Exception as exc:
        raise SystemExit(f"ERROR: could not connect for fund seed ({sanitize_seed_error(exc)})") from None


def assert_database_writable(connection_factory=connect) -> None:
    """Fail fast when Postgres rejects writes (common Supabase quota/pause mode)."""
    with connection_factory() as connection:
        with connection.cursor() as cur:
            cur.execute("SHOW transaction_read_only")
            if cur.fetchone()[0] == "on":
                raise SystemExit(
                    "ERROR: database is read-only. Check the Supabase dashboard "
                    "(paused project, disk quota, or maintenance) and retry."
                )
            try:
                cur.execute("CREATE TEMP TABLE _wealth_orbit_write_probe(x int)")
                connection.commit()
            except Exception as exc:
                connection.rollback()
                raise SystemExit(
                    f"ERROR: database rejected a write probe ({sanitize_seed_error(exc)})"
                ) from None


def resolve_data_dir(data_dir: Path | str | None) -> Path:
    path = Path(data_dir) if data_dir else DEFAULT_DATA_DIR
    if not path.is_absolute():
        path = (Path.cwd() / path).resolve()
    return path


def get_or_create_source(cur, source_name: str) -> uuid.UUID:
    from backend.market_data.sources import ensure_data_source

    return ensure_data_source(cur, source_name)
