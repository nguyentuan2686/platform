# A deferred focus jump loses fast keystrokes (segmented date input)

- Date: 2026-12-02
- Tags: test | design

## Symptom
PR #90 (web v8): CI job `web / e2e` failed in `reading.spec.ts`, "typing 15081994 digit by digit jumps dd -> mm -> yyyy".
The month showed `04` instead of `08`. The same suite passed 63/63 three times on the dev machine.

Earlier in the same branch, `nav.spec.ts` lost the birth time on the dev machine. The caret was pulled back from Giờ to Năm.

## Root cause
`SegmentedInput` moved the caret to the next segment in a `requestAnimationFrame` callback, not at once.
Two things went wrong in the gap before the next frame:
- **Fast typing:** keys landed in the segment that was already full. Their digits spilled into the next segment and overwrote it: "0" and "8" were typed into a full Ngày, and so on.
- **Moving on quickly:** a visitor who had already moved to another field was pulled back.

The fast CI runner types faster than one frame; the slow dev machine did not.

## Fix
- The forward jump after a segment fills is synchronous (`focusAt`).
  - This exposed a second bug, which local e2e caught: the jump blurs the segment mid-keystroke.
  - The blur handler padded the render's stale value: "1" became "01" over the typed "15".
  - The pad now reads the field's live value and only pads when that value agrees with the render.
- The deferred jump that remains (backspace into the previous segment) moves the caret only while focus is still in the group.
- Unit tests in `BirthForm.test.tsx` stub `requestAnimationFrame` so no frame runs. One checks that focus is in Tháng right after "15". The other checks that a jump queued by the date does not steal focus from Giờ.

## How to catch earlier
- UI code that moves focus or state "on the next frame" or after a timeout races with user input.
- Unit-test such code with `requestAnimationFrame` stubbed to never run, and to run late, rather than relying on e2e timing.
- A local e2e pass on the slow dev machine does not prove there is no race.

## Escalation
none (first occurrence)
