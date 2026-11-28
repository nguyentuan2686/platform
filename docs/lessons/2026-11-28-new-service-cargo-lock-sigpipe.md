# new-service accepted a clashing crate name once Cargo.lock grew (SIGPIPE again)

- Date: 2026-11-28
- Tags: test | build

## Symptom
PR #71 CI `ops-scripts`: `new-service.test.sh` case `bad_input_is_refused_without_changes` failed with
`accepted: --lang rust --name serde-json`. The script no longer refused a crate name already in Cargo.lock.

## Root cause
`scripts/new-service.sh` ran `sed ... Cargo.lock | tr | grep -qx "$name"` under `set -o pipefail`. `grep -q`
exits on the first match, `sed` then gets SIGPIPE (141), and the pipeline's status makes the `if` false
("not found"). It worked while Cargo.lock was small enough for `sed` to finish first. The new dependencies in
#71 (rust_xlsxwriter, reqwest) grew the lock past that point. This is the same class as
`2026-11-28-seal-secrets-silent-sigpipe.md`, and the CLAUDE.md Testing rule already forbids it.

## Fix
Capture the names into a variable first, then `grep -qx ... <<<"$locked"`.

## How to catch earlier
The CLAUDE.md rule exists but is not checked mechanically. A lint in `ops-scripts` that flags
`| grep -q`, `| grep -m`, `| head` and `sed q` reading from a pipe in `scripts/` and `infra/` would have
caught both incidents.

## Escalation
check: proposed as a follow-up (an ops-scripts lint for early-closing readers on a pipe). Rule already in
CLAUDE.md (Testing).
