# Reading traits: implementation plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The basic reading's Mệnh section opens with a computed personality summary: 2 strengths, 1 weakness and a "vì…" line, plus a nạp âm line. Exact duplicate sentences are dropped across the whole reading.

**Architecture:**
- **Domain (pure):** a trait table (`TraitTable`, `TraitTag`) and a scorer (`TraitSummary.of(chart)`).
- **ReadingPlan:** carries the summary and the nạp âm key on the Mệnh section.
- **ReadingService:** words the summary with the approved template frames (the fallback of the shared "scores → LLM" convention) and dedups sentences.
- **LLM phrasing:** plugged in last, through claude-llm's API (Task 7).

**Tech Stack:** Java 21, Spring Boot, JUnit 5 + AssertJ, ArchUnit, Maven (`mvn -q verify`), JSONL knowledge files.

**Spec:** `docs/superpowers/specs/2026-11-29-reading-traits-design.md`. Owner-facing drafts: `.superpowers/reading-traits/kb-draft.md`, which is the source of every table value and every text below.

## Global Constraints

- **Base:** branch `claude/reading-traits-72e097` sits on `feat/qa-per-year-answers` (a279709). Never push until Tuấn OKs the preview; never merge.
- **Hexagonal:** `domain` has no Spring imports (ArchUnit). Constructor injection. Records for value types.
- **Coverage:** ≥ 80% line coverage for `domain` and `application`.
- **Purity:** traits come only from the chart and the tables in `kb-draft.md`. No code path words a trait without an approved frame.
- **New knowledge:**
  - `tuvi:napam=<Key>` records are `approved` with `source_ref` `original:napam`.
  - `tuvi:frame=trait_*` records are `approved` with `source_ref` `original:frame`.
  - All of them pass STYLE's content rules: banned words, no Hán characters.
- **Builds:** `mvn verify`, docker builds and the preview each need the build slot.
  - Ask web-ui-redesign (`local_cea27672-bc44-4eab-bb57-ce149387b95d`) and claude-llm (`local_85372669-7b3b-482c-ad3e-17e3109c281e`) first.
  - Say "done" afterwards.
  - Until then, only compile and run single test classes: `mvn -q -pl services/reading-tuvi test -Dtest=<Class>`.
- **docs/system:** no contract, k8s, workflow or migration change. The PR says `docs-system: n/a basic reading wording only, no contract or deploy change`.
- **Render version:** `ReadingService.RENDER_VERSION` becomes 5.

## Review Focus

1. **Mệnh with two major stars, one Hãm and one Miếu:** both contribute, and the summary still names at most 3 reasons. Test in Task 3.
2. **Mệnh vô chính diệu whose Thiên Di is also empty:** no borrowed stars. Only nạp âm and linh_hoat +2 count, and the summary still renders. Test in Task 3.
3. **Thân cư Mệnh** (`thanPalace = "Menh"`): Mệnh's strength tags get +1, and there is no separate Thân reason that names Mệnh twice. Test in Task 3.
4. **A trait frame not served** (approved row missing in a fresh DB): the summary and the "vì" line are left out, the nạp âm line still shows, and there is no `missing` frame spam. Test in Task 5.
5. **Dedup must not drop a sentence of the summary because an earlier line said the same:** the summary is rendered after the intro, so the order is intro, summary, then the rest. A later identical star sentence is the one dropped. Test in Task 6.

---

### Task 1: NapAm moves to `domain` and gains key + image

**Files:**
- Move: `main/java/dev/platform/reading/tuvi/domain/number/NapAm.java` → `main/java/dev/platform/reading/tuvi/domain/NapAm.java`
- Modify: `main/java/dev/platform/reading/tuvi/domain/number/Profile.java` (import)
- Move: `test/java/dev/platform/reading/tuvi/domain/number/NapAmTest.java` → `test/java/dev/platform/reading/tuvi/domain/NapAmTest.java`

**Interfaces:**
- Produces:
  - `NapAm.key(int lunarYear): String`, the ASCII key without diacritics or spaces (`"SonDauHoa"`);
  - `NapAm.image(int lunarYear): String`, the image gloss from kb-draft §D column "Hình ảnh" (`"lửa trên đỉnh núi"`);
  - existing `canChi`, `name` and `element(int): Element`. Element stays in `domain.number`, so `domain` imports it; this is allowed because both are domain.

- [ ] **Step 1: Write the failing tests in `NapAmTest`**
  - `key_and_image_follow_the_60_year_table`:
    - `assertThat(NapAm.key(1994)).isEqualTo("SonDauHoa")`
    - `assertThat(NapAm.image(1994)).isEqualTo("lửa trên đỉnh núi")`
    - `assertThat(NapAm.key(1985)).isEqualTo("HaiTrungKim")`
    - `assertThat(NapAm.key(1990)).isEqualTo("LoBangTho")`
    - `assertThat(NapAm.key(1999)).isEqualTo("ThanhDauTho")`
    - `assertThat(NapAm.key(1983)).isEqualTo("DaiHaiThuy")`
  - `thirty_distinct_keys`: the keys of the years 1984..2043 form exactly 30 distinct values, each matching `[A-Za-z]+`.
- [ ] **Step 2: Run them.** `mvn -q -pl services/reading-tuvi test -Dtest=NapAmTest` → FAIL (`key` undefined).
- [ ] **Step 3: Implement.**
  - Move the class.
  - `Entry` becomes `record Entry(String name, String key, String image, Element element)`, with the 30 keys and images copied from kb-draft §D in table order.
  - Fix the imports in `Profile` and every other user (`grep -rn NapAm services/reading-tuvi/src`).
- [ ] **Step 4: Run.** `-Dtest='NapAmTest,*Profile*,NumberScorerTest'` → PASS.
- [ ] **Step 5: Commit.** `refactor(reading-tuvi): NapAm in domain, with ASCII key and image`

### Task 2: Trait table

**Files:**
- Create: `main/java/dev/platform/reading/tuvi/domain/trait/TraitTag.java`
- Create: `main/java/dev/platform/reading/tuvi/domain/trait/TraitTable.java`
- Test: `test/java/dev/platform/reading/tuvi/domain/trait/TraitTableTest.java`

**Interfaces:**
- Produces:
  - `enum TraitTag`. The 16 strengths come first, in kb-draft §A order: QUYET_DOAN, DIEM_TINH, NGAY_THANG, NHANH_TRI, BEN_BI, HOA_NHA, CO_UY, NE_NEP, LINH_HOAT, NHAN_HAU, TAI_HOA, THUC_TE, SAU_SAC, NHIET_TINH, CHU_DAO, KHOAN_DUNG. Then the 14 weaknesses: NONG_TINH, CO_CHAP, DO_DU, HAY_LO, CA_NE, THAY_DOI, LIEU_LINH, KHEP_KIN, HAM_VUI, NOI_THANG, AN_PHAN, TU_AI, DOC_DOAN, CHIN_MUON.
  - Methods on `TraitTag`:
    - `boolean strength()`;
    - `String key()`, the lower-case name (`quyet_doan`);
    - `Optional<TraitTag> opposite()`. The 7 pairs are DIEM_TINH↔NONG_TINH, QUYET_DOAN↔DO_DU, HOA_NHA↔KHEP_KIN, BEN_BI↔THAY_DOI, LINH_HOAT↔CO_CHAP, CHU_DAO↔LIEU_LINH, NHIET_TINH↔AN_PHAN.
  - `record StarTraits(List<TraitTag> strengths, TraitTag weakness)`.
  - `TraitTable.star(String starKey): StarTraits`, for the 14 `KeyCatalog.MAJOR_STARS`, from kb-draft §B. Thái Dương's weakness is **TU_AI**.
  - `TraitTable.napAm(String napAmKey): StarTraits`, for the 30 nạp âm in kb-draft §D.
  - Point constants:
    - `NAPAM = 2`, `MENH_STAR = 3`, `BORROWED = 2`, `THAN = 1`;
    - `BORROWED_LINH_HOAT = 2`, `MARK_CHIN_MUON = 2`;
    - `MUTAGEN`: `Map<String, Map<TraitTag, Integer>>`, i.e. Loc {HOA_NHA 2}, Quyen {CO_UY 2, DOC_DOAN 1}, Khoa {SAU_SAC 2, NE_NEP 1}, Ky {HAY_LO 3}.
  - `int brightnessDelta(String brightness, boolean strength)`:
    - Mieu/Vuong: S +1, W 0;
    - Dac or null: 0;
    - Binh: S −1, W 0;
    - Ham: S −1, W +1.

- [ ] **Step 1: Write the failing tests.**
  - `every_major_star_and_every_napam_has_traits`: loop over `KeyCatalog.MAJOR_STARS` and the 30 `NapAm.key` values. Each has 2 strengths that are `strength()` and 1 weakness that is not.
  - `opposites_are_symmetric_and_cross_kind`: for each tag, `t.opposite().flatMap(TraitTag::opposite)` equals `Optional.of(t)`, and the opposite's `strength()` differs from `t.strength()`.
  - `ca_ne_is_not_over_assigned`: CA_NE appears as a weakness of exactly {ThienTuong, LoBangTho, TangDoMoc}.
  - `brightness_rule`: `brightnessDelta("Ham", false) == 1`, `brightnessDelta("Mieu", true) == 1`, `brightnessDelta(null, true) == 0`.
- [ ] **Step 2: Run.** `-Dtest=TraitTableTest` → FAIL.
- [ ] **Step 3: Implement** the enum and the table (immutable `Map.of`; unknown key → `IllegalArgumentException`).
- [ ] **Step 4: Run** → PASS.
- [ ] **Step 5: Commit.** `feat(reading-tuvi): trait table (30 tags, 14 stars, 30 nạp âm), owner-approved`

### Task 3: TraitSummary scorer

**Files:**
- Create: `main/java/dev/platform/reading/tuvi/domain/trait/TraitSummary.java`
- Test: `test/java/dev/platform/reading/tuvi/domain/trait/TraitSummaryTest.java` (fixtures `/verdict/chart-{1,2,3}.json` via `ChartFixture.load`)

**Interfaces:**
- Consumes: Task 1 `NapAm`, Task 2 `TraitTable`, `TraitTag`.
- Produces:
  - `enum Source`, in tie-break priority order: MENH_STAR, TUHOA, NAPAM, BORROWED, THAN, MARK.
  - `record Reason(Source source, int points, String factVi)`.
  - `record Summary(List<TraitTag> strengths, Optional<TraitTag> weakness, List<Reason> reasons)`, with 1–2 strengths or 0 strengths and a weakness, and at most 3 reasons.
  - `static Optional<Summary> of(Chart chart)`, empty when no tag qualifies.
  - `static String joinVi(List<String> parts)`, giving `"a"`, `"a và b"` or `"a, b và c"`.

Algorithm, from spec §1–2:
1. Accumulate `(tag, source, points)` contributions per source.
2. Apply the opposing pairs: when both tags are positive, keep `higher − lower` on the winner and drop the loser; when equal, drop both.
3. Qualify tags with score ≥ 2.
4. Sort by score desc, then by the best `Source` (lowest ordinal) among the tag's contributors, then by enum order.
5. Take the top 2 S and the top 1 W.
6. Reasons are the chosen tags' contributors grouped per fact, summed, sorted by points desc then Source, top 3.

`factVi` formats:
- NAPAM: `"mệnh " + NapAm.name(y) + " (" + NapAm.image(y) + ")"`.
- MENH_STAR: `star.nameVi() + " " + brightnessVi + " ở Mệnh"`, where brightnessVi is Mieu "miếu", Vuong "vượng", Dac "đắc địa", Binh "bình hòa", Ham "hãm", or absent → `star.nameVi() + " ở Mệnh"`.
- TUHOA: `"Mệnh có Hóa " + {Loc:"Lộc", Quyen:"Quyền", Khoa:"Khoa", Ky:"Kỵ"}`.
- BORROWED: `"Mệnh không chính tinh, mượn " + joinVi(names) + " ở Thiên Di"`, one fact for all borrowed stars.
- THAN: `"Thân cư " + palace.nameVi() + " có " + joinVi(names)`.
- MARK: `"Mệnh gặp Tuần"`, `"Mệnh gặp Triệt"` or `"Mệnh gặp Tuần và Triệt"`.

Thân cư Mệnh adds +1 to each Mệnh star's S tags under Source MENH_STAR, inside the same star fact, so there is no separate Thân reason. The Mệnh mutagen is any `mutagen != null` among Mệnh's major + minor stars. The Mệnh mark is `chart.inTuan(menh)` / `chart.inTriet(menh)`; the mark's −1 applies to each Mệnh (or borrowed) star S tag.

- [ ] **Step 1: Write the failing tests.**
  - `chart_1_borrows_thien_di`:
    - strengths `[NGAY_THANG, SAU_SAC]`, weakness `TU_AI`;
    - `reasons.get(0).factVi()` = `"Mệnh không chính tinh, mượn Thái Dương, Cự Môn ở Thiên Di"`;
    - reasons contain `"mệnh Lộ Bàng Thổ (đất ven đường)"`.
  - `chart_2_thien_tuong_ham`:
    - strengths `[BEN_BI, NE_NEP]`, weakness `CA_NE`;
    - reasons, in order: `"Thiên Tướng hãm ở Mệnh"`, `"mệnh Hải Trung Kim (vàng dưới đáy biển)"`, `"Thân cư Phúc Đức có Tử Vi, Thất Sát"`.
  - `chart_3_pha_quan_ham`: strengths `[CO_UY, QUYET_DOAN]`, weakness `LIEU_LINH`.
  - `three_fixture_charts_have_three_different_weaknesses`.
  - `equal_opposites_drop_both`: in chart-3, neither LINH_HOAT nor CO_CHAP is chosen.
  - Synthetic charts, built by copying chart-2 with a replaced Mệnh `Palace`, using `new Chart(...)` and `new Palace(...)`:
    - `two_stars_one_ham_one_mieu_caps_reasons_at_three` (Review Focus 1);
    - `empty_menh_and_empty_thien_di_uses_napam_and_linh_hoat` (RF2);
    - `than_cu_menh_adds_one_without_a_second_reason` (RF3);
    - `tuan_and_triet_count_chin_muon_once`;
    - `hoa_ky_at_menh_scores_hay_lo_3`.
  - `joinVi`: `"a"`, `"a và b"`, `"a, b và c"`.

  Before writing the golden values, recompute them by hand from the tables. kb-draft §E shows the arithmetic. If a golden value disagrees with the tables, the tables win: fix the test and note it in kb-draft.
- [ ] **Step 2: Run.** `-Dtest=TraitSummaryTest` → FAIL.
- [ ] **Step 3: Implement** `TraitSummary` per the algorithm above.
- [ ] **Step 4: Run** → PASS. Also `-Dtest=ArchitectureTest,ArchitectureRulesTest` → PASS (domain stays pure).
- [ ] **Step 5: Commit.** `feat(reading-tuvi): TraitSummary, scored strengths and weakness of Mệnh`

### Task 4: Knowledge records and gates

**Files:**
- Create: `knowledge/tuvi/doctrine/napam.vi.jsonl` (30 records)
- Modify: `knowledge/tuvi/frames.vi.jsonl` (+48 `trait_*` frames)
- Modify: `main/java/dev/platform/reading/tuvi/domain/KnowledgeKey.java` (+`napam(String key)` → `tuvi:napam=<key>`)
- Modify: `main/java/dev/platform/reading/tuvi/domain/KeyCatalog.java` (+`napam(): List<KnowledgeKey>`, 30 keys)
- Modify: `test/java/dev/platform/reading/tuvi/QualityRules.java` (`original:napam` accepted for `tuvi:napam=` keys)
- Modify: `test/java/dev/platform/reading/tuvi/KnowledgeQualityTest.java`
- Modify: `test/java/dev/platform/reading/tuvi/KnowledgeCoverageTest.java`

**Interfaces:**
- Produces frame ids:
  - `trait_<tag.key()>`, 30 of them, with the phrase from kb-draft §A, a fragment;
  - `trait_advice_<tag.key()>`, one per weakness tag, 14, the "con nên ___" column;
  - `trait_summary`, `trait_summary_one`, `trait_summary_nowk`, `trait_because`, using the placeholders `{s1} {s2} {w} {advice} {reasons}` (kb-draft §E).
- Record shape: `{"key","school":"iztro-default","lang":"vi","topic":"tinh-cach","content","source_ref","status":"approved"}`. Copy `school` from neighbouring records: the frames use their own value, doctrine uses `iztro-default`.

- [ ] **Step 1: Write the failing tests.**
  - `KnowledgeCoverageTest`: the allowed set includes `KeyCatalog.napam()`, and every one of the 30 has an approved record.
  - `KnowledgeQualityTest.trait_frames_cover_every_tag_and_pass_the_content_rules`:
    - all 48 ids are present and `approved`, with `source_ref` `original:frame`;
    - fragments (`trait_<tag>`, `trait_advice_<tag>`) have ≤ 60 characters, no final `.!?…`, no banned word and no Hán character;
    - the 4 templates pass `QualityRules` content rules except the "con"/"ta" requirement, and contain their placeholders.
  - The existing `every_knowledge_record_passes_the_gate` now covers `napam.vi.jsonl`, with each line ≤ 320 characters and 1–3 sentences. Shorten any kb-draft line that fails, keeping its meaning, and note the change in kb-draft.
- [ ] **Step 2: Run.** `-Dtest='KnowledgeCoverageTest,KnowledgeQualityTest,KeyCatalogTest,KnowledgeKeyTest'` → FAIL.
- [ ] **Step 3: Add the records, the catalog method and the QualityRules exception** (`NAPAM_SOURCE = "original:napam"` beside `NUMBER_SOURCE`).
- [ ] **Step 4: Run** the same command → PASS.
- [ ] **Step 5: Commit.** `feat(knowledge): 30 nạp âm lines and trait frames, owner-approved`

### Task 5: Mệnh section renders the summary (template fallback)

**Files:**
- Modify: `main/java/dev/platform/reading/tuvi/domain/ReadingPlan.java`
- Modify: `main/java/dev/platform/reading/tuvi/application/ReadingService.java`
- Test: `test/java/dev/platform/reading/tuvi/domain/ReadingPlanTest.java`
- Test: `test/java/dev/platform/reading/tuvi/application/ReadingServiceTest.java`

**Interfaces:**
- Consumes: Task 3 `TraitSummary.of`, `Summary`, `joinVi`; Task 4 `KnowledgeKey.napam` and the frame ids.
- Produces:
  - `ReadingPlan.Section` gains `Optional<TraitSummary.Summary> traits` and `Optional<KnowledgeKey> napAm`. Both are set only on `menh`; other sections get `Optional.empty()`. Keep a constructor overload so the existing calls compile.
  - `ReadingService.traitLines(Summary s): List<String>` (package-private) returns `[summary, because]`, or `[]` when any needed frame is not served.

The Mệnh line order is: intro, the trait lines, the nạp âm line (only if its record is served; no `missing` frame), then the stage lines, then the star lines.

Template choice:
- 2 S and a W → `trait_summary`;
- 1 S and a W → `trait_summary_one`;
- 2 S and no W → `trait_summary_nowk`;
- anything else (1 S without a W, or no S) → no summary lines. Test: `one_strength_without_weakness_renders_no_summary`.

`{reasons}` is `joinVi(reasons.factVi)`. `RENDER_VERSION = 5`.

- [ ] **Step 1: Write the failing tests.**
  - `ReadingPlanTest.menh_carries_traits_and_napam`: chart-2 → the `menh` section has `traits` present and `napAm` equal to `tuvi:napam=HaiTrungKim`; every other section has both empty.
  - `ReadingServiceTest`:
    - `menh_opens_with_summary_because_and_napam_after_intro`: store the frames and the nạp âm record, then assert lines 1..3 of `menh` equal the expected strings for chart-2, e.g. line 1 `"Tóm lại, con là người bền bỉ, chịu thương chịu khó, lại nề nếp, giữ chữ tín, nhưng dễ cả nể, nhận việc quá sức; con nên tập nói lời từ chối nhẹ nhàng mà rõ ràng."`.
    - `summary_left_out_when_a_trait_frame_is_not_served` (RF4): remove `trait_ca_ne`; the menh lines contain no "Tóm lại" and no MISSING frame, and the nạp âm line is still there.
    - `render_version_is_5`.
- [ ] **Step 2: Run.** `-Dtest='ReadingPlanTest,ReadingServiceTest'` → FAIL.
- [ ] **Step 3: Implement** in ReadingPlan and ReadingService.
- [ ] **Step 4: Run** → PASS. Also run `-Dtest='*Qa*'`, since `palaceLines` and `Section` are shared with Q&A.
- [ ] **Step 5: Commit.** `feat(reading-tuvi): Mệnh opens with the scored personality summary and nạp âm`

### Task 6: Global exact-sentence dedup

**Files:**
- Create: `main/java/dev/platform/reading/tuvi/application/SentenceDedup.java`
- Modify: `ReadingService.renderBasic`
- Test: `test/java/dev/platform/reading/tuvi/application/SentenceDedupTest.java` and `ReadingServiceTest`

**Interfaces:**
- Produces:
  - `final class SentenceDedup`, one instance per reading;
  - `String keepNew(String line)`, which returns the line without the sentences already seen (or `""`).

Splitting and normalizing:
- Sentences split after `.`, `!`, `?` or `…` followed by whitespace or the end.
- Normalized form: lower case (`Locale.ROOT`), whitespace collapsed, every character that is not a letter or digit dropped.
- Kept sentences are joined with a single space, in their original text.

In `renderBasic`, pass every rendered line (section lines in reading order) through one `SentenceDedup`, and drop empty results. Titles are not deduped.

- [ ] **Step 1: Write the failing tests.**
  - `SentenceDedupTest`:
    - `drops_a_sentence_seen_before_anywhere`;
    - `normalizes_case_space_and_punctuation`: `"Con nên nghỉ."` and `"con  nên nghỉ!"` count as the same;
    - `keeps_new_sentences_of_a_partly_seen_line`;
    - `ellipsis_ends_a_sentence`.
  - `ReadingServiceTest`:
    - `a_sentence_repeated_in_two_palaces_shows_once`;
    - `summary_wins_over_a_later_identical_sentence` (RF5).
- [ ] **Step 2: Run** → FAIL.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `-Dtest='SentenceDedupTest,ReadingServiceTest'` → PASS.
- [ ] **Step 5: Commit.** `feat(reading-tuvi): drop exact duplicate sentences across the basic reading`

### Task 7: LLM phrasing through claude-llm's PhrasingPort (after its commit)

claude-llm's API is now known, from its worktree `charming-khorana-dfcf85`. It is still uncommitted.
- `application/phrasing/PhrasingPort.phrase(List<PhrasingItem>) → Phrased(texts by id, settled)`.
- `PhrasingItem(id, subjectVi, facts, draft, mustSay, mustNotName)`.
- `LlmPhrasing`: free tier, one request per reading, per-item validation, fallback to the draft.
- `domain/verdict/SentenceDedup.lines(lines, seen)`.
- `ReadingService.conclusions(chart, plan)` batches the items; a result with `settled=false` is not cached.

Once it is committed:

- [ ] **Step 1:** Rebase onto its branch. Resolve `ReadingService.renderBasic` and `ReadingServiceTest`. Delete this branch's `application/SentenceDedup` (+test), and keep its tests' intent on the shared dedup. Set `RENDER_VERSION` to 6.
- [ ] **Step 2: Write the failing test** `ReadingServiceTest.trait_summary_is_phrased_by_the_model_and_falls_back_to_the_template`, with a fake `PhrasingPort`:
  - accepted text for id `traits_menh` → Mệnh line 1 is that text;
  - `Phrased.none()` → the template line;
  - the item's facts contain every chosen tag phrase and reason fact, and nothing else.
- [ ] **Step 3:** Add the trait item to the conclusions batch:
  - id `traits_menh`, subject "tính cách";
  - facts: one line per chosen tag (`"điểm mạnh: <phrase>"`, `"điểm yếu: <phrase>; lời khuyên: <advice>"`), plus `"vì: <fact>"` per reason;
  - draft: the `traitLines` summary;
  - mustSay: the first comma-part of each chosen phrase;
  - mustNotName: the chart's star and palace names not in the facts.

  The "Ta nói vậy vì…" line stays the template.
- [ ] **Step 4:** Run `-Dtest='ReadingServiceTest,*Phrasing*'` → PASS.
- [ ] **Step 5:** Commit: `feat(reading-tuvi): the personality summary is worded by the model, template fallback`.

### Task 8: Verify and preview

- [ ] **Step 1:** Ask web-ui-redesign and claude-llm for the build slot, and wait for the OK.
- [ ] **Step 2:** Run `mvn -q -pl services/reading-tuvi -am verify` → BUILD SUCCESS, coverage gate met. Then run `mvn spotless:apply` if Spotless fails, and re-run.
- [ ] **Step 3:** Build the preview: `docker compose -f deploy/local/docker-compose.yml --profile app up -d --build --no-deps postgres redpanda chart-svc reading-tuvi web`. Then run `scripts/smoke-reading.sh http://localhost:8083` → OK, 15 sections, last `disclaimer`.
- [ ] **Step 4:** Take screenshots of the Mệnh section on `http://localhost:3001/vi/la-so` for 3 birth data. Use generic dates whose charts differ, not the owner's. Send them to the main session (`local_ad72ffda-4214-4af7-b3ee-5718ea3f3a52`) through the notes folder. Say "done" to the slot holders.
- [ ] **Step 5:** Wait for Tuấn's OK, then push and open the PR (base: main once `feat/qa-per-year-answers` has landed, otherwise that branch). Body ends with `docs-system: n/a …` and the Claude Code line. Never merge.
