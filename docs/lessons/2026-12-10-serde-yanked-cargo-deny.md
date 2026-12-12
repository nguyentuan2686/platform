# cargo deny: serde 1.0.229 yanked blocked an unrelated PR

- Date: 2026-12-10
- Tags: build | process

## Symptom
PR #122 (web + Java only) failed `notify-svc / verify` with `error[yanked]: detected yanked crate` for `serde` and `serde_core` 1.0.229. The PR did not touch Cargo.lock.

## Root cause
The crates were yanked upstream after Cargo.lock pinned them. `cargo deny check` fails on any yanked crate in the lockfile, so every PR that runs the Rust jobs is blocked until main moves off it.

## Fix
Followed the CLAUDE.md rule: `scripts/cargo.sh update -p serde -p serde_core` (1.0.229 -> 1.0.230, plus serde_derive) in its own PR, landed it, then updated #122 from main.

## How to catch earlier
A scheduled `cargo deny check` on main (daily) would open the bump before a feature PR trips on it.

## Escalation
check (candidate): this is the third occurrence (pin-project-lite 2026-12-06, serde_json 2026-12-07, serde 2026-12-10). The rule exists; the next step is a scheduled workflow that runs `cargo deny check advisories bans` on main and opens a PR with `cargo update -p <crate>`. Not done in this PR.
