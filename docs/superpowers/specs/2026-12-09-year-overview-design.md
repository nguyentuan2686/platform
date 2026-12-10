# Year overview on /vi/tu-vi-2027 (design)

Date: 2026-12-09. Approved by the owner (via the coordinator). Status: implemented on `fix/qa-thread-and-summary`.

## Goal
A viewer with a saved birth profile sees their own 2027 on /vi/tu-vi-2027: six areas, each with the computed year
level, its plain-words line and one or two reasons. No LLM, no charge, no AI consent. Anonymous viewers and crawlers
keep the static page and the zodiac grid, so SEO does not change.

## Backend: `GET /tuvi/year/{year}` (reading-tuvi)
- **Auth.** Same as the other per-user operations (`/tuvi/qa/**`, `/tuvi/number-check`): `X-Internal-Token` from the
  platform filter, plus the user's session as `Authorization: Bearer`. The birth is read from identity-svc
  (`IdentityPort.profile`) and never sent by the client.
- **Year.** Only the current Vietnam year and the next one are allowed. Any other year is a 400 Problem with
  `field: year`, so the endpoint cannot enumerate years.
- **Responses.**

  | Case | Status | Problem |
  |---|---|---|
  | Missing bearer | 401 | — |
  | No saved profile | 409 | `reason: no_profile`, as Q&A |
  | chart-svc failure | 503 | — |

- **Computation.** All of it is reused code: `ChartPort.chart` plus the yearly flow layer (`ChartPort.daily` on 1 July
  of that year, or today for the current year), then `YearlyVerdict.of(chart, topic, year, layer)` for each topic. This
  is the same verdict that Q&A puts on its "KẾT LUẬN NĂM <year>" line.
- **Areas.** The six areas, in this order: VanNam, TinhDuyen, SuNghiep, TaiLoc, SucKhoe, GiaDao. Each has:
  - `level`: the wire code;
  - `level_vi`: the level word;
  - `summary`: the frame `verdict_<topic>_<level>[_<situation>]`, as Q&A words it, as a sentence;
  - `reasons`: at most two strings. Each is the verdict reason's fact followed by its frame `verdict_reason_<code>`, as
    a sentence. Reason `none` is dropped. The frames' "cung con hỏi" / "chuyện con hỏi" become "cung này" /
    "chuyện này", since nothing was asked here.
- **Response fields.** The response also carries:
  - `year`;
  - `can_chi`: the stem and branch of the year layer, e.g. "Đinh Mùi";
  - `flow_palace`: the lưu niên palace in Vietnamese.
- **Caching.** None: the work is one chart call and one daily call. The basic-reading cache is keyed by chart hash and
  knowledge version, and does not fit per-year output. If load ever matters, the reading cache can be keyed by
  (chart hash, year, knowledge version).
- **Layout.** Hexagonal: `application/year/YearOverviewService` (use case) is built from existing ports, and
  `adapter/in/web/YearController` maps it. Errors are RFC 9457 Problem Details through the existing exception handler.

## Web
- `/vi/tu-vi-2027` stays `force-static`.
  - A client component `YearOverview` wraps the "Chọn tuổi của con" section. The static HTML holds the grid.
  - After hydration it calls the new BFF route `GET /api/year/2027`, which reads the session cookie and calls
    reading-tuvi.
  - On 200 it replaces the grid with "Năm 2027 (Đinh Mùi) của con": the six areas and the button "Hỏi thầy sâu hơn về
    năm 2027" (`YEAR_ASK`).
  - On 204 (anonymous, or no profile) or on any error, it keeps the grid.
- **Why a client island and not a server one.**
  - A force-static page cannot read cookies.
  - Making it dynamic loses the static HTML for crawlers.
  - Partial prerendering is still experimental in this Next version.
  - A client fetch to a BFF route is the cleanest split: static SEO HTML plus a small per-user request.
- **The BFF route.** `/api/year/[year]` is a `GET`, so it needs no CSRF check.
  - It answers 204 without a session or without a profile.
  - It allows only the two allowed years (400 otherwise).
  - It sends `Cache-Control: private, no-store`.
- **Return path.**
  - `/vi/nam-2027` (the CTA target) sends a viewer without a chart to `/vi?sau=tu-vi-2027`.
  - The birth form carries `sau` as a hidden field.
  - `submitBirth` redirects to `/vi/tu-vi-2027` only when `sau` is exactly `tu-vi-2027`, from a fixed map. Otherwise it
    redirects to `/vi/la-so`. No caller-supplied URL is ever followed.
- **Unchanged:** the per-zodiac pages `/vi/tu-vi-2027/[slug]`.

## Tests
- **reading-tuvi.**
  - Use-case tests: six areas in order, levels equal to `YearlyVerdict`, the years allowed, no profile, at most two
    reasons with the "con hỏi" wording replaced.
  - A controller test with the SSE-free JSON contract checked against OpenAPI.
  - ArchUnit and the coverage gate as usual.
- **Web.**
  - Vitest for the route (204 without a session or profile, 400 for another year, pass-through of 200).
  - Vitest for the component (grid kept on 204, overview on 200).
  - Vitest for the `sau` redirect map.
  - An e2e stub for `GET /tuvi/year/{year}`, with specs for the anonymous view (grid) and the saved-profile view
    (overview and the Hỏi thầy link).
