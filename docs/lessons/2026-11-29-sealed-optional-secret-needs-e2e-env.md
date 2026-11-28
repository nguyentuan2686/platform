# Sealing an optional secret broke the bootstrap job

- Date: 2026-11-29
- Tags: infra | process

## Symptom
PR #75 (seal `gdrive-secrets`) failed `bootstrap` on x86 and ARM: `cp: cannot stat
'deploy/k8s/overlays/e2e/secrets/gdrive-secrets.env'`.

## Root cause
The bootstrap job reseals, with its own cluster key, every required row of `secrets.tsv` and every optional row that
has a committed prod SealedSecret, copying the values from `deploy/k8s/overlays/e2e/secrets/<name>.env`. Committing
the first seal of an optional row therefore needs that test env file too; `k8s-validate` and the PR's local checks do
not look for it.

## Fix
Added `deploy/k8s/overlays/e2e/secrets/gdrive-secrets.env` with `local-test-` values (not in the kind
secretGenerator, like `notify-telegram-secrets.env`).

## How to catch earlier
`k8s-validate --require-sealed` could assert that every `overlays/prod/sealed/<name>.sealedsecret.yaml` has an
`overlays/e2e/secrets/<name>.env`.

## Escalation
none (first occurrence)

## Follow-up: the roll raced the unseal
The same PR bumped `platform.dev/gdrive-secrets-rev`, so Argo rolled notify-svc in the same sync that created the
SealedSecret. The pod started before the controller had written the Secret (an optional `envFrom` does not wait) and
came up without the `GDRIVE_*` values. Fix: bump the revision again in a later PR. Rule in the patch comment: for a
secret read only at start, bump the revision in a PR after the seal has landed.
