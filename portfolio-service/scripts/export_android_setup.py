#!/usr/bin/env python3
"""Export a one-time Android setup JSON from local .env (never commit the file).

Writes (default): ./wealth-orbit-android-setup.json

  {
    "pooler_url": "...",          # ANDROID_DATABASE_URL (required)
    "mf_pooler_url": "...",       # ANDROID_MF_DATABASE_URL (required)
    "encryption_secret": "...",   # PORTFOLIO_ENCRYPTION_SECRET
    "vault_user_id": "...",       # VAULT_USER_ID
    "groq_api_key": "..."         # optional GROQ_API_KEY
  }

Copy that file to the phone (USB / Nearby Share / Drive), then in the app:
Setup → Import setup file.

Usage:
  uv run python portfolio-service/scripts/export_android_setup.py
  uv run python portfolio-service/scripts/export_android_setup.py -o /tmp/setup.json
"""

from __future__ import annotations

import argparse
import json
import os
import sys
from pathlib import Path

from urllib.parse import quote, unquote

from dotenv import load_dotenv

ROOT = Path(__file__).resolve().parents[2]


def _encode_postgres_uri(raw: str) -> str:
    """Percent-encode user/password so `@` in passwords does not break the host."""
    text = raw.strip()
    if "://" not in text:
        return text
    scheme, rest = text.split("://", 1)
    if "@" not in rest or ":" not in rest.split("@", 1)[0]:
        return text
    userinfo, hostpart = rest.rsplit("@", 1)
    user, password = userinfo.split(":", 1)
    return (
        f"{scheme}://{quote(unquote(user), safe='')}:"
        f"{quote(unquote(password), safe='')}@{hostpart}"
    )


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Export Android setup JSON from .env")
    parser.add_argument(
        "-o",
        "--output",
        type=Path,
        default=ROOT / "wealth-orbit-android-setup.json",
        help="Output path (default: repo-root wealth-orbit-android-setup.json)",
    )
    args = parser.parse_args(argv)

    load_dotenv(ROOT / ".env")

    pooler = (os.environ.get("ANDROID_DATABASE_URL") or "").strip()
    mf_pooler = (os.environ.get("ANDROID_MF_DATABASE_URL") or "").strip()
    secret = (os.environ.get("PORTFOLIO_ENCRYPTION_SECRET") or "").strip()
    user_id = (os.environ.get("VAULT_USER_ID") or "").strip()
    groq = (os.environ.get("GROQ_API_KEY") or "").strip()

    missing = []
    if not pooler:
        missing.append("ANDROID_DATABASE_URL (restricted Android pooler — not DATABASE_URL)")
    if not mf_pooler:
        missing.append("ANDROID_MF_DATABASE_URL (restricted Android MF pooler — not MF_DATABASE_URL)")
    if not secret:
        missing.append("PORTFOLIO_ENCRYPTION_SECRET")
    if not user_id:
        missing.append("VAULT_USER_ID")
    if missing:
        print("Missing required env vars:", file=sys.stderr)
        for name in missing:
            print(f"  - {name}", file=sys.stderr)
        return 1

    # Soft warning if they accidentally reused the PC URL.
    pc = (os.environ.get("DATABASE_URL") or "").strip()
    if pc and pooler == pc:
        print(
            "WARNING: ANDROID_DATABASE_URL equals DATABASE_URL. "
            "Prefer the wealth_orbit_android role pooler URI.",
            file=sys.stderr,
        )
    mf_pc = (os.environ.get("MF_DATABASE_URL") or "").strip()
    if mf_pc and mf_pooler == mf_pc:
        print(
            "WARNING: ANDROID_MF_DATABASE_URL equals MF_DATABASE_URL. "
            "Prefer the wealth_orbit_android_mf role pooler URI.",
            file=sys.stderr,
        )

    payload = {
        "pooler_url": _encode_postgres_uri(pooler),
        "mf_pooler_url": _encode_postgres_uri(mf_pooler),
        "encryption_secret": secret,
        "vault_user_id": user_id,
        "groq_api_key": groq,
    }
    args.output.write_text(json.dumps(payload, indent=2) + "\n", encoding="utf-8")
    try:
        os.chmod(args.output, 0o600)
    except OSError:
        pass

    print(f"Wrote {args.output}")
    print("Copy this file to your phone, then: Wealth Orbit → Setup → Import setup file.")
    print("Delete the file after import.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
