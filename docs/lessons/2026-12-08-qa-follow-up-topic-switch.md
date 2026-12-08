# Q&A follow-up that switched topic failed with the daily-limit text

- Date: 2026-12-08
- Tags: design | test

## Symptom
Local test by the owner: on a Tình duyên reading, the follow-up "thế sức khỏe năm sau của tôi ra sao" ended in
"Hôm nay ta mỏi rồi, con để mai quay lại hỏi ta nhé". The log showed `qa follow-up failed ... error=filter:verdict`.
The web closed the thread (follow-up box gone), although the server had dropped the message and one follow-up was left.

## Root cause
- Follow-ups were always read under the reading's first topic. The prompt carried the love THỜI VẬN and
  "KẾT LUẬN NĂM 2027: bình – tình duyên", and the verdict rule wanted "bình". The model rightly answered about health,
  and the filter rejected it twice. The first question went through `AnsweredTopic`; the follow-up path did not.
- Every unanswered outcome was one `Busy` with the daily-limit frame, so a filter failure looked like the quota.
- The web restored the follow-up count for a refusal only, not for `busy`: the meta count (with the dropped question
  reserved) reached 0 and the box disappeared.

## Fix
- A follow-up goes through the same answered-topic logic, chained over the earlier follow-ups. The prompt, the timing
  and the verdict map the filter checks all come from that one topic.
- SSE `busy` carries `reason` (`limit` | `retry`). A failure says "hỏi lại" (frame `qa_retry`), never "mai quay lại".
- The web undoes the count on `busy` as it does on `refused`.

## How to catch earlier
Any path that builds a prompt must take its topic from the same function as the first question. Test a follow-up that
names another area as well as one that names none. For every user-facing failure text, ask whether it is true for
each code path that shows it.

## Escalation
none (first occurrence)
