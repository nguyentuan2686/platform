# R2 object-scoped token: rclone needs no_check_bucket

- Date: 2026-12-06
- Tags: infra

## Symptom
From 00:41 on 2026-12-03 (11 minutes after the first `log-export` run with `BACKUP_REQUIRED=1`, PR #92) the
Telegram alert "Argo CD báo Degraded hoặc Missing" fired every 4 h for `prod-platform` and `root`.

## Root cause
(Confirmed 2026-12-06 from the Job logs: `CreateBucket ... 403 AccessDenied` on 03, 04 and 05/12.)
The R2 access key is scoped to Object Read & Write on bucket `xemtuvingay-backup` only. By default rclone checks
that the bucket exists and creates it if not; an object-scoped R2 token may not do that, so `rclone copy` failed.
Cloudflare's rclone guide says such tokens need `no_check_bucket = true`. The failed Job made the CronJob, and with
it `prod-platform` (and `root`, which aggregates it), Degraded. The scripts had only been tested with a stub rclone,
and PR #92 enabled them without a real upload first.

## Fix
`no_check_bucket=true` in every rclone S3 remote: `backup.sh`, `log-export.sh`, `scripts/templates/pg-restore-job.yaml`.
The e2e MinIO had relied on rclone creating the bucket (kind-e2e failed with NoSuchBucket on the first push); it now
creates it at start (`MINIO_DEFAULT_BUCKETS`), as prod has the bucket before any job runs.

## How to catch earlier
When a credential or target for a job changes, run the job once in prod (or against the real target) before
switching its failure mode to "required", and read the provider's tool notes for scoped tokens.

## Escalation
none (first occurrence)
