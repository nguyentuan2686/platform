# F2.2a identity crashed in prod: kustomize env selectors are unanchored regexes

- Date: 2026-12-07
- Tags: deploy, k8s, kustomize

## Symptom
The F2.2a deploy (sha-d588ac7) failed verify-deploy: the new identity-svc pod crash-looped with
`ASTRO_MAIL_FROM must differ from MAIL_FROM`, CD reverted the image (the old pod kept serving). The prod overlay sets
`ASTRO_MAIL_FROM=no-reply@astro.invalid`, yet the rendered Deployment had `no-reply@xemtuvingay.com`.

## Root cause
The APP_DOMAIN replacements in `deploy/k8s/overlays/prod/apps/kustomization.yaml` select env vars with
`env.[name=MAIL_FROM]`. Kustomize treats the value as an unanchored regex, so it also matched `ASTRO_MAIL_FROM`,
`ASTRO_WEB_BASE_URL` (via `WEB_BASE_URL`) and would match `ASTRO_OIDC_*`. The new env names only appeared with F2.2a,
and CI renders the prod overlay but never starts identity with it.

## Fix
Anchor every env selector: `env.[name=^MAIL_FROM$]`. Rendered values checked with `kustomize build`.

## How to catch earlier
After adding an env var whose name contains an existing one, render the prod overlay and read the value.

## Escalation
First occurrence: lesson only. Automatable: a k8s-validate policy that every `[name=...]` in a replacement is `^...$`.

## Also seen in this incident
verify-deploy had failed twice before (sha-b0f00b9, sha-5baff05) for an unrelated reason: `prod-platform` was
Degraded by the CronJob `log-export` (R2 403 before #94). App deploys were reverted although the apps were fine. The
first log-export run after #94 succeeded and cleared it; #96 was then redeployed by `workflow_dispatch` before F2.2a.
