#!/usr/bin/env bash
# Offline checks of scripts/gdrive-oauth.py (env file update, PKCE, consent URL, 0600 file) and of the wrapper's
# refusal to write into a tracked file. Needs python3 (CI runner); no network, no Docker.
set -euo pipefail
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
out=$(python3 -I "$root/scripts/gdrive-oauth.py" --self-test)
grep -q '^ok gdrive-oauth self-test$' <<<"$out" || { echo "FAIL self-test: $out" >&2; exit 1; }
echo "ok gdrive_oauth_self_test"

rc=0
msg=$(bash "$root/scripts/gdrive-oauth.sh" --env-file "$root/CLAUDE.md" 2>&1) || rc=$?
[ "$rc" -eq 2 ] && grep -q 'not gitignored' <<<"$msg" || { echo "FAIL tracked file accepted (rc=$rc): $msg" >&2; exit 1; }
echo "ok gdrive_oauth_refuses_tracked_files"
