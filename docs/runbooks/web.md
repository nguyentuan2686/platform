# Runbook: web (Next.js BFF, site tử vi)

Giá trị test cho local nằm trong `deploy/local/.env.example`; giá trị thật chỉ qua Sealed Secrets. Secret phía server (`INTERNAL_API_TOKEN`, `ADMIN_API_TOKEN`, `SEPAY_WEBHOOK_SECRET`) không bao giờ tới trình duyệt; log chỉ mang id, không bao giờ có dữ liệu ngày sinh hay email.

## 1. Biến môi trường
| Biến | Local (compose) | Prod |
|---|---|---|
| `WEB_ORIGIN` | `http://localhost:3001` | origin https công khai, **đồng thời là Docker build arg** (canonical URL và sitemap được cố định lúc build) |
| `COOKIE_SECURE` | `0` | `1` (cookie thành `__Host-tv_sid`, Secure) |
| `DEPLOY_ENV` | `local` | `prod` |
| `DEV_PAYMENT_SIMULATOR` | `1` (chỉ trong compose) | **không bao giờ đặt**; `DEPLOY_ENV=prod` cũng ép tắt nó |
| `ADMIN_ACCOUNT_IDS` | rỗng (không ai) | danh sách UUID tài khoản cách nhau bằng dấu phẩy, qua env hoặc Sealed Secret, không bao giờ vào Git |
| `ADMIN_API_TOKEN` | giá trị test | Sealed Secret; rỗng thì `/vi/quan-tri` trả 404 |
| `GOOGLE_LOGIN` | `0` | `1` (bật từ 2026-11-29) |
| `FACEBOOK_LOGIN` | `0` | `1` khi đã có app Meta (`login.md` §2) |
| `EMAIL_RESET` | `1` (Mailpit) | `0` cho tới khi SMTP relay chạy: ẩn các ô email tùy chọn và đặt lại mật khẩu qua mail (`login.md` §3); email không bao giờ là cách đăng nhập |
| `TURNSTILE_SITE_KEY` | rỗng | site key Turnstile công khai, đi cùng `TURNSTILE_SECRET` của identity-svc (`login.md` §1) |
| `SEPAY_WEBHOOK_AUTH` / `SEPAY_WEBHOOK_SECRET` | giá trị test | **không đặt trên web ở prod**: chỉ trình giả lập thanh toán dev dùng chúng (bị ép tắt khi `DEPLOY_ENV=prod`); secret chỉ nằm ở payment-svc |
| `QA_STREAM_TIMEOUT_MS` | `95000` | `95000` |
| `PAGE_VIEW_FLUSH_MS` | không đặt (60000) | không đặt (60000): nhịp web gửi lượt xem đã gom cho identity-svc; e2e đặt `1000` |
| `NEXT_MANUAL_SIG_HANDLE` | không đặt (Next tự tắt, không gửi nốt lượt xem) | `true`, đặt sẵn trong image (Dockerfile): `lib/shutdown.ts` đóng server, gửi nốt lượt xem, rồi thoát |

## 2. Deploy prod
1. Build image với `--build-arg WEB_ORIGIN=https://<public domain>`; đặt cùng `WEB_ORIGIN` lúc chạy (kiểm tra CSRF Origin so với giá trị này). CI làm cả hai từ `deploy/k8s/overlays/prod/domain/domain.yaml` (`scripts/web-origin.sh` cho build arg, replacements của prod overlay cho lúc chạy).
2. Prod overlay đặt `DEPLOY_ENV=prod`, `COOKIE_SECURE=1`, và không có `DEV_PAYMENT_SIMULATOR`.
3. Đăng nhập Google: thêm `${WEB_ORIGIN}/vi/dang-nhap/google` vào `OIDC_REDIRECT_URIS` của identity-svc, đặt client id và secret ở đó, rồi `GOOGLE_LOGIN=1` trên web.
4. Admin: tài khoản có cờ `admin` của identity (hoặc nằm trong `ADMIN_ACCOUNT_IDS`) mở `/vi/quan-tri` (Tổng quan); hàng "chưa khớp" ở `/vi/quan-tri/thanh-toan` (xem `payments.md`).
5. Xem số (`/vi/xem-so/*`, route `/api/xem-so`): không có cài đặt nào ở web; quota 2 lần/ngày và trần theo IP nằm ở reading-tuvi (`NUMBER_CHECK_*`, key `NUMBER_CHECK_HMAC_KEY` trong `reading-tuvi-secrets`), `/api/xem-so` nằm sau `web-strict` (20/phút/IP). Số chỉ nằm trong body POST, không bao giờ ghi log.
6. Gói dùng chung `packages/web-core` (`@platform/web-core`): web tử vi và web chiêm tinh là hai npm workspace của `package.json` ở gốc repo, chỉ có một `package-lock.json` ở gốc. Image build từ gốc repo (`docker build -f services/web/Dockerfile .`) và chạy `node services/web/server.js` trong `/app`. Sửa `packages/web-core` thì CI build, test và publish lại cả hai image web. Mỗi web khai báo cookie, route, upstream và lời nhắn của mình trong `src/lib/site.ts`.

## 3. Chạy full-stack ở local (máy yếu)
Nặng: mỗi lần chỉ chạy một, không có lgtm, order-svc hay notify-svc.
1. `docker compose -f deploy/local/docker-compose.yml --profile app up -d --build --no-deps postgres redpanda mailpit chart-svc reading-tuvi identity-svc payment-svc web` (`pgdata` cũ chưa có db `identity`/`payment` thì cần chạy `down -v` một lần).
2. `scripts/smoke-web.sh http://localhost:3001`.
3. Luồng đầy đủ: `docker run --rm --network host -v "$PWD:/w" -w /w mcr.microsoft.com/playwright:v1.65.1-noble sh -c "npm ci && cd services/web && npx playwright test -c playwright.stack.config.ts"` (cài ở gốc repo vì web là một npm workspace).
4. `docker stats --no-stream`, rồi `docker compose -f deploy/local/docker-compose.yml --profile app down -v`.

## 4. Việc của chủ dự án (Tuấn), không việc nào chặn merge
1. Tài khoản và webhook SePay, tài khoản PayPal (xem `payments.md`).
2. Key Turnstile và app Meta cho đăng nhập Facebook (`login.md`).
3. Một dịch vụ email cho mail đặt lại mật khẩu và mail xác minh (`MAIL_*` của identity-svc, `login.md` §3).
4. Key Groq và Gemini (xem `llm-gateway.md`).
5. Hosting và tên miền (Plan 4).
6. Một kế toán, và luật sư rà soát các trang quyền riêng tư, điều khoản và hoàn tiền (thông tin người bán cho thông báo thương mại điện tử).
