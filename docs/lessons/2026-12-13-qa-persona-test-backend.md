# Q&A persona test: topic, evidence and refusal gaps in reading-tuvi

- Date: 2026-12-13
- Tags: design | test

## Symptom
A manual test with fake users (purchase, Q&A quality, limits) found these backend bugs:
- A question naming two areas, neither of them the chip, stayed on the chip. "Mua nhà" went to Tài lộc.
- Gia đạo always led with Phụ Mẫu, even for a house or a child.
- "Đánh bạc" and "sòng bạc" were answered and charged.
- A question about another person's chart, with their birth date, was answered from the asker's chart and charged.
- A health answer quoted a Mệnh personality passage.
- "Về lâu dài" in a first question had no đại hạn.
- "Kể thêm" only repeated the year line.
- A founder thread's career follow-up lost Tài Bạch and the business wording.
- The free counter ignored the per-chart limit.

## Root cause
- Each rule was written for the case that had come up before: one named area, the chip's own palaces, a follow-up
  that only points back. Nothing tested the neighbouring cases (two areas, a sub-intent under its own chip, a
  career follow-up inside a founder thread, a first question about the long run).
- The prompt passages came from every lookup chain, Mệnh's included, with the star's general text as the last
  fallback. Only the extractive answer left Mệnh out.
- `freeQuota` counted the subject only. `QaStore.freeLimits` enforced subject and chart, and a test encoded the
  wrong view as expected (`FreeQuota(3, 0, 3)` for a fresh guest on a used chart).
- The gambling lexicon listed the lottery and betting words but not the card-room words.

## Fix
See the commits on PR #149:
- `AnsweredTopic`: strongest named area. `TopicPalaces`: named palaces first.
- `QuestionGuard`: gambling words.
- `OtherPersonChart`: refusal `other_person`.
- `PassageRelevance`: no Mệnh or general star text unless the question is about the asker.
- `TimingLines`: next two đại hạn.
- `ThreadSubject`: founder carry and "kể thêm" depth.
- `verdict_sunghiep_*_lamchu` frames.
- Free quota per chart.
- Contract additions: `question_preview`, `refused`, `messages[].topic`.

## How to catch earlier
When a rule is added for one wording, add a test for its neighbours too: two areas, the chip itself, the follow-up
that names its own subject. A test that asserts a limit view must match what the enforcing code does (same inputs,
same keys).

## Escalation
none (first occurrence of these specific gaps; the follow-up rule in CLAUDE.md "Testing" already covers the
follow-up part)
