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

## Third occurrence (2026-12-22, main dce55e76, run 50940829221)
The cache was restored and the job still stalled, so the first fix was incomplete. The log says why: "Artifact
spring-boot-starter-parent:pom:4.2.0 is present in the local repository, but cached from a remote repository ID that is
unavailable in current build context". The ci Java jobs download through the mirror `google-maven-central` declared in
`.mvn/settings.xml`; CodeQL runs `mvn -s <copy of ~/.m2/settings.xml>`, which does not declare that id, so Maven
re-verified each file at Central and got 429 until the 20-minute timeout.

Fix: `codeql.yml` copies `.mvn/settings.xml` to `~/.m2/settings.xml` after `setup-java`. This also gives the extractor
the mirror. The CLAUDE.md rule now names the settings as well as the cache.

How to catch earlier: after adding a cache, read the next run's log for remaining downloads; "cache restored" does not
prove that the tool uses it.
