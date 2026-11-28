# Runbook: daily Excel report (bao-cao-YYYY-MM-DD.xlsx to Google Drive)

Audience: Tuấn. Spec: `docs/superpowers/specs/2026-11-28-logs-payments-telegram-design.md` §3.

## What it does
- notify-svc builds `bao-cao-YYYY-MM-DD.xlsx` at **23:00 Asia/Ho_Chi_Minh**, covering **00:00–23:00 of that day**.
  The hour 23:00–24:00 is in no report.
- Sheets: Tổng quan (verdicts), Ổn định, Tài nguyên, Doanh thu, LLM, Lưu lượng. There is no user data in any sheet.
- It uploads the file to your Drive folder. A re-run of the same day replaces the file of that name. Nothing goes to
  Telegram (only the top-up messages do).
- One report per day: table `daily_reports` in the `notify` database. If the pod was down at 23:00, the report is
  built when it comes back. If Prometheus or Grafana is down, the report waits until 23:45, then is written with the
  missing lines marked `không lấy được`. A failing upload is retried for 6 hours, then recorded as `upload_failed`.
- Until the four `GDRIVE_*` values exist, the report is generated and the upload skipped. The log says `GDRIVE_* not
  all set` (WARN at startup) and `daily report generated; GDRIVE_* not configured, upload skipped`; the day is
  recorded as `skipped_no_drive`.
- Preview without prod: every CI run of notify-svc uploads the artifact **`bao-cao-mau`** (`bao-cao-mau.xlsx`, built
  from fixture data). Open the run in GitHub Actions, then Artifacts.

## One-time setup (about 15 minutes, all in your own Google account)
Why OAuth and not a service account: a service account has no storage quota in a personal My Drive, so it cannot own
files there. The app uses your account with the narrow scope `drive.file`: it sees only the files it created itself.

1. **Enable the Drive API** on the project: https://console.cloud.google.com/apis/library/drive.googleapis.com?project=project-85e5e65e-2862-4292-a94 → Enable.
2. **OAuth consent screen** (Google Auth Platform → Branding / Audience):
   - User type **External**; app name e.g. `xemtuvingay-report`; your Gmail as support and developer contact.
   - Data access → Add scope `https://www.googleapis.com/auth/drive.file` (non-sensitive).
   - Audience: while it is **Testing**, add your Gmail under Test users. Then click **Publish app → In production**.
     Important: a refresh token of an app left in Testing expires after 7 days. Published but unverified is fine for
     your own account with this scope (Google shows an "unverified app" warning once; click Advanced → continue).
3. **OAuth client**: Clients → Create client → Application type **Desktop app** → name `bao-cao`. Copy the Client ID
   and Client secret.
4. **Drive folder**: in drive.google.com create a folder e.g. `Báo cáo xemtuvingay`, open it, and copy the id at the
   end of the URL (`https://drive.google.com/drive/folders/<FOLDER_ID>`).
5. **Fill the gitignored env file** (in `C:\Claude_AI`, Git Bash):
   ```
   bash scripts/gdrive-oauth.sh
   ```
   The first run creates `deploy/k8s/overlays/prod/secrets.local/gdrive-secrets.env` with empty keys. Open it in an
   editor and paste `GDRIVE_CLIENT_ID=...`, `GDRIVE_CLIENT_SECRET=...` and `GDRIVE_FOLDER_ID=...`. Never paste them in
   a chat.
6. **Get the refresh token**: run `bash scripts/gdrive-oauth.sh` again. It prints a Google link. Open it, choose your
   Gmail and click Allow. The browser shows "Xong". The script writes `GDRIVE_REFRESH_TOKEN` into the same file and
   prints no secret. (It runs Python in Docker and listens on `127.0.0.1:8765` only. Another port: `--port 8899`.)
7. **Seal and deploy**: tell Claude "gdrive-secrets.env đã điền". Claude seals it
   (`scripts/seal-secrets.sh --only gdrive-secrets`), commits the SealedSecret, and the PR's deploy restarts
   notify-svc. After a re-seal: `sudo kubectl -n apps rollout restart deployment/notify-svc`.

## Check that it works
- After 23:00: the file appears in the folder. The notify-svc log has `daily report done` with `status=uploaded` (or
  `replaced`).
- `sudo kubectl -n apps logs deploy/notify-svc | grep -i "daily report"`
- Regenerate a day (for example after fixing the Drive setup): delete its row, and the next minute's tick rebuilds and
  replaces the file (until the next day's 23:00):
  `sudo kubectl -n data exec -it postgres-0 -- psql -U postgres -d notify -c "DELETE FROM daily_reports WHERE day = '2026-11-28'"`

## Troubleshooting
- `token refresh answered 400`: the refresh token was revoked or expired (an app left in Testing, or Google account
  → Security → Third-party access removed). Run step 6 again, then step 7.
- `files.list answered 404` / `files.create answered 404`: wrong `GDRIVE_FOLDER_ID`, or the folder is not yours.
- A sheet line says `không lấy được`: Prometheus or Grafana did not answer by 23:45. See the lgtm pod
  (`docs/runbooks/alerts.md`).
- Lưu lượng says `chưa đủ dữ liệu so sánh`: fewer than 3 earlier days of request data (normal in the first days).
