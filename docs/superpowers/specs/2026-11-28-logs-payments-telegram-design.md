# Durable logs, top-up messages on Telegram, daily Excel report

- Date: 2026-11-28
- Status: approved by the owner's brief (one PR); choices below are decided, not open
- Plan: `docs/superpowers/plans/2026-11-28-logs-payments-telegram.md`

## 1. Log durability

Today: stdout -> `/var/log/pods/apps_*` -> otel-collector `filelog` (`start_at: end`, no checkpoint) -> OTLP -> Loki in
lgtm (PVC `lgtm-data` 5Gi, Loki 168h).

Audit findings:
- A collector restart loses logs. `start_at: end` with no storage means every line written while the collector was down
  (rollout, OOM, node reboot) is skipped. Lines are also lost when lgtm is down longer than the in-memory retry (5 min),
  and on any collector restart while lines are still queued.
- A pod that crashes keeps its log files (kubelet keeps the previous container's log), so those lines are read. A
  deleted pod's directory is removed by kubelet. The collector polls every 200 ms, so its lines are read before deletion
  unless the collector is down at that moment. That residual risk is accepted (no node agent beyond the collector).

Decisions:
- (a) `file_storage` extension on a hostPath `/var/lib/otelcol` (DirectoryOrCreate, writable, otel-collector only),
  used by `filelog` (`storage`, checkpoints per file) and by the `otlphttp` exporter (persistent `sending_queue`).
  `start_at: beginning`: with checkpoints it only applies to files the collector has never seen, so a file created while
  the collector was down is read from its start. The first rollout re-reads the files still on disk (kubelet keeps about
  10Mi per container): a one-off duplicate, accepted. The k8s-validate `hostpath-root` policy gets one narrow exception:
  path exactly `/var/lib/otelcol`, writable, only in DaemonSet `otel-collector`.
- (b) Retention: Loki 30d (was 168h); Tempo 168h and Prometheus 15d stay. No prod access in this session, so this is an
  estimate. The services log about 1-3 lines per request at ~300-500 B. At the current traffic (well under 10k
  requests/day) that is under ~15 MB/day raw, and Loki compresses about 5-10x, so 30d is under ~100 MB. The PVC (5Gi,
  local-path, not enforced) is dominated by Prometheus; `disk-usage-high` guards the node disk. The daily log export
  prints the exported size, which gives the real volume.
- (c) Off-host copy: CronJob `log-export` (ns data, 00:30 Asia/Ho_Chi_Minh). It exports the previous local day from Loki
  with `logcli` (all streams, jsonl, gzip) and uploads it with rclone to `<bucket>/logs/<YYYY-MM-DD>.jsonl.gz`, kept 90d,
  using the same `ops-secrets` S3 target as pg-backup. Without S3 it logs `log-export: S3 not configured, skipping` and
  exits 0, and fails instead when `BACKUP_REQUIRED=1`, exactly like pg-backup.
- (d) Alert `log-pipeline-down`: no log record exported by the collector for 15m. The metric is
  `otelcol_exporter_sent_log_records_total` from the collector's own telemetry, scraped by its prometheus receiver.
  Idle apps can be silent at night, so the heartbeat CronJob (every 5 min, ns data) now prints a line each run and its
  pods are included in `filelog`: a healthy pipeline always exports something. The expr uses `or vector(0)`, so a
  missing metric (collector down) fires too.

## 2. Telegram on every top-up

notify-svc (the notification service, Rust) consumes `payments.payment-succeeded.v1`: a second consumer, group
`notify-svc-payments`, idempotent through `platform.processed_event`.

- In one transaction it stores a `payments` row (event_id, product_code, amount, currency, paid_at) and an outbox row
  `telegram_outbox(key = "payment:<event_id>", text)`. A sender loop delivers pending outbox rows to the Telegram Bot
  API and marks them sent, retrying with backoff. Kafka never waits for Telegram, and a Telegram outage delays the
  message instead of losing it.
- Message: `💰 Nạp tiền` / `Gói: CREDIT_5 (5 lượt)` / `Số tiền: 50.000đ` / `Lúc: HH:MM dd/MM` (Asia/Ho_Chi_Minh,
  from `paid_at`). USD is shown as `5.00 USD`. No email, phone, name, account number, account id or order id.
- Replay guard: a new consumer group reads the topic from the start. An event whose `paid_at` is more than 1h old is
  stored (it counts in revenue) but not announced, so the first deploy does not replay old top-ups to the phone.
- Secret: optional `notify-telegram-secrets` (ns apps: `TELEGRAM_BOT_TOKEN`, `TELEGRAM_CHAT_ID`), a sealed copy of the
  alerting bot and chat. Without it the outbox still fills and nothing is sent (logged once at startup). The token is
  only in the request URL, never logged: error messages are built without the URL.

## 3. Daily Excel report 23:00 (replaces the Telegram summary; owner's scope change)

Nothing about the report goes to Telegram. Only the per-top-up message (§2) does.

- **What and when:** `bao-cao-YYYY-MM-DD.xlsx`, generated at 23:00 Asia/Ho_Chi_Minh. It covers **00:00–23:00 of that day**
  (stated in the Tổng quan sheet). One report per local day: table `daily_reports` (day = primary key) records the
  outcome. A pod that was down at 23:00 catches up the same day key later (until the next day's 23:00). If Prometheus
  or Grafana does not answer, it retries until 23:45, then writes the report with the missing parts marked `không lấy
  được`.
- **Where it runs:** in notify-svc, next to the revenue projection (`payments`) and the HTTP clients it already has.
  It reads its own database with its own non-superuser role `notify`, and Prometheus and Grafana in the cluster,
  read-only. No other service's database. Revenue comes from the `PaymentSucceeded` projection, not a second
  connection to payment-svc's database.
- **Library: Rust `rust_xlsxwriter`** (MIT/Apache-2.0, pure Rust, actively maintained, writes real .xlsx with formats,
  widths and frozen headers). It adds no JVM job and no second service to deploy or secure. Java + Apache POI would
  mean a new Java CronJob with its own image, its own DB role and copies of the Prometheus/Grafana clients.
- **Sheets** (Vietnamese): Tổng quan (one row per key number plus a green/yellow/red verdict); Ổn định (per container:
  availability from `k8s_container_ready`, requests, 5xx %, p95, restarts, OOMKilled/CrashLoopBackOff from
  `k8s_container_status_reason`; then alerts with start, end, duration and how each ended: auto-resolved / still
  firing / after a pod restart / after a deploy (Argo `argocd_app_sync_total`)); Tài nguyên (per container CPU and
  RAM avg/max vs limits from kubeletstats + k8s_cluster, node disk and each PVC, each with growth vs 24h earlier);
  Doanh thu (per package count and VND total, day total, vs the same hours yesterday; no user identifiers); LLM (per
  provider: calls by outcome, 429s, truncations, skips, declines KHONG_DU_TU_LIEU / NGOAI_PHAM_VI, tokens, spend vs
  monthly budget, and "hết hạn mức" windows = hours in which a provider was skipped for exhaustion; "hạn mức miễn
  phí đủ?" is no when any question failed with all providers exhausted); Lưu lượng (requests per hour per route
  group: web pages, /api/xem-so, Q&A, payment, plus 409/429 per hour). An anomaly is an hour above 3× the median of
  the same hour over the previous 7 days, and at least 20 requests (409/429: at least 10). Each anomaly lists start,
  duration, peak, baseline, the 409/429s served and the alerts during it, and how it ended. With fewer than 3
  previous days of data: `chưa đủ dữ liệu so sánh`.
- **New metrics:** reading-tuvi counters via the OpenTelemetry API, as every Java metric in this repo already does
  (`PlatformMeter`; the agent exports them; there is no Micrometer registry here): `llm.calls{provider,outcome}`,
  `llm.skips{provider,reason}`, `llm.tokens{provider,direction}`, `llm.cost.micro_usd{provider}`,
  `qa.answers{provider,result}`, gauge `llm.budget.micro_usd{provider}`. Collector: kubeletstats `container` and
  `volume` groups, and k8s_cluster `k8s.container.status.reason`.
- **Google Drive:** upload with **Drive v3 REST through reqwest**. That is 3 calls: token refresh, `files.list` by
  name + parent, multipart create or update. A generated client (google-drive3) pulls in hundreds of generated
  types for this, and the OAuth flow is one POST. An OAuth refresh token of the owner's own account, scope
  `drive.file` (a personal My Drive: a service account has no quota there). Re-running a day updates the file with
  that name in the folder, so it never duplicates. Secret `gdrive-secrets` (apps, optional, every key may be empty):
  `GDRIVE_CLIENT_ID`, `GDRIVE_CLIENT_SECRET`, `GDRIVE_REFRESH_TOKEN`, `GDRIVE_FOLDER_ID`. While any is empty, the
  report is generated and the upload skipped with a WARN (recorded `skipped_no_drive`). Tokens are never logged.
  Errors carry no URL or body.
- **One-time setup:** `docs/runbooks/daily-report.md` plus `scripts/gdrive-oauth.sh` (Python stdlib in a pinned Docker
  image, loopback redirect, PKCE). It writes the refresh token into the gitignored
  `secrets.local/gdrive-secrets.env` and prints no secret.
- **Preview:** CI builds `bao-cao-mau.xlsx` from fixture data (`cargo run -p notify-svc --example sample_report`) and
  uploads it as an artifact.
## Out of scope (follow-ups)
- Grafana in lgtm runs anonymous Admin inside the cluster (image default): any pod can call its API. Pre-existing.
- R2 credentials (owner): until then pg-backup and log-export both skip.
