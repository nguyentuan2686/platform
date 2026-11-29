# chart-svc arm64 image failed on a crates.io download after the #81 merge

- Date: 2026-11-29
- Tags: infra, build

## Symptom
Main CI run 46278484270 (merge of PR #81, 88b43c8) failed `ci-gate` because `chart-svc / image (arm64, ubuntu-24.04-arm)` failed. In the Docker build, `cargo chef cook` exited with 101 after `failed to download from https://static.crates.io/crates/serde_json/1.0.154/download`. CD then skipped ("ci run is not a successful push/dispatch"), so nothing was deployed.

## Root cause
A transient failure of crates.io's static download host, called inside the image build (no cargo registry cache in the Docker layer). PR #81 did not touch chart-svc; the image job runs on every push to main.

## Fix
`gh run rerun --failed`, no code change.

## How to catch earlier
Same triage rule as Maven Central and `next/font` (CLAUDE.md Workflow, CI triage): a registry download error inside an image build is an external flake. Read the log, then rerun.

## Escalation
First crates.io occurrence: lesson only. If it recurs, add cargo network retries (`CARGO_NET_RETRY=10`) to the Rust image Dockerfiles.
