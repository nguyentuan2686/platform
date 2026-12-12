# Admin dashboard Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement your track task-by-task (TDD per task). Steps use checkbox (`- [ ]`) syntax.

**Goal:** A real admin console for the tử vi site: dashboard, traffic, users, payments, Q&A — backed by read-only admin stats APIs and self-hosted page-view counting.

**Architecture:** Each service exposes read-only admin stats for its own data (identity-svc, payment-svc, reading-tuvi); web composes them in server components inside a new sidebar `AdminShell`. Page views: browser beacon → web `/api/pv` aggregates in memory → flushes to identity-svc `/internal/page-views`.

**Tech Stack:** Java 21 / Spring Boot / JDBC / Flyway / Testcontainers; Next.js 15 server components, inline SVG charts, Vitest, Playwright.

**Spec:** `docs/superpowers/specs/2026-12-11-admin-dashboard-design.md` (contracts are binding: field names, windows, auth).

## Global Constraints

- VN day boundaries (`Asia/Ho_Chi_Minh`); window object `{total,today,d7,d30,prev_d7,prev_d30}`; series = exactly 30 zero-filled entries oldest first.
- Admin endpoints: `X-Internal-Token` + `X-Admin-Token` == `ADMIN_API_TOKEN` (constant-time, closed when unset); `site` param `tuvi|astro`, default `tuvi`.
- No question text, birth data, raw IP, full UA, tokens or hashes of secrets in any response or log.
- Migrations: identity-svc `V11__page_views.sql`, reading-tuvi `V10__feature_use.sql`.
- identity-svc gets `ADMIN_API_TOKEN` from `web-secrets` via `secretKeyRef` (optional), like reading-tuvi; no new sealed secret.
- CLAUDE.md rules (hexagonal, problem+json, no empty catch / `catch-ok`, Spotless, coverage ≥ 80 % domain+application, docs/system in the same PR, e2e for page changes).

## Review Focus

1. A VN-midnight boundary: a row at 23:59 VN and 00:01 VN land in different days; previous-period windows do not overlap the current ones.
2. Empty database: every endpoint returns zeros and 30 zero entries, the dashboard renders without NaN/"undefined".
3. One upstream down (e.g. payment-svc 503): the dashboard still renders the other cards with "Không tải được" on the failed ones.
4. Page-view input abuse: oversized body, 10 000 distinct paths, ids in paths, bots — the table stays bounded and id-free.
5. Non-admin access: anonymous and signed-in non-admin get 404 on every `/vi/quan-tri/**` page; backend admin endpoints 401 without the admin token.

---

## Track 1 — Backend (branch `feat/admin-dashboard-api`, one PR)

### Task 1: Shared window/series math
**Files:** platform-starter (or a small `dev.platform.stats` package in `libs/java/platform-starter`): `StatWindow` record, `DailySeries`, `VnDays` (today start, window bounds, prev windows, zero-fill). Unit tests for boundaries and zero-fill.

### Task 2: identity-svc admin + page views
**Files:** `AdminTokenFilter` (copy payment-svc behavior), config `platform.admin.token: ${ADMIN_API_TOKEN:}`; `V11__page_views.sql` (`page_view_day`, `visitor_day`); use cases + JDBC adapters for `/admin/stats`, `/admin/accounts`, `/admin/accounts/{id}`, `/admin/traffic`, `POST /internal/page-views`; scheduled retention job; k8s base env (`secretKeyRef web-secrets ADMIN_API_TOKEN optional: true`), e2e overlay, compose env; OpenAPI `contracts/openapi/identity-svc.yaml`.
**Tests:** filter (no token / wrong / unset → 401), validation of page-view batches, Testcontainers SQL tests with seeded rows across a VN midnight, ArchUnit unchanged.

### Task 3: payment-svc stats + orders
**Files:** `/admin/stats`, `/admin/orders` in `AdminController` (or a new `AdminStatsController`), use case + JDBC; OpenAPI.
**Tests:** status mapping (EXPIRED display), revenue by `paid_at`, refunds by `completed_at`, by-product, pagination.

### Task 4: reading-tuvi dashboard + feature counters
**Files:** `V10__feature_use.sql`; a `FeatureUse` port + JDBC adapter (upsert, WARN + `catch-ok` on failure) called where chart basic reading, number check, year view and today reading are served; `GET /tuvi/admin/dashboard` (use case in reading-core where site-agnostic, wired in reading-tuvi); `status=unanswered` filter on `/tuvi/admin/qa`; OpenAPI.
**Tests:** counters increment and never fail the request; dashboard numbers on seeded readings/messages/llm_usage; unanswered filter.

### Task 5: Docs + PR
`docs/system` (kien-truc: new endpoints/tables; bao-mat: page-view data and retention; index Lịch sử). PR, CI green.

## Track 2 — Web (branch `feat/admin-dashboard-web`, one PR, after or in parallel with Track 1; e2e uses stubs)

### Task 6: web-core UI kit
`AdminShell` sidebar + mobile drawer (props compatible, + `badge`, `footer`), `StatCard`, `LineChart`, `BarChart`, `DataTable`, `formatVnd`/`formatCount`/`formatDelta`; CSS in web-core-consumable form (classes in the app theme, `cssClassPolicy` respected). Vitest for components and formatters.

### Task 7: Admin API clients
`services/web/src/lib/adminStats.ts` (identity stats/accounts/traffic, payment stats/orders, reading dashboard) via `callJson({admin:true})`, typed per the spec; each wrapped so one failure degrades only its cards (`degradeOrThrow`).

### Task 8: Pages
`/vi/quan-tri` (Tổng quan), `/truy-cap`, `/nguoi-dung`, `/nguoi-dung/[id]`, `/thanh-toan` (existing queue + forms moved, actions revalidate the new path), `/hoi-dap` (+ KPIs, `status=unanswered`), `/hoi-dap/[id]` in the new shell; Grafana link from `APP_DOMAIN`/`WEB_ORIGIN`.

### Task 9: Page-view counting
`PageViewBeacon` client component in the `vi` layout; `POST /api/pv` route: same-origin, size cap, path normalisation (route list), referrer mapping, device, bot drop, daily HMAC visitor hash, in-memory aggregator with 60 s flush + SIGTERM flush + bounds; privacy page + bao-mat text. Vitest for every piece.

### Task 10: e2e + docs + PR
Stubs: identity `/admin/stats|accounts|traffic`, `/internal/page-views` (record), payment `/admin/stats|orders`, reading `/tuvi/admin/dashboard`. Specs: admin dashboard renders seeded numbers; non-admin 404; beacon → flush reaches stub; payment actions from `/vi/quan-tri/thanh-toan`; unanswered filter; mobile drawer. Run `npm run e2e` in the Playwright image. docs/system updated. PR, CI green.
