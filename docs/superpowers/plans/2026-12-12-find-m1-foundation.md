# Find Anything M1 — Foundation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Users of a new site `find` can sign up, keep a find profile, post, edit, list and view posts (with images) in the 4 domains, on local compose and in the CI kind e2e.

**Architecture:** identity-svc gains `Site.FIND`. A new Java service `find-svc` (:8088, DB `find`) owns profiles, posts, images, the province catalog (34 new + 63 old) and the keyword dictionary. A new Next.js app `web-find` (:3003, Vietnamese only) is the BFF and the UI, modeled on `services/web-astro` (same-origin `/api/*`, own session cookie, `X-Site: find`).

**Tech Stack:** Java 21 / Spring Boot via `libs/java/platform-starter`, Flyway, Postgres 17 (`unaccent`, `pg_trgm` not needed yet), Next.js 15.5.29 + React 19.1.0 (same versions as web-astro, no next-intl), Vitest, Playwright 1.65.1.

**Spec:** `docs/superpowers/specs/2026-12-12-find-anything-design.md` (§1–§5, §9, §13; matching is M2).

## Global Constraints

- CLAUDE.md conventions: hexagonal `domain`/`application`/`adapter`, `domain` has no Spring imports (ArchUnit), constructor injection, records for DTOs, RFC 9457 Problem Details with `trace_id`, JSON logs, coverage >= 80% for `domain` and `application`, `mvn spotless:apply`.
- All UI copy in Vietnamese. Owner-facing docs (runbook) in Vietnamese.
- Every find-svc route except `/health/*` needs `X-Internal-Token`; user routes also need `Authorization: Bearer <session>` resolved through identity-svc `GET /me` with `X-Site: find`; only `kind=account` may write (`403 account_required`).
- Never store, log, return or put in events: document numbers, holder names (only HMAC), exact coordinates of other users (public view rounds lat/lng to 0.005°), owner account id in public views.
- Ages: profile `birth_year` makes age = current year (Asia/Ho_Chi_Minh) − birth_year. < 16 → refused. ROOMMATE and PURPOSE topic kind TRAVEL need >= 18. Ages 16–17 may only post PURPOSE topic kind STUDY or ACTIVITY (spec §13.9).
- Max 5 posts per account per calendar day (Asia/Ho_Chi_Minh) → `429` problem `rate_limited`.
- Images: max 4 per post, input <= 10 MB, only JPEG/PNG/WebP (sniffed, not by extension), EXIF orientation applied then all metadata stripped, long edge <= 1280 px, output JPEG <= 300 KB. Posts of a DOCUMENT-group item category reject images (`422 images_not_allowed`).
- Expiry: LOST_ITEM, PET, ROOMMATE = created + 30 days (renew sets now + 30 days); PURPOSE = date_to + 1 day.
- Ports: find-svc 8088, web-find 3003. DB name/user `find`.
- PR must update `docs/system/index.html` (new services, identity site, compose, contracts) with one dated "Lịch sử" line.

## Review Focus

1. Vietnamese spelling variants ("Vĩnh Phúc", "vinh phuc", "VĨNH PHÚC", NFD-decomposed input, "Hồ Chí Minh"/"TP HCM"/"tphcm"/"Sài Gòn") must resolve to the same province — Task 3 tests.
2. A document number typed with spaces, dots or dashes ("001 092 001 234", "001.092.001.234") hashes the same as the bare digits, and the number appears in no response body and no log line — Task 5 tests.
3. An uploaded photo with EXIF GPS and orientation 6 comes back rotated with no EXIF; a 12 MB file → 413; a PDF renamed `.jpg` → 415 — Task 6 tests.
4. Age boundaries: birth year making the user exactly 16 this year is accepted; 15 refused; a 17-year-old posting ROOMMATE or a TRAVEL purpose → `403 age_restricted`; birth year in the future → 400 — Task 5 tests.
5. Public post JSON never contains `owner_account_id`, unrounded `lat`/`lng`, `doc_number`, `doc_holder_name`, hashes — Task 5 test asserting on the serialized body.

---

### Task 1: identity-svc site `find`

**Files:**
- Modify: `services/identity-svc/src/main/java/dev/platform/identity/domain/Site.java` (add `FIND("find")`)
- Create: `services/identity-svc/src/main/resources/db/migration/V10__site_find.sql` (every `site` CHECK from V8 also allows `'find'`; drop and recreate the constraints by name — look up the generated names in V8 / the schema)
- Modify every `switch` on `Site` (grep `case ASTRO`, `Site.TUVI`, `Site.ASTRO` under `services/identity-svc/src/main`): `SiteMailSettings`, `SiteMail`, `MailTemplates` (Vietnamese find templates, brand from config), `IdentityConfiguration` (find mail settings `FIND_WEB_BASE_URL` default `http://localhost:3003`, `FIND_MAIL_FROM` default `no-reply@find.localhost`, `FIND_BRAND` default `Find Anything`; OIDC redirect maps get `Site.FIND` from `FIND_OIDC_REDIRECT_URIS` / `FIND_OIDC_FACEBOOK_REDIRECT_URIS`, default empty; guest merge for FIND is a no-op), `AuthThrottles` (prefix `user:find:`), `AdminPolicy` (separate lists `FIND_ADMIN_EMAILS` / `FIND_ADMIN_USERNAMES`; tuvi behavior unchanged), `EntitlementUseCase` (FIND has no credits: entitlements/ledger answer as for an account with none; consume refused), `SiteResolver` message `must be tuvi, astro or find`.
- Create: `GET /internal/accounts/{id}/contact` → `200 {"email": "<verified email>"}` for an account of the request site with a verified email, else `404`. Internal token only (no bearer). Used in M4.
- Modify: `contracts/openapi/identity-svc.yaml` (Site parameter enum, new internal route), `services/identity-svc/src/main/resources/application.yml`, `deploy/local/docker-compose.yml` identity env, `deploy/k8s/base/identity-svc` env defaults, `.env.example` if it lists ASTRO_* keys.
- Test: alongside existing site tests (grep `Site.ASTRO` under `src/test`).

**Interfaces:**
- Produces: header `X-Site: find` accepted by every identity route; `GET /me` returns `{kind, account_id, ...}` for find sessions; `GET /internal/accounts/{id}/contact`.

- [ ] **Step 1: Write failing tests**: `SiteTest.parsesFind` (`Site.parse("find")` present, key `find`); a repository/IT test that signs up with password on site `find` and on `tuvi` with the same email and username and gets two distinct accounts; `AdminPolicyTest.findAdminsAreSeparate` (an email in `ADMIN_EMAILS` only is not admin on FIND; one in `FIND_ADMIN_EMAILS` is); `MailTemplatesTest` find magic-link mail contains the find brand and a link under `FIND_WEB_BASE_URL`; `InternalContactControllerTest` (verified → 200 email, unverified → 404, other site → 404, no internal token → 401).
- [ ] **Step 2: Run** `mvn -q -pl services/identity-svc -am verify` → the new tests FAIL.
- [ ] **Step 3: Implement** the files above.
- [ ] **Step 4: Run** `mvn -q -pl services/identity-svc -am verify` → PASS (Spotless, coverage, ArchUnit included).
- [ ] **Step 5: Commit** `feat(identity): site find with its own accounts, mail and admins`.

### Task 2: scaffold find-svc with DB, identity viewer and profile

**Files:**
- Run: `scripts/new-service.sh --lang java --name find-svc --port 8088` (follow skill `new-service` for DB follow-ups; mirror how `reading_astro` is wired: `deploy/local/init-db.sql`, `deploy/k8s/platform/postgres/init-db.sh`, `deploy/k8s/overlays/e2e/secrets/*.env`, compose `depends_on`, `.github/workflows/ci.yml` filter).
- Create under `services/find-svc/src/main/java/dev/platform/find/`:
  - `domain/Viewer.java` — `record Viewer(UUID accountId)`
  - `application/port/IdentityPort.java` — `Optional<Viewer> resolve(String bearerToken)` (empty when not a find account)
  - `adapter/out/identity/IdentityHttpClient.java` — `GET {IDENTITY_SVC_URL}/me` with `X-Internal-Token`, `X-Site: find`, `Authorization: Bearer`; 401 → empty; `kind=guest` → empty; 5xx/timeouts → exception mapped to 503 `identity_unavailable`; cache positive results 30 s by token hash.
  - `adapter/in/web/ViewerResolver.java` — Spring argument resolver for `Viewer` (missing/invalid → 401 `unauthenticated`; guest → 403 `account_required`).
  - `domain/profile/FindProfile.java` — `record FindProfile(UUID accountId, Gender gender, int birthYear, Instant consentAt)`; `enum Gender {MALE, FEMALE, OTHER}`; `int age(Year now)`; `static FindProfile create(...)` throws `ProfileRejected` with reason `under_16` / `invalid_birth_year` (future or < 1900).
  - `domain/profile/AgePolicy.java` — `boolean mayPost(FindProfile p, PostDomain d, PurposeKind k, Year now)`.
  - `application/ProfileService.java`, `adapter/out/persistence/JdbcProfileRepository.java`, `adapter/in/web/ProfileController.java`: `GET /find/me/profile` (404 `profile_missing`), `PUT /find/me/profile` body `{gender, birth_year, consent: true}` (consent must be true → else 400).
  - `db/migration/V1__profile.sql` — `find_profile(account_id uuid primary key, gender text not null check (gender in ('MALE','FEMALE','OTHER')), birth_year int not null, consent_at timestamptz not null, created_at, updated_at)`.
- Config: `IDENTITY_SVC_URL` (default `http://localhost:8084`), `INTERNAL_API_TOKEN`, `DB_URL/DB_USER/DB_PASSWORD` (default db `find`), `FIND_DOC_PEPPER` (required non-blank at startup; local/e2e value in env files, never a real secret).

**Interfaces:**
- Produces: `Viewer` argument for controllers; `ProfileService.get(UUID): Optional<FindProfile>`; `AgePolicy.mayPost(...)`; `enum PostDomain {LOST_ITEM, PET, PURPOSE, ROOMMATE}` and `enum PurposeKind {TRAVEL, STUDY, ACTIVITY}` live in `domain/post/` (created here, used by Task 5).

- [ ] **Step 1: Failing tests**: `FindProfileTest` (age 16 this year accepted; 15 → `under_16`; birth year next year → `invalid_birth_year`); `AgePolicyTest` (17: ROOMMATE false, PURPOSE/TRAVEL false, PURPOSE/STUDY true, LOST_ITEM false; 18: all true); `IdentityHttpClientTest` with a stub HTTP server (account → Viewer, guest → empty, 401 → empty, 500 → `IdentityUnavailable`, sends `X-Site: find`); `ProfileControllerTest` (no bearer → 401, guest → 403, put then get round-trips, consent false → 400).
- [ ] **Step 2: Run** `mvn -q -pl services/find-svc -am verify` → FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `mvn -q -pl services/find-svc -am verify` → PASS; `docker run --rm -v "$PWD:/w" -w /w alpine/k8s:1.33.4 bash scripts/k8s-validate.sh` → OK.
- [ ] **Step 5: Commit** `feat(find): scaffold find-svc with identity viewer and find profile`.

### Task 3: Vietnamese text normalizer and province catalog

**Files:**
- Create: `services/find-svc/src/main/java/dev/platform/find/domain/text/VietnameseText.java` — `static String normalize(String raw)`: NFC→ strip combining marks (NFD), `đ/Đ → d`, lowercase (`Locale.ROOT`), non-alphanumerics → single space, trim. `static List<String> tokens(String raw)`.
- Create: `services/find-svc/src/main/resources/catalog/provinces.json` — `{"version": "2025-07-01", "provinces": [{"code": "<slug>", "name": "Phú Thọ", "aliases": [...], "merged_from": ["phu-tho","vinh-phuc","hoa-binh"]}], "old": [{"code": "vinh-phuc", "name": "Vĩnh Phúc", "aliases": [], "new_code": "phu-tho"}]}` — 34 new, 63 old, per Nghị quyết 202/2025/QH15 (the 11 unchanged provinces appear in both lists with the same code). Aliases include common forms ("tp hcm", "tphcm", "sai gon", "hcm", "ha noi", "hn", "da nang", "dn"…).
- Create: `domain/place/ProvinceCatalog.java` — `List<ProvinceMatch> search(String query, int limit)`; `Optional<Province> byCode(String code)`; `Optional<OldProvince> oldByCode(String)`; `record ProvinceMatch(String code, String name, String newCode, String newName, boolean old)`; search by normalized prefix/contains over name + aliases; old matches show `"Vĩnh Phúc (nay thuộc Phú Thọ)"` as display in the web, not here.
- Create: `adapter/in/web/CatalogController.java` — `GET /find/catalog/provinces?q=&limit=` (limit default 10, max 20; empty q → all 34 new). Response `[{code, name, new_code, new_name, old}]`.
- Test: `VietnameseTextTest`, `ProvinceCatalogTest`, `CatalogControllerTest`.

**Interfaces:**
- Produces: `VietnameseText.normalize/tokens` (Task 4, Task 5, M2), `ProvinceCatalog` (Task 5 validation: `province_new` must be a new code; `province_old` if present must be an old code whose `new_code` equals `province_new`).

- [ ] **Step 1: Failing tests**: normalize("Vĩnh Phúc") == normalize("VĨNH PHÚC") == normalize(NFD form) == "vinh phuc"; normalize("Đường Láng") == "duong lang"; catalog has exactly 34 new and 63 old; every old `new_code` exists; `merged_from` lists cover all 63 old codes exactly once; search("vinh phuc") first hit old=true new_code="phu-tho"; search("tphcm"), search("Sài Gòn"), search("hồ chí minh") → new code of TP.HCM; search("") → 34 results.
- [ ] **Step 2: Run** `mvn -q -pl services/find-svc -am verify` → FAIL.
- [ ] **Step 3: Implement** (verify the 63→34 mapping against the resolution text, cite the source in the JSON `source` field).
- [ ] **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `feat(find): province catalog (34 new, 63 old) and Vietnamese normalizer`.

### Task 4: keyword dictionary

**Files:**
- Create: `services/find-svc/src/main/resources/dictionary/{item-categories,place-types,species,colors,materials,purpose-topics}.json`. Each entry `{"code", "label", "synonyms": [...]}` plus: item categories `group` (`DOCUMENT`, `WALLET_BAG`, `KEYS`, `ELECTRONICS`, `JEWELRY_WATCH`, `VEHICLE`, `PERSONAL`, `CHILD`, `OTHER`) and `related` (codes); species `breeds: [{code,label,synonyms}]`; purpose topics `kind` (`TRAVEL|STUDY|ACTIVITY`) and `subtopics`; study topics include subjects (toán, lý, hóa, văn, anh…) and grades/exams (lớp 10–12, đại học, IELTS, TOEIC…). Minimum content: every example in the spec (cccd/căn cước/cmnd, bằng lái, thẻ sinh viên, hộ chiếu, thẻ ngân hàng, cà vẹt, ví/bóp, chìa khóa, điện thoại, laptop, tai nghe, đồng hồ, kính, xe máy, xe đạp; trường, đại học, công viên, hồ, chợ, siêu thị, TTTM, bến xe, ga, sân bay, bệnh viện, đường, phố, cầu, ngã tư, chung cư, ký túc xá, nhà thờ, chùa, quán cà phê; chó, mèo with common VN breeds; du lịch Hà Giang-style trips (phượt xe máy, săn mây, leo núi, biển), học nhóm, đá bóng, cầu lông, chạy bộ, pickleball, gym).
- Create: `domain/dictionary/Dictionary.java` — loaded once; `Optional<Entry> itemCategory(String code)`, `boolean isDocument(String itemCode)`, `Optional<String> canonical(String normalizedPhrase)` (longest synonym match, 1–3 tokens), `PurposeKind kindOf(String topicCode)`, `Set<String> breedsOf(String species)`.
- Create: `GET /find/catalog/dictionary` → the merged JSON with `version` and an `ETag`.
- Test: `DictionaryTest`, `DictionaryFilesTest` (codes unique per file, synonyms normalized-unique across the item file, every `related` code exists, every synonym normalizes non-empty).

**Interfaces:**
- Produces: `Dictionary` bean (Task 5 validation of `category`, `species`, `topic`; M2 canonical tokens).

- [ ] **Step 1: Failing tests**: `canonical("can cuoc cong dan") == Optional.of("doc.national_id")`, `canonical("cmnd")` same; `canonical("bop")` == `wallet`; `isDocument("doc.passport")`; `kindOf("travel.trip") == TRAVEL`; files test as above.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement.** **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `feat(find): keyword dictionary with Vietnamese synonyms`.

### Task 5: posts — domain, storage and API

**Files:**
- Create `domain/post/`: `Post` (record: `id, ownerAccountId, domain, side, title, description, Location location, LocalDate eventDate, LocalDate dateFrom, LocalDate dateTo, PostStatus status, Instant expiresAt, Instant boostedUntil, Attributes attributes, Instant createdAt, Instant updatedAt`), `enum Side {LOST, FOUND, SEEK}`, `enum PostStatus {OPEN, RESOLVED, EXPIRED, HIDDEN}`, `Location(String provinceNew, String provinceOld, String ward, List<String> landmarks, Double lat, Double lng)`, sealed `Attributes` with records `LostItemAttrs(category, color, material, brand)`, `PetAttrs(species, breed, color, marks, Boolean collar, String petName)`, `PurposeAttrs(topic, subtopic, Integer peopleNeeded, WantGender wantGender, Integer ageMin, Integer ageMax, String level, Long budgetMin, Long budgetMax, String transport, String subject, String grade)`, `RoommateAttrs(List<String> areas, Integer radiusKm, WantGender wantGender, long budgetMin, long budgetMax, LocalDate moveInDate, boolean hasRoom, String school, String hometownProvince, Integer cleanliness, Schedule schedule, Tolerance smoking, Tolerance pets)`; `enum WantGender {ANY, MALE, FEMALE}`, `Schedule {EARLY, LATE}`, `Tolerance {YES, NO, INTOLERANT}`.
- `domain/post/PostDraft.java` + `PostValidator` — required fields per spec §5 table; sides (LOST_ITEM/PET: LOST|FOUND; PURPOSE/ROOMMATE: SEEK); dates (event date not in the future and not older than 1 year; purpose `dateTo >= dateFrom`, span <= 365 days, `dateTo` not past; roommate `moveInDate` within [today − 30, today + 365]); budgets min <= max; cleanliness 1–5; areas 1–10 entries or a pin + `radiusKm` 1–20; description <= 2000 chars; title <= 120 (auto-generated when blank, e.g. "Mất ví ở Hà Nội", "Tìm bạn đi du lịch Hà Giang"); landmarks <= 5, each <= 80 chars; lat/lng inside Vietnam bounding box (lat 8–24, lng 102–110). Rejections are `PostRejected(field, reason)` → 400 Problem with `errors: [{field, reason}]`.
- `domain/post/DocSecret.java` — `static String normalizeNumber(String)` (keep `[0-9A-Z]` after upper-casing), `record DocHashes(byte[] number, byte[] holderName)`; hashing via port `DocHasher` (`HMAC-SHA256(pepper, category + ":" + number)` and `"name:" + VietnameseText.normalize(name)`), implemented in `adapter/out/crypto/HmacDocHasher.java`.
- `db/migration/V2__post.sql`: `post` (columns of `Post`, `attrs jsonb not null`, `province_new text not null`, `province_old text`, `ward text`, `ward_norm text`, `landmarks text[] not null default '{}'`, `landmarks_norm text[] not null default '{}'`, `lat double precision`, `lng double precision`, indexes on `(domain, province_new, status, created_at desc)` and `(owner_account_id, created_at desc)`); `post_doc_hash(post_id uuid primary key references post on delete cascade, category text not null, number_hash bytea not null, name_hash bytea)` with index `(category, number_hash)`.
- `application/PostService.java`: `UUID create(Viewer, PostDraft)` (profile required → 403 `profile_missing`; `AgePolicy` → 403 `age_restricted`; daily limit → 429 `rate_limited`; documents: `doc_number` allowed only when category is DOCUMENT, then hashed; plaintext never stored or logged), `void replace(Viewer, UUID, PostDraft)` (owner only → 404 for others), `void setStatus(Viewer, UUID, PostStatus /*OPEN|RESOLVED*/)`, `void renew(Viewer, UUID)`, `void delete(Viewer, UUID)`, `Optional<PostView> publicView(UUID, Optional<Viewer>)`, `Page<PostSummary> list(PostQuery)`, `List<PostSummary> mine(Viewer)`. Expired posts are reported with status `EXPIRED` when `expiresAt < now` (computed on read; no scheduler in M1).
- `adapter/in/web/PostController.java` (snake_case JSON): `POST /find/posts` → `201 {"id"}`; `GET /find/posts/{id}`; `PUT /find/posts/{id}`; `POST /find/posts/{id}/status {"status"}`; `POST /find/posts/{id}/renew`; `DELETE /find/posts/{id}` → 204; `GET /find/posts?domain=&side=&province=&cursor=&limit=` (limit default 20, max 50; OPEN and not expired; order `boosted_until desc nulls last, created_at desc, id`; `next_cursor` opaque base64 of the last sort key); `GET /find/me/posts`.
- `PostView` JSON: `id, domain, side, title, description, location {province_new, province_old, ward, landmarks, lat, lng (rounded to 0.005, only when present)}, event_date, date_from, date_to, status, expires_at, attributes (domain record; never doc fields), images [{id}], mine (bool), created_at`. Owner view (`mine=true`) additionally has exact `lat/lng`.
- Test: `PostValidatorTest`, `DocSecretTest`, `PostServiceTest` (fakes), `PostControllerIT` (Testcontainers or the module's existing DB test approach — mirror reading-astro's tests).

**Interfaces:**
- Consumes: `Viewer`, `ProfileService`, `AgePolicy`, `ProvinceCatalog`, `Dictionary`, `VietnameseText`.
- Produces: `PostRepository` (port) with `findById`, `save`, `delete`, `list(PostQuery)`, `countCreatedSince(UUID owner, Instant)`; `PostView`, `PostSummary(id, domain, side, title, province_new, status, created_at, thumbnail_image_id)`; table `post` used by M2 matching.

- [ ] **Step 1: Failing tests**: validator table-driven cases for every required field of each domain; `DocSecretTest` (`"001 092-001.234"` and `"001092001234"` hash equal; different category → different hash); `PostServiceTest` (no profile → `profile_missing`; 17-year-old ROOMMATE → `age_restricted`; 6th post in a day → `rate_limited`; doc_number on a WALLET category → 400 `doc_number_not_allowed`; replace by non-owner → not found); `PostControllerIT` (create LOST_ITEM with doc number, `GET` as anonymous: body has no `owner_account_id`, no `doc_`, no hash, lat/lng rounded; captured logs contain no doc number; list pagination returns 25 posts over two pages with no duplicates; expired post not listed).
- [ ] **Step 2: Run** `mvn -q -pl services/find-svc -am verify` → FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** → PASS.
- [ ] **Step 5: Commit** `feat(find): posts for four domains with private document hashes`.

### Task 6: post images

**Files:**
- `domain/image/ImagePolicy.java` (limits from Global Constraints), `application/port/ImageProcessor.java` (`ProcessedImage process(byte[] input)` throws `ImageRejected(reason)`: `too_large`, `unsupported_type`, `unreadable`), `adapter/out/image/JavaImageProcessor.java` (ImageIO + a pure-Java EXIF reader for orientation, e.g. `com.drewnoakes:metadata-extractor` (Apache-2.0); WebP input via a permissively licensed ImageIO plugin or reject WebP if none is acceptable — document the choice in the class Javadoc; output re-encoded JPEG so no metadata survives, quality stepped down until <= 300 KB), `application/port/ImageStore.java` + `adapter/out/persistence/JdbcImageStore.java`.
- `db/migration/V3__post_image.sql`: `post_image(id uuid primary key, post_id uuid not null references post on delete cascade, position int not null, content bytea not null, bytes int not null, created_at timestamptz not null, unique (post_id, position))`.
- `PostImageController`: `POST /find/posts/{id}/images` multipart field `file` → `201 {"id"}` (owner only; 5th → 409 `too_many_images`; DOCUMENT category → 422 `images_not_allowed`); `DELETE /find/posts/{id}/images/{imageId}` → 204; `GET /find/images/{imageId}` → `image/jpeg`, `Cache-Control: public, max-age=86400, immutable` (404 when the post is HIDDEN or deleted).
- Spring multipart max size 10 MB → oversized request → 413 problem `too_large`.
- Test fixtures under `src/test/resources/images/`: a small JPEG with EXIF GPS + orientation 6 (generate in the test with metadata-writing code or commit a tiny generated file), a PDF named `x.jpg`.

**Interfaces:**
- Consumes: `PostService` ownership check (`PostRepository.findById`).
- Produces: `ImageStore.list(UUID postId)` used by `PostView.images` and by M6 embeddings.

- [ ] **Step 1: Failing tests**: processor rotates a 200×100 orientation-6 image to 100×200 and output has no EXIF/APP1 segment and no GPS; 12 MB input → `too_large`; PDF bytes → `unsupported_type`; 4000×3000 → long edge 1280 and <= 300 KB; controller: 5th upload 409, doc category 422, non-owner 404, GET of a hidden post's image 404.
- [ ] **Step 2: Run** → FAIL. **Step 3: Implement.** **Step 4: Run** `mvn -q -pl services/find-svc -am verify` → PASS.
- [ ] **Step 5: Commit** `feat(find): post images with EXIF stripping and size limits`.

### Task 7: find-svc OpenAPI contract and smoke script

**Files:**
- Modify: `contracts/openapi/find-svc.yaml` (all routes of Tasks 2–6; shared Problem schema as in other contracts). The template's `ContractTest` must pass against it.
- Create: `scripts/smoke-find.sh <FIND_URL> [IDENTITY_URL]` — password sign-up on site `find` (unique username), PUT profile, create one post per domain, GET each publicly, list LOST_ITEM in the province, upload a tiny JPEG to the pet post, delete one post; prints `OK`. Follow `set -e -o pipefail` and the pipe rule (no `| head`/`grep -q` on producers). Add it to the kind e2e smoke list in `.github/workflows/_k8s-e2e.yml` / `scripts/k8s-e2e.sh` the way `smoke-reading-astro.sh` is listed.
- Test: `scripts/test/` only if an existing smoke has one (mirror); `shellcheck scripts/smoke-find.sh`.

- [ ] **Step 1:** Write the contract; run `mvn -q -pl services/find-svc -am verify` → ContractTest PASS.
- [ ] **Step 2:** Write the smoke; bring up `docker compose -f deploy/local/docker-compose.yml --profile app up -d --build --no-deps postgres identity-svc find-svc mailpit`; run `scripts/smoke-find.sh http://localhost:8088 http://localhost:8084` → `OK`; `down`.
- [ ] **Step 3: Commit** `feat(find): find-svc contract and smoke`.

### Task 8: web-find app shell, auth and deploy wiring

**Files:**
- Create `services/web-find/` from web-astro's toolchain (package.json versions above minus next-intl and the fonts; `eslint.config.mjs`, `tsconfig.json`, `vitest.config.ts`, `playwright.config.ts`, `next.config.ts` standalone output, `Dockerfile`, `scripts/check-client-bundle.mjs`, `README.md` in Vietnamese).
- `src/lib/upstreams.ts` — like web-astro's: services `identity` (`IDENTITY_SVC_URL`, `http://127.0.0.1:8084`) and `find` (`FIND_SVC_URL`, `http://127.0.0.1:8088`); header `X-Site: find`; cookie `__Host-find_sid` (`find_sid` when `COOKIE_SECURE=0`). No guest sessions.
- `src/app/api/[...route]/route.ts` — same-origin + `sec-fetch-site` check on writes (copy web-astro's `sameOrigin`, origin from `WEB_FIND_ORIGIN`, default `http://localhost:3003`); routes: `auth/signup`, `auth/login`, `auth/logout`, `auth/magic-link`, `auth/magic-link/verify`, `viewer`, `profile` (GET/PUT), `posts` (GET list, POST), `posts/:id` (GET/PUT/DELETE), `posts/:id/status`, `posts/:id/renew`, `posts/:id/images` (multipart pass-through, 10 MB cap), `me/posts`, `catalog/provinces`, `catalog/dictionary`; image bytes at `/api/images/:id`.
- `public/manifest.webmanifest` (name from `NEXT_PUBLIC_APP_NAME`, default "Find Anything"; `display: standalone`; theme color; 192/512 icons), icons in `public/icons/`.
- Layout: header (app name, bell placeholder, account), footer (Chính sách quyền riêng tư, Điều khoản, Cảm ơn — the latter a placeholder page until M5), `robots` noindex unless `FIND_PUBLIC_INDEX=1`.
- Pages: `/dang-nhap`, `/dang-ky` (username + password + email optional, checkbox đồng ý chính sách), `/ho-so` (gender, birth year, consent; explains 16+/18+), `/chinh-sach`, `/dieu-khoan` (short Vietnamese texts covering: data collected, purposes, document numbers stored only as irreversible hashes, deletion, 16+ rule, scam warning).
- Wiring: CI job `web-find` (copy `web-astro` job; filter `web_find: services/web-find/**, contracts/openapi/find-svc.yaml`; add to `ci-gate.needs`; `lighthouse: false`), compose service `web-find` (:3003, profile `app`), `deploy/k8s/base/web-find/` (deployment + service like web-astro, non-root, probes `/health/live` `/health/ready` implemented as route handlers), e2e overlay entry and image mapping, `.github/dependabot.yml` npm entry for `/services/web-find`.
- Test: Vitest for `sameOrigin`, cookie naming, the BFF route table (unknown route 404, cross-site POST 403).

**Interfaces:**
- Consumes: find-svc API of Tasks 2–6 (Task 7 contract), identity auth routes.
- Produces: `src/lib/api.ts` client helpers `getJson<T>(path)`, `sendJson<T>(path, method, body)` used by Tasks 9–10; `src/lib/catalog.ts` hooks for provinces/dictionary.

- [ ] **Step 1: Failing Vitest tests** as listed.
- [ ] **Step 2: Run** the web gates command from CLAUDE.md adapted to `services/web-find` (`docker run --rm -v "$PWD/services/web-find:/app" -w /app node:22-alpine sh -c "npm ci && npm run lint && npm run typecheck && npm test && npm run build && npm run check:bundle"`) → tests FAIL.
- [ ] **Step 3: Implement.** **Step 4: Run** the same → PASS; k8s-validate → OK.
- [ ] **Step 5: Commit** `feat(web-find): app shell, auth and deploy wiring`.

### Task 9: web-find browsing — home, lists, post detail

**Files:**
- `src/app/page.tsx` — 4 large domain buttons (🔑 Đồ thất lạc `/do-that-lac`, 🐾 Vật nuôi `/vat-nuoi`, 🎒 Cùng mục đích `/cung-muc-dich`, 🏠 Ở ghép `/o-ghep`), province picker (remembered in `localStorage`, `catch-ok` for storage errors), latest posts.
- `src/app/[domainSlug]/page.tsx` — list with filters (province, side, for LOST_ITEM category), "Đăng tin" button, cursor "Xem thêm".
- `src/app/tin/[id]/page.tsx` — detail: title, side badge (Mất/Nhặt được/Tìm), location text (`"Vĩnh Phúc (nay thuộc Phú Thọ)"` when `province_old` present), date(s), attributes rendered with dictionary labels, images, **the fixed scam warning** (exact copy: "Cảnh báo: Không chuyển tiền cọc, phí ship trước hay bất kỳ khoản nào để nhận lại đồ/vật nuôi; không gửi mã OTP cho bất kỳ ai."), buttons Liên hệ (disabled "sắp có" in M1), Chia sẻ (Web Share API / copy link), owner actions (Sửa, Gia hạn, Đã tìm thấy, Xóa). `generateMetadata` → Open Graph title/description and first image URL.
- `src/app/cua-toi/page.tsx` — my posts with status and expiry.
- `src/components/ScamWarning.tsx` (the exact copy above, reused in M3).
- Test: Vitest + Testing Library for `ScamWarning`, attribute label rendering, province display text; Playwright `e2e/browse.spec.ts` with stub upstreams (mirror web-astro's e2e approach): home shows 4 buttons, list → detail shows warning, OG meta present.

- [ ] **Step 1: Failing tests.** **Step 2: Run** gates → FAIL. **Step 3: Implement.** **Step 4: Run** gates + `npm run e2e` in the Playwright image (`mcr.microsoft.com/playwright:v1.65.1-noble`) → PASS.
- [ ] **Step 5: Commit** `feat(web-find): home, domain lists and post detail`.

### Task 10: web-find posting — two-step forms

**Files:**
- `src/app/dang-tin/[domainSlug]/page.tsx` + `src/components/post-form/{LostItemForm,PetForm,PurposeForm,RoommateForm,LocationFields,ImagePicker}.tsx`.
- Step 1 = required fields of spec §5 (with dictionary autocomplete; province search showing old names as "Vĩnh Phúc (nay thuộc Phú Thọ)"; date pickers); step 2 = optional fields, images (not for DOCUMENT categories; for DOCUMENT show "Số giấy tờ" and "Họ tên trên giấy tờ" with the note "Chỉ dùng để so khớp kín, không ai nhìn thấy"), "Bỏ qua" button. Pin picker deferred: M1 offers "Dùng vị trí hiện tại" (Geolocation API) only; map picker is M2.
- Profile gate: no profile → redirect to `/ho-so?next=...`; age refusals shown in Vietnamese from problem `reason` (`age_restricted`, `rate_limited`, `profile_missing`, field errors next to fields).
- React 19 form rule (CLAUDE.md): fields keep typed values after a failed submit (state-bound or `key`+`defaultValue` from action state), with a test that submits invalid data and reads the field back.
- Edit mode: `/dang-tin/[domainSlug]?sua=<id>` loads the post and PUTs.
- Test: Vitest per form (required validation messages, DOCUMENT hides images and shows doc fields, failed submit keeps values); Playwright `e2e/post.spec.ts` with stubs: create a pet post with image, land on detail.

- [ ] **Step 1: Failing tests.** **Step 2: Run** → FAIL. **Step 3: Implement.** **Step 4: Run** gates + e2e → PASS.
- [ ] **Step 5: Commit** `feat(web-find): two-step post forms for four domains`.

### Task 11: docs, runbook and PR

**Files:**
- Modify: `docs/system/index.html` (Vietnamese: new product Find Anything, find-svc, web-find, identity site `find`, compose/k8s e2e only, not prod; one "Lịch sử" line dated 2026-12-12), `CLAUDE.md` Repo map/Commands (find-svc :8088, web-find :3003, `scripts/smoke-find.sh`), create `docs/runbooks/find.md` (Vietnamese: chạy local, biến môi trường, secrets `FIND_DOC_PEPPER`, những gì còn chờ Tuấn: tên miền, QR, quảng cáo, OTP).
- [ ] **Step 1:** `bash scripts/check-system-docs.sh` (as CI runs it) → OK; `git diff --stat main...` shows only task files.
- [ ] **Step 2:** Push branch, open PR (description lists spec link, what M1 delivers, `Tuấn cần làm` items), wait for `ci-gate` green, squash-merge.
