# smoke-find rejected with 400: smoke body missing primitive attributes

- Date: 2026-12-12
- Tags: test | process

## Symptom
CI job `k8s-e2e` on PR #142 failed in `smoke-find`: `POST /find/posts expected 201, got 400` with `errors: [{field: attributes, reason: invalid}]`.

## Root cause
`scripts/smoke-find.sh` was written without a live run (local compose ports were held by another project), and its ROOMMATE body omitted `budget_min` and `has_room`. find-svc maps them to Java primitives (`long`, `boolean`) and reads `attributes` with a strict Jackson mapper, so a missing primitive is a 400. The contract does not mark those fields required, so the service is stricter than `contracts/openapi/find-svc.yaml`.

## Fix
The smoke sends `budget_min: 0` and `has_room: false`. `PostControllerIT.the_smoke_script_bodies_are_accepted` posts the smoke's four bodies verbatim and expects 201, so the smoke and the service cannot drift apart unnoticed.

## How to catch earlier
A smoke script that cannot be run locally gets an integration test that replays its request bodies against the service before it reaches CI. Contract and DTO must agree on optional fields (boxed types or a default for optional primitives).

## Escalation
none (first occurrence)
