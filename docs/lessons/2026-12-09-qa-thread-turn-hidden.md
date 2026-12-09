# A streaming follow-up hid the previous one

- Date: 2026-12-09
- Tags: design | test

## Symptom
Owner on prod /vi/hoi: while the second follow-up streamed, the first follow-up's question and answer disappeared from
the thread ("khi đang hỏi câu thứ 3 thì câu thứ 2 nó mất").

## Root cause
`FollowUpBox` shows earlier follow-ups from a `turns` list and the current one from the stream `view`. A new submit
reset the view to the new question, but it only pushed the finished turn into `turns` after `await start(...)`, so
after the new stream had ended. Until then, the finished turn was in neither place.

## Fix
The finished turn joins `turns` before the next stream starts. A Vitest case holds the second stream open and checks
that both turns are visible in order, during the stream and after it.

## How to catch earlier
When one view is reused for the next item of a list, test the list during the next item, not only before and after it.
In particular, test any state change that runs after an `await` while the UI is already showing the next state.

## Escalation
none (first occurrence)
