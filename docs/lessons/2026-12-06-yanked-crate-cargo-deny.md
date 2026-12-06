# cargo deny failed every Rust job: pin-project-lite 0.2.18 yanked

- Date: 2026-12-06
- Tags: build, rust, supply-chain

## Symptom
On PR #95 (F2 stack) every Rust verify job and `scaffold` failed in `cargo deny check` with `error[yanked]: detected yanked crate (try cargo update -p pin-project-lite)`. Main had passed hours earlier with the same Cargo.lock.

## Root cause
crates.io yanked `pin-project-lite 0.2.18` after main's last run. `deny.toml` rejects yanked crates, so the unchanged lockfile turned red on the next run of any PR that triggers the Rust jobs. Not a code defect and not a flake: a rerun fails the same way.

## Fix
`cargo update -p pin-project-lite` (0.2.18 -> 0.2.19), Cargo.lock only.

## How to catch earlier
A `yanked` error from cargo deny on an untouched lockfile means: bump that one crate with `cargo update -p <crate>` in its own small PR, land it, then update the other open PRs from main.

## Escalation
First occurrence: lesson only. If it recurs, a scheduled weekly `cargo deny check` on main would surface yanks before they block a feature PR.
