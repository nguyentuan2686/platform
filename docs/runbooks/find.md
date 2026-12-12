# Runbook: Find Anything (find-svc + web-find)

Sản phẩm tìm người và tìm giấy tờ thất lạc. M1 mới có trong compose, CI và kind e2e; **chưa lên prod** (chờ tên miền). Đặc tả: `docs/superpowers/specs/2026-12-12-find-anything-design.md`; kế hoạch: `docs/superpowers/plans/2026-12-12-find-m1-foundation.md`.

## 1. Chạy local
Máy dev yếu, chỉ chạy tập con:

```sh
docker compose -f deploy/local/docker-compose.yml --profile app up -d --build --no-deps postgres redpanda mailpit identity-svc find-svc web-find
```

- Nếu volume `pgdata` có từ trước khi có db `find`, chạy `docker compose -f deploy/local/docker-compose.yml down -v` một lần để `init-db.sql` tạo db `find`.
- Web: http://localhost:3003, find-svc: http://localhost:8088, Mailpit (mail liên kết): http://localhost:8025.
- Bộ nhớ: `find-svc` 512m, `web-find` 384m (giới hạn trong compose).

## 2. Biến môi trường
| Biến | Service | Local | Ghi chú |
|---|---|---|---|
| `FIND_DOC_PEPPER` | find-svc | giá trị test trong compose | **Secret.** Khóa HMAC cho số giấy tờ; đổi hoặc mất thì các khóa đối chiếu cũ không khớp |
| `INTERNAL_API_TOKEN` | find-svc, web-find, identity-svc | giá trị test | **Secret**, cùng giá trị ở cả ba |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | find-svc | db `find`, user `find` | Mật khẩu DB prod là secret |
| `IDENTITY_SVC_URL` | find-svc, web-find | `http://identity-svc:8084` | |
| `FIND_SVC_URL` | web-find | `http://find-svc:8088` | |
| `WEB_FIND_ORIGIN` | web-find | `http://localhost:3003` | Origin công khai, kiểm tra cùng origin |
| `COOKIE_SECURE` | web-find | `0` | `1` trên prod |
| `FIND_PUBLIC_INDEX` | web-find | `0` | `1` mới cho công cụ tìm kiếm lập chỉ mục; để `0` đến khi mở công khai |
| `NEXT_PUBLIC_APP_NAME` | web-find | `Find Anything` | Đọc lúc build |
| `TURNSTILE_SITE_KEY` | web-find | trống | Trống thì không hiện widget |
| `FIND_WEB_BASE_URL`, `FIND_MAIL_FROM`, `FIND_BRAND` | identity-svc | xem `deploy/local/.env.example` | Link và người gửi mail của trang `find` |
| `FIND_OIDC_REDIRECT_URIS`, `FIND_OIDC_FACEBOOK_REDIRECT_URIS` | identity-svc | trống | Callback Google/Facebook của trang `find` |

Danh sách đầy đủ của web-find: `services/web-find/README.md`.

## 3. Secret
- Prod (sau khi có tên miền), ba secret, seal bằng `scripts/seal-secrets.sh` theo `deploy/k8s/overlays/prod/secrets.tsv`, không bao giờ vào Git:
  - `find-svc-secrets` (ns `apps`): `DB_USER`, `DB_PASSWORD`, `INTERNAL_API_TOKEN`, `FIND_DOC_PEPPER`.
  - `postgres-find-secrets` (ns `data`): `FIND_DB_PASSWORD`. **Phải bằng `DB_PASSWORD` của find-svc** (cùng mật khẩu của user `find`; Postgres đọc tên `FIND_DB_PASSWORD`, find-svc đọc tên `DB_PASSWORD`).
  - `web-find-secrets` (ns `apps`): `INTERNAL_API_TOKEN`, `TURNSTILE_SITE_KEY`. `INTERNAL_API_TOKEN` giống nhau ở find-svc, web-find và identity-svc.
- Lưu bản gốc `FIND_DOC_PEPPER` trong password manager: mất pepper là mất khả năng đối chiếu số giấy tờ đã đăng.
- **Tạo user và database `find` trên prod bằng tay, trước khi seal và deploy find-svc.** `deploy/k8s/platform/postgres/init-db.sh` chỉ chạy khi PGDATA còn trống (lần khởi tạo đầu), nên với Postgres đã chạy thì secret `postgres-find-secrets` không tự tạo gì. Chạy trong pod Postgres (đặt `FIND_DB_PASSWORD` thành mật khẩu đã sinh, cùng giá trị với `DB_PASSWORD`):
  ```sh
  kubectl -n data exec -i postgres-0 -- sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d postgres' <<SQL
  CREATE USER find WITH PASSWORD '$FIND_DB_PASSWORD';
  CREATE DATABASE find OWNER find;
  SQL
  ```
  (Tên pod, user quản trị và namespace: kiểm tra bằng `kubectl -n data get pods` và `deploy/k8s/platform/postgres/init-db.sh`.)
- Gộp PR này làm pod Postgres prod khởi động lại một lần (thêm `envFrom` tùy chọn `postgres-find-secrets`); chờ một lúc ngắn dịch vụ không kết nối được DB, rồi tự phục hồi.
- Bản test cho local nằm trong `deploy/local/docker-compose.yml` và `deploy/local/.env.example`, không phải secret thật.

## 4. Smoke và kiểm tra
- Smoke: `scripts/smoke-find.sh http://localhost:8088 [IDENTITY_URL]` (đăng ký bằng mật khẩu, hồ sơ, tin của bốn lĩnh vực, danh sách theo tỉnh, ảnh JPEG, xóa tin). Chạy trong CI job `k8s-e2e`.
- find-svc: `mvn -q verify -pl services/find-svc -am` (build, test, Spotless, ngưỡng coverage).
- web-find (không cài Node, dùng Docker):
  ```sh
  docker run --rm -v "$PWD:/src:ro" -v npmcache:/root/.npm node:22-alpine sh -c "mkdir -p /w && cd /src && tar cf - --exclude=node_modules --exclude=.next package.json package-lock.json packages services/web services/web-astro services/web-find | tar xf - -C /w && cd /w && npm ci && cd services/web-find && npm run lint && npm run typecheck && npm test && npm run build && npm run check:bundle"
  ```
- E2E web-find: `npm run e2e` trong `services/web-find` (npm workspace: `npm ci` ở gốc repo, chép mã nguồn chứ không bind-mount), chạy trong ảnh Playwright (`mcr.microsoft.com/playwright:v1.65.1-noble`) như `docs/runbooks/web.md`.

## 5. Việc chờ anh (Tuấn)
1. **Tên miền** cho Find Anything. Sau đó mới đăng ký prod (`scripts/new-service.sh --prod find-svc` và web-find), seal secret, đặt `FIND_WEB_BASE_URL`, `WEB_FIND_ORIGIN`, `COOKIE_SECURE=1`.
2. **Ảnh QR donate** để thay chỗ giữ trên trang "cảm ơn".
3. **AdSense / Ad Manager**: đăng ký tài khoản, thêm mã quảng cáo (M1 chưa có quảng cáo).
4. **OTP** (xác minh số điện thoại) và **đăng ký kinh doanh / thủ tục mạng xã hội** trước khi mở công khai (tin chứa thông tin người và giấy tờ, cần xong thủ tục pháp lý này rồi mới bật `FIND_PUBLIC_INDEX=1`).
5. **Google login**: tạo OAuth client (hoặc thêm callback vào client hiện có) với callback `https://<domain>/api/auth/google/callback`, rồi điền `FIND_OIDC_REDIRECT_URIS` và client id/secret theo `docs/runbooks/login.md`.
