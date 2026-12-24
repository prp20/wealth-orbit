"""Seed mutual_fund_nav_history via existing sync_nav service."""
from __future__ import annotations

import argparse
import time

from _db import mf_connect, ensure_project_paths

ensure_project_paths()


def seed(
    dry_run: bool = False,
    limit: int | None = None,
    delay_secs: float = 0.5,
    scheme_codes: list[str] | None = None,
    history_period: str = "10y",
) -> dict:
    from _db import normalize_limit, sanitize_seed_error
    from backend.market_data.history_period import retention_cutoff

    limit = normalize_limit(limit)
    cutoff = retention_cutoff(history_period)
    with mf_connect() as connection:
        with connection.cursor() as cur:
            if scheme_codes is not None:
                wanted = [str(code).strip() for code in scheme_codes if str(code).strip()]
                if not wanted:
                    print("  No scheme codes provided for NAV seed.")
                    return {"schemes": 0, "ok": 0, "failed": 0}
                cur.execute(
                    """SELECT scheme_code, scheme_name
                       FROM market_data.mutual_fund_reference
                       WHERE scheme_code = ANY(%s)""",
                    (wanted,),
                )
                by_code = {code: name for code, name in cur.fetchall()}
                schemes = [(code, by_code[code]) for code in wanted if code in by_code]
            else:
                cur.execute(
                    """SELECT scheme_code, scheme_name
                       FROM market_data.mutual_fund_reference
                       WHERE scheme_code IS NOT NULL AND scheme_code <> ''
                       ORDER BY scheme_code"""
                )
                schemes = cur.fetchall()
                if limit is not None:
                    schemes = schemes[:limit]
    if not schemes:
        print("  No mutual-fund schemes found. Run seed_funds.py first.")
        return {"schemes": 0, "ok": 0, "failed": 0}

    print(
        f"  Syncing NAV for {len(schemes)} schemes"
        f" (retain {history_period})"
        f"{'  [DRY RUN]' if dry_run else ''}"
    )
    if dry_run:
        for scheme_code, scheme_name in schemes[:5]:
            print(f"    {scheme_code} | {scheme_name[:60]}")
        return {"schemes": len(schemes), "ok": 0, "failed": 0}

    from backend.mutual_fund_service import sync_nav

    ok = 0
    failed = []
    for position, (scheme_code, scheme_name) in enumerate(schemes, 1):
        print(f"  [{position}/{len(schemes)}] {scheme_code}", end="", flush=True)
        try:
            result = sync_nav(scheme_code, force=False)
            ok += 1
            print(f"  rows={result.get('records_processed', 0)}")
        except Exception as exc:
            failed.append(scheme_code)
            print(f"  FAILED: {sanitize_seed_error(exc)}")
        time.sleep(delay_secs)

    if cutoff is not None:
        with mf_connect() as connection:
            with connection.cursor() as cur:
                cur.execute(
                    "DELETE FROM market_data.mutual_fund_nav_history WHERE nav_date < %s",
                    (cutoff,),
                )
                pruned = cur.rowcount
            connection.commit()
        print(f"  Pruned NAV rows older than {cutoff}: {pruned}")

    print(f"  NAV sync complete: {ok} ok, {len(failed)} failed")
    return {"schemes": len(schemes), "ok": ok, "failed": len(failed), "failed_codes": failed}


def main():
    parser = argparse.ArgumentParser(description="Seed mutual_fund_nav_history")
    parser.add_argument("--dry-run", action="store_true")
    parser.add_argument("--limit", type=int, default=None)
    parser.add_argument("--delay", type=float, default=0.5)
    parser.add_argument(
        "--history-period",
        default="10y",
        choices=["1y", "2y", "3y", "5y", "10y", "max"],
        help="Retention after sync (default 10y; providers may still return full history first)",
    )
    args = parser.parse_args()
    print("=== Seeding fund NAV ===")
    seed(
        dry_run=args.dry_run,
        limit=args.limit,
        delay_secs=args.delay,
        history_period=args.history_period,
    )
    print("Done.")


if __name__ == "__main__":
    main()
