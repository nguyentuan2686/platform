#!/usr/bin/env bash
# Hard check: no producer piped into a reader that closes the pipe early. Those readers are `head`,
# `grep -q/-m/--quiet/--max-count`, `sed ...q` and `awk ...exit`. Under `set -o pipefail` the producer then
# dies of SIGPIPE (exit 141), so a match reads as failure. Capture first, then `grep -q ... <<<"$x"`.
# Lessons: docs/lessons/2026-11-26-bootstrap-sigpipe.md, 2026-11-28-seal-secrets-silent-sigpipe.md,
# 2026-11-28-new-service-cargo-lock-sigpipe.md.
#
# Usage: scripts/check-pipe-early-close.sh [file...]
#   The default is the tracked shell under scripts/, infra/ and deploy/k8s/platform/ops/, plus the workflow and
#   action YAML (their `run:` blocks).
# A deliberate case carries a `pipe-ok: <reason>` comment on the same line. Comment-only lines are skipped.
# Prints `PIPE: <file>:<line>: <text>` for each hit and exits 1; prints `OK pipe-early-close` otherwise.
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."

if [ "$#" -gt 0 ]; then
  files=("$@")
else
  mapfile -t files < <(git ls-files 'scripts/*.sh' 'scripts/**/*.sh' scripts/public-url 'infra/**/*.sh' \
    'deploy/k8s/platform/ops/*.sh' '.github/workflows/*.yml' '.github/workflows/*.yaml' '.github/**/action.yml' \
    '.github/**/action.yaml' | sort -u)
fi

# A single `|` (not `||`), then optional spaces, then one of the readers.
s='[[:space:]]'
readers="head(${s}|\$|;|\))"
readers+="|grep${s}+([^|]*${s})?(-[a-zA-Z]*[qm][a-zA-Z0-9]*|--quiet|--silent|--max-count)(${s}|=|\$)"
readers+="|sed${s}([^|]*[0-9/;'\"{[:space:]])?q[0-9]*(['\";}[:space:]]|\$)"
readers+="|awk${s}[^|]*[^a-zA-Z_]exit([^a-zA-Z_]|\$)"
pattern="(^|[^|])\\|${s}*($readers)"

bad=0
for f in "${files[@]}"; do
  n=0
  while IFS= read -r line || [ -n "$line" ]; do
    n=$((n + 1))
    [[ "$line" =~ ^[[:space:]]*# ]] && continue
    [[ "$line" == *pipe-ok:* ]] && continue
    if [[ "$line" =~ $pattern ]]; then
      echo "PIPE: $f:$n: ${line#"${line%%[![:space:]]*}"}"
      bad=1
    fi
  done <"$f"
done

if [ "$bad" -ne 0 ]; then
  echo "FAIL pipe-early-close: capture the producer's output first, then grep -q ... <<<\"\$x\" (or add '# pipe-ok: <reason>')" >&2
  exit 1
fi
echo "OK pipe-early-close"
