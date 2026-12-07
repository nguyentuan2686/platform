# cargo deny failed every Rust job: two new serde_json advisories

- Date: 2026-12-07
- Tags: build, rust, supply-chain

## Symptom
On PR #109 (web and Java only) `scaffold` and `notify-svc / verify` failed in `cargo deny check`: `error[vulnerability]` RUSTSEC-2026-0649 (RawValue from Map skips JSON validation) and RUSTSEC-2026-0650 (stack overflow parsing untrusted Value), both on serde_json 1.0.154. Main had passed with the same Cargo.lock.

## Root cause
The advisories were published after main's last run. `deny.toml` denies vulnerabilities, so an untouched lockfile turns red on the next PR that runs the Rust jobs. Same shape as 2026-12-06 (yanked pin-project-lite).

## Fix
`scripts/cargo.sh update -p serde_json` (1.0.154 -> 1.0.157), Cargo.lock only, in its own PR; then update the blocked PR from main.

## Escalation
Second occurrence of "new advisory or yank breaks an unrelated PR": rule added to CLAUDE.md (CI triage). Next step if it recurs: a scheduled `cargo deny check` on main so the bump PR exists before a feature PR hits it.
