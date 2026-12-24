from __future__ import annotations

import json
from pathlib import Path

from sqlalchemy.engine.url import make_url


def sqlite_path(url: str) -> Path:
    normalized = url.replace("sqlite+aiosqlite://", "sqlite://")
    database = make_url(normalized).database
    if not database:
        raise ValueError("PORTFOLIO_SQLITE_URL is missing a database path")
    return Path(database).expanduser().resolve()


def sync_path(url: str) -> Path:
    path = sqlite_path(url)
    return path.with_name(path.name + ".vault-sync.json")


def load_sync(url: str) -> dict | None:
    path = sync_path(url)
    if not path.is_file():
        return None
    payload = json.loads(path.read_text(encoding="utf-8"))
    return {
        "version": int(payload["version"]),
        "vault_generation": int(payload.get("vault_generation") or 1),
    }


def save_sync(url: str, version: int, vault_generation: int) -> None:
    path = sync_path(url)
    path.write_text(
        json.dumps({"version": int(version), "vault_generation": int(vault_generation)}),
        encoding="utf-8",
    )


def clear_sync(url: str) -> None:
    path = sync_path(url)
    if path.exists():
        path.unlink()


def push_blocked_reason(remote_version: int | None, synced: dict | None) -> str | None:
    """Return a 409-style reason when a PC push would clobber a newer remote vault."""
    if remote_version is None:
        return None
    if synced is None:
        return "Pull the vault into SQLite before pushing from this PC"
    if remote_version > int(synced["version"]):
        return "Remote vault is newer than the last PC sync; pull first"
    return None
