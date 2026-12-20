# React 19 resets a state-bound `<select>` after a `<form action>`

- Date: 2026-12-20
- Tags: test | design

## Symptom
Relatives PR3, Task 9. The "Thêm người thân" form kept its relation in React state and bound the
`<select name="relation">` to it. With a plain `<form action>`, a submit the server refused (no
consent ticked) put the select back on its first-render option, while React state still held the
chosen relation, so the next submit could send the wrong one. The same class of bug hit /vi/mua on
2026-11-26 (lesson `2026-11-26-next-action-layer-state-and-form-reset`), there with controlled radios.

## Root cause
React 19 resets a `<form action={fn}>` after the action runs: every field goes back to its
`defaultValue` (for a select, the option that was selected on first render). A controlled `value`
does not win against this reset, because React does not re-render the select when its state did not
change. The DOM shows the reset value and the next FormData sends it. Vitest that only reads React
state, or only submits once, does not see it.

## Fix
- `RelativeForm` dispatches from `onSubmit` (`preventDefault`, then `startTransition(() => action(new
  FormData(form)))`), so no reset happens with JavaScript on; `action` stays on the form for no-JS.
  Its test submits a refused form and then reads every field, the select included.
- The ask page's "Hỏi cho" select (Task 11) lives in a form that never has an `action`: the buttons
  call the stream directly and `onSubmit` only prevents the default. Its test asks, then reads the
  select (`QaAsk.test.tsx`, "the select keeps the relative after asking"), and the e2e asks about a
  relative and checks the select still names them.

## How to catch earlier
Every `<form action>` with a state-bound `<select>`, radio or checkbox needs a test that submits
(ideally a refused submit) and then reads that field from the DOM, plus an e2e step that does the
same in a real browser.

## Escalation
rule (second occurrence): the React 19 rule in CLAUDE.md "Testing" now names state-bound selects,
radios and checkboxes and the `onSubmit` + `startTransition` remedy.
