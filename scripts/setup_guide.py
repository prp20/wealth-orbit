"""Guided Wealth Orbit setup. Invoked by scripts/setup.sh and scripts/setup.bat."""
from __future__ import annotations

import getpass
import os
import secrets
import shutil
import sqlite3
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_SQLITE = "sqlite+aiosqlite:///./portfolio-service/portfolio.db"

if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from scripts.database_url import (  # noqa: E402
    KIND_NOT_SUPABASE,
    KIND_SESSION_POOLER,
    classify_supabase_url,
    ensure_sslmode_require,
    sanitize_probe_error,
    supabase_rejection_message,
)


def warn_if_existing_database_url_unsupported(url: str) -> None:
    """Print a short warning when keep-existing .env still points at direct/txn/bad ports."""
    rejection = supabase_rejection_message(classify_supabase_url(url))
    if rejection:
        print(f"Warning: DATABASE_URL in .env is not a session pooler URI. {rejection}")


def ask(prompt: str, default: str | None = None, secret: bool = False) -> str:
    label = f"{prompt} [{default}] " if default else f"{prompt} "
    if secret:
        value = getpass.getpass(label)
    else:
        value = input(label)
    value = value.strip()
    return default if value == "" and default is not None else value


def ask_yes(prompt: str, default: bool = True) -> bool:
    hint = "Y/n" if default else "y/N"
    value = input(f"{prompt} [{hint}] ").strip().lower()
    if not value:
        return default
    return value in {"y", "yes"}


def looks_like_postgres(url: str) -> bool:
    return url.startswith("postgres://") or url.startswith("postgresql://")


def sqlite_sync_url(url: str) -> str:
    return url.replace("sqlite+aiosqlite://", "sqlite://", 1)


def print_session_pooler_steps() -> None:
    print("Create a Supabase Postgres database (session pooler):")
    print("  1. Create a project at https://supabase.com/dashboard")
    print("  2. Open Project Settings → Database")
    print("  3. Under Connection string, choose the URI and Session mode (port 5432)")
    print("  4. Copy that URI. Do not use the direct host or Transaction mode (port 6543).")
    print("  5. Paste it below (input is hidden).\n")


def guided_index_seed_argv() -> list[str]:
    """Argv for recommended Home index seed (~10y, not max)."""
    return [
        "uv",
        "run",
        "python",
        "portfolio-service/scripts/seed/run_seed_indexes.py",
        "--data-dir",
        "data/seed",
        "--index-period",
        "10y",
    ]


def guided_stock_masters_seed_argv(limit: str = "50") -> list[str]:
    """Argv for optional stock names-only seed (no OHLC)."""
    return [
        "uv",
        "run",
        "python",
        "portfolio-service/scripts/seed/run_seed_stocks.py",
        "--data-dir",
        "data/seed",
        "--skip-prices",
        "--limit",
        str(limit),
    ]


def guided_fund_masters_seed_argv(limit: str = "50") -> list[str]:
    """Argv for optional fund names-only seed (no NAV)."""
    return [
        "uv",
        "run",
        "python",
        "portfolio-service/scripts/seed/run_seed_funds.py",
        "--data-dir",
        "data/seed",
        "--skip-nav",
        "--limit",
        str(limit),
    ]


def _optional_limit_argv(limit: str | None) -> list[str]:
    """Append --limit when the user capped the universe; blank/all means every active symbol."""
    if limit is None:
        return []
    text = str(limit).strip().lower()
    if not text or text in {"all", "*"}:
        return []
    return ["--limit", text]


def guided_stock_ohlc_seed_argv(period: str = "10y", limit: str | None = None) -> list[str]:
    """Argv for Yahoo OHLC across active stock_reference rows (or a --limit cap)."""
    argv = [
        "uv",
        "run",
        "python",
        "portfolio-service/scripts/sync_yfinance.py",
        "--period",
        period,
    ]
    argv.extend(_optional_limit_argv(limit))
    return argv


def guided_stock_fundamentals_seed_argv(limit: str | None = None, delay: str = "3.0") -> list[str]:
    """Argv for Screener fundamentals + shareholding on active stocks."""
    argv = [
        "uv",
        "run",
        "python",
        "portfolio-service/scripts/seed/seed_fundamentals.py",
        "--delay",
        str(delay),
    ]
    argv.extend(_optional_limit_argv(limit))
    return argv


def guided_stock_technicals_seed_argv(limit: str | None = None, delay: str = "0.5") -> list[str]:
    """Argv for technical indicators + Yahoo daily metrics on active stocks."""
    argv = [
        "uv",
        "run",
        "python",
        "portfolio-service/scripts/seed/seed_stock_technicals.py",
        "--delay",
        str(delay),
    ]
    argv.extend(_optional_limit_argv(limit))
    return argv


def require_postgres_url(ask_fn, probe) -> str:
    """Return a URL only after classify + SELECT 1. Failures ask again and write nothing."""
    print_session_pooler_steps()
    while True:
        url = ask_fn("Postgres URL (input is hidden)")
        if not looks_like_postgres(url):
            print("That URL must start with postgres:// or postgresql://.")
            continue
        kind = classify_supabase_url(url)
        rejection = supabase_rejection_message(kind)
        if rejection:
            print(rejection)
            print("Nothing was saved. Try the session pooler URI again.")
            continue
        if kind not in {KIND_SESSION_POOLER, KIND_NOT_SUPABASE}:
            print("Use the Supabase session pooler URI (port 5432), or a non-Supabase Postgres URL.")
            print("Nothing was saved. Try the URL again.")
            continue
        url = ensure_sslmode_require(url)
        try:
            probe(url)
        except Exception as exc:
            print(f"Could not connect: {sanitize_probe_error(exc)}")
            print("Nothing was saved. Try the URL again.")
            continue
        return url


def probe_postgres(url: str) -> None:
    import psycopg2

    with psycopg2.connect(url, connect_timeout=8) as connection:
        with connection.cursor() as cursor:
            cursor.execute("SELECT 1")


def write_env(path: Path, values: dict[str, str]) -> None:
    for key, value in values.items():
        if "\n" in value or "\r" in value:
            raise ValueError(f"{key} must be a single line")
    path.write_text("".join(f"{key}={value}\n" for key, value in values.items()), encoding="utf-8")
    if os.name != "nt":
        os.chmod(path, 0o600)


def create_portfolio_tables(url: str) -> None:
    portfolio_root = ROOT / "portfolio-service"
    if str(portfolio_root) not in sys.path:
        sys.path.insert(0, str(portfolio_root))
    from sqlalchemy import create_engine

    from backend.models import Base

    engine = create_engine(sqlite_sync_url(url))
    Base.metadata.create_all(engine)
    engine.dispose()


def portfolio_has_users(url: str) -> bool:
    path = sqlite_sync_url(url).removeprefix("sqlite:///")
    if path.startswith("./"):
        path = str(ROOT / path[2:])
    with sqlite3.connect(path) as connection:
        row = connection.execute(
            "SELECT name FROM sqlite_master WHERE type='table' AND name='users'"
        ).fetchone()
    return row is not None


def node_is_ready() -> bool:
    node = shutil.which("node")
    if not node:
        return False
    result = subprocess.run([node, "-p", "process.versions.node"], capture_output=True, text=True)
    if result.returncode != 0:
        return False
    major = int(result.stdout.strip().split(".", 1)[0])
    return major >= 20


def node_install_hint() -> str:
    if os.name == "nt":
        return "winget install OpenJS.NodeJS.LTS"
    if shutil.which("brew"):
        return "brew install node"
    if shutil.which("apt-get"):
        return (
            "Install Node.js 20 or newer from https://nodejs.org/ "
            "(or use nvm / NodeSource). Do not use apt nodejs packages older than 20."
        )
    return "Install Node.js 20 or newer from https://nodejs.org/"


def run(cmd: list[str]) -> None:
    print("+", " ".join(cmd))
    subprocess.run(cmd, cwd=ROOT, check=True)


def load_env_file(path: Path) -> None:
    from dotenv import load_dotenv

    load_dotenv(path, override=True)
    if os.name != "nt":
        os.chmod(path, 0o600)
    if os.environ.get("SESSION_SECRET"):
        return
    secret = secrets.token_urlsafe(32)
    text = path.read_text(encoding="utf-8")
    if text and not text.endswith("\n"):
        text += "\n"
    path.write_text(text + f"SESSION_SECRET={secret}\n", encoding="utf-8")
    if os.name != "nt":
        os.chmod(path, 0o600)
    os.environ["SESSION_SECRET"] = secret
    print("Added a session secret to .env. It was not printed.")


def prompt_secret() -> str:
    value = ask("Session secret (leave blank to generate one)", secret=True)
    return value or secrets.token_urlsafe(32)


def configure_new_env(path: Path, ask_fn, probe, secret_fn) -> None:
    url = require_postgres_url(ask_fn, probe)
    print("Mutual-fund tables live on a second Postgres project.")
    mf_url = require_postgres_url(ask_fn, probe)
    sqlite_url = ask("Local portfolio file", DEFAULT_SQLITE)
    secret = secret_fn()
    write_env(
        path,
        {
            "DATABASE_URL": url,
            "ALEMBIC_DATABASE_URL": url,
            "MF_DATABASE_URL": mf_url,
            "ALEMBIC_MF_DATABASE_URL": mf_url,
            "PORTFOLIO_SQLITE_URL": sqlite_url,
            "SESSION_SECRET": secret,
        },
    )
    print(f"Wrote {path.name}. The session secret was not printed.")


def main() -> None:
    os.chdir(ROOT)
    print("Wealth Orbit setup")
    print("Market research uses Postgres. The portfolio ledger stays in a local SQLite file.\n")
    if not node_is_ready():
        print("Node.js 20 or newer is required to build the UI.")
        print(node_install_hint())
        raise SystemExit(1)

    env_path = ROOT / ".env"
    if env_path.exists() and ask_yes("Keep the existing .env?", True):
        load_env_file(env_path)
        print("Keeping the existing .env.")
        warn_if_existing_database_url_unsupported(os.environ.get("DATABASE_URL", ""))
        if not looks_like_postgres(os.environ.get("MF_DATABASE_URL", "")):
            print("MF_DATABASE_URL is missing. Mutual-fund tables use a second Postgres project.")
            mf_url = require_postgres_url(lambda prompt: ask(prompt, secret=True), probe_postgres)
            text = env_path.read_text(encoding="utf-8")
            if text and not text.endswith("\n"):
                text += "\n"
            env_path.write_text(
                text + f"MF_DATABASE_URL={mf_url}\nALEMBIC_MF_DATABASE_URL={mf_url}\n",
                encoding="utf-8",
            )
            os.environ["MF_DATABASE_URL"] = mf_url
            os.environ["ALEMBIC_MF_DATABASE_URL"] = mf_url
    else:
        configure_new_env(
            env_path,
            lambda prompt: ask(prompt, secret=True),
            probe_postgres,
            prompt_secret,
        )
        load_env_file(env_path)

    database_url = os.environ.get("DATABASE_URL", "")
    if not looks_like_postgres(database_url):
        print("DATABASE_URL is missing or is not a Postgres URL.")
        raise SystemExit(1)
    os.environ["ALEMBIC_DATABASE_URL"] = os.environ.get("ALEMBIC_DATABASE_URL") or database_url
    mf_database_url = os.environ.get("MF_DATABASE_URL", "")
    if not looks_like_postgres(mf_database_url):
        print("MF_DATABASE_URL is missing or is not a Postgres URL.")
        raise SystemExit(1)
    os.environ["ALEMBIC_MF_DATABASE_URL"] = os.environ.get("ALEMBIC_MF_DATABASE_URL") or mf_database_url
    sqlite_url = os.environ.get("PORTFOLIO_SQLITE_URL", DEFAULT_SQLITE)

    run(["uv", "run", "alembic", "-c", "migrations/alembic.ini", "upgrade", "head"])
    run(["uv", "run", "alembic", "-c", "migrations/mf_alembic.ini", "upgrade", "head"])
    create_portfolio_tables(sqlite_url)
    if not portfolio_has_users(sqlite_url):
        print("The local portfolio file does not have a users table.")
        raise SystemExit(1)

    frontend = ROOT / "frontend-react"
    print("+ npm ci")
    subprocess.run(["npm", "ci"], cwd=frontend, check=True)
    print("+ npm run build")
    subprocess.run(["npm", "run", "build"], cwd=frontend, check=True)
    if not (frontend / "dist" / "index.html").exists():
        print("The UI build did not produce frontend-react/dist/index.html.")
        raise SystemExit(1)

    if ask_yes("Seed index history for Home? This is the recommended market data.", True):
        run(guided_index_seed_argv())
    if ask_yes(
        "Seed stock and fund names only? Default is 50 of each (no prices/NAV). History can sync later from the UI.",
        False,
    ):
        limit = ask("How many masters of each?", "50")
        run(guided_stock_masters_seed_argv(limit))
        run(guided_fund_masters_seed_argv(limit))

    # Optional bulk stock market data — off by default; needs active stock masters in Postgres.
    print("\nOptional bulk stock market data (uses active rows in market_data.stock_reference).")
    print("Skip these for a fast install; you can re-run setup or the CLIs in docs/setup.md later.")
    synced_ohlc = False
    if ask_yes("Sync Yahoo OHLC prices for active stocks? (can take a while)", False):
        period = ask("Price history period (5y / 10y / max)", "10y")
        ohlc_limit = ask("How many stocks? blank = all active", "")
        run(guided_stock_ohlc_seed_argv(period=period or "10y", limit=ohlc_limit or None))
        synced_ohlc = True
    if ask_yes(
        "Sync Screener fundamentals + shareholding for active stocks? (slow / rate-limited)",
        False,
    ):
        fund_limit = ask("How many stocks? blank = all active", "10")
        run(guided_stock_fundamentals_seed_argv(limit=fund_limit or None))
    if ask_yes(
        "Sync technical indicators + Yahoo daily metrics for active stocks? (needs OHLC first)",
        False,
    ):
        if not synced_ohlc:
            print("Note: technicals need price history. Sync OHLC first if these fail.")
        tech_limit = ask("How many stocks? blank = all active", "10")
        run(guided_stock_technicals_seed_argv(limit=tech_limit or None))

    workbook = ask("Path to a mutual-fund order workbook, or leave blank to skip", "")
    if workbook:
        run(
            [
                "uv",
                "run",
                "python",
                "portfolio-service/scripts/import_transactions.py",
                workbook,
                "--database-url",
                sqlite_sync_url(sqlite_url),
                "--mode",
                "append",
            ]
        )

    print("\nOpen http://127.0.0.1:8000/ui/ and choose Create an account.")
    print("That portfolio is empty until you import a workbook.")
    if ask_yes("Start Wealth Orbit now?", True):
        run(["uv", "run", "uvicorn", "backend_api.app.main:app", "--host", "127.0.0.1", "--port", "8000"])


if __name__ == "__main__":
    main()
