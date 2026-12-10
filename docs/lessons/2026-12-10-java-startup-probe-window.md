# Deploy rolled back: Java pods failed the 180 s startup probe when several started together

- Date: 2026-12-10
- Tags: infra

## Symptom
CD for `sha-cc40db1` (#118) failed verify-deploy: `prod-apps` was Degraded, and CD reverted the bump. On prod, the new identity-svc, order-svc, payment-svc and reading-tuvi pods sat at 0/1 with 3 restarts each, logging `Startup probe failed ... connection refused`. The previous log of one of them showed `Tomcat started` after the kubelet had already given up on it. The old pods kept serving the whole time.

This is the second occurrence. The transient Degraded `prod-apps` on 2026-12-08 (`2026-12-08-verify-deploy-no-resource-health.md`) passed on a rerun and had no visible cause; it fits the same pattern.

## Root cause
Every Java Deployment had a startupProbe of 36 × 5 s = 180 s. A deploy that bumps several Java services starts their JVMs at the same time on the small prod host, while the old pods are still running. Under that CPU contention, a cold start takes more than 180 s. The kubelet kills the container and starts it again, which adds more load. A deploy that bumps fewer services, or a rerun, gets through.

## Fix
Raised the startupProbe to 120 × 5 s = 600 s on all Java Deployments (identity-svc, order-svc, payment-svc, reading-tuvi, reading-astro) and in `templates/k8s/deployment-java.yaml`. The startup probe only gates the first readiness, so a slow start costs nothing once the service is up. Liveness and readiness are unchanged, and verify-deploy's 900 s deadline still covers the window.

## How to catch earlier
Look at restart counts and startup probe events (`kubectl -n apps get pods`, `describe pod`) through the ops-reader tunnel (`ts-prod` container). Argo CD's app health alone does not name the failing resource.

## Escalation
rule: CLAUDE.md, Logging / observability contract: "Java startupProbe windows allow >= 600 s".
