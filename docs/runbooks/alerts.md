# Runbook: cảnh báo (alerts)

Các rule nằm trong `deploy/k8s/platform/grafana/alerting/rules.yaml` (Grafana provisioning, folder `Platform`, group `platform`, đánh giá mỗi 1m). PromQL của chúng có unit test bằng `bash scripts/alerts-promtool.sh`. Thông báo chỉ gửi tới contact point Telegram `telegram` khi Secret tùy chọn `alerting-secrets` (`TELEGRAM_BOT_TOKEN`, `TELEGRAM_CHAT_ID`) tồn tại. Không có Secret này thì các rule vẫn được đánh giá và vẫn hiện trong Grafana (Alerting -> Alert rules). Rule không có dữ liệu thì giữ trạng thái OK (`noDataState: OK`); query lỗi thì là lỗi (`execErrState: Error`). Mỗi tin Telegram gồm vài dòng tiếng Việt (template `telegram.vi` trong `contact-point.tmpl.yaml`): `🔴 Lỗi` hoặc `✅ Đã ổn`, rồi với từng cảnh báo là annotation `summary`, `Dịch vụ: <service annotation>` và giờ bắt đầu hoặc kết thúc theo Asia/Ho_Chi_Minh. Rule nào cũng phải có đủ hai annotation, viết bằng `$labels` (một dấu `$`; `scripts/k8s-validate.sh` kiểm tra việc này). ConfigMap `grafana-alerting` có tên theo hash nội dung, nên sửa rule hoặc template thì lgtm tự khởi động lại.

Xem dữ liệu trong Grafana Explore (datasource Prometheus; Loki cho log, Tempo cho trace).

## error-rate-high
Mức critical. Hơn 5% request tới một service (không tính `/health/*` và các route chạy lâu `/tuvi/qa/readings*`) trả 5xx trong 5m, kéo dài 1m, và service đang nhận hơn 0.01 req/s (để service rảnh chỉ lỗi một lần thì không báo).
- Query đầu tiên: `sum by (job, http_route, http_response_status_code) (rate(http_server_request_duration_seconds_count{http_response_status_code=~"5.."}[5m]))`; Loki `{service_name="<job>"} |= "ERROR"`; trace trong Tempo có `status = error` của service đó.
- Cách sửa thường gặp: deploy hỏng (xem `kubectl -n apps rollout history deploy/<job>` và trả image tag về bản cũ trong `deploy/k8s/overlays/prod/apps/kustomization.yaml`), một phụ thuộc bị sập (Postgres, Redpanda, service khác), hết connection DB.

## latency-p95-high
Mức warning. p95 của `http_server_request_duration_seconds` trên 1s trong 5m ở một service (loại trừ cùng các route như trên), chỉ khi service nhận hơn 0.05 req/s (để một request chậm lúc traffic go-live còn ít thì không báo).
- Query đầu tiên: `histogram_quantile(0.95, sum by (job, http_route, le) (rate(http_server_request_duration_seconds_bucket[5m])))` để tìm route chậm, rồi xem trace chậm trong Tempo.
- Cách sửa thường gặp: query hoặc lời gọi upstream chậm, pod bị CPU throttling hoặc thiếu bộ nhớ (`kubectl -n apps top pod`), khởi động lạnh sau restart (chờ), thiếu index.

## pod-restart-loop
Mức critical. Một container restart từ 3 lần trở lên trong 15m (báo ngay).
- Query đầu tiên: `max by (k8s_namespace_name, k8s_pod_name) (delta(k8s_container_restarts[15m]))`; `kubectl -n <ns> describe pod <pod>` (last state, reason) và `kubectl -n <ns> logs <pod> --previous`.
- Cách sửa thường gặp: OOMKilled (tăng memory request và limit cùng lúc), readiness hoặc startup probe fail, crash vì thiếu hoặc sai secret (so với `deploy/k8s/overlays/prod/secrets.tsv`), image hỏng.

## consumer-lag-rising
Mức warning. Một consumer group của Redpanda có lag trên 100 message và tăng liên tục trong 10m.
- Query đầu tiên: `redpanda_kafka_consumer_group_lag_max` theo `redpanda_group`; dashboard Platform / Messaging (thời gian xử lý và outbox lag); log của consumer.
- Cách sửa thường gặp: consumer sập hoặc crash-loop (xem `pod-restart-loop`), một poison message bị retry mãi, phụ thuộc phía sau chậm. Scale hoặc sửa consumer, rồi theo dõi lag giảm dần.

## disk-usage-high
Mức critical. Filesystem của một node dùng quá 80% trong 10m (`k8s_node_filesystem_usage_bytes / k8s_node_filesystem_capacity_bytes`, lấy từ kubeletstats receiver của collector, tức số liệu filesystem của chính kubelet; không pod nào mount root của host).
- Query đầu tiên: `max by (k8s_node_name) (k8s_node_filesystem_usage_bytes) / max by (k8s_node_name) (k8s_node_filesystem_capacity_bytes)`; trên node: `df -h /` và `du -xh --max-depth=2 / | sort -h | tail`.
- Cách sửa thường gặp: xóa image không dùng (`k3s crictl rmi --prune`), thu gọn log container, kiểm tra retention của Prometheus, Loki và Tempo đang có hiệu lực (Prometheus 15d, Loki 30d, Tempo 168h) và volume telemetry `lgtm-data` không phải thủ phạm, xóa file cũ trong `/var/lib/rancher`. Nếu đĩa đơn giản là quá nhỏ thì nới đĩa.

## deploy-failed
Mức critical. Một application Argo CD ở trạng thái `Degraded` hoặc `Missing` trong 10m (`argocd_app_info{health_status=~"Degraded|Missing"}`, scrape từ `argocd-metrics.argocd.svc.cluster.local:8082`).
- Query đầu tiên: `argocd app get <name>` hoặc Argo CD UI (resource nào không healthy), `kubectl -n argocd get applications`, `scripts/verify-deploy.sh --app <name>`.
- Cách sửa thường gặp: manifest sai hoặc thiếu Secret (ví dụ một sealed secret chưa bao giờ được apply), rollout fail (xem `pod-restart-loop`), một commit CD cần revert. Rule này hoàn toàn không có dữ liệu (ví dụ chưa cài Argo CD) thì không phải cảnh báo.

## backup-skipped
Mức warning. Job `pg-backup` hằng đêm đã bỏ qua vì chưa cấu hình S3 (không có `ops-secrets`, `BACKUP_REQUIRED=0`): dữ liệu không có bản sao nào ngoài host. Mỗi lần bỏ qua, `backup.sh` đẩy `platform_backup_skipped=1` (job `pg-backup`) lên collector. Rule nhìn lại 26h, nên vẫn báo chừng nào backup còn bị bỏ qua, và hết báo một ngày sau lần backup thật đầu tiên.
- Query đầu tiên: `max_over_time(platform_backup_skipped[26h])`; `kubectl -n data logs job/<latest pg-backup job> -c upload` (`backup: S3 not configured, skipping`).
- Cách sửa: seal `ops-secrets` và đặt cả hai `BACKUP_REQUIRED` thành `"1"` trong cùng một PR (`docs/runbooks/go-live.md` §5; check `prod-backup` của `scripts/k8s-validate.sh` bắt hai giá trị này đi cùng nhau), rồi chạy diễn tập restore (§8).

## log-pipeline-down
Mức critical. otel-collector không export được log record nào trong 15m (giữ 5m), tức log mới không tới được Loki. CronJob heartbeat in một dòng mỗi 5 phút và pod của nó được `filelog` đọc, nên pipeline chạy đúng thì luôn export ra gì đó. Thiếu hẳn counter (collector sập, self-scrape hỏng) cũng báo.
- Query đầu tiên: `sum by (exporter) (increase(otelcol_exporter_sent_log_records_total[15m]))`, `increase(otelcol_exporter_send_failed_log_records_total[15m])`, `increase(otelcol_receiver_accepted_log_records_total{receiver="filelog"}[15m])`; `kubectl -n observability get pod -l app=otel-collector`, `kubectl -n observability logs ds/otel-collector`; `kubectl -n data get jobs -l app=heartbeat`.
- Cách sửa thường gặp: collector crash-loop hoặc OOM (tăng memory limit), lgtm sập hoặc từ chối (`send_failed` tăng: xem log lgtm; hàng đợi bền trong `/var/lib/otelcol` sẽ gửi lại khi lgtm chạy lại), CronJob heartbeat bị suspend hoặc fail (khi đó chỉ thiếu canary: kiểm tra log app trong Grafana).
- Độ bền: filelog giữ checkpoint theo từng file và hàng đợi export trong `/var/lib/otelcol` trên host, nên restart collector không làm mất hay nhân đôi dòng log. Dòng log của pod bị xóa trong lúc collector sập thì mất (kubelet xóa file của pod). Loki giữ 30 ngày; CronJob `log-export` chép mỗi ngày lên S3 (`logs/<day>.jsonl.gz`, 90 ngày) khi đã seal `ops-secrets`.

## mail-cap-reached
Mức warning. identity-svc từ chối gửi mail (link xác minh và link đặt lại mật khẩu; metric vẫn giữ tên magic-link cũ) vì chạm trần chung mỗi ngày (`MAIL_DAILY_CAP`, mặc định 200 cho mọi địa chỉ trong 24h trượt): các request đó trả 429 cho tới khi link cũ hết hạn dần. Counter `identity_magic_link_daily_cap_reached_total`.
- Query đầu tiên: `sum by (job) (increase(identity_magic_link_daily_cap_reached_total[1h]))`; Loki `{service_name="identity-svc"} |= "daily mail cap reached"`; các 429 của Traefik trên `/vi/dang-nhap` (giới hạn ở edge theo IP client).
- Nguyên nhân thường gặp: bot rải địa chỉ hàng loạt (giữ nguyên trần; cân nhắc Cloudflare Turnstile, go-live.md §1), hoặc người dùng thật tăng (tăng `MAIL_DAILY_CAP` trong `deploy/k8s/overlays/prod/apps/patches/identity-svc.yaml`, trong giới hạn quota ngày của nhà cung cấp SMTP).

## mail-client-cap-hits
Mức warning. identity-svc đã bỏ hơn 10 request gửi mail (xác minh, đặt lại mật khẩu) trong một giờ vì chạm trần theo client (`MagicLinkPolicy.CLIENT_DAILY_MAX`, 20 mỗi IP client trong 24h trượt, khóa theo HMAC của địa chỉ IPv4 hoặc IPv6 /64 mà web gửi qua `X-Client-Ip`). Bên gọi vẫn nhận 202, nên người dùng chỉ thấy là không có mail đến. Counter `identity_magic_link_client_cap_reached_total` (không có label client).
- Query đầu tiên: `sum by (job) (increase(identity_magic_link_client_cap_reached_total[1h]))`; các 429 của Traefik trên `/vi/dang-nhap` và trên các POST Server Action.
- Nguyên nhân thường gặp: một bot rải địa chỉ (trần đang làm đúng việc; Turnstile trên form đăng nhập chặn sớm hơn), hoặc nhiều người dùng thật đứng sau cùng một NAT nhà mạng hoặc IP văn phòng (tăng `CLIENT_DAILY_MAX` trong một PR, hoặc hướng họ sang đăng nhập Google).

## Quyền của collector và rủi ro còn lại
- DaemonSet OpenTelemetry collector chạy root chỉ để đọc log pod thuộc root dưới `/var/log/pods` (hostPath read-only, đường dẫn hẹp nhất). Nó không mount gì khác của host: hostPath chỉ được là `/var/log/pods` hoặc `/var/log/containers`, mọi container mount read-only (check `hostpath-root` của `scripts/k8s-validate.sh` là allowlist, sai thì build fail; vì vậy root của host, `/var`, `/etc`, `/var/lib/rancher` và `/etc/rancher` không bao giờ tới được pod). Lý do: một pod có quyền vào root của host cộng với ServiceAccount token thì đọc được k3s token và mọi Secret.
- Nó có mang một ServiceAccount token với quyền chỉ đọc toàn cluster đối với các resource của receiver `k8s_cluster` cộng `nodes/stats` (kubeletstats). Nó không đọc Secret. Rủi ro còn lại: collector bị chiếm (nó nghe OTLP trong cluster) có thể đọc log pod của namespace `apps` và trạng thái cluster. Chấp nhận. Muốn thu hẹp hơn: chuyển `k8s_cluster` và `kubeletstats` sang một Deployment nhỏ chạy non-root và bỏ token khỏi DaemonSet (dù sao cũng cần khi lên cluster nhiều node, xem ADR 0004).
- Telegram token được init container render chỉ vào một emptyDir trên bộ nhớ (mode 0600), không bao giờ vào environment của container Grafana. Nó chỉ được render lúc pod khởi động. Trên prod, init container chờ `alerting-secrets` (ref không optional) và pod template mang `platform.dev/alerting-secrets-rev` (`deploy/k8s/overlays/prod/platform/kustomization.yaml`): tăng giá trị này trong PR re-seal secret và Argo CD tự restart lgtm (làm tay: `sudo kubectl -n observability rollout restart deployment/lgtm`). Sau đó kiểm tra contact point `telegram` (`docs/runbooks/go-live.md` §8). Có chat id mà không có token thì init container `alerting-render` ghi log `alerting: WARN ...`. Xóa `alerting-secrets` về sau không xóa contact point hay policy mà Grafana đã lưu: xóa chúng trong Grafana (Alerting -> Contact points / Notification policies) hoặc tạo lại state Grafana của pod.
