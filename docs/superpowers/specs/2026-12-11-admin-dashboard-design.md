# Admin dashboard for the tử vi site (/vi/quan-tri)

Date: 2026-12-11. Status: approved by Tuấn in chat (dashboard contents, page-view option A "tự đếm trong hệ thống",
"làm luôn"). Builds on the admin Q&A review (`2026-12-10-admin-qa-review-design.md`) and web-core (`2026-12-11-web-core-design.md`).

## Why

Today `/vi/quan-tri` is two plain lists (unmatched payments, refund requests) plus the Hỏi đáp review. The owner wants a
real admin console: open it and see at a glance how the site is doing — users, questions and answers (including the
ones nobody answered), revenue, traffic, cost — plus the basic tools to look a user up. He uses it on his phone too.

## Goals

- **Tổng quan** (dashboard): KPI cards with all-time total, today, 7 days, 30 days and the change against the previous
  period of the same length; 30-day charts; a "Cần xử lý" block; recent orders and recent questions.
- **Truy cập** (traffic): page views and unique visitors per day, top pages, referrers, device split — counted by the
  site itself (no third-party script, no tracking cookie).
- **Người dùng**: search accounts by email / username / display name; read-only detail (login methods, credit balance
  and ledger, passes, orders, created / last sign-in).
- **Thanh toán**: existing queue (unmatched transactions, refund requests, actions unchanged) plus recent orders.
- **Hỏi đáp**: existing review list and thread, restyled; links from "unanswered" go to it pre-filtered.
- **Hệ thống**: a link to Grafana (`https://giamsat.<APP_DOMAIN>`), no rebuilt health pages.
- One look: sidebar layout (top bar + drawer on mobile), the site's dark red palette, readable sans-serif body text.

## Non-goals / anti-goals

- No editing of users, credits or orders from the dashboard (read-only, except the existing payment/refund actions and
  Q&A rating). No impersonation.
- No third-party analytics, no tracking cookie, no raw IP or full user agent stored, no question text in any new
  endpoint or log.
- No new secrets: identity-svc reuses the existing `ADMIN_API_TOKEN` (`web-secrets`, as reading-tuvi does).
- The astro site is untouched (endpoints take `site`, web-astro does not get the UI in this change).
- Not a BI tool: fixed windows (today / 7d / 30d / all), no custom date ranges, no CSV export.

## Approaches considered (traffic)

| | What | Trade-off | Decision |
|---|---|---|---|
| A | Count in our own stack: a beacon from the browser to web, web aggregates and flushes to identity-svc | some code + 2 tables; full control, privacy-friendly, in the dashboard | **chosen by Tuấn** |
| B | Cloudflare GraphQL Analytics API | needs a Cloudflare API token the owner must create; no per-page detail on the free plan | no |
| C | Google Analytics | third-party script + cookie, CSP and privacy policy changes, data outside the dashboard | no |

For the rest there is one sensible way: each service already owns its data, so each gets a read-only admin stats
endpoint and web composes them (same pattern as the existing payment and Q&A admin APIs).

## Time windows

All "day" boundaries are the Vietnam calendar day (`Asia/Ho_Chi_Minh`). A window object:

```json
{"total": 0, "today": 0, "d7": 0, "d30": 0, "prev_d7": 0, "prev_d30": 0}
```

`today` = since 00:00 VN today; `d7` = last 7 VN days including today; `prev_d7` = the 7 days before that; same for 30.
`total` = all time. Money values are integers in VND (`amount` of VND orders; USD orders reported separately as
`usd_cents` windows, the tử vi site has none today). A daily series is `[{"day":"2026-12-11","value":3}, ...]`, exactly
30 entries, oldest first, zero-filled.

## Backend contracts

All new endpoints are GET, read-only, JSON (`application/json`, errors problem+json), behind both `X-Internal-Token`
(platform filter) and `X-Admin-Token` == `ADMIN_API_TOKEN` (constant-time; closed when unset). The query param
`site` is `tuvi` or `astro`, default `tuvi`. None of them returns question text, birth data, password hashes or tokens.

### identity-svc

New `AdminTokenFilter` (same behavior as payment-svc's: any URI containing `admin`), env `ADMIN_API_TOKEN` from
`web-secrets` (`secretKeyRef`, optional: absent = admin API closed). Also the e2e overlay and compose.

`GET /admin/stats?site=tuvi`

```json
{
  "accounts": {window}, "guests": {window}, "sign_ins": {window},
  "accounts_by_method": {"google": 0, "facebook": 0, "password": 0, "email_only": 0},
  "credits": {"granted": {window}, "consumed": {window}, "reversed": {window}, "outstanding": 0, "active_passes": 0},
  "admin_questions": {window},
  "shares": {window},
  "saved_profiles": 0,
  "series": {"accounts": [series], "guests": [series], "sign_ins": [series]}
}
```

- `accounts` by `account.created_at`; `guests` by `guest.created_at` (merged guests still count: they were visitors);
  `sign_ins` = sessions created with an `account_id` (`session.created_at`).
- `accounts_by_method`: an account counts once in each method it has (`account_identity.provider`, a row in
  `account_credential`); `email_only` = none of those.
- `credits.granted` = sum of positive `credit_ledger.delta` with reason `purchase` or `signup_bonus`;
  `consumed` = minus the sum of `source = CREDIT` rows with reason `consume` or `refund` (refunds net back);
  `reversed` = minus the sum of `reversal` rows (purchased credits taken back after a refunded order);
  `outstanding` = current sum of the `CREDIT` deltas of the site's accounts (the balance rule of `/me/entitlements`); `active_passes` = passes with `now` in
  `[starts_at, ends_at)`. `credit_ledger`, `pass`, `profile_share`, `chart_profile` have no `site`: join `account`
  (and `guest` for profiles) on `site`.
- `shares` = `profile_share.created_at`.

`GET /admin/accounts?site=tuvi&q=<text>&page=1` → `{"items":[account summary], "page":1, "has_more":false}`, 20 per
page, newest first. `q` (optional, trimmed, max 100 chars) matches case-insensitively as a substring of email,
`pending_email`, username or display name, or exactly an account id. Summary:
`{"id","email","username","display_name","methods":["google"],"created_at","last_sign_in_at","balance"}`.

`GET /admin/accounts/{id}?site=tuvi` → summary plus `"ledger": [last 50 rows: {"delta","source","reason","topic","created_at"}]`,
`"passes": [{"kind","starts_at","ends_at","questions_included"}]`, `"profiles": 0`, `"shares": 0`. 404 when not on the site.

Page views (internal token only, no admin token — web is the only caller): `POST /internal/page-views` body

```json
{"site":"tuvi","views":[{"day":"2026-12-11","path":"/vi/la-so","referrer":"google","device":"mobile","count":3}],
 "visitors":[{"day":"2026-12-11","hash":"<64 hex>"}]}
```

Upserts `page_view_day(site, day, path, referrer, device, views)` (PK site, day, path, referrer, device; `views +=`)
and inserts `visitor_day(site, day, hash)` (PK, `ON CONFLICT DO NOTHING`). Validation: ≤ 500 view rows and ≤ 5000
visitor rows per call; `path` ≤ 200 chars starting with `/`; `referrer` ≤ 60; `device` in `mobile|tablet|desktop`;
`day` within [today − 2, today + 1] VN; `count` 1..100000; `hash` 64 lowercase hex. A daily job deletes `visitor_day`
older than 35 days and `page_view_day` older than 400 days.

`GET /admin/traffic?site=tuvi` →

```json
{"views": {window}, "visitors": {window-without-total}, "series": {"views":[series],"visitors":[series]},
 "top_pages_d30": [{"path":"/vi","views":0}], "referrers_d30": [{"referrer":"google","views":0}],
 "devices_d30": {"mobile":0,"tablet":0,"desktop":0}}
```

Top lists: 15 rows. `visitors` windows sum distinct hashes per day (a visitor on two days counts twice — documented on
the page as "lượt khách/ngày cộng dồn"); `total` is omitted for visitors (35-day retention).

### payment-svc

Existing `AdminTokenFilter` covers `/admin/**`.

`GET /admin/stats?site=tuvi` →

```json
{"revenue_vnd": {window}, "paid_orders": {window}, "pending_orders": 0, "expired_orders_d30": 0,
 "refunds": {window}, "by_product_d30": [{"product_code":"CREDIT_5","orders":0,"revenue_vnd":0}],
 "series": {"revenue_vnd":[series], "paid_orders":[series]}}
```

Revenue and paid orders by `paid_at` (status PAID, REFUND_REQUESTED or REFUNDED all count as paid; refunds reported
separately by `refund_request.completed_at`). `pending_orders` = PENDING and not expired; `expired_orders_d30` =
PENDING past `expires_at`, created in the last 30 days.

`GET /admin/orders?site=tuvi&account_id=<uuid>&page=1` → 20 per page, newest first:
`{"items":[{"id","code","account_id","product_code","amount","currency","status","created_at","paid_at"}],"page","has_more"}`.
Display status EXPIRED for PENDING past `expires_at` (same rule as the user-facing order page).

### reading-tuvi (code in reading-core where it is site-agnostic)

New counter table in reading-tuvi: `feature_use_day(feature, day, count)` PK (feature, day), incremented (upsert, one
statement, never fails the request: a failure is logged at WARN and swallowed with `catch-ok`) by:
`chart` (basic reading served, i.e. a lá số cast), `number_check` (xem số check performed), `year` (year view served),
`today` (daily "hôm nay" reading served). Counting starts at deploy; the dashboard says "đếm từ 2026-12-11".

`GET /tuvi/admin/dashboard` (same auth as `/tuvi/admin/qa/**`, needs `X-Admin-Account`) →

```json
{"questions": {window}, "follow_ups": {window}, "answered": {window},
 "unanswered": {"pending": 0, "retrying": 0, "failed": 0, "refund_pending": 0, "refused_d30": 0},
 "by_kind_d30": {"paid": 0, "free": 0, "admin": 0},
 "by_topic_d30": [{"topic":"SuNghiep","count":0}],
 "latency_ms_d7": {"avg": 0, "p95": 0},
 "llm": {"requests": {window}, "cost_micro_usd": {window},
         "by_provider_d30": [{"provider":"cerebras","requests":0,"prompt_tokens":0,"completion_tokens":0,"cost_micro_usd":0,"exhausted_until":null}]},
 "features": {"chart": {window}, "number_check": {window}, "year": {window}, "today": {window}},
 "series": {"questions":[series], "answered":[series], "unanswered":[series], "llm_cost_micro_usd":[series]},
 "recent": [{"id","kind","topic","status","created_at","answered_at"}]}
```

- `questions` = `qa_reading` rows (first question) by `created_at`; `follow_ups` = `qa_message` seq > 0 by
  `created_at`; `answered` = messages with `answered_at` set, by `answered_at`.
- `unanswered` counts readings currently in PENDING / RETRYING / FAILED / REFUND_PENDING; `refused_d30` = REFUSED
  created in 30 days. Series `unanswered` = readings created that day that are not ANSWERED now.
- `llm_usage.day` is a UTC day: used as is (documented), no re-bucketing.
- `recent` = last 10 readings, no text.
- Existing `/tuvi/admin/qa` list gains a `status` filter value `unanswered` (PENDING, RETRYING, FAILED, REFUND_PENDING)
  so the dashboard can link to it.

## Web

### Page-view counting

- A client component `PageViewBeacon` in the root `vi` layout sends `navigator.sendBeacon("/api/pv", JSON)` on first
  load and on every client-side route change, with `{path, ref}` where `path` = `location.pathname` (no query string)
  and `ref` = `document.referrer`. Skipped when `navigator.webdriver` is true, for `/vi/quan-tri/**`, `/api/**` and
  when `document.visibilityState` is `prerender`.
- `POST /api/pv` (Node runtime, same-origin check, body ≤ 2 KB, always answers 204 — never an error to the browser):
  - normalises `path`: dynamic segments are collapsed so ids never land in the table (`/vi/chia-se/[id]`,
    `/vi/quan-tri/...` dropped, unknown paths outside the app's route list → `/(khac)`); max 200 chars;
  - `referrer` → a source name: same host → `(noi bo)`, empty → `(truc tiep)`, else the registrable host mapped to
    `google`, `facebook`, `zalo`, `bing`, `youtube`, `tiktok`, otherwise the bare host (≤ 60 chars);
  - `device` from the user agent: `mobile` / `tablet` / `desktop`; known bot user agents are dropped;
  - visitor hash = `HMAC-SHA256(key = INTERNAL_API_TOKEN, msg = day + "|" + client IP + "|" + user agent)`, hex. The key
    never leaves the server, the message changes every day, so a hash cannot be linked across days or reversed without
    the key. Client IP = `Cf-Connecting-IP` (existing `clientIp` helper).
  - aggregates in memory (one web replica in prod) and flushes to identity `POST /internal/page-views` every 60 s and on
    `SIGTERM`; a failed flush keeps the batch for the next try (bounded: drop oldest beyond 10 000 view keys / 50 000
    hashes, logged at WARN once per minute).
- Rate limit: Traefik already limits the site; the route adds nothing else.
- `bao-mat.html` and the privacy page (`/vi/chinh-sach-rieng-tu`) say what is counted.

### Admin UI

`AdminShell` in web-core becomes a sidebar layout: brand + section links (with icon and optional badge count) on the
left; on ≤ 768 px a top bar with a menu button opening the same links. Props stay compatible (`sections`, `current`,
`title`, `label`, `children`, `extra`) plus optional `badge` per section and `footer` (the Grafana link). New web-core
UI pieces: `StatCard` (label, big number, sub-line "hôm nay x · 7 ngày y", delta vs previous period as ▲/▼ %),
`LineChart` / `BarChart` (inline SVG, server-rendered, no chart library, accessible `<title>` + a visually hidden table),
`DataTable` (simple, responsive: stacks on mobile). Number formatting in `vi-VN`.

Pages (all `requireAdmin()` → 404 otherwise, `robots: noindex`, `dynamic`):

| Route | Content |
|---|---|
| `/vi/quan-tri` | **Tổng quan**: KPI row (Người dùng, Doanh thu, Câu hỏi, Lượt truy cập, Chi phí LLM, Chưa trả lời); charts 30 ngày (doanh thu; người dùng mới; câu hỏi vs đã trả lời; lượt xem/khách); phễu 30 ngày (khách → lập lá số → hỏi thầy → đơn đã trả); Cần xử lý (chưa trả lời, giao dịch chưa khớp, hoàn tiền) with links; Đơn gần nhất; Câu hỏi gần nhất |
| `/vi/quan-tri/truy-cap` | traffic KPIs, series, top pages, nguồn, thiết bị |
| `/vi/quan-tri/nguoi-dung` | user KPIs, by method, search + list |
| `/vi/quan-tri/nguoi-dung/[id]` | account detail + orders (payment `/admin/orders?account_id`) |
| `/vi/quan-tri/thanh-toan` | revenue KPIs, by product, the existing queue + forms (moved from `/vi/quan-tri`), recent orders |
| `/vi/quan-tri/hoi-dap` | existing page in the new shell, Q&A KPIs on top, `?status=unanswered` filter |
| `/vi/quan-tri/hoi-dap/[id]` | existing thread page in the new shell |

The old payment queue URL `/vi/quan-tri` now shows the dashboard; payment server actions keep working from
`/vi/quan-tri/thanh-toan` (revalidate the new path). Each upstream is fetched in parallel; one failing upstream shows
"Không tải được" in its own cards (via `degradeOrThrow`) and the rest of the page still renders.

## Testing

- Java: unit tests for the window/series math (VN day boundaries, previous-period, zero-fill), use cases, the
  page-view validation; Testcontainers tests for each SQL query on seeded rows, filter tests (missing/wrong admin token
  → 401, token unset → closed); ArchUnit rules unchanged; coverage gate.
- Web: Vitest for path normalisation, referrer mapping, device detection, bot drop, HMAC stability per day, the
  aggregator (flush, retry, bounds), formatting helpers, chart components; e2e with the stub upstreams: admin sees the
  dashboard with seeded stats, a non-admin gets 404, the beacon reaches `/api/pv` and the stub receives the flush,
  the payment queue actions still work from `/vi/quan-tri/thanh-toan`, the unanswered link filters the Q&A list, the
  mobile drawer opens.
- After deploy: log in as admin on prod and check every page renders with real numbers (owner does this; the build
  session checks anonymous 404s and `/api/pv` 204 and that identity receives flushes).

## Constraints

- CLAUDE.md rules apply (hexagonal packages, Flyway, problem+json, no empty catch, JSON logs, `docs/system` update in the
  same PR, e2e run when pages change).
- New tables: identity-svc `V11__page_views.sql`; reading-tuvi `V10__feature_use.sql`.
- Bundle: the admin pages are server components; the only new client code is the beacon (< 1 KB) and the mobile menu
  toggle. `check:bundle` must pass.
- The dev machine is weak: Java verification runs in CI.

## Left to the builder

Exact SQL, component file layout, icon set (inline SVG), wording of empty states, chart colours within the palette.
