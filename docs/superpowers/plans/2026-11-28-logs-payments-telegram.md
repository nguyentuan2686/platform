# Plan: durable logs, top-up Telegram, daily Excel report

Spec: `docs/superpowers/specs/2026-11-28-logs-payments-telegram-design.md`. One PR.

## A. Logs (deploy/k8s, scripts)
1. Red: k8s-validate self-test fixture: a writable hostPath `/var/lib/otelcol` in a non-collector workload is still
   rejected. Green: narrow `hostpath-root` exception for DaemonSet `otel-collector`.
2. otel-collector: `file_storage` extension + hostPath volume, `filelog.storage`, `start_at: beginning`, include
   heartbeat pod logs, exporter `sending_queue.storage`, self-telemetry scrape job `otelcol`.
3. heartbeat.sh prints one line per run (ok or skipping).
4. lgtm: Loki `-store.retention=720h`; e2e-observability expects 30d.
5. Red: promtool tests for `log-pipeline-down` (fires on no exports, fires on missing metric, silent while exporting).
   Green: rule + Vietnamese summary/service, metric-names.txt, ALERT_UIDS, runbook section.
6. `log-export.sh` + CronJob (logcli export -> rclone upload, skip/require like backup.sh) with a shell test in
   `scripts/test/` (skip path, require path, dates).

## B. notify-svc top-up messages
1. Domain (red first): `TopUp` from PaymentSucceeded data, VND formatting `50.000đ`, package labels, message text,
   VN-time formatting; stale check (1h).
2. Migration `0002`: `payments`, `telegram_outbox`.
3. Application: `PaymentService::record` (payment + outbox in the tx, stale = no outbox) with in-memory fakes.
4. Adapters: `PaymentSucceededHandler` (parse, malformed handling), Postgres repo, Telegram client (no token in
   errors), outbox sender loop.
5. Wiring: second consumer, sender task; config `TELEGRAM_BOT_TOKEN`/`TELEGRAM_CHAT_ID` (both or neither),
   `PROMETHEUS_URL`, `GRAFANA_URL`.
6. Contract test against `payment-succeeded.v1.schema.json`; schema description lists notify-svc.

## C. Daily Excel report (replaces the Telegram summary)
1. reading-tuvi (red first): `LlmMetricsPort` + `OtelLlmMetricsAdapter` (calls/skips/tokens/cost/answers, budget
   gauge); gateway records them; `LlmUnavailableException.Reason` (refused/truncated); QaService records answers.
2. Collector: kubeletstats `container` + `volume`, k8s_cluster `k8s.container.status.reason`; e2e probe of the names.
3. notify-svc domain `report.rs`: 23:00 day rule and window, verdicts, anomaly rule, fixture `sample()`.
4. Application `ReportService::tick` with fakes: once per day, wait for sources until 23:45, skip without Drive,
   retry the upload for 6h, replace on re-run.
5. Adapters: `report_source.rs` (PromQL + Grafana annotations, alert pairing), `xlsx.rs` (sheet builders + writer),
   `gdrive.rs` (token refresh, find, multipart create/update), migration `0003_daily_reports`.
6. `examples/sample_report.rs` + CI artifact `bao-cao-mau`; `scripts/gdrive-oauth.{sh,py}` + test; runbook
   `docs/runbooks/daily-report.md`; optional secret `gdrive-secrets`.

## D. Deploy and docs
- notify-svc deployment env + optional `notify-telegram-secrets` ref; secrets.tsv row; sealed copy (prod).
- docs/system (flows, secrets, alerts, history line), runbooks (alerts, logs), CLAUDE.md untouched.
- Verify: `scripts/cargo.sh fmt --check`, `clippy`, `test -p notify-svc`, k8s-validate (+ self-test), promtool,
  `scripts/test/*.test.sh` touched, check-system-docs.
