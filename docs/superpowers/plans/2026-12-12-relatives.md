# Lá số người thân và gói Gia đình: kế hoạch triển khai

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Tài khoản tử vi lưu tối đa 2 người thân và xem lá số của họ miễn phí. Hỏi thầy cho người thân cần gói Gia đình (FAMILY_MONTH / FAMILY_YEAR).

**Architecture:**
- **identity-svc** sở hữu `relative_profile`, sản phẩm Gia đình và việc trừ lượt.
- **reading-core** mang lựa chọn chủ thể (`SubjectChoice`) và kết quả mới `NeedsChoice`.
- **reading-tuvi** chọn lá số: theo id, tự nhận diện (`RelativeMention`), hoặc chính mình. Nó luận theo lá số người được hỏi.
- **web** thêm các trang và ô chọn.
- Ba PR phát hành theo thứ tự. Mỗi PR tương thích ngược.

**Tech Stack:** Java 21 / Spring Boot / Flyway / JDBC, Next.js 15 (React 19) + Vitest + Playwright, OpenAPI contracts.

**Spec:** `docs/superpowers/specs/2026-12-12-relatives-design.md`

## Global Constraints
- **Phát hành:** PR1 (`payment-svc`, `identity-svc`), rồi PR2 (`reading-core`, `reading-tuvi`, `reading-astro` migration), rồi PR3 (`services/web`). Mỗi PR từ `main` mới nhất, CI xanh rồi squash-merge, sau đó kiểm tra deploy.
- **Giá:** `FAMILY_MONTH` = 89000 VND / 3.49 USD, 30 ngày, 6 câu. `FAMILY_YEAR` = 699000 VND / 27.99 USD, 365 ngày, không giới hạn, chung trần ẩn 30 câu/ngày như `YEAR_DAILY_CAP`.
- **Quan hệ:** `con_trai, con_gai, vo, chong, bo, me, anh, chi, em_trai, em_gai, chau, khac`.
  - Nam: `con_trai, chong, bo, anh, em_trai`.
  - Nữ: `con_gai, vo, me, chi, em_gai`.
  - Tự chọn: `chau, khac`.
- **Giới hạn và khóa:**
  - Tối đa 2 người thân mỗi tài khoản (409 `relatives_full`). Nhãn 1–40 ký tự.
  - Khóa đặt ở lần trừ lượt đầu cho người thân. Sau khóa:
    - Sửa ngày giờ sinh trả 409 `profile_locked`.
    - Đổi quan hệ trả 409 `relative_locked`.
    - Xóa trả 409 `relative_locked`.
    - Tên gọi vẫn sửa được.
- **Mã lỗi/kết quả mới:** `relation_gender_mismatch` (400), `family_pass_required` (cùng HTTP status như `no_credits` hiện có), `free_self_only` (409), `need_relative`, `choose_relative`, `need_family_pass`.
- **Prompt:** `PROMPT_VERSION` của reading-tuvi = 14. Khóa cache lời đáp gồm `relative_id`.
- **Bảo mật dữ liệu:** ngày sinh người thân chỉ lưu mã hóa (cùng cipher và `key_id` với `chart_profile`). `toString` của mọi record chứa ngày sinh phải redacted. Không log ngày sinh hay câu hỏi.
- **Luật repo (CLAUDE.md):** hexagonal (`domain` không import Spring), constructor injection, records, RFC 9457 + `trace_id`, coverage >= 80% `domain`/`application`, không catch rỗng, owner docs tiếng Việt.
- **Tài liệu hệ thống:** PR đụng contract, migration hoặc `app/api` phải cập nhật `docs/system/index.html` kèm một dòng "Lịch sử" có ngày.
- **Migration:**
  - identity-svc: số kế tiếp sau migration cao nhất trên `main` lúc làm. #142 Find Anything dùng V12, nên dùng V13 nếu #142 đã merge, nếu chưa thì vẫn dùng V13 để tránh đụng.
  - reading-tuvi: `V12__qa_relative.sql`. reading-astro: `V5__qa_relative.sql`, cột giống hệt vì `JdbcQaRepository` dùng chung.

## Review Focus
1. Câu về chính người hỏi chứa từ quan hệ, như "bao giờ con lấy chồng" hay "vợ tương lai của em thế nào", không được hỏi lại về người thân. Pin trong Task 5.
2. Có hai yêu cầu `POST /me/relatives` đồng thời khi đã có 1 người. Chỉ một yêu cầu được tạo, yêu cầu kia trả 409 `relatives_full`. Pin trong Task 3 (IT đồng thời).
3. Hỏi cho người thân khi chỉ có credit lẻ hoặc thẻ năm thường phải nhận `need_family_pass` và không bị trừ gì. Pin trong Task 4 (identity) và Task 7 (plugin).
4. Follow-up của một reading người thân nhắc "mẹ em" vẫn ở lại người cũ và không trả `NeedsChoice`. Pin trong Task 7.
5. `GET /me/relatives/{id}` với id của tài khoản khác trả 404, kể cả từ reading-tuvi. Pin trong Task 3.

---

## PR1: payment-svc + identity-svc (nhánh `feat/relatives-identity`)

### Task 1: Sản phẩm Gia đình (payment-svc + identity grant)

**Files:**
- Create: `services/payment-svc/src/main/resources/db/migration/V<next>__family_pass.sql` (giá VND + USD, `refundable_credits` null)
- Modify: `services/identity-svc/.../domain/PassKind.java`, `domain/ProductGrant.java`, `domain/Entitlements.java`
- Create: `services/identity-svc/src/main/resources/db/migration/V13__family_pass.sql`: nới CHECK `pass.kind` thêm `'FAMILY_MONTH','FAMILY_YEAR'` (gộp vào cùng file migration với Task 3 nếu tiện, nhưng chỉ một số version)
- Modify: `contracts/openapi/payment-svc.yaml` (enum product code), `contracts/openapi/identity-svc.yaml` (enum pass kind, feature `family`)
- Grep trước: mọi chỗ liệt kê `PASS_MONTH` (`grep -rn "PASS_MONTH" services libs contracts scripts --include=*`), cập nhật enum/allow-list tương ứng trong payment-svc và identity-svc (không phải web, web là PR3).
- Test: `services/identity-svc/src/test/.../domain/EntitlementsTest.java`, `ProductGrantTest.java`

**Interfaces:**
- Produces:
  - `PassKind { MONTH, YEAR, FAMILY_MONTH, FAMILY_YEAR }`; `boolean PassKind.family()`.
  - `ProductGrant.of("FAMILY_MONTH") == new Pass(FAMILY_MONTH, 30 ngày, 6)`.
  - `ProductGrant.of("FAMILY_YEAR") == new Pass(FAMILY_YEAR, 365 ngày, null)`.
  - `Entitlements.decide(Instant now, ZoneId zone, boolean familyOnly)`. Overload cũ `decide(now, zone)` = `decide(now, zone, false)`.
  - `Entitlements.hasActiveFamily(Instant now)`: true nếu có `FAMILY_YEAR` active, hoặc có `FAMILY_MONTH` active còn câu.
- Thứ tự trong `decide`:
  - `familyOnly=false`: pass loại năm (YEAR hoặc FAMILY_YEAR) trước, có trần ngày. Sau đó pass loại tháng (MONTH hoặc FAMILY_MONTH) còn câu, kết thúc sớm nhất trước. Cuối cùng là credits.
  - `familyOnly=true`: chỉ FAMILY_YEAR, rồi FAMILY_MONTH. Không có thì `Denied("family_pass_required")`.

- [ ] **Step 1: Viết test thất bại**

Thêm vào `EntitlementsTest`:
- `familyYearCoversSelf`: chỉ có FAMILY_YEAR active thì `decide(now, VN)` là `Use(PASS, familyYear.id)`.
- `familyOnlyIgnoresCreditsAndPlainPasses`: credits=5, YEAR active, `decide(now, VN, true)` là `Denied("family_pass_required")`.
- `familyMonthUsedUp`: FAMILY_MONTH có `questionsIncluded=6`, `questionsUsed=6`, `decide(...,true)` là `Denied("family_pass_required")`.
- `familyYearDailyCap`: 30 lượt dùng hôm nay trên FAMILY_YEAR, `decide(...,true)` là `Denied("daily_cap")`.
- `hasActiveFamily`: true với FAMILY_MONTH còn 1 câu; false khi đã hết hạn.

Thêm vào `ProductGrantTest`: hai mã mới map đúng giá trị như trên.

- [ ] **Step 2:** Chạy test, mong đợi FAIL.

```
MSYS_NO_PATHCONV=1 docker run --rm -v "$PWD:/w" -v platform-m2:/root/.m2 -w /w maven:3-eclipse-temurin-21 mvn -q -pl services/identity-svc -am test -Dtest='EntitlementsTest,ProductGrantTest' -Dsurefire.failIfNoSpecifiedTests=false
```

- [ ] **Step 3:** Cài đặt như Interfaces. Thêm feature `family` trong `EntitlementUseCase` (cạnh `daily_detail`/`yearly_reading`, ~line 107) khi `hasActiveFamily`. Pass Gia đình cũng cho `daily_detail` (tháng) và `yearly_reading` (năm) như pass thường. Thêm migration payment và identity.

- [ ] **Step 4:** Chạy lại test, mong đợi PASS. Sau đó chạy `mvn -q verify -pl services/identity-svc,services/payment-svc -am -DskipITs`, mong đợi xanh.

- [ ] **Step 5:** Commit `feat(identity,payment): family month and year passes`.

### Task 2: Domain người thân (identity-svc)

**Files:**
- Create: `services/identity-svc/.../domain/Relation.java`, `domain/RelativeProfile.java`
- Test: `services/identity-svc/src/test/.../domain/RelativeProfileTest.java`

**Interfaces:**
- Produces:
  - `enum Relation { CON_TRAI, CON_GAI, VO, CHONG, BO, ME, ANH, CHI, EM_TRAI, EM_GAI, CHAU, KHAC }` với `String wire()` (chữ thường, ví dụ `con_trai`), `static Relation fromWire(String)` (sai thì ném `ProfileValidationException`), và `Optional<Gender> impliedGender()`.
  - `record RelativeProfile(UUID id, Relation relation, String label, BirthData birth, Calendar calendar)` với validation dùng chung quy tắc nhãn/ngày sinh của `ChartProfile` và luật giới tính.
  - `RelativeProfile update(Relation, String label, BirthData, Calendar, boolean locked)` ném `ProfileLockedException` khi đổi ngày giờ sinh sau khóa, và `RelativeLockedException` (mới, domain) khi đổi quan hệ sau khóa.
  - Mâu thuẫn quan hệ/giới tính ném `ProfileValidationException("relation_gender_mismatch")`.

- [ ] **Step 1:** Viết test `RelativeProfileTest`:
  - `sonMustBeMale`: `CON_TRAI` + nữ ném lỗi, mã `relation_gender_mismatch`.
  - `chauAnyGender`: `CHAU` nhận cả nam lẫn nữ.
  - `labelLength`: nhãn 0 ký tự và 41 ký tự bị từ chối.
  - `lockedBirthChange`, `lockedRelationChange`, `lockedLabelChangeAllowed`.
  - `wireRoundTrip` cho cả 12 giá trị.
- [ ] **Step 2:** Chạy test, mong đợi FAIL.
- [ ] **Step 3:** Cài đặt. `toString` của record phải redacted.
- [ ] **Step 4:** Chạy test, mong đợi PASS.
- [ ] **Step 5:** Commit `feat(identity): relative profile domain`.

### Task 3: Lưu trữ và API người thân

**Files:**
- Modify: migration V13 (thêm bảng `relative_profile` đúng như spec: cột, index `(account_id)`, FK `on delete cascade`, CHECK relation, nhãn, calendar)
- Create: `application/RelativeRepositoryPort.java`, `application/RelativeUseCase.java`, `application/RelativeView.java`, `adapter/out/persistence/JdbcRelativeRepository.java`, `adapter/in/web/RelativeController.java`, `adapter/in/web/RelativeRequest.java`, `adapter/in/web/RelativeResponse.java`
- Modify: `contracts/openapi/identity-svc.yaml` (5 endpoint `/me/relatives*`, schema `Relative`, các lỗi), problem mapping cho `relatives_full`, `relative_locked`, `relation_gender_mismatch`
- Modify: `ContractTest` nếu test đó tự kiểm tra spec với route
- Test: `RelativeUseCaseTest` (unit, fake port), `RelativeApiIT` (Testcontainers, theo mẫu IT profile hiện có)

**Interfaces:**
- Consumes: Task 2. Cipher và key của `ProfileUseCase` (dùng lại, không tạo khóa mới). `ledger.lockAccount` / `ProfileRepositoryPort.lockAccount` để serialize.
- Produces:
  - `RelativeUseCase`:
    - `List<RelativeView> list(UUID accountId)`
    - `RelativeView get(UUID accountId, UUID id)`: không thuộc tài khoản thì ném `ProfileNotFoundException`, ra 404.
    - `RelativeView create(UUID accountId, RelativeCommand)`
    - `RelativeView update(UUID accountId, UUID id, RelativeCommand)`
    - `void delete(UUID accountId, UUID id)`
    - `void lockBirth(UUID accountId, UUID id, Instant now)`
    - `boolean owns(UUID accountId, UUID id)`
  - `RelativeView(UUID id, Relation relation, String label, BirthData birth, Calendar calendar, boolean locked)`.
  - JSON: `{id, relation, label, birth:{birth, zone, gender}, calendar, locked}`. `birth` cùng dạng với `/me/profile`.
  - Endpoint chỉ cho Subject account và site `TUVI`. Khách, astro hoặc site khác trả 404 `not_found`.

- [ ] **Step 1:** Viết test unit `RelativeUseCaseTest`:
  - `createThird_isFull`
  - `deleteLocked_conflict`
  - `deleteUnlocked_ok`
  - `getOther_isNotFound`
  - `updateLockedLabel_ok`
- [ ] **Step 2:** Viết IT `RelativeApiIT`:
  - CRUD round-trip qua HTTP (POST 201, GET list 1, PUT 200, DELETE 204).
  - `concurrentCreate`: đã có 1 người thân, bắn 2 POST song song bằng `CompletableFuture`. Kỳ vọng đúng một 201 và một 409 `relatives_full`, và DB còn đúng 2 dòng.
  - `otherAccountsRelative_404`.
  - `astroSite_404`.
  - `guest_404`.
  - `deleteAccount_cascades`, nếu có use case xóa tài khoản; nếu không có thì kiểm tra FK cascade bằng SQL.
- [ ] **Step 3:** Chạy test, mong đợi FAIL. IT chạy cục bộ theo lệnh trong CLAUDE.md, gồm docker.sock và `TESTCONTAINERS_HOST_OVERRIDE`. Cài trước các phụ thuộc bằng `install -pl libs/java/platform-starter -am -DskipTests -DskipITs`.
- [ ] **Step 4:** Cài đặt. Khi tạo, đếm và insert trong cùng transaction sau `lockAccount(accountId)`.
- [ ] **Step 5:** Chạy unit và IT, mong đợi PASS. Chạy `mvn -q verify -pl services/identity-svc`.
- [ ] **Step 6:** Commit `feat(identity): relatives API`.

### Task 4: Trừ lượt cho người thân

**Files:**
- Modify: `adapter/in/web/ConsumeRequest.java` (thêm `@JsonProperty("relative_id") UUID relativeId`, tùy chọn), controller nội bộ consume, `application/EntitlementUseCase.java` (overload `consume(UUID accountId, UUID readingId, String topic, Site expectedSite, UUID relativeId)`)
- Modify: `contracts/openapi/identity-svc.yaml` (`relative_id` trong body consume, lỗi `family_pass_required`)
- Modify: `scripts/smoke-identity-payment.sh`: sau phần thẻ hiện có, mua `FAMILY_MONTH` (giả lập SePay như cũ), tạo một người thân, kiểm tra entitlements có `family`. Cập nhật `docs/system/index.html`: luồng người thân, gói Gia đình, dòng Lịch sử.
- Test: `EntitlementUseCaseTest` (hoặc test consume hiện có), `ConsumeRelativeIT`

**Interfaces:**
- Consumes: Task 1 `decide(now, zone, true)`; Task 3 `RelativeUseCase.owns/lockBirth`.
- Produces (cho PR2):
  - `POST /internal/credits/consume` body `{account_id, reading_id, topic, relative_id?}`.
  - `relative_id` không thuộc tài khoản trả 404.
  - Không có gói Gia đình trả lỗi `family_pass_required`, cùng status với `no_credits`.
  - Thành công thì khóa `relative_profile.birth_locked_at`. Ngày sinh của account không bị khóa bởi câu hỏi cho người thân.
  - Admin vẫn đi `consumeAsAdmin`, không cần gói, và khóa ngày sinh người thân.
  - Câu hỏi cho người thân không cần `chart_profile` của chính tài khoản.

- [ ] **Step 1:** Viết test:
  - `relativeWithCreditsOnly_familyRequired`: credits=5, không gói. Kết quả lỗi, ledger không đổi.
  - `relativeWithFamilyMonth_consumes`: còn 5 câu, người thân bị khóa, `account.birth_locked_at` vẫn null.
  - `relativeOfOtherAccount_404`.
  - `selfWithFamilyYear_consumesPass`.
  - `idempotentRetry`: cùng `reading_id` gọi lại không trừ lần 2.
- [ ] **Step 2:** Chạy test, mong đợi FAIL.
- [ ] **Step 3:** Cài đặt.
- [ ] **Step 4:** Chạy test, mong đợi PASS. Chạy `mvn -q verify -pl services/identity-svc,services/payment-svc` (gồm ITs). Chạy `bash scripts/check-system-docs.sh` nếu chạy được cục bộ.
- [ ] **Step 5:** Commit `feat(identity): consume for a relative from the family pass`. Mở PR1, CI xanh, merge, kiểm tra deploy.

## PR2: reading-core + reading-tuvi (nhánh `feat/relatives-qa`, từ main sau PR1)

### Task 5: `RelativeMention` (reading-tuvi domain)

**Files:**
- Create: `services/reading-tuvi/src/main/java/dev/platform/reading/tuvi/domain/qa/RelativeMention.java`
- Test: `services/reading-tuvi/src/test/java/dev/platform/reading/tuvi/domain/qa/RelativeMentionTest.java`

**Interfaces:**
- Produces:
  - `static Optional<String> RelativeMention.find(String sanitized)`. Kết quả là mã wire của quan hệ (`con_trai`…), trùng enum của identity.
  - Xử lý cả câu có dấu lẫn không dấu, theo mẫu `compile(accented)` / `compile(folded)` trong `QuestionIntent`.
  - Từ đồng nghĩa: `bo` = bố, ba, cha; `me` = mẹ, má, u. `anh` chỉ khớp "anh trai", `chi` chỉ khớp "chị gái". `chau` = cháu trai, cháu gái, cháu.

- [ ] **Step 1:** Viết test tham số hóa. Câu và kết quả mong đợi:
  - "con trai em bao giờ lấy vợ" → `con_trai`
  - "mẹ con năm nay sức khỏe thế nào" → `me`
  - "chồng tôi có ngoại tình không" → `chong`
  - "vợ của em làm ăn ra sao" → `vo`
  - "cháu gái tôi thi đại học có đỗ không" → `chau`
  - "em trai mình bao giờ có việc" → `em_trai`
  - "bố em có khỏe không" → `bo`
  - "con gai toi co lay chong som khong" (không dấu) → `con_gai`
  - Các câu phải trả rỗng:
    - "bao giờ con lấy chồng"
    - "vợ tương lai của em thế nào"
    - "em có nên tìm chồng năm nay không"
    - "con muốn hỏi về sự nghiệp"
    - "có con trai không"
    - "khi nào em cưới vợ"
    - "anh chị em trong nhà có hòa thuận không" (không có sở hữu sau quan hệ)
- [ ] **Step 2:** Chạy test, mong đợi FAIL.

```
MSYS_NO_PATHCONV=1 docker run --rm -v "$PWD:/w" -v platform-m2:/root/.m2 -w /w maven:3-eclipse-temurin-21 mvn -q -pl services/reading-tuvi -am test -Dtest=RelativeMentionTest -Dsurefire.failIfNoSpecifiedTests=false
```

- [ ] **Step 3:** Cài đặt.
- [ ] **Step 4:** Chạy test, mong đợi PASS.
- [ ] **Step 5:** Commit `feat(qa): detect a relative named in a question`.

### Task 6: reading-core: lựa chọn chủ thể, kết quả NeedsChoice, lưu người thân

**Files:**
- Create: `libs/java/reading-core/.../application/qa/SubjectChoice.java`, `application/qa/SubjectChoiceException.java`
- Modify:
  - `application/qa/AskCommand.java` (core): thêm `SubjectChoice choice`, giữ constructor cũ với `SubjectChoice.SELF_AUTO_OFF`.
  - `application/site/QaSitePlugin.java`: thêm `default Context<C> prepare(String bearer, String topicKey, String sanitized, String lang, SubjectChoice choice)`, mặc định gọi overload cũ.
  - `Context`: thêm `Subject subject`, trong đó `record Subject(UUID relativeId, String relation, String label)`; `Subject.SELF` có các trường null. Constructor cũ đặt `SELF`.
  - `application/qa/QaOutcome.java`: thêm `record NeedsChoice(String kind, String relation, List<Option> options, String text)` với `record Option(UUID id, String label)`. `kind` thuộc `need_relative | choose_relative | need_family_pass`.
  - `application/qa/QaPipeline.java`:
    - Bắt `SubjectChoiceException` từ prepare, trả `NeedsChoice`. Không insert, không trừ lượt.
    - `free` + `relativeId != null` thì ném `QaConflictException("free_self_only")`.
    - `charge` gọi `identity.consume(accountId, readingId, topicKey, relativeId)`.
    - Follow-up dùng `Subject` của reading gốc.
  - `application/qa/IdentityPort.java`: `default ConsumeOutcome consume(UUID, UUID, String, UUID relativeId)`, mặc định gọi overload cũ khi `relativeId == null`.
  - `QaReading`, `ReadingSummary`, `ReadingDetail`: thêm `relativeId`, `relativeLabel`, `relation`.
  - `QaRepositoryPort` + `adapter/out/persistence/JdbcQaRepository.java`: ghi/đọc 3 cột. Mọi truy vấn đếm lượt miễn phí thêm `and relative_id is null`.
  - Answer cache key: thêm `relativeId` nếu khác null.
- Create:
  - `services/reading-tuvi/src/main/resources/db/migration/V12__qa_relative.sql`
  - `services/reading-astro/src/main/resources/db/migration/V5__qa_relative.sql`
  - Cả hai cùng nội dung: `alter table qa_reading add column relative_id uuid null, add column relative_label text null, add column relation text null;`
- Test: test pipeline hiện có của reading-core (fake plugin), `JdbcQaRepositoryIT` (reading-tuvi)

**Interfaces:**
- Produces:
  - `record SubjectChoice(UUID relativeId, boolean auto, boolean asSelf)`, với `SELF_AUTO_OFF = new SubjectChoice(null,false,false)`.
  - `SubjectChoiceException(String kind, String relation, List<QaOutcome.NeedsChoice.Option> options)`.
  - `QaSitePlugin.Frame` thêm `NEED_RELATIVE, CHOOSE_RELATIVE, NEED_FAMILY_PASS`. Text của `NeedsChoice` lấy từ `site.frame(...)`.

- [ ] **Step 1:** Viết test pipeline:
  - `needsChoice_notStoredNotCharged`: plugin ném `SubjectChoiceException("need_relative","con_trai",[])`. Outcome là `NeedsChoice`, repo không có insert, identity không bị consume.
  - `freeWithRelative_conflict`.
  - `paidWithRelative_passesRelativeIdToConsume`.
  - `followUpKeepsSubject`.
  - `freeCountIgnoresRelativeReadings`: repo IT, một reading người thân hôm nay không làm giảm lượt miễn phí của "Tôi".
- [ ] **Step 2:** Chạy test, mong đợi FAIL.
- [ ] **Step 3:** Cài đặt. Chỉ đổi astro ở mức migration. `AstroQaPlugin` vẫn dùng overload cũ.
- [ ] **Step 4:** Chạy `mvn -q verify -pl libs/java/reading-core,services/reading-tuvi,services/reading-astro -am` (ITs cục bộ như Task 3), mong đợi xanh.
- [ ] **Step 5:** Commit `feat(reading-core): subject choice, needs-choice outcome, relative readings`.

### Task 7: reading-tuvi: chọn lá số, prompt, API

**Files:**
- Modify:
  - `application/qa/IdentityPort.java` (tuvi): thêm `List<Relative> relatives(String bearer)`, `Optional<Relative> relative(String bearer, UUID id)`, `boolean hasFamily(String bearer)` (đọc `features` của `/me/entitlements`). `record Relative(UUID id, String relation, String label, Birth birth)` có `toString` redacted.
  - `adapter/out/identity/IdentitySvcClient.java`: cài đặt các hàm trên và gửi `relative_id` khi consume.
  - `application/qa/TuviQaPlugin.java`: overload `prepare(..., SubjectChoice)` theo đúng thứ tự trong spec "Chọn lá số".
  - `domain/qa/PromptBuilder.java`: khối "NGƯỜI ĐƯỢC HỎI" và luật xưng hô khi `Subject` là người thân; `PROMPT_VERSION = 14`.
  - `knowledge/tuvi/frames.vi.jsonl`: thêm 3 frame `qa_need_relative`, `qa_choose_relative`, `qa_need_family_pass` (giọng thầy, có chỗ `{relation}` / `{label}`). Cập nhật số đếm trong `KnowledgeFilesTest` (39 lên 42).
  - `adapter/in/web/AskRequest.java`: thêm `relative_id`, `relative_mode` (`"auto"` hoặc null; giá trị khác trả `QaInvalidRequestException("relative_mode")`), `as_self`.
  - Controller Q&A: map `NeedsChoice` thành sự kiện SSE `choice`, dữ liệu `{kind, relation, options:[{id,label}], text}`. History/detail trả `relative: {label, relation}` hoặc null.
  - `contracts/openapi/reading-tuvi.yaml`, `docs/system/index.html` (Lịch sử).
  - `scripts/smoke-qa.sh`: thêm bước hỏi cho người thân sau khi mua `FAMILY_MONTH` giả lập.
  - Trước khi sửa, grep các câu hỏi chứa từ quan hệ trong `services/*/src/test scripts services/web*/e2e` theo luật CLAUDE.md, rồi chạy những gì khớp.
- Test: `TuviQaPluginTest` (hoặc `QaServiceTest` hiện có với `QaFakes`), snapshot prompt `relative.txt` (tạo bằng `UPDATE_SNAPSHOTS=1`), `PromptBuilder` version assert, `KnowledgeFilesTest`

**Interfaces:**
- Consumes: Task 5 `RelativeMention.find`; Task 6 types; PR1 API.
- Produces (cho PR3):
  - `POST /tuvi/qa/readings` body nhận thêm `relative_id?`, `relative_mode?`, `as_self?`.
  - Sự kiện SSE `choice`.
  - Reading summary/detail có `relative`.

- [ ] **Step 1:** Viết test cho plugin, dùng fake identity:
  - `auto_oneMatch_withFamily_readsRelative`: chart hash là của người thân, `Subject.label` = "Minh".
  - `auto_oneMatch_noFamily_needFamilyPass`.
  - `auto_twoSons_chooseRelative`: có 2 lựa chọn.
  - `auto_noRelative_needRelative`: kèm relation `con_trai`.
  - `asSelf_ignoresMention`.
  - `noMode_legacyBehaviour`: câu "con trai em…" không kèm `relative_mode` vẫn luận lá số người hỏi.
  - `explicitRelative_noFamily_needFamilyPass`.
  - `explicitRelativeOfOther_notFound`.
  - `followUpOnRelative_mentionsMother_staysOnRelative`.
  - Snapshot prompt người thân có "NGƯỜI ĐƯỢC HỎI: con trai của người hỏi, tên gọi Minh".
- [ ] **Step 2:** Chạy test, mong đợi FAIL.
- [ ] **Step 3:** Cài đặt.
- [ ] **Step 4:** Chạy `mvn -q verify -pl services/reading-tuvi -am` (gồm ITs), mong đợi xanh. Mở PR2, CI xanh, merge, kiểm tra deploy.
- [ ] **Step 5:** Commit `feat(qa): ask about a relative from their own chart`.

## PR3: web (nhánh `feat/relatives-web`, từ main sau PR2)

### Task 8: Client, sản phẩm Gia đình, trang mua gói

**Files:**
- Modify: `services/web/src/lib/identity.ts` (type `Relative`, `RelativeRequest`; `listRelatives`, `getRelative`, `createRelative`, `updateRelative`, `deleteRelative` theo mẫu `getProfile`/`putProfile`), `services/web/src/lib/products.ts` (`FAMILY_MONTH`: "Gia đình tháng", "30 ngày · 6 lượt hỏi cho cả nhà (3 lá số)"; `FAMILY_YEAR`: "Gia đình năm", "365 ngày · hỏi không giới hạn cho cả nhà"; thêm vào `PRODUCT_ORDER` sau `PASS_YEAR`), các chỗ kiểm tra `product_code` hoặc pass kind (`grep -rn "PASS_YEAR\|kind ===" services/web/src packages/web-core/src`), `homeFaq.ts` và trang giá (nhắc gói Gia đình)
- Test: `products.test.ts`, test của identity client nếu có mẫu

- [ ] **Step 1:** Viết test: `PRODUCT_ORDER` gồm 6 mã theo thứ tự; label của hai gói mới đúng như trên; pass `FAMILY_YEAR` hiển thị như một gói đang có.
- [ ] **Step 2:** Chạy test, mong đợi FAIL.
- [ ] **Step 3:** Cài đặt.
- [ ] **Step 4:** Chạy test, mong đợi PASS.
- [ ] **Step 5:** Commit `feat(web): family passes and relatives client`.

### Task 9: Trang tài khoản, mục "Người thân"

**Files:**
- Create: `services/web/src/components/RelativesCard.tsx`, `services/web/src/components/RelativeForm.tsx` (dùng lại form ngày sinh hiện có; thêm select quan hệ với nhãn Việt: Con trai, Con gái, Vợ, Chồng, Bố, Mẹ, Anh trai, Chị gái, Em trai, Em gái, Cháu, Khác; ô "Tên gọi"; giới tính tự điền và khóa theo quan hệ, trừ Cháu/Khác)
- Modify: `services/web/src/app/vi/tai-khoan/page.tsx`, `services/web/src/app/vi/tai-khoan/actions.ts` (server actions create/update/delete; lỗi map qua `authFormError`/`upstreamFailure` như mẫu hiện có)
- Test: Vitest cho form (state giữ giá trị sau action, theo luật React 19 trong CLAUDE.md), e2e `services/web/e2e/relatives.spec.ts` (stub upstream theo mẫu e2e hiện có)

**Hành vi:**
- Tối đa 2 thẻ. Khi đã đủ 2 thì ẩn nút "Thêm người thân".
- Thẻ đã khóa ghi "Đã khóa sau câu hỏi đầu tiên", ẩn phần sửa ngày giờ sinh/quan hệ và nút xóa, chỉ cho sửa tên gọi.
- Mỗi thẻ có link "Xem lá số", trỏ tới `/vi/la-so?nguoi=<id>`.

- [ ] **Step 1:** Viết test, rồi chạy (FAIL), cài đặt, chạy lại (PASS).
- [ ] **Step 2:** Chạy e2e trong image Playwright theo CLAUDE.md. Trước đó grep e2e cho các label sẽ đổi. `aria-label` mới không được chứa label cũ.
- [ ] **Step 3:** Commit `feat(web): relatives on the account page`.

### Task 10: Xem lá số người thân

**Files:**
- Modify: `services/web/src/app/vi/la-so/page.tsx`: đọc `searchParams.nguoi`; nếu là id hợp lệ thì `getRelative` (404 thì quay về lá số "Tôi"), dùng birth của người thân cho `getChart`/`readingOrNull`, ẩn `SharePanel`, tiêu đề "Lá số của <tên> (<quan hệ>)". Thêm ô chọn "Lá số của: Tôi / …" khi có người thân. Link "Hỏi thầy về lá số này" mang `?nguoi=<id>`.
- Test: e2e trong `relatives.spec.ts`: thêm người thân rồi mở lá số, thấy tiêu đề đúng.

- [ ] **Step 1:** Viết test, rồi chạy (FAIL), cài đặt, chạy lại (PASS).
- [ ] **Step 2:** Commit `feat(web): view a relative's chart`.

### Task 11: Trang hỏi, kết quả chọn người, lịch sử

**Files:**
- Modify: `services/web/src/app/vi/hoi/page.tsx`, `components/QaAsk.tsx`, `components/useQaStream.ts`, `components/QaResult.tsx`, `components/QaMessages.tsx`, `app/api/qa/readings/route.ts` (chuyển tiếp `relative_id`, `relative_mode`, `as_self`)
- Test: Vitest cho `useQaStream` khi nhận sự kiện `choice`; e2e trong `relatives.spec.ts`

**Hành vi:**
- Ô chọn "Hỏi cho: Tôi / <tên> (<quan hệ>)" hiện khi có người thân. Chọn sẵn theo `?nguoi=`.
- Hỏi cho "Tôi" thì gửi `relative_mode:"auto"`.
- Chọn người thân mà entitlements không có `family`: hiện lời mời "Hỏi theo lá số riêng của <tên> cần gói Gia đình" kèm link mua gói. Ô "hỏi miễn phí" bị ẩn.
- Sự kiện `choice`:
  - `need_relative`: nút "Thêm thông tin" trỏ tới `/vi/tai-khoan?them=<relation>&next=/vi/hoi`, câu hỏi giữ trong sessionStorage; nút "Hỏi theo lá số của tôi" gửi lại với `as_self:true`.
  - `choose_relative`: mỗi người một nút (gửi lại với `relative_id`), cùng nút "Hỏi theo lá số của tôi".
  - `need_family_pass`: nút "Mua gói Gia đình" và nút "Hỏi theo lá số của tôi".
- Lời đáp và lịch sử cho người thân có dòng "Luận theo lá số của <tên> (<quan hệ>)".

- [ ] **Step 1:** Viết test, rồi chạy (FAIL), cài đặt, chạy lại (PASS).
- [ ] **Step 2:** Chạy toàn bộ gate web (lệnh docker trong CLAUDE.md) và `npm run e2e` trong `services/web`, mong đợi xanh. Cập nhật `docs/system/index.html` (route `app/api`), dòng Lịch sử.
- [ ] **Step 3:** Commit `feat(web): ask about a relative`. Mở PR3, CI xanh, merge, kiểm tra deploy. Kiểm tra prod bằng tài khoản admin: thêm người thân, xem lá số, hỏi "con trai em…".
