# Web e2e regressions seen only in CI; a form reset bug a second time

- Date: 2026-11-29
- Tags: test | process

## Symptom
1. PR #81: `web / e2e` failed 15 tests.
   - 13 were `strict mode violation: getByLabel('Email') resolved to 2 elements` in the shared `requestLink` helper (`login`, `purchase` and `qa` specs).
   - 2 password specs timed out at 30 s waiting for the login form after "Đăng xuất".
2. In the owner's preview, the Tài khoản "Họ tên" field went empty after "Lưu họ tên" even though the page said "Đã lưu họ tên.".

## Root cause
1. The new login page wraps the magic-link form in `<section aria-label="Đăng nhập bằng email">`. Playwright's `getByLabel` matches accessible names as case-insensitive substrings, so `getByLabel('Email')` matched the section as well as the input.
2. The password specs went to `/vi/dang-nhap` straight after clicking "Đăng xuất". The logout POST had not landed, so the still-logged-in page redirected away and showed no form.
3. These never ran locally. The Playwright run timed out after 60 s waiting for `next start` on the 2-core dev machine (the default webServer timeout), so only Vitest ran before the push. This repeats 2026-11-27-web-tests-not-run-locally.
4. "Họ tên": React 19 resets an action form to its `defaultValue`. The input's default was the name the page was rendered with (empty). This repeats 2026-11-26-next-action-layer-state-and-form-reset.

## Fix
1. The magic-link section is gone with the whole email login (owner correction: only password and SSO). The shared helpers sign up by password.
2. Each password-spec logout waits for `/vi` before going on.
3. `playwright.config.ts` gives the web servers 240 s locally (60 s in CI), so `npm run e2e` runs on the dev machine.
4. `displayNameAction` returns the saved or typed value. The input takes it as `key` + `defaultValue`. `AccountSecurity.test.tsx` submits and reads the field; it failed before the fix.

## How to catch earlier
Run `npm run e2e` in the Playwright image before pushing a web change that touches a page used by a spec. Grep `services/web/e2e` for the labels and texts you change.

## Escalation
rule: two `## Testing` rules in `CLAUDE.md` (web e2e before done with label-substring and post-logout waits; React 19 form reset).
