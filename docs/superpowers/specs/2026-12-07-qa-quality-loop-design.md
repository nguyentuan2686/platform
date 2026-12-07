# Hỏi thầy quality loop: review page, feedback, eval set (design)

Date: 2026-12-07. Owner approval: Tuấn, 2026-12-07 ("ok làm cả hai đi, và bạn hỏi nó luôn và đánh giá, dislike
thì sửa luôn").

## Why
Answer quality is the product. Today nobody sees what real users ask or how good the answers are, and every prompt or
knowledge change is judged by eye on one chart, which already caused regressions (#103 vs the F2.2b snapshots). The
loop: real questions and dislikes show what is weak, an eval set turns each weakness into a check, and every change
must raise the eval score without lowering any passing case before it ships.

## Goals
1. A feedback button (👍/👎, optional short reason) under every answer on /vi/hoi and the history page.
2. An admin-only review page `/vi/quan-tri/hoi-dap` listing recent Q&A: time, kind (FREE/PAID), chosen and effective
   topic, intent, answer source (llm / extractive / facts / refusal + reason), question, answer, feedback. Filter by
   source, refusal, 👎. Never shows birth data, names, account or guest ids, chart hash.
3. An offline eval harness `tools/qa-eval`: ~150 Vietnamese questions over 5 fixed sample charts (not real users),
   rule checks + an LLM judge, an HTML/Markdown report with a total score and per-case diffs against the last run.
4. A weekly digest of 👎 answers (Markdown in `.superpowers/qa-review/`, owner-facing, Vietnamese).

## Non-goals
- Fine-tuning a model. "Training" means prompt, lexicon, scoring and knowledge changes, measured by the eval set.
- Question text in Loki/app logs (still forbidden: logs are broadly readable and exported to R2).
- Showing other users' birth data or decrypting it outside the existing Q&A flow.

## Privacy
- Q&A text is already stored AES-GCM-encrypted in `qa_message` (free readings kept 90 days, `QA_FREE_RETENTION`). The
  review page decrypts in reading-tuvi behind the internal admin token; the web route is admin-only (existing
  `/vi/quan-tri` gate) and `noindex`.
- Text shown on the review page goes through `PiiScrubber` (phones, emails, long digit runs masked).
- Feedback table: `qa_feedback(message_id, rating, reason_code, created_at)`; no free text from the user.
- Privacy policy (`/vi/chinh-sach-rieng-tu`) gains one paragraph: questions and answers are kept encrypted (free up to
  90 days, paid with the account), may be read by the operator to improve answers, never with birth data or name.
- docs/system updated (new admin endpoint, table, route).

## Eval harness
- Inputs: `tools/qa-eval/charts.json` (5 synthetic charts covering love/career/money/health patterns),
  `tools/qa-eval/questions.vi.jsonl` (`id, topic_chip, question, expect: {topic, verdict_required, years[],
  must_mention[], must_not[], refusal}`), grouped: per topic, year/when, vague, off-topic, teen-code/no diacritics,
  follow-ups, chip/question mismatch.
- Runs against a local reading-tuvi (docker compose subset) with a real provider key used only for eval
  (`tools/qa-eval/.env`, gitignored; never the prod key), FREE kind with the free caps raised for the run.
- Scoring per answer (0–100): rules (effective topic right, verdict word present when required, mentions a chart fact,
  no repeated sentence, no star/palace absent from the chart, length band, no banned words) + LLM judge rubric
  (answers the question asked, concrete, consistent with the given verdict, tone). Report: totals, per group, worst
  20, and regressions vs the previous run (`tools/qa-eval/runs/`, gitignored except the latest summary).
- Gate for prompt/knowledge PRs: no case that passed before may fail; total must not drop.

## Fix loop (what a 👎 or a failing case leads to)
Wrong topic → `QuestionIntent`; wrong refusal → `QuestionScope`; vague/no verdict → prompt; wrong tử vi fact →
chart/scoring; missing material → draft knowledge for owner approval; dry extractive fallback → provider fallback or
rewrite of the passage; tone/repetition → prompt and dedup. Each fixed case is added to the eval set.

## Order
1. (in flight) Hỏi thầy flow fixes: unlocked topics, effective topic from the question, free follow-ups.
2. Eval set + harness, baseline run, report to the owner.
3. Prompt/lexicon fixes driven by the baseline; re-run until the score rises with no regressions.
4. Feedback button + review page + privacy text (one PR, local preview first).
