#!/usr/bin/env bash
# Tests for scripts/check-pipe-early-close.sh. Prints "ok <case>" per case; exits non-zero on first failure.
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
script="$root/scripts/check-pipe-early-close.sh"
data="$root/scripts/testdata/pipe-early-close"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

fail() { echo "FAIL $1: $2" >&2; exit 1; }

# Every line of bad.fixture is one early-closing reader on a pipe: each must be reported, by line number.
every_bad_line_is_flagged() {
  local rc=0 n want got
  bash "$script" "$data/bad.fixture" >"$tmp/out" 2>"$tmp/err" || rc=$?
  [ "$rc" -eq 1 ] || fail "${FUNCNAME[0]}" "expected exit 1, got $rc: $(cat "$tmp/out")"
  want="$(wc -l <"$data/bad.fixture" | tr -d ' ')"
  got="$(grep -c '^PIPE: ' "$tmp/out" || true)"
  [ "$got" = "$want" ] || fail "${FUNCNAME[0]}" "flagged $got of $want lines: $(cat "$tmp/out")"
  for n in $(seq 1 "$want"); do
    grep -q "^PIPE: .*bad.fixture:$n: " "$tmp/out" || fail "${FUNCNAME[0]}" "line $n not flagged: $(sed -n "${n}p" "$data/bad.fixture")"
  done
  grep -q '^FAIL pipe-early-close' "$tmp/err" || fail "${FUNCNAME[0]}" "no FAIL summary on stderr"
  echo "ok ${FUNCNAME[0]}"
}

# Comments, `||`, here-strings, readers that read everything, and `pipe-ok:` lines pass.
good_lines_pass() {
  bash "$script" "$data/good.fixture" >"$tmp/out" 2>&1 || fail "${FUNCNAME[0]}" "expected exit 0: $(cat "$tmp/out")"
  grep -qx 'OK pipe-early-close' "$tmp/out" || fail "${FUNCNAME[0]}" "no OK line: $(cat "$tmp/out")"
  echo "ok ${FUNCNAME[0]}"
}

# Default mode (no args) scans tracked scripts and workflow run: blocks, and nothing untracked.
default_scans_tracked_scripts_and_workflows() {
  local rc=0 fake="$tmp/repo"
  mkdir -p "$fake/scripts/test" "$fake/infra/bootstrap" "$fake/.github/workflows"
  cp "$script" "$fake/scripts/"
  cp "$data/good.fixture" "$fake/scripts/good.sh"
  sed -n 2p "$data/bad.fixture" >"$fake/scripts/test/x.test.sh"
  sed -n 4p "$data/bad.fixture" >"$fake/infra/bootstrap/lib.sh"
  cp "$data/workflow.yml.fixture" "$fake/.github/workflows/ci.yml"
  sed -n 2p "$data/bad.fixture" >"$fake/scripts/untracked.sh"
  git -C "$fake" init -q && git -C "$fake" config core.autocrlf false
  git -C "$fake" add scripts/check-pipe-early-close.sh scripts/good.sh scripts/test/x.test.sh infra .github
  bash "$fake/scripts/check-pipe-early-close.sh" >"$tmp/out" 2>&1 || rc=$?
  [ "$rc" -eq 1 ] || fail "${FUNCNAME[0]}" "expected exit 1, got $rc: $(cat "$tmp/out")"
  for want in 'scripts/test/x.test.sh:1:' 'infra/bootstrap/lib.sh:1:' '.github/workflows/ci.yml:13:'; do
    grep -qF "PIPE: $want" "$tmp/out" || fail "${FUNCNAME[0]}" "missing $want: $(cat "$tmp/out")"
  done
  ! grep -q 'untracked.sh\|good.sh\|ci.yml:10:' "$tmp/out" || fail "${FUNCNAME[0]}" "unexpected hit: $(cat "$tmp/out")"
  echo "ok ${FUNCNAME[0]}"
}

# The repository itself is clean (the check that CI runs).
repo_is_clean() {
  bash "$script" >"$tmp/out" 2>&1 || fail "${FUNCNAME[0]}" "repo has early-closing pipes: $(cat "$tmp/out")"
  echo "ok ${FUNCNAME[0]}"
}

every_bad_line_is_flagged
good_lines_pass
default_scans_tracked_scripts_and_workflows
repo_is_clean
