# Follow-up history as bare chat turns made the model refuse every follow-up

- Date: 2026-12-07
- Tags: design

## Symptom
On prod (2026-12-06, 22:25-22:27) every follow-up of a paid tình duyên reading ("Ok thế bao giờ tôi gặp được chính
duyên") got the "nằm ngoài những gì lá số kể được" refusal, whose own suggestion was the same question. Logs:
`qa model declined ... seq=1 reason=OFF_TOPIC provider=gemini` four times; the first question was answered.

## Root cause
`PromptBuilder` sent earlier turns as separate user/assistant messages: the earlier user turn held only the bare
question (no chart, no material) and the earlier answer said the chart could not tell. gemini-3.5-flash-lite followed
that precedent. A reproduction with the real system prompt: as prod 5/5 `NGOAI_PHAM_VI`; the same question without
history 3/3 answered; history inlined as one block with a note "đừng vì lượt trước mà ..." 5/5 answered.

## Fix
Earlier turns are a `HỘI THOẠI TRƯỚC` block in the final user message, after the material and before the question,
with that note; PROMPT_VERSION 8.

## How to catch earlier
A prompt shape change (history, multi-turn) needs a run against the real free provider, not only the fake one:
the fake LLM never declines on context.

## Escalation
none (first occurrence)
