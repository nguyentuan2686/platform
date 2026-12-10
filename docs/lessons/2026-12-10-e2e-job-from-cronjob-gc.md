# kind e2e: a one-off Job created from a CronJob was garbage-collected before the test read it

- Date: 2026-12-10
- Tags: test | infra

## Symptom
On main after #115, CI job `k8s-e2e` failed in `scripts/e2e-backup.sh`:
`jobs.batch "hb-e2e" not found` and `FAIL heartbeat: hb-e2e did not complete`.
The PR's own k8s-e2e run had passed, and a rerun of the failed jobs was started.

## Root cause
`kubectl create job --from=cronjob/heartbeat` adds an ownerReference to the CronJob. An owned Job counts toward the CronJob's `successfulJobsHistoryLimit`, which is 1 for the heartbeat. The heartbeat also runs on its own schedule every 5 minutes. When a scheduled run finished while the test was waiting, the CronJob controller kept only the newest successful Job and deleted `hb-e2e` before `wait_job` read its Complete condition.

## Fix
`e2e-backup.sh` creates its one-off Jobs with `job_from_cron`, which strips the ownerReference before applying the Job (`--dry-run=client -o yaml`, then yq `del(.metadata.ownerReferences)`). The CronJob's history limit no longer applies to them.

## How to catch earlier
Any test Job made with `kubectl create job --from=cronjob/...` is owned by that CronJob. Check the CronJob's schedule and history limits, or strip the owner.

## Escalation
none (first occurrence)
