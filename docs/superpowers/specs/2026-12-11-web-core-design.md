# Shared web core (`packages/web-core`, `@platform/web-core`)

Date: 2026-12-11. Status: approved by the brief (owner pre-approved, self-approved), built in `refactor/web-core`.

## Goal

The platform's Next.js apps (tử vi `services/web`, in prod; chiêm tinh `services/web-astro`, not in prod; future ones)
reuse one consistent, secure core for auth, session, payment, admin shell, logging, error handling, SSE and upstream
calls instead of re-implementing them. Constraint: no user-visible change in the tử vi web (routes, labels, cookie
names and attributes, headers, logs). web-astro may converge on the tử vi web's hardened behaviour.

## Survey (what each app had)

| Concern | tử vi web (`src/lib`) | web-astro (`src/lib`) | Verdict |
|---|---|---|---|
| Upstream calls | `http.ts`: typed errors, 5 s timeout, GET retry once, logs name + status only | `upstreams.ts`: raw fetch, X-Site, 8 s | **core** (`http`), plus a raw `upstreamFetch` for pass-through routes |
| Config | `config.ts` (env at call time) | ad hoc `process.env` | **core** (`config`, env names per site) |
| Log | `log.ts` JSON lines | `console.warn` text | **core** (`log`, `service` per site) |
| Degrade / refusal logging | `degrade.ts`, `authErrors.ts`, `qaRoute.upstreamFailure` | none | **core** (`degrade`, `authErrors` with site copy, `route`) |
| Session cookie | `session.ts` `tv_sid` / `__Host-tv_sid` | `upstreams.ts` `astro_sid` / `__Host-astro_sid` | **core** (`session`, prefix per site) |
| Login cookies (next, OIDC state, login binding, recovery code) | `loginCookies.ts` | one JSON cookie per provider | **core** (`loginCookies`) |
| Google / Facebook login and link | `oauthLogin.ts`, `googleLogin.ts` | `oauth-login.ts` | **core** (`oauthLogin`, `responses`) |
| Password / magic-link / identity client | `identity.ts` | inline paths in the catch-all route | **core** (`identity`, site-agnostic part); tử vi profile and share stay in the app |
| Guest Q&A merge after login | `login.ts` + `qa.mergeGuest` | `astro-auth.completeLogin` | **core** (`login`, `qaMerge`; path per site) |
| CSRF / same origin | `sameOrigin.ts` | `astro-auth.sameOrigin` | **core** (`sameOrigin`) |
| Client IP for identity caps | `clientIp.ts` | none | **core** (`clientIp`) |
| Safe post-login path | `safeNext.ts` | none | **core** (`safeNext`, prefix and fallback per site) |
| SSE parsing | `sse.ts` incremental parser | `sse.ts` frames + stream reader | **core** (`sse`: parser + `readSseStream`) |
| Payment client, checkout cache, SePay simulator | `payment.ts`, `paymentCache.ts`, `sepaySim.ts` | inline in the route | **core** |
| VietQR panel, copy button, Turnstile | components | own Turnstile copy | **core** (`ui/*`) |
| Admin guard and tabs | `quan-tri/admin.ts` + markup in 3 pages | none | **core** (`admin`, `ui/AdminShell`) |
| Money and Vietnam-time formatting | `format.ts` | inline | **core** (`format`) |
| Catch and CSS class policy tests | `catchPolicy.test.ts`, `cssClassPolicy.test.ts` | none | **core** (`testing/*`), each app runs them over its own `src` |
| Palaces, lunar, readings, topics, year, xem số, knowledge, SEO, share card | many | — | **site** (tử vi) |
| Charts, places, editorial, locales, public astrology | — | many | **site** (chiêm tinh) |
| Client-side problem → message map | (server actions) | `client.ts` | **site** (copy) |

## Decisions

1. **Package mechanism: npm workspace.** A root `package.json` declares the workspaces `packages/web-core`,
   `services/web`, `services/web-astro`, with one root `package-lock.json` (the two app lockfiles are removed). The
   core ships TypeScript source; each app lists `@platform/web-core` as a dependency and compiles it with
   `transpilePackages`. Subpath exports (`@platform/web-core/session`, `.../ui/AdminShell`, `.../testing/catchPolicy`)
   keep server and client modules apart and let bundlers drop what an app does not import. The root lockfile was seeded
   from the two app lockfiles and verified: every package resolves at the version it had (web: all; web-astro: all but
   `postcss`, see "web-astro changes").
2. **Standalone images.** Both `next.config.ts` set `outputFileTracingRoot` to the repo root, so the standalone output
   keeps the workspace layout: `server.js` is at `services/<app>/server.js`. Dockerfiles copy the root manifest,
   lockfile and every workspace `package.json` (npm ci checks them all), run `npm ci --workspace services/<app>`, then
   copy `packages/web-core` and the app; the runtime stage copies the standalone tree and runs
   `node services/<app>/server.js`. Build context stays the repo root.
3. **Site configuration.** `SiteConfig` (`@platform/web-core/site`) is static data: site key, log service name,
   optional `X-Site` header, upstream table (env var, local default, log name), env names of origin and provider flags,
   the secure-cookie default, cookie prefix, routes (login, account, post-login prefix and default, recovery-code page,
   provider callbacks and error pages, link pages), the guest-merge path and the auth form copy. Values that change per
   deployment (URLs, tokens, flags) stay in the environment and are read at call time. Each app's
   `src/lib/site.ts` (`server-only`) calls `configureSite()`; every server module that uses the core imports it first
   (the tử vi `src/lib/*` bindings, web-astro's routes). The registry is on `globalThis`, like the payment cache, because
   Next bundles pages, route handlers and actions in separate webpack layers. `site()` throws a wiring error if an app
   forgot to configure it.
4. **Bindings keep the tử vi app unchanged.** `services/web/src/lib/{session,http,...}.ts` are one-line re-exports of
   the core (after `import "@/lib/site"`), so no page, action or route import changed. Tử vi-only code stays in the app:
   profile and share calls in `lib/identity.ts`, `cfg()` extras (chart/reading URLs, Q&A stream timeout, knowledge dir),
   `AI_CONSENT_COOKIE` / `isQuestion` in `lib/qaRoute.ts`, `MSG` copy in `lib/site.ts`.
5. **Admin shell.** The core provides `requireAdmin()` (404 unless an admin account and `ADMIN_API_TOKEN` is set) and
   `AdminShell` (tabs, current tab as `aria-current` text, extra links, optional title). An app plugs in its sections as
   data (`ADMIN_SECTIONS` in `app/vi/quan-tri/admin.ts`: Thanh toán, Hỏi đáp) and owns the pages.
6. **Server/client boundary.** Every server module starts with `import "server-only"`; `sse`, `ids`, `format`,
   `safeNext` (`makeSafeNext`) and `ui/*` are client-safe. A site's `site.ts` is server-only, so env names never reach a
   client chunk (each app's `check:bundle` still runs).
7. **Tests.** Core tests live in the package and run against a tử vi-shaped test site (`src/test/site.ts`); a test that
   needs another site resets it. The package has its own lint, typecheck and Vitest with the 80% line gate. The catch
   and CSS class policies are functions in `@platform/web-core/testing/*`: the package checks its own sources, each app
   keeps a one-test file over its own `src`. App tests that mocked a moved module now mock the core module
   (`vi.mock("@platform/web-core/session")`), which also replaces it inside the core.
8. **CI.** Workspace-wide inputs (`package.json`, `package-lock.json`, `packages/web-core/**`) trigger both web jobs;
   the node workflow installs from the root lockfile and also runs the package's gates. A core change therefore builds,
   tests and (on main) publishes both images the way a web change does; CD's `SERVICES` list is unchanged (web-astro is
   not in prod).

## web-astro changes (converged on the tử vi behaviour)

- Upstream calls: the core client (internal token, `X-Site: astro`, `redirect: manual`; a redirect or network failure
  is a logged `UpstreamError` → 503). JSON logs with `service: web-astro` replace `console.warn`.
- Errors: a bug in the API route now rethrows (Next answers 500 and logs it) instead of a blanket 503; an unexpected
  upstream refusal is logged before the 503. A malformed upstream JSON body is a logged 503.
- CSRF: `assertSameOrigin` (Origin must equal `WEB_ASTRO_ORIGIN`; without Origin, `Sec-Fetch-Site: same-origin`).
  Before, a request without Origin was refused even when same-origin.
- Social login: the tử vi flow. State in `astro_oidc` scoped to the callback path, login binding in
  `__Host-astro_login` (merge only into a login this browser started), post-login landing `astro_next` (default
  `/vi/tai-khoan`), provider URL must be https (was: exact provider origin, a stricter check now lost), absolute 303
  without `Referrer-Policy: no-referrer` (as tử vi). An account that starts a provider login is no longer sent back
  to the account page: it logs in as the provider's account.
- Sessions: an unparsable `expires_at` gives a one-day cookie (was: an error).
- Password and magic-link calls carry `x-client-ip` (identity's per-client caps), like tử vi.
- SSE: the core parser; an event cut off at the end of the stream is dropped (was: delivered); a non-JSON `data`
  arrives as text; a line over 64 KiB aborts the stream.
- Turnstile: the core component (same markup).
- `postcss` follows the workspace (8.4.31, Next's own pin) instead of the 8.5.34 override: npm honours overrides only
  at the workspace root, and a root override would have changed the tử vi build too. postcss only processes the apps'
  own CSS at build time.

## Out of scope

- Moving more tử vi UI (order status, pack picker, password forms) into the core: they carry the site's copy and
  classes; a second app that needs them is the moment to extract them with labels as props.
- A web-astro admin area (no sections yet), and its Playwright stack tests (it has a page-level e2e only).
- Trace context in logs (ids stay empty, as before).
