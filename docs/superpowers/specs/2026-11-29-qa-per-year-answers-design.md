# Hỏi thầy: answers structured around the asked years

Date: 2026-11-29. Status: requested by the owner (via the coordinating session), one PR.

## Problem
"Năm nay và năm sau đường tình duyên của tôi thế nào" (topic tình duyên) got a generic answer about Phu Thê (its stars and Hóa Kỵ) with nothing on either year. Two causes:
- `TimingIntent` kept one target year: "năm sau" won over "năm nay", so only next year's flow layer was read, and the prompt said "Năm 2027 lưu niên ..." in `LÁ SỐ` with no instruction to use it.
- The prompt never told the model to answer the question's own keywords (topic, years), and no check rejected an answer that ignored them.

## 1. Asked years
`TimingIntent(boolean timing, List<Integer> targetYears)`: the years the question names, in calendar order, distinct, at most 3 (`MAX_TARGET_YEARS`), each within the next 15 years:
- `năm nay` (this year), `năm sau` / `năm tới` / `sang năm` (next year), any 4-digit year;
- a range `2027-2029`, `2027–2029`, `từ 2027 đến 2029`;
- a count `2 năm tới`, `hai năm tới`, `3 năm sắp tới`, `5 năm nữa`: this year and the next ones (capped at 3). A count is taken out of the text first, so `2 năm tới` never also reads as `năm tới`.
Folded spellings (`nam nay va nam sau`) match as before.

`QaService` reads one chart-svc daily call per asked year (this year on today's date, other years on 1 July, which always lies in that lunar year). Vận năm without an asked year still reads today's.

## 2. Per-year context
`QaContextBuilder` builds a `YearFact` per year: label (`Năm 2026 (năm nay)`, `Năm 2027 (năm sau)`, `Năm 2028`), the lưu niên palace, the year's Tứ Hóa, the đại hạn in effect that calendar year (`TimingLines.decadeAt`), and the hits: each yearly Tứ Hóa whose star sits in one of the topic's palaces (Mệnh only when it is the topic's only palace), and the lưu niên palace when it is one of them. Each Tứ Hóa hit carries its approved snippet key `tuvi:palace=<P>:tuhoa=<M>` (48 approved records already exist; nothing new is written).

## 3. Prompt (PROMPT_VERSION 5)
- New line `NĂM ĐƯỢC HỎI: 2026 (năm nay), 2027 (năm sau)` after `NĂM NAY`, only when years are asked.
- `THỜI VẬN` holds one line per year (`Năm 2026 (năm nay): lưu niên ở cung X; Tứ Hóa năm: ...; đại hạn ở cung Y (2019–2028); với chuyện tình duyên: <hits or "Tứ Hóa năm không vào cung nào của chủ đề">`), then the "when" lines as before. The yearly fact moved here from `LÁ SỐ`.
- `TƯ LIỆU` starts with the year snippets, each prefixed with its year and hit (`Năm 2028, Tham Lang Hóa Lộc vào cung Phu Thê: ...`), within the existing 12 snippets / 3,500 chars.
- Rule 8: answer exactly what the question names (topic, years, the thing asked), no generic filler or restating the whole chart; with `NĂM ĐƯỢC HỎI`, at most one general sentence first, then one short paragraph (one or two sentences) per year opening with its label as written, tying that year's THỜI VẬN data and snippets to the topic; no year missing, none added. Rule 1 (only TƯ LIỆU, LÁ SỐ, THỜI VẬN) is unchanged; the length guidance per kind is unchanged.

## 4. Check
`AnswerFilter.check(answer, limits, askedYears)`: after the existing rules, rule `years` rejects an answer that does not contain every asked year as a number. The asked years are read back from the prompt's `NĂM ĐƯỢC HỎI` line (`PromptBuilder.askedYears`), so a retried (stored) prompt is checked the same way without a schema change. A reject is retried once (the existing two-attempt loop), then the first question falls back to the extractive answer (`reason=filter:years`); a follow-up keeps its old path. `NĂM ĐƯỢC HỎI` is a leak literal.

## 5. Extractive answer
With asked years: lead-in naming the topic and the years, the topic palace's header with at most one snippet (the one general sentence), then one paragraph per year (`Năm 2026 (năm nay): lưu niên ở cung X, đại hạn ở cung Y (...). Với chuyện tình duyên, <hits>.` plus the hit snippets); the đại hạn is said again only when it changes. Background palaces (Mệnh) come last and only when one of their snippets still fits. The year paragraphs are never cut; if they do not fit bare, the đại hạn goes first. Without asked years the template is unchanged.

## 6. Fake provider
`FakeLlmProvider` (local stack, CI e2e) answers one sentence per year line, so year questions pass rule `years` there too.

## Tests
`TimingIntentTest` (two years, counts, ranges, cap, "năm tới" inside a count), `QaContextBuilderTest` golden cases (one year, two years, a range across a decade change, no year), `PromptBuilderTest` (asked line, per-year THỜI VẬN, rule 8, read-back), `AnswerFilterTest` (rule `years`), `ExtractiveAnswerTest` (per-year paragraphs, never cut), `QaServiceTest` (one daily call per year, at most 3, none without a year; generic answer → retry → per-year extractive; a year-by-year answer passes), `FakeLlmProviderTest`.

## Not in scope
Month-level questions ("tháng sau"); per-year Tứ Hóa effects on palaces that are not the topic's; web changes (the answer is plain paragraphs).
