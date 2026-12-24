from __future__ import annotations

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "portfolio-service"))

from backend.vault.pc_sync import push_blocked_reason


def test_push_allowed_when_creating_first_vault():
    assert push_blocked_reason(None, None) is None


def test_push_blocked_without_sync_file():
    assert push_blocked_reason(2, None) is not None


def test_push_blocked_when_remote_ahead():
    assert "newer" in (push_blocked_reason(5, {"version": 4, "vault_generation": 1}) or "")


def test_push_allowed_when_versions_match():
    assert push_blocked_reason(4, {"version": 4, "vault_generation": 1}) is None
