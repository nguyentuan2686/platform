# Early-closing readers on a pipe: third SIGPIPE incident, now a hard check

- Date: 2026-11-29
- Tags: process | test

## Symptom
The third time a pipe into an early-closing reader turned a match into a failure under `set -o pipefail`:
- `2026-11-26-bootstrap-sigpipe-and-sudo-home.md`: bootstrap;
- `2026-11-28-seal-secrets-silent-sigpipe.md`: `seal-secrets.sh` exited 141 silently;
- `2026-11-28-new-service-cargo-lock-sigpipe.md`: `new-service.sh` accepted a clashing crate once Cargo.lock grew.

## Root cause
The CLAUDE.md Testing rule ("never pipe a producer into an early-closing reader") was prose only. The pattern
works while the producer's output fits the pipe buffer, so tests on small inputs pass and the bug appears later,
when an input grows.

## Fix
`scripts/check-pipe-early-close.sh` flags a producer piped into `head`, `grep -q`/`-m`/`--quiet`/`--max-count`,
`sed ...q` or `awk ...exit`. It scans tracked shell in `scripts/`, `infra/`, `deploy/k8s/platform/ops/` and the
workflow `run:` blocks. A deliberate case needs a `pipe-ok: <reason>` comment on the line. It runs in CI job
`ops-scripts`, with a self-test in `scripts/test/check-pipe-early-close.test.sh`. It found 14 existing sites,
all fixed by capturing first and then using `grep -q ... <<<"$x"` or `${x%%$'\n'*}`.

## How to catch earlier
A rule that keeps recurring needs a check, not more prose (ladder step 3).

## Escalation
check: `scripts/check-pipe-early-close.sh` in CI job `ops-scripts`.
