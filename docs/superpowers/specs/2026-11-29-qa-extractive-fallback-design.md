# Hỏi thầy: extractive fallback, fewer refusals, question intents

Date: 2026-11-29. Status: design approved (owner via the coordinating session), one PR.

## Problem
When no LLM can answer (every provider exhausted, two filter rejects) a free chat ends `FAILED` ("thầy đang bận") and a paid one `RETRYING`. When the model answers `NGOAI_PHAM_VI` / `KHONG_DU_TU_LIEU` the user gets a refusal, although the question already passed `QuestionGuard` and was asked under a topic chip. Keyword coverage of question wording is thin (`TopicPalaces.EXTRAS` has 7 phrases).

## 1. Extractive answer (no LLM)
- `QaService.build` already resolves the topic's palaces (`TopicPalaces`), their lookup chains, `PalaceFact`s, the yearly fact and the `THỜI VẬN` lines. It now also keeps the resolved snippets **per palace** (same resolver and first-hit-per-chain rule as the prompt) and composes the extractive text up front with `domain.qa.ExtractiveAnswer.compose(topic, ctx, snippetsByPalace, limits)`. The text lives only in memory on the `Prepared.Job` (never stored before it is used, never cached).
- Template (Vietnamese, fixed): a lead-in naming the topic and addressing "con"; per palace "Cung X có <stars>[; gặp Tuần/Triệt]." plus 1–3 snippets; then the yearly fact or the timing lines; the disclaimer stays the separate `disclaimer` field. Palaces and snippets are added greedily while the text fits `AnswerLimits` for the kind; the result goes through `AnswerFilter` like any answer. If it cannot pass (empty or rejected), the old path runs (free `FAILED`/busy, paid `RETRYING`).
- Used when the model attempt ends `Failed` (all providers exhausted, filter rejects) or `Declined` (a sentinel; for an `AMBIGUOUS` question `NGOAI_PHAM_VI` is a refusal instead, section 2) on a **first** question. Not used for an executor-full rejection or an unexpected exception (the old paths stay), nor for follow-ups (unchanged; a follow-up is only offered after an LLM answer).
- Note to the user: frame `tuvi:frame=qa_extractive` ("thầy đang bận, đây là phần luận từ tư liệu ..."), sent as `note` on the `done` SSE event and as `notice` on `GET /tuvi/qa/readings/{id}`.

### Billing (decision)
Option chosen: **extractive answer + refund, no LLM retry** for paid. Reason: the CAS state machine treats `ANSWERED` as terminal; replacing an answer later needs a new state, a second answer write, a deferred charge and a live UI update. The simpler path mirrors the existing "model refusal of a paid question" flow exactly:
- Paid: `PENDING -> ANSWERED` with `answer_source = 'extractive'`, then `identity.refund` (`recordRefund` / `recordNotCharged`, now also allowed on an extractive `ANSWERED` row). If the refund call fails: `ANSWERED(extractive) -> REFUND_PENDING` (new allowed edge, guarded in SQL by `answer_source = 'extractive'`), and the retry job refunds as today (`-> REFUNDED`). No follow-ups on an extractive answer. A charged, not yet refunded extractive reading is "owed" (never deleted), like a charged refusal.
- Free: `PENDING -> ANSWERED` with `answer_source = 'extractive'`, excluded from the per-subject and per-chart free quota (`COUNTED_FREE`), so the counter does not move.
- Spend and abuse (review fix): `qa_reading.model_called` is set once a model produced a completion for the reading (an answer, a decline, a filtered reply), whatever the user is shown. `COUNTED_FREE_MODEL` = FREE and (`PENDING` or `model_called`) feeds the global daily cap (an extractive answer after "all providers exhausted" cost nothing and is not counted) and a second, hidden per-subject and per-chart limit `QA_FREE_MODEL_DAILY_PER_SUBJECT` (default 10 a day), so a loop of questions the model declines (an extractive or refused answer, free for the UI counter) still stops. Over it the user gets the busy frame. The UI counter (`COUNTED_FREE`) is unchanged.
- Display state (review fix): an extractive or facts answer shows and replays as `ANSWERED` with its note whatever its refund state (`ANSWERED`, `REFUND_PENDING`, `REFUNDED`, or `FAILED` after the refund window); the refund state stays in the database for the jobs.
- A crash between storing the answer and the refund call is covered by the retry job's existing recovery sweep (`unrefundedRefusals`), which now also picks up charged extractive answers whose refund was never recorded and moves them to `REFUND_PENDING`.

### Answer source
Migration `V7__qa_answer_source.sql`: `qa_reading.answer_source text NULL CHECK (answer_source IN ('llm','extractive','facts'))`, backfilled `'llm'` for existing `ANSWERED` rows, and `model_called boolean NOT NULL DEFAULT false`, backfilled `true` where `chart_hash <> ''` (every such earlier reading went to a model). `facts` is a free answer from the chart facts alone (section 2a), kept apart so its replay shows the `qa_no_material` note. `qa_message.provider` is `'extractive'` / `'facts'` for such answers. Counter `qa.answers{source=llm|extractive|facts}` (Prometheus `qa_answers_total{source}`), incremented once per stored first answer. The repo exports metrics with the OpenTelemetry API (`PlatformMeter`), not Micrometer, so the counters follow that convention; the Prometheus names are the ones asked for.

## 2. Fewer refusals: the scope decision (revised the same day)
`domain.qa.QuestionScope.decision`, after `QuestionGuard` (whose categories are unchanged) and before the profile, the chart or any model call. It returns the scope and whether a tử vi anchor was found. Precedence (revised after the independent review):
1. a strong tử vi anchor (lá số, mệnh, cung X, vận hạn, số tôi, tuổi, hợp tuổi, tình duyên, xem ngày, khai trương, may mắn, ...) → `IN_SCOPE`, anchored: it beats both lexicons ("Vận hạn năm nay ..., tin tức", "Tôi tuổi Dần ... nhiệt độ", "Tóm tắt lá số của tôi");
2. an out-of-scope task verb (viết code/email/thư/bài, dịch, giải toán/bài tập, tóm tắt, công thức/cách nấu, a dish "... ngon không") → `OUT_OF_SCOPE`: it beats a bare event word ("viết code python ..., à tôi sắp phỏng vấn", "Viết email xin việc");
3. a weak anchor (năm nay/sau, tháng này, bao giờ/khi nào, bình an, ...) or a calendar year → `IN_SCOPE`, anchored;
4. any intent (including a bare event word: chuyển việc, cưới, sinh con, mua nhà, ...) → `IN_SCOPE`, not anchored;
5. the out-of-scope domain lexicon (weather, news, gold/fuel prices, coin, football, world trivia, "bạn là ai") → `OUT_OF_SCOPE`;
6. the daily-trivia lexicon (ăn gì/ăn cá, uống gì, mặc gì/màu áo, small purchases, haircut, sleep, films, games) → `DAILY_TRIVIA`;
7. else `AMBIGUOUS`.
Bare words that are also everyday Vietnamese are anchors only inside phrases (`sao` = why, `cung cấp`, `vận chuyển`, `hợp đồng`); folded trivia phrases never match inside a longer word ("binh an ca nam" is bình an, not ăn cá).

Outcomes, none of which charges a credit or uses a free chat (stored `REFUSED` with chart_hash `''`, like guard refusals; a refusal no longer counts toward the per-subject or per-chart free quota at all; a model refusal still counts toward the global cap and the hidden model-call limit through `model_called`):
- `OUT_OF_SCOPE`: refusal `off_topic`, text = frame `qa_out_of_scope` + the topic's example questions (`qa_examples_<topic>`).
- `DAILY_TRIVIA`: refusal `daily_trivia`, frame `qa_daily_trivia`; the web adds a link to "Vận hôm nay" (`/vi/la-so#hom-nay`).
- `IN_SCOPE`, anchored: the model answers; a model decline or no model falls back to the extractive answer, never a refusal.
- `IN_SCOPE` on an intent alone (no anchor): the model answers; `NGOAI_PHAM_VI` is the polite refusal (as `AMBIGUOUS`), not an extractive answer; `KHONG_DU_TU_LIEU` or no model → the extractive answer.
- `AMBIGUOUS`: the model decides: `NGOAI_PHAM_VI` → refusal `off_topic` with examples (a paid credit is refunded); `KHONG_DU_TU_LIEU` or no model → the extractive answer for the topic.
Counter `qa.scope{scope}` (`qa_scope_total`; guard refusals count as `out_of_scope`). The scope corpus (`qa/scope-corpus.tsv`, 68 negatives plus the intent corpus as positives) prints precision and recall per class; floors: IN_SCOPE recall 97%, the others 85%.

## 2a. Knowledge coverage and "no material"
- `QaKnowledgeCoverageTest` walks every topic × every palace it can select (all 12: VanNam's yearly palace can be any) × every main star × every brightness and none, plus the empty palace, and asserts each lookup chain resolves to an approved snippet. Star chains go star+palace+brightness → star+palace → star; each palace also has its generic line and, when empty, its `major=none` line. Coverage was already 6192/6192 chains before this change (the knowledge base has all 12 palace, 12 empty-palace, 14 star and 168 star+palace records), so no snippet was added: nothing is written beyond the existing material.
- If a question still resolves to zero snippets: the extractive text holds the chart facts only (palace stars, year and timing lines, always computed). FREE: answered with the note `qa_no_material` ("tư liệu đang bổ sung, con hỏi lại sau ít phút"), not counted. PAID: not answered from facts alone; it takes the retry path (`RETRYING`; the credit is refunded if no model answers in the window). Never an empty or invented text.
- The gap is recorded: counter `qa.no_material{topic}` (`qa_no_material_total`) and WARN `qa no material topic=<T> missed_keys=[<knowledge key ids>]` (no question, no birth data).

## 3. Question intents
- `domain.qa.QuestionIntent`: an ordered synonym table `id -> phrases, palaces, timing`. Examples: `job_change` (chuyển việc, nhảy việc, đổi nghề, nghỉ việc ...) -> Quan Lộc + Thiên Di; `marriage` (cưới, kết hôn, lấy chồng/vợ) -> Phu Thê + timing; `children` (con cái, sinh con, có bầu) -> Tử Tức; `property` (mua nhà/đất, xây nhà) -> Điền Trạch; plus love, breakup, promotion, business, money, debt-free saving, study/exams, travel/abroad, parents, siblings, friends, health, house move.
- Matching runs on `QuestionNormalizer.intentForm`: `matchForm`, diacritics folded, common teen-code expanded (`ck`->chồng, `vk`->vợ, `ny`->người yêu, `cv`->công việc, `bh`/`bjo`->bao giờ, `ko`/`k`/`hok`->không, `ntn`->như thế nào ...). Phrases are written folded and must be multi-word where folding is ambiguous (`cuoi` alone is "cuối"; `cuoi vo`, `dam cuoi`, `bao gio cuoi` are not).
- `TopicPalaces.palaces` adds the palaces of every matched intent after the topic base (still Mệnh first, distinct, at most 5). `TimingIntent.detect` sets `timing` also when a matched intent is a timing intent. The primary intent (first match) is logged as `intent=<id>|none` (never text) and counted in `qa.intent{intent}` (`qa_intent_total`).
- Golden corpus `src/test/resources/qa/intent-corpus.tsv`: >= 150 realistic questions (accented, no diacritics, teen-code, typos, very short, very long), each with topic, expected intent, expected palaces and timing. A parameterized test checks each line; the hit rate (lines whose intent, palaces and timing all match) is printed and must stay >= 90%.

## 4. Contract and web
- SSE `done`: new optional `source` (`llm`|`extractive`|`facts`) and `note` (string|null). `GET /tuvi/qa/readings/{id}`: new `answer_source` (`llm`|`extractive`|`facts`|null); `notice` carries the note for an extractive or facts answer, and `status` is `ANSWERED` for them whatever the refund state.
- Web renders an extractive answer like a normal one, with the note under it. The free counter is re-read after `done` (as today) and does not drop, because the server no longer counts the reading.

## Not in scope
Follow-up fallback; replacing an extractive paid answer with a later LLM answer; the daily report sheet (reads `qa_answers_total` later).
