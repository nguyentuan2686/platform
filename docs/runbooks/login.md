# Runbook: các cách đăng nhập (mật khẩu, Google, Facebook, Turnstile, email)

Đã bật: đăng ký và đăng nhập bằng username/mật khẩu, mã khôi phục, Google (đã bật). Đang chờ Tuấn: key
Cloudflare Turnstile, app Meta (Facebook), và một SMTP relay cho email. Mỗi thứ đều tùy chọn; chưa có thì
tính năng đó tắt và identity-svc ghi một dòng WARN lúc khởi động. Spec: `docs/superpowers/specs/2026-11-29-auth-password-facebook-design.md`.

Secret nằm trong Sealed Secret tùy chọn `identity-svc-auth-secrets` (`TURNSTILE_SECRET?`, `FACEBOOK_APP_SECRET?`,
danh mục ở `deploy/k8s/overlays/prod/secrets.tsv`). Không bao giờ dán secret vào chat, PR hay commit.

## Thứ tự (lesson 2026-11-29: seal trong một PR, roll các service dùng nó ở PR sau)
1. Tạo các key bên dưới (Turnstile, app Meta).
2. PR A: seal `identity-svc-auth-secrets` (cả hai key, cho phép giá trị rỗng) và thêm
   `deploy/k8s/overlays/e2e/secrets/identity-svc-auth-secrets.env` (đã commit sẵn với giá trị test). Merge, chờ
   tới khi Argo CD hiện Secret trong `apps`.
3. PR B: trong `deploy/k8s/overlays/prod/apps/patches/identity-svc.yaml` đặt `OIDC_FACEBOOK_APP_ID` (công khai); trong
   `patches/web.yaml` đặt `TURNSTILE_SITE_KEY` (công khai) và `FACEBOOK_LOGIN: "1"`. identity-svc phải restart: đổi env
   thì nó tự roll; nếu chỉ có Turnstile, thêm annotation cho pod `platform.dev/identity-svc-auth-secrets-rev: "1"`
   (như `patches/notify-svc.yaml` làm cho gdrive). identity-svc chỉ đọc secret lúc khởi động, sau khi Secret đã tồn tại.
4. Kiểm tra: `/vi/dang-nhap` hiện ô Turnstile và nút "Tiếp tục với Facebook"; identity-svc không ghi WARN
   `turnstile disabled` / `facebook login disabled`.

Seal bằng cách: đặt giá trị vào `deploy/k8s/overlays/prod/secrets.local/identity-svc-auth-secrets.env` (đã gitignore):
```
TURNSTILE_SECRET=<secret key from Cloudflare>
FACEBOOK_APP_SECRET=<app secret from Meta>
```
rồi chạy `scripts/seal-secrets.sh --cert deploy/k8s/overlays/prod/sealed/sealing-cert.crt` và
`bash scripts/k8s-validate.sh --require-sealed deploy/k8s/overlays/prod`.

## 1. Cloudflare Turnstile (miễn phí)
1. Cloudflare dashboard → Turnstile → Add widget (Thêm widget). Tên `xemtuvingay`, hostname `xemtuvingay.com`, mode **Managed**.
2. Chép **Site key** (công khai, đưa vào `TURNSTILE_SITE_KEY` của web) và **Secret key** (`TURNSTILE_SECRET`).
3. Bật cả hai trong cùng PR B: có site key mà không có secret thì hiện một widget không ai kiểm tra; có secret mà không có
   site key thì mọi lần đăng nhập đều lỗi "Bước xác minh chống máy chưa qua".
4. Cặp test (CI kind e2e, local): site `1x00000000000000000000AA`, secret `1x0000000000000000000000000000000AA`.

## 2. App Meta cho Facebook Login
1. https://developers.facebook.com → My Apps → Create app → use case **Authenticate and request data from users with
   Facebook Login** → type **Consumer**. Tên app `Xem tử vi ngày`, email liên hệ: email của anh (chỉ nằm ở Meta, không ghi ở đây).
2. App settings → Basic: App domains `xemtuvingay.com`; Privacy Policy URL `https://xemtuvingay.com/vi/chinh-sach-rieng-tu`;
   Terms URL `https://xemtuvingay.com/vi/dieu-khoan`; **User data deletion → Data deletion instructions URL**
   `https://xemtuvingay.com/vi/xoa-du-lieu`; category Lifestyle; app icon 1024×1024. Chép **App ID** (công khai:
   `OIDC_FACEBOOK_APP_ID`) và **App secret** (`FACEBOOK_APP_SECRET`).
3. Facebook Login → Settings: Client OAuth login **on**, Web OAuth login **on**, Enforce HTTPS **on**, Use Strict Mode
   **on**, Valid OAuth Redirect URIs đúng chính xác `https://xemtuvingay.com/vi/dang-nhap/facebook` (không có dấu `/` ở cuối).
   Login from devices **off**, Login with JavaScript SDK **off** (mình redirect phía server).
4. Permissions: chỉ `public_profile` và `email` (cả hai là standard access, không cần App Review).
5. Chuyển app sang **Live** (App Mode). Ở Development mode chỉ những người có vai trò trong app mới đăng nhập được.
6. Không cần Business verification cho hai permission này.

## 3. Email (Resend, cho mail đặt lại mật khẩu và mail xác minh email; không bao giờ dùng để đăng nhập)
1. Resend → thêm domain `xemtuvingay.com`, thêm các bản ghi SPF/DKIM mà Resend hiện ra vào DNS Cloudflare, chờ "Verified".
2. API key có quyền "Sending access" → seal nó thành `MAIL_PASSWORD` trong `identity-svc-secrets` với `MAIL_USERNAME=resend`
   (seal lại cả dòng: mọi key của `identity-svc-secrets` đều phải có mặt).
3. Trong `patches/identity-svc.yaml`: `MAIL_HOST: smtp.resend.com`, `MAIL_PORT: "587"` (STARTTLS vẫn bắt buộc).
4. Sau khi nhận được một mail test: đặt `EMAIL_RESET: "1"` của web trong `patches/web.yaml` để hiện các ô email tùy chọn và "Quên mật khẩu"
   qua email (link đặt lại). Trước đó cả hai đều ẩn và mọi tài khoản khôi phục bằng mã khôi phục.
   Bản thân việc đăng nhập không bao giờ qua email: đăng nhập bằng magic link đã bị gỡ khỏi web (identity-svc vẫn còn các endpoint).

## 4. Vận hành
- Người dùng bị khóa sau nhiều lần sai mật khẩu: khóa tự hết (30 s, nhân đôi mỗi lần, tối đa 1 h). Muốn gỡ
  ngay: `delete from auth_throttle where scope in ('login_user','login_ip');` (db identity; áp dụng cho mọi người dùng).
- Mất cả mật khẩu và mã khôi phục, không có email, không liên kết provider nào: không có cách tự khôi phục; người dùng đăng ký
  lại. Credit chỉ chuyển sang tài khoản mới được bằng cách sửa ledger thủ công sau khi xác minh người đó qua kênh khác
  (`docs/runbooks/payments.md`).
- Metric: `identity_login_total{method,result}` (password, recovery_code, facebook; ok/failed/throttled).
- Bước 2 của việc chuyển `google_sub`: sau khi bản phát hành này được verify, một migration sẽ drop trigger
  `account_google_sub_mirror` và `account.google_sub` (code không còn đọc nó).
