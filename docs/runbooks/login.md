# Runbook: login methods (password, Google, Facebook, Turnstile, email)

What ships on: username/password sign-up and login, the recovery code, Google (already on). What waits for Tuấn: the
Cloudflare Turnstile keys, the Meta (Facebook) app, and an SMTP relay for email. Each is optional; without it the
feature stays off and identity-svc logs one WARN at start. Spec: `docs/superpowers/specs/2026-11-29-auth-password-facebook-design.md`.

Secrets go in the optional Sealed Secret `identity-svc-auth-secrets` (`TURNSTILE_SECRET?`, `FACEBOOK_APP_SECRET?`,
inventory `deploy/k8s/overlays/prod/secrets.tsv`). Never paste a secret into chat, a PR or a commit.

## Order (lesson 2026-11-29: seal in one PR, roll the consumers in a later one)
1. Create the keys below (Turnstile, Meta app).
2. PR A: seal `identity-svc-auth-secrets` (both keys, an empty value is allowed) and add
   `deploy/k8s/overlays/e2e/secrets/identity-svc-auth-secrets.env` (already committed with test values). Merge, wait
   until Argo CD shows the Secret in `apps`.
3. PR B: in `deploy/k8s/overlays/prod/apps/patches/identity-svc.yaml` set `OIDC_FACEBOOK_APP_ID` (public); in
   `patches/web.yaml` set `TURNSTILE_SITE_KEY` (public) and `FACEBOOK_LOGIN: "1"`. identity-svc must restart: an env
   change rolls it; with Turnstile alone, add the pod annotation `platform.dev/identity-svc-auth-secrets-rev: "1"`
   (as `patches/notify-svc.yaml` does for gdrive). identity-svc reads the secret only at start, after the Secret exists.
4. Check: `/vi/dang-nhap` shows the Turnstile box and "Tiếp tục với Facebook"; identity-svc logs no
   `turnstile disabled` / `facebook login disabled` WARN.

Seal with: put the values in `deploy/k8s/overlays/prod/secrets.local/identity-svc-auth-secrets.env` (gitignored):
```
TURNSTILE_SECRET=<secret key from Cloudflare>
FACEBOOK_APP_SECRET=<app secret from Meta>
```
then `scripts/seal-secrets.sh --cert deploy/k8s/overlays/prod/sealed/sealing-cert.crt` and
`bash scripts/k8s-validate.sh --require-sealed deploy/k8s/overlays/prod`.

## 1. Cloudflare Turnstile (free)
1. Cloudflare dashboard → Turnstile → Add widget. Name `xemtuvingay`, hostname `xemtuvingay.com`, mode **Managed**.
2. Copy the **Site key** (public, goes to web `TURNSTILE_SITE_KEY`) and the **Secret key** (`TURNSTILE_SECRET`).
3. Enable both in the same PR B: a site key without the secret shows a widget nobody checks; a secret without the
   site key makes every login fail with "Bước xác minh chống máy chưa qua".
4. Test pair (CI kind e2e, local): site `1x00000000000000000000AA`, secret `1x0000000000000000000000000000000AA`.

## 2. Meta app for Facebook Login
1. https://developers.facebook.com → My Apps → Create app → use case **Authenticate and request data from users with
   Facebook Login** → type **Consumer**. App name `Xem tử vi ngày`, contact email: yours (it stays in Meta, not here).
2. App settings → Basic: App domains `xemtuvingay.com`; Privacy Policy URL `https://xemtuvingay.com/vi/chinh-sach-rieng-tu`;
   Terms URL `https://xemtuvingay.com/vi/dieu-khoan`; **User data deletion → Data deletion instructions URL**
   `https://xemtuvingay.com/vi/xoa-du-lieu`; category Lifestyle; app icon 1024×1024. Copy **App ID** (public:
   `OIDC_FACEBOOK_APP_ID`) and **App secret** (`FACEBOOK_APP_SECRET`).
3. Facebook Login → Settings: Client OAuth login **on**, Web OAuth login **on**, Enforce HTTPS **on**, Use Strict Mode
   **on**, Valid OAuth Redirect URIs exactly `https://xemtuvingay.com/vi/dang-nhap/facebook` (no trailing slash).
   Login from devices **off**, Login with JavaScript SDK **off** (we redirect server-side).
4. Permissions: `public_profile` and `email` only (both standard access, no App Review needed).
5. Switch the app to **Live** (App Mode). In Development mode only app roles can log in.
6. Business verification is not needed for these two permissions.

## 3. Email (Resend, for password-reset and email-verification mails; never a login)
1. Resend → add domain `xemtuvingay.com`, add the SPF/DKIM records it shows in Cloudflare DNS, wait for "Verified".
2. API key with "Sending access" → seal it as `MAIL_PASSWORD` in `identity-svc-secrets` with `MAIL_USERNAME=resend`
   (reseal the whole row: every key of `identity-svc-secrets` must be present).
3. In `patches/identity-svc.yaml`: `MAIL_HOST: smtp.resend.com`, `MAIL_PORT: "587"` (STARTTLS stays required).
4. After a test mail arrives: web `EMAIL_RESET: "1"` in `patches/web.yaml` shows the optional email fields and "Quên mật khẩu"
   by email (the reset link). Until then neither shows and every account recovers with its recovery code.
   Login itself is never by email: magic-link login was removed from the web (identity-svc still has the endpoints).

## 4. Operations
- A user is locked out after many wrong passwords: the lock ends by itself (30 s doubling, at most 1 h). To clear it
  at once: `delete from auth_throttle where scope in ('login_user','login_ip');` (identity db; all users).
- Lost password and lost recovery code, no email, no linked provider: there is no self-service path; the user signs
  up again. Credits can move to the new account only by a manual ledger fix after checking the person out of band
  (`docs/runbooks/payments.md`).
- Metrics: `identity_login_total{method,result}` (password, recovery_code, facebook; ok/failed/throttled).
- Step 2 of the `google_sub` move: after this release is verified, a migration drops the
  `account_google_sub_mirror` trigger and `account.google_sub` (code no longer reads it).
