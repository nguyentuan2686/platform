# Astro Q&A behaviour change broke ReadingIT, which only ran in CI

- Date: 2026-12-11
- Tags: test, process

## Symptom
PR #137 (astro follow-ups never repeat a passage) failed `reading-astro / verify`:
`ReadingIT.qa_streams_grounded_answers_and_replays_a_paid_id_once` expected the follow-up
"Giải thích thêm giúp tôi nhé" to be answered. It was now refused as `insufficient`.

## Root cause
The local check ran only the surefire unit tests (`-DskipITs`) of reading-astro. `ReadingIT` asks a
"giải thích thêm" follow-up on a chart with a single approved passage. That is exactly the case the
change turns into "no new passage, refuse". The IT encoded the old behaviour (repeat the passage).

## Fix
The IT asks the follow-up about a new point ("Còn Mặt Trăng của tôi thì sao?"); the unit test
`a_follow_up_never_shows_a_passage_the_thread_already_got` covers the no-repeat case.

## How to catch earlier
A change to a plugin's prompt, scope or evidence selection also runs that service's `*IT` before the PR:
`mvn verify -pl services/<svc> -am -Dit.test=<IT>` in the Maven image with the Docker socket mounted
(`-v /var/run/docker.sock:/var/run/docker.sock -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal`).
Grep the ITs for the changed behaviour's phrases first (`grep -rn "giải thích thêm" services/*/src/test`).

## Escalation
rule (second occurrence, see below)

## Second occurrence (same day)
After the IT fix, main's `k8s-e2e` failed in `smoke-astro-qa` ("missing SSE event done"): the smoke script
asked the same "Giải thích thêm giúp tôi nhé" follow-up. The script now asks about the Moon; it passed
against a local stack (`alpine/k8s` image for jq, `--network host`). Escalated to a CLAUDE.md rule
(Testing): a Q&A behaviour change greps the ITs, `scripts/smoke-*` and e2e specs for the changed
phrases and runs what matches.
