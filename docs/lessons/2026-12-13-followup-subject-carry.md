# Q&A follow-up that only pointed back lost the thread's subject

- Date: 2026-12-13
- Tags: design | test

## Symptom
On prod, a founder question (open a company next year: favourable, will it make money) got a good answer. The
follow-up asked whether "đây" is a solid base and whether "con đường này" grows well "càng về sau". The answer was a
generic, employee-style career reading ("được trọng dụng"). It paraphrased two Mệnh and Quan Lộc passages and said
"trung niên và về già", which nothing in the prompt grounded.

## Root cause
- Palaces and passages were selected from the follow-up text alone. Only the topic and the years carried over from
  earlier turns, never the sub-intent. The follow-up named no intent, so Tài Bạch and the business subject were
  dropped.
- No prompt rule said what "đây / này / con đường này" refer to. Rule 5 (vague question means a generic topic
  reading) and rule 12 (no earlier idea again, "kể cả bằng lời khác") pushed away from the subject.
- "về sau / lâu dài / về già" was not a time scope. A follow-up with inherited years never got the whole-life
  line, and a non-"when" intent never got the đại hạn lines.
- Nothing framed a business question as self-employment, and the Quan Lộc passages are written for an employee.

## Fix
- `ThreadSubject`: a follow-up with no palace intent of its own (and not a plain question about the asker's
  nature) selects evidence from itself plus the latest earlier question that had one. The prompt gets a
  `MẠCH HỎI:` line with that already-cleaned question.
- Rule 12 (follow-ups): "đây / này / việc này / con đường này" mean what was asked before, and the first sentence
  names it. The no-repeat rule now covers sentences and advice only; naming the subject again is allowed. History
  header: "luận ... về đúng việc con đang hỏi".
- `TimingIntent.longRange`: a long-range follow-up gets the whole-life line and the đại hạn lines, even when it
  inherits years.
- `LÀM CHỦ:` line for founder wording (own or carried): Quan Lộc means one's own business, Tài Bạch cash flow and
  capital, Nô Bộc partners and staff, and the risks are stated. No employee wording.
- Filter: both new headers are leak markers. New rule `lifestage`: "trung niên / về già / tuổi già" needs a
  whole-life line or the same words in the material. PROMPT_VERSION 14.

## How to catch earlier
Test a follow-up that only points back ("việc này về lâu dài thế nào") as well as one that names its own
subject. Assert that the assembled prompt still has the thread's palaces and evidence. Do not stop at its history
block.

## Escalation
rule. This is the third follow-up context lesson (2026-12-07 history turns, 2026-12-08 topic switch, now the
subject), so a rule was added to CLAUDE.md "Testing". An owner-run eval against the real free provider
(`QA_EVAL_CAPTURE_DIR`, lesson 2026-12-07) is still due before merge.
