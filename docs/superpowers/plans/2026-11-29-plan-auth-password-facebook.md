# Plan: username/password + Facebook login

Spec: `docs/superpowers/specs/2026-11-29-auth-password-facebook-design.md`. One PR, TDD per task (red → green → refactor).

## identity-svc
1. **Migration V7** (`V7__login_methods.sql`): nullable email, display_name/avatar_url, `account_credential`,
   `account_identity` (+ copy of `google_sub` and the mirror trigger), `account_token`, `auth_throttle`,
   `oidc_login.provider/link_account_id`. IT: migrate a db that has a `google_sub` row, then write `google_sub` and see the
   identity row.
2. **Domain**: `Username`, `PasswordPolicy` (+ `common-passwords.txt`), `RecoveryCode`, `LoginThrottlePolicy`,
   `LoginProvider`. Unit tests first.
3. **Ports + adapters**: `PasswordHasherPort` (Argon2 adapter, semaphore, dummy hash), `CredentialRepositoryPort`,
   `IdentityRepositoryPort` (replaces `findByGoogleSub/linkGoogleSub`), `AccountTokenRepositoryPort`,
   `ThrottleRepositoryPort`, `HumanCheckPort` (Cloudflare + disabled), `SessionRepositoryPort.revokeAccountSessions`,
   `MailerPort` reset/verify mails, `ThrottleKeyerPort`.
4. **Use cases**: `PasswordAuthUseCase` (signup, login, change, add credential, regenerate code),
   `AccountRecoveryUseCase` (recovery code, reset request/redeem, email verify/set), `OidcLoginUseCase` generalized to a
   provider (`OidcPort.provider()`), linking (`startLink`, `completeLink`, `unlink`), `LoginMethodsView`.
5. **Facebook adapter** (`FacebookOauthAdapter`, an `OidcPort` without ID token: Graph `/me` with `appsecret_proof`).
6. **Web adapters**: `PasswordAuthController`, `RecoveryController`, `FacebookAuthController`, `IdentityLinkController`,
   `LoginMethodsController`; exception handler reasons; OpenAPI + ContractTest.
7. **ITs**: password flow (signup → login → throttle → recover → change), Facebook against a fake Graph, linking, no PII
   in logs. `mvn -q verify` (ask the parent first).

## web
8. `lib/identity.ts` calls + types, `lib/config.ts` flags, `Turnstile` client component, login page tabs + actions,
   recovery/reset/verify pages, Facebook start/callback routes (shared with Google via a provider table), link mode in
   `tv_oidc`, account page login methods + actions, `/vi/xoa-du-lieu` + privacy link. Vitest per action/route; gates in
   Docker (ask the parent first).

## deploy / docs
9. `secrets.tsv` row `identity-svc-auth-secrets` (optional), e2e env file + secretGenerator, base/prod/e2e env,
   compose env, `.env.example`; `docs/system/index.html` + Lịch sử; `docs/runbooks/login.md`, `web.md`;
   smoke `scripts/smoke-identity-payment.sh` password step.
10. Rebase on main, `git diff --stat`, PR (not merged), report the number to the parent.
