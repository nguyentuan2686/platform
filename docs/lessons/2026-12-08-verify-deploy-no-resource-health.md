# verify-deploy failed once on a Degraded prod-apps and could not say why

- Date: 2026-12-08
- Tags: infra | process

## Symptom
CD run 47992914312, for the images `sha-d1e550f` from #111, failed verify-deploy with this line:
`FAIL argo-prod-apps: sync=Synced health=Degraded ... conditions=-`
It printed no `unhealthy` line, and CD rolled the bump back. A `workflow_dispatch` rerun of the same commit (run 47995533313) passed: prod-apps was Synced and Healthy after about 5 minutes, and smoke-web was OK. The failure was transient.

## Root cause
- **Why it went Degraded:** unknown. The CI e2e on main had passed, and the rerun with the same images was healthy, so the code is not at fault. It looks like a slow or failed rollout of the six services bumped at once on the small host.
- **Why the log could not show the cause:** verify-deploy reads per-resource health from `Application.status.resources[].health`. Argo CD 3.x (prod pins v3.6.3) no longer persists that field by default, so the list is always empty. The `cd-verify` identity can only `get` Applications, so it cannot fall back to reading Deployments or Pods.

## Fix
- Reran CD by hand (`gh workflow run cd -f sha=<sha>`). It passed, and issue #112 is closed.
- No code change yet.

## How to catch earlier
On a `deploy-failed` issue with no `unhealthy` lines, rerun CD for the same sha once before suspecting the code. To see the cause next time, either:
- persist resource health in Argo CD (`controller.resource.health.persist: "true"` in `argocd-cmd-params-cm`, applied through infra/bootstrap on the host); or
- give `cd-verify` read access to Deployments and Pods in `apps`, so verify-deploy can print them.

Both changes need a bootstrap run on the prod host.

## Escalation
none (first occurrence)
