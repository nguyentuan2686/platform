# CodeQL Java analysis stalled for 20 minutes, green on rerun

- Date: 2026-12-11
- Tags: infra

## Symptom
PR #128, workflow `codeql`, job `analyze (java-kotlin)`: the `analyze` step sat for 21 minutes (normal: about
3 minutes) while every other check, `ci-gate` included, was already green. The log ended right after
"Extracting Java with build-mode=none ... Found usable build tool Maven"; no error.

## Root cause
Proven on the second occurrence (PR #132, run 48707266347): the log shows Maven Central answering HTTP 429 to every
request of the buildless extractor (prefixes.txt, spring-boot-starter-parent), each retried 8 times with a growing
back-off (`.mvn/maven.config`), so the job sat in back-off until the 20-minute timeout. The CodeQL job had no Maven
cache, so it downloaded the whole dependency tree from Central on every run, unlike the ci Java jobs.

## Fix
Second occurrence: `codeql.yml` restores the Maven cache (`actions/setup-java` with `cache: maven`, same key as the ci
Java jobs) before `codeql-action/init`, so the extractor resolves dependencies from `~/.m2`. First occurrence:
Cancelled the run and `gh run rerun <id> --failed`. Added `timeout-minutes: 20` to the `analyze` job so a stall
ends by itself instead of holding a runner for up to 6 hours.

## How to catch earlier
A job without `timeout-minutes` can hang unnoticed; when one check stays pending long after the rest, open its
log before waiting further.

## Escalation
Second occurrence (2026-12-11, PR #132): rule added to CLAUDE.md (every job that runs Maven restores the Maven cache).
