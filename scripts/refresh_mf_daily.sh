#!/usr/bin/env bash
# Incremental mutual-fund NAV refresh. Intended for a daily 21:00 local cron.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LOCK_FILE="${TMPDIR:-/tmp}/wealth-orbit-mf-refresh.lock"
LOG_FILE="${ROOT}/mf-refresh.log"
UV_BIN="${UV_BIN:-$(command -v uv || true)}"

if [[ -z "${UV_BIN}" ]]; then
  echo "uv is required on PATH" >&2
  exit 1
fi

mkdir -p "$(dirname "${LOG_FILE}")"
exec >>"${LOG_FILE}" 2>&1

echo "=== $(date -Is) mutual-fund NAV refresh start ==="
cd "${ROOT}"

if command -v flock >/dev/null 2>&1; then
  exec 9>"${LOCK_FILE}"
  if ! flock -n 9; then
    echo "another mutual-fund refresh is already running"
    exit 0
  fi
fi

"${UV_BIN}" run python portfolio-service/scripts/ci/refresh_market_incremental.py --skip-stocks --skip-indexes
status=$?
echo "=== $(date -Is) mutual-fund NAV refresh exit=${status} ==="
exit "${status}"
