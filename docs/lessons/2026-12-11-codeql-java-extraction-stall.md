# CodeQL Java analysis stalled for 20 minutes, green on rerun

- Date: 2026-12-11
- Tags: infra

## Symptom
PR #128, workflow `codeql`, job `analyze (java-kotlin)`: the `analyze` step sat for 21 minutes (normal: about
3 minutes) while every other check, `ci-gate` included, was already green. The log ended right after
"Extracting Java with build-mode=none ... Found usable build tool Maven"; no error.

## Root cause
Not proven. With `build-mode: none` the Java extractor asks Maven for the dependency jars; the stall was in that
phase, so most likely a hanging download from a package registry. The same commit passed in under 5 minutes
on rerun, and the Maven jobs of `ci` for that commit were green, so it is not the change under test.

## Fix
Cancelled the run and `gh run rerun <id> --failed`. Added `timeout-minutes: 20` to the `analyze` job so a stall
ends by itself instead of holding a runner for up to 6 hours.

## How to catch earlier
A job without `timeout-minutes` can hang unnoticed; when one check stays pending long after the rest, open its
log before waiting further.

## Escalation
none (first occurrence; the timeout is the guard)
