# Login: username/password and Facebook, next to Google

Date: 2026-11-29. Status: design approved (owner decisions 1–7 relayed by the coordinating session), one PR.

## Problem
Prod logs in with Google (being enabled, PR #80) and email magic links, and prod has no SMTP relay yet, so magic links fail
with 503. Buying credits (`/vi/mua`) needs an account, so login is on the critical path. Many users have no Google account
or will not use it. This adds username/password (no email needed) and Facebook login, keeps the guest → account merge and
the session model, and lets a logged-in user link Google/Facebook as more ways into the same account.

## Non-goals
- No change to sessions (opaque bearer, SHA-256 stored, 30-day account session), to the guest merge or to entitlements.
- **No login by email (owner correction, 2026-11-29).** The only ways in are username + password and Google/Facebook SSO.
  The web has no magic-link form, page (`/vi/dang-nhap/xac-nhan` is gone) or route; the optional email serves only the
  password reset link. The magic-link endpoints remain in identity-svc, unreachable from the web, and go in a follow-up.
- No email login by password (login is by username), no 2FA, no account deletion flow (the data-deletion page explains
  the manual path).

## 1. Data model (Flyway `V7__login_methods.sql`, identity db)
- `account.email` becomes NULLABLE. The `UNIQUE` constraint stays (Postgres allows many NULLs). Every non-null
  `account.email` is a **verified** address (magic link, Google `email_verified`, the verification link of §3), so code
  that trusts it (magic-link upsert, Google login) stays correct.
- `account.display_name text NULL` (≤ 60 chars, from Facebook `name`), `account.avatar_url text NULL` (reserved: Facebook
  picture URLs expire, so nothing writes it yet). Minimal PII: no birthday, no friends, no profile link.
- `account_credential(account_id uuid PK REFERENCES account, username citext NOT NULL UNIQUE, password_hash text NOT NULL,
  recovery_code_sha256 bytea NULL, pending_email text NULL, created_at, updated_at)`. `citext` gives the case-insensitive
  uniqueness (the extension is created in the migration; usernames are also normalized to lower case).
- `account_identity(provider text CHECK IN ('google','facebook'), subject text, account_id uuid REFERENCES account,
  created_at, PRIMARY KEY (provider, subject), UNIQUE (account_id, provider))`: at most one identity per provider per
  account.
- `account_token(token_sha256 bytea PK, account_id, purpose CHECK IN ('verify_email','reset_password'), email text NULL,
  client_key text NULL, created_at, expires_at, used_at)`: single-use mail links, only the SHA-256 is stored.
- `auth_throttle(scope text, key text, failures int, locked_until timestamptz NULL, updated_at, PRIMARY KEY (scope, key))`:
  login/sign-up/recovery throttles (§2.4). `key` is an HMAC (never a raw username or IP).
- `oidc_login` gains `provider text NOT NULL DEFAULT 'google'` and `link_account_id uuid NULL` (a state started to link,
  not to log in).
- Google subject migration, two safe steps:
  1. **This PR**: copy `account.google_sub` into `account_identity('google', sub)`; a trigger mirrors any later write of
     `google_sub` (from an old pod during the rolling update) into `account_identity`. New code reads and writes only
     `account_identity`. The column gets `COMMENT 'deprecated: account_identity'`.
  2. **Follow-up PR** (after this one is deployed and verified): `V8` drops the trigger and the column.
- Credits and tier stay derived from `credit_ledger` and `pass`; no balance column and no view (nothing needs one).

### Deviation from decision 1 (throttle columns)
Decision 1 put `failed_count, locked_until` on `account_credential`. They live in `auth_throttle` instead, keyed by an
HMAC of the normalized username: a lockout must look the same for a username that does not exist, otherwise "locked"
answers enumerate usernames (decision 2, generic errors). One table also serves the per-IP limits.

## 2. Username/password
### 2.1 Rules (domain)
- `Username`: 3–30 chars of `[a-z0-9._-]`, normalized by `strip().toLowerCase(Locale.ROOT)`, must start and end with a
  letter or digit, no `..`. Case-insensitive (`TuanNA` = `tuanna`).
- `PasswordPolicy`: 10–128 chars (the cap bounds hashing cost), not all one character, not equal to or containing the
  username, not in the common-password list (`common-passwords.txt` on the classpath, ~150 lower-cased entries of ≥ 10
  chars incl. Vietnamese ones like `anhyeuem123`, compared lower-cased). Errors name the field and a fixed rule, never the
  value.
- `RecoveryCode`: 20 Crockford base32 chars from 100 random bits, shown as `XXXXX-XXXXX-XXXXX-XXXXX`; input is normalized
  (upper case, `-`/spaces removed, `O→0`, `I/L→1`). High entropy, so SHA-256 is stored, not a slow hash.

### 2.2 Hashing
Argon2id via Spring Security's `Argon2PasswordEncoder` (Bouncy Castle `bcprov-jdk18on`), OWASP minimum: m = 19 MiB,
t = 2, p = 1, 16-byte salt, 32-byte hash. A semaphore allows 4 concurrent hashes (≤ 76 MiB on a 512 MiB pod); a request
that waits > 5 s gets 503 (`urn:problem:upstream-unavailable`). A login for an unknown username verifies against a dummy
hash computed at startup, so timing does not reveal existence. `PasswordHasherPort` (application) hides the library.

### 2.3 Endpoints (identity-svc, contract `contracts/openapi/identity-svc.yaml`)
All take the optional guest bearer (merge, as today) and `X-Client-Ip`; sign-up, login, recovery and reset requests take
`turnstile_token`.
- `POST /auth/password/signup {username, password, email?, turnstile_token?}` → 201 `PasswordSignup` = `LoginSession` +
  `recovery_code` + `email_verification` (`none` | `sent` | `not_sent`). Creates the account (email NULL), the credential,
  the signup bonus, merges the guest. A recovery code is **always** issued at sign-up (deviation, see below). If `email` is
  given it goes to `pending_email` and a verification mail is sent; a mail failure is logged and reported as `not_sent`,
  the sign-up still succeeds. Username taken → 409 `reason: username_taken` (sign-up cannot hide this; Turnstile and the
  sign-up throttle limit enumeration). Bad username/password → 400 with field errors.
- `POST /auth/password/login {username, password, turnstile_token?}` → 200 `LoginSession`, or 401 (same body for unknown
  user and wrong password), or 429 `reason: login_throttled` with `retry_after_s` (same for unknown and known usernames).
- `POST /auth/password/recover {username, recovery_code, new_password, turnstile_token?}` → 200 `PasswordRecovered` =
  `LoginSession` + new `recovery_code` (rotated; the old one is dead). Revokes every other session of the account.
  Generic 401 / 429 like login (scope `recover`).
- `POST /auth/password/reset-requests {login, turnstile_token?, lang?}` (`login` = username or email) → always 202
  `{status: sent_if_allowed}`. Sends a reset link only to an account with a credential and a verified email; rate limits
  are those of magic links (3 per account per 15 min, 20 per client per day, global daily mail cap counted over magic links
  plus account tokens); a send failure is logged, the answer is still 202 (otherwise a 503 would reveal the account).
- `POST /auth/password/resets {token, new_password}` → 200 `LoginSession` (the link proves the mailbox; every other
  session is revoked). Dead/expired token → 401.
- `POST /auth/email-verifications/verify {token}` → 204: moves `pending_email` to `account.email`; 409
  `reason: email_in_use` when another account holds that address (it is not taken over); dead token → 401.
- Account session required (`/me/...`):
  - `GET /me/login-methods` → `{username?, has_password, email_masked?, pending_email_masked?, identities:[{provider,
    linked_at}], has_recovery_code}`.
  - `POST /me/password {current_password, new_password}` → 204, revokes the other sessions. 400 (field
    `current_password`) on a wrong current password, throttled like login on the account's username.
  - `POST /me/credential {username, password}` → 201: a Google/Facebook account adds a username/password (409 if it has
    one or the name is taken), returns `{recovery_code}`.
  - `POST /me/recovery-code {current_password}` → 200 `{recovery_code}` (regenerate; the old one dies).
  - `PUT /me/email {email}` → 202: sets `pending_email` and sends a verification link (account must have a credential).

### 2.4 Throttles (`domain.LoginThrottlePolicy`, table `auth_throttle`)
| scope | key | lock after | lock | decay |
|---|---|---|---|---|
| `login_user` | HMAC(username) | 5 failures | 30 s × 2^(n−5), max 1 h | reset on success, or 24 h after the last failure |
| `login_ip` | HMAC(client /64 or IPv4) | 30 failures | 60 s × 2^(n−30), max 1 h | 1 h after the last failure |
| `recover_user` / `recover_ip` | as above | 5 / 20 | as above | as above |
| `signup_ip` | HMAC(client) | 10 sign-ups | 1 h | 24 h |
Each check reads both rows; a locked row answers 429 before any hash. A failure updates both rows in its own
transaction (`insert ... on conflict do update`). Keys reuse the HMAC keyer (`ClientKey`) with a separate label, derived
from `PROFILE_ENC_KEY` like the mail client key; no new secret. Unknown usernames are throttled exactly like known ones.

### 2.5 Turnstile (Cloudflare)
`HumanCheckPort.verify(token, clientIp)`: POST `https://challenges.cloudflare.com/turnstile/v0/siteverify` (5 s timeout).
- Secret `TURNSTILE_SECRET` (optional). Missing = check skipped, one WARN at startup ("turnstile disabled").
- Missing/invalid token → 400 `reason: challenge_failed`; Cloudflare unreachable → 503 (fail closed: a Cloudflare outage
  takes the site down anyway).
- Web: `TURNSTILE_SITE_KEY` (public) renders the widget on sign-up, login, recovery and "quên mật khẩu"; empty = no
  widget. Secret and site key are enabled together (runbook).
- k8s e2e uses Cloudflare's published test pair (site `1x00000000000000000000AA`, secret
  `1x0000000000000000000000000000000AA`, dummy token `XXXX.DUMMY.TOKEN.XXXX`); compose leaves both empty.

### Deviation from decision 3 (recovery code)
Decision 3 shows the code only when no email is given. The PR issues it at every sign-up: at sign-up the email is not yet
verified and prod has no SMTP, so a user who gave an email and forgot the password before verifying would be locked out.
The code is shown once, with a "đã lưu" acknowledgement; with an email it is labelled a backup.

## 3. Email (reuses the SMTP adapter)
`MailerPort` gains `sendEmailVerification(Email, URI, lang)` and `sendPasswordReset(Email, URI, lang)` (plain-text
Vietnamese, same no-PII logging). Links: `/{lang}/tai-khoan/xac-minh-email?token=…` (24 h) and
`/{lang}/dang-nhap/dat-lai-mat-khau?token=…` (30 min). Tokens are `SessionToken`s (32 random bytes), single use,
redeemed by POST from the page (a GET does nothing), `Referrer-Policy: no-referrer` on both pages.
Until SMTP exists the web hides "Quên mật khẩu" and the email field shows "(chưa gửi được thư xác minh)" when the API
says `not_sent`; the flag is `EMAIL_RESET` (mail works: optional email fields and the reset link).

## 4. Facebook login
- Config: `OIDC_FACEBOOK_APP_ID` (public, env), `FACEBOOK_APP_SECRET` (optional secret), `OIDC_FACEBOOK_REDIRECT_URIS`
  (exact list), `OIDC_FACEBOOK_GRAPH_URL` (default `https://graph.facebook.com/v21.0`), `OIDC_FACEBOOK_DIALOG_URL`
  (default `https://www.facebook.com/v21.0/dialog/oauth`). App id or secret empty = provider disabled (503 on its
  endpoints, WARN at startup), like the LLM providers.
- Flow: OAuth 2.0 authorization code, `scope=public_profile,email`, `state` stored in `oidc_login` with
  `provider='facebook'` (10 min, single use, bound to the browser by the web's `tv_oidc` cookie as for Google). No PKCE
  (Facebook's web flow does not need it: the code is exchanged server-side with the app secret).
- Callback: `GET {graph}/oauth/access_token?client_id&redirect_uri&client_secret&code` → `access_token`; then
  `GET {graph}/me?fields=id,name,email&access_token=…&appsecret_proof=HMAC-SHA256(token, secret)` (no `picture`: it is
  not stored). Tokens are
  never stored or logged. `id` is the subject.
- Sign-in: `account_identity('facebook', id)` → that account. Otherwise a new account: `display_name = name`; the Facebook
  email is stored as `account.email` only if no account holds it. **An existing account with that email is never linked
  or entered** (decision 5): the new account has email NULL. Signup bonus, guest merge, 30-day session as for Google.
- Endpoints: `GET /auth/facebook/authorization?redirect_uri` → `{authorization_url, state}`; `POST /auth/facebook/callback
  {code, state}` → `LoginSession`.
- Web: redirect `https://<APP_DOMAIN>/vi/dang-nhap/facebook`; button "Tiếp tục với Facebook" when `FACEBOOK_LOGIN=1`.
- Meta requires a data-deletion page: `/vi/xoa-du-lieu` (how to ask for deletion: from Tài khoản → the email/Zalo
  contact of the privacy page, what is deleted, how to remove the app in Facebook settings), linked from
  `/vi/chinh-sach-rieng-tu`. Runbook `docs/runbooks/login.md` walks Tuấn through creating the Meta app.

### Google
Unchanged flow, now through `account_identity`: identity found → that account; else (as today) the account with the same
**verified** email or a new one, then the identity is linked. This is not the forbidden auto-link: Google asserts
`email_verified` and every stored email is verified, so the mailbox owner is the account owner (magic link would let them
in anyway). Facebook gets no such path.

## 5. Linking (decision 5)
- `POST /me/identities/{provider}/authorization {redirect_uri}` (account bearer) → `{authorization_url, state}`; the state
  row records `link_account_id`.
- `POST /me/identities/{provider}/callback {code, state}` (the same account bearer, else 401) → 204. The identity is
  inserted for that account; owned by another account → 409 `reason: identity_in_use`; the account already has one for
  that provider → 409 `reason: provider_already_linked`. A login state used here, or a link state used on the login
  callback, is 401.
- `DELETE /me/identities/{provider}` → 204, refused with 409 `reason: last_login_method` unless a password or another
  identity remains.
- Web: the provider's existing callback route reads the mode from its `tv_oidc` cookie (`link:` prefix) and calls the link
  callback with the account bearer, then redirects to `/vi/tai-khoan?lien-ket=<provider>` (or `?loi=lien-ket`). No new
  redirect URIs to register.

## 6. Web (`services/web`)
- `/vi/dang-nhap`: tabs **Đăng nhập | Đăng ký** (links `?tab=dang-ky`, server-rendered, no client router state), the
  Turnstile widget when configured, "Quên mật khẩu?" → `/vi/dang-nhap/khoi-phuc` (recovery code; plus the reset-mail form
  when `EMAIL_RESET=1`, shown first: an account with a verified email gets the link, else the code), then "Tiếp tục với
  Google" / "Tiếp tục với Facebook" when enabled. No email login. Sign-up shows the recovery code once (`/vi/dang-nhap/ma-khoi-phuc`, read from a 10-min httpOnly
  cookie, cleared on view) before redirecting to `next`.
- `/vi/tai-khoan`: "Cách đăng nhập" lists username, email (masked, pending), Google/Facebook with "Liên kết"/"Gỡ liên kết",
  "Đổi mật khẩu" (or "Tạo tên đăng nhập và mật khẩu"), "Tạo mã khôi phục mới". New pages: `/vi/tai-khoan/xac-minh-email`,
  `/vi/dang-nhap/dat-lai-mat-khau`, `/vi/xoa-du-lieu`.
- Server actions only; the password goes browser → web (same origin, POST) → identity-svc; never logged, never in a URL.
  Existing CSS classes (`slip`, `field`, `in`, `btn`, `tag`, `list-item`); the page structure stays simple because a
  parallel redesign changes the layout.
- Env: `FACEBOOK_LOGIN` (0/1), `EMAIL_RESET` (0/1; compose and e2e 1, prod 0 until SMTP), `TURNSTILE_SITE_KEY`.

## 6b. Prefill of the birth form and Họ tên (added 2026-11-29, owner request)
### What Tuấn saw: a filled-in birth form right after Google login
Traced on 2026-11-29; there are three sources, none of them in identity-svc's login itself:
1. **The guest's own chart, merged on login.** Every login path (password, recovery code, reset link, Google, Facebook) calls
   `AccountMergePort.mergeGuest` (`ProfileUseCase.moveGuestProfile`): the chart a guest saved in this browser moves to
   the account when the account has none, and only for a login bound to this browser (`tv_login`). That is the user's
   own data, but the page did not say so.
2. **The redesigned web form** (branch `claude/nostalgic-galileo-b3c4eb`, the localhost:3001 preview, not on main):
   `vi/page.tsx` passes the viewer's saved profile to `<BirthForm saved>`, so (1) shows up filled in with no notice; and
   `lib/subject.ts` keeps the last typed draft, **Họ tên included**, in `localStorage` and refills it on every visit when
   there is no saved profile. The second part breaks rule 1 below: on a shared browser it fills one person's form with
   another's birth data.
3. **Browser autofill**: the Họ tên input has `autoComplete="name"`, so the browser fills it from its own address
   book.
Main's `BirthForm` neither prefills nor has a Họ tên field (it only re-shows what was just submitted after a failed
submit). `sessionStorage` is used nowhere.

### Rules (owner)
1. Birth data is prefilled **only** from the viewer's own saved chart profile (`GET /me/profile`, guest or account),
   never from browser storage or a provider. When it is, the form says so above the fields: "Đây là lá số con đã lưu"
   with **Dùng lá số này**, **Sửa** and **Lập lá số mới (để trống)**; the last clears every field.
2. Họ tên, when empty, is prefilled from `account.display_name` only (shown on `GET /me` as `display_name`). It comes
   from Google (`profile` scope, claim `name`) or Facebook (`name`) at login, only into an empty `display_name`; the
   user edits it on Tài khoản (`PUT /me/display-name`, 60 chars, blank clears) and a later provider login never
   overwrites the edit. Nothing else is taken from a provider for the form. Password sign-ups start with none.
3. The same holds for guest, password, Google and Facebook sessions: (1) and (2) depend only on the saved profile and
   `display_name`, never on how the user logged in.
4. (Owner, later the same day) The header shows the account's name next to the balance chip: `display_name`, else
   the username (`GET /me` returns `username` for an account with a password), linked to Tài khoản. Long names end in
   an ellipsis and never wrap (14ch, 8ch below 700px). Guests and accounts with neither name show only the chip. It
   lives inside `BalanceChip` with its own `styles/viewer.css`, so the redesign's `SiteHeader` and `layout.css` merge
   untouched.

### Who changes what
- This PR: identity-svc (`profile` scope, `display_name` on login, `GET /me` `display_name`, `PUT /me/display-name`,
  tests), web `Viewer.displayName` and the Họ tên form on Tài khoản.
- The birth form itself (rule 1's banner and buttons, dropping the `localStorage` refill of birth data and the name,
  `autoComplete="off"` on Họ tên, prefilling it from `viewer.displayName`) lives in the redesign branch, which owns
  `BirthForm`; it follows these rules there (coordinated through the parent session).

## 7. Errors, logs, metrics
- RFC 9457 through `IdentityExceptionHandler`; new `reason`s: `username_taken`, `login_throttled` (+ `retry_after_s`),
  `challenge_failed`, `email_in_use`, `identity_in_use`, `provider_already_linked`, `last_login_method`,
  `credential_exists`. Never the username, email, password, code or token in a response, log or exception message.
- Logs: `password login failed` (no username), `account created method=password|facebook`, `turnstile disabled` /
  `facebook login disabled` WARN at startup.
- Counter `identity.login` with `method` (password|recovery_code|facebook) and `result` (ok|failed|throttled).

## 8. Deploy and secrets
- New optional secret row `identity-svc-auth-secrets	apps	optional	TURNSTILE_SECRET?,FACEBOOK_APP_SECRET?`, consumed with
  `envFrom … optional: true`; **not sealed in this PR** (the owner has no values yet; lesson: seal in one PR, roll the
  consumer in a later one). `deploy/k8s/overlays/e2e/secrets/identity-svc-auth-secrets.env` holds the Turnstile test
  secret and an empty Facebook secret and is in the kind secretGenerator, so the e2e exercises Turnstile.
- Base env: `OIDC_FACEBOOK_APP_ID=""`, `OIDC_FACEBOOK_REDIRECT_URIS=""`; prod patch sets the redirect via the APP_DOMAIN
  replacement; web `FACEBOOK_LOGIN=0`, `EMAIL_RESET=0`, `TURNSTILE_SITE_KEY=""` in prod until the owner's steps.
- `docs/system/index.html` (flows + Lịch sử), `docs/runbooks/login.md` (Meta app, Turnstile, Resend, enabling order),
  `docs/runbooks/web.md` env table.

## 9. Tests
- Domain: `Username`, `PasswordPolicy`, `RecoveryCode`, `LoginThrottlePolicy` (unit, table-driven).
- Application: `PasswordAuthUseCase`, `AccountRecoveryUseCase`, `FacebookLoginUseCase`/linking with in-memory ports
  (generic errors, throttling of unknown users, no link by email, guest merge, session revocation).
- Adapters: Argon2 adapter (format, semaphore), Turnstile adapter and Facebook adapter against a local HTTP fake,
  JDBC repositories through ITs (Testcontainers Postgres) incl. the V7 migration of `google_sub` and the trigger.
- Contract test for every new path; `NoPiiInLogsIT` extended with a password sign-up/login.
- Web: vitest for the actions (errors map to fields, nothing secret logged), the callback modes, the pages;
  Playwright stub e2e for sign-up → recovery code → account page.
- Coverage ≥ 80 % for `domain` and `application`; ArchUnit unchanged.
