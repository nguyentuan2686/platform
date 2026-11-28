#!/usr/bin/env bash
# One-time: get the Google Drive refresh token for the daily report (docs/runbooks/daily-report.md).
# Usage: scripts/gdrive-oauth.sh [--env-file deploy/k8s/overlays/prod/secrets.local/gdrive-secrets.env] [--port 8765]
# Runs scripts/gdrive-oauth.py (Python stdlib) in a pinned python image with the env file's folder mounted and the
# loopback port published on 127.0.0.1 only. The env file must stay gitignored (secrets.local); nothing secret is
# printed. A missing env file is created with empty keys first.
set -euo pipefail

PYTHON_IMAGE="python:3.13-alpine@sha256:9ef1a599f863231c3d91e941389bfdc4a2d6070557243d54df1a4e57015b960e"
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
env_file="$root/deploy/k8s/overlays/prod/secrets.local/gdrive-secrets.env" port=8765
while [ $# -gt 0 ]; do
  case "$1" in
    --env-file) env_file="${2:-}"; shift 2 ;;
    --port) port="${2:-}"; shift 2 ;;
    *) echo "gdrive-oauth: unknown argument $1" >&2; exit 2 ;;
  esac
done
[[ "$port" =~ ^[0-9]{4,5}$ ]] || { echo "gdrive-oauth: --port must be a number" >&2; exit 2; }
dir="$(cd "$(dirname "$env_file")" && pwd)"
name="$(basename "$env_file")"
if git -C "$dir" rev-parse --is-inside-work-tree >/dev/null 2>&1 && ! git -C "$dir" check-ignore -q "$dir/$name"; then
  echo "gdrive-oauth: $env_file is not gitignored; refusing to write a token there" >&2
  exit 2
fi
script="$root/scripts/gdrive-oauth.py"
if command -v cygpath >/dev/null 2>&1; then dir="$(cygpath -m "$dir")"; script="$(cygpath -m "$script")"; fi
export MSYS_NO_PATHCONV=1 # Git Bash on Windows must not rewrite the container paths below
tty=(); [ -t 0 ] && tty=(-it)
docker run --rm "${tty[@]}" -p "127.0.0.1:$port:$port" -v "$dir:/work" -v "$script:/gdrive-oauth.py:ro" \
  "$PYTHON_IMAGE" python -I /gdrive-oauth.py --env-file "/work/$name" --port "$port"
