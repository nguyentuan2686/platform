# A submit button's name/value did not reach a server action in Chromium

- Date: 2026-12-10
- Tags: test

## Symptom
The admin Hỏi đáp review form had two submit buttons, `name="rating"` with `value="good"` / `value="bad"`. The Vitest
test that clicks "Tốt" passed in jsdom. The Playwright e2e test in Chromium showed "Chọn Tốt hoặc Kém." because the
server action got no `rating`. The same run also hit an `npm ci` ECONNRESET (a network flake, rerun) and a kubeconform
schema download EOF (a network flake, rerun).

## Root cause
The `<form action={serverAction}>` with `useActionState` built its FormData without the clicked button's name/value
in the production build in Chromium. jsdom includes the submitter, so the unit test could not show the difference.

## Fix
The buttons no longer carry the value. Each one writes its rating into a hidden `rating` input (by ref, synchronously
in `onClick`) before the form submits.

## How to catch earlier
Do not rely on a submitter's name/value in a React form action. Put the choice in a field (a hidden input, radios). Only
the e2e test in a real browser shows this, which is the CLAUDE.md e2e rule working as meant.

## Escalation
none (first occurrence)
