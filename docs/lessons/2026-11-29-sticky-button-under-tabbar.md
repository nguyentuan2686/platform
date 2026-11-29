# The sticky "Hiện hết" button sat under the fixed tab bar

- Date: 2026-11-29
- Tags: test | design

## Symptom
PR #78 (home FAQ, SEO copy) failed `web / e2e` twice in a row: `reading.spec.ts` "dialogue reaches the seal after Hiện
hết" timed out because `nav.tabbar` intercepted the click on `button.show-all`.

## Root cause
`.show-all` is `position: sticky; bottom: 12px`, but the fixed `.tabbar` covers the bottom ~64px of every page (the
body has matching `padding-bottom`). Whenever the reading is taller than the viewport, the stuck button is hidden
under the tab bar, for users as well as for Playwright. Earlier runs passed only because of where the page happened
to be scrolled; #78 changed the layout enough to expose it.

## Fix
`bottom: calc(64px + 12px + env(safe-area-inset-bottom))`, the same clearance the body padding uses.

## How to catch earlier
Any sticky/fixed element near the bottom must clear `.tabbar`; a shared CSS variable for the tab bar height would make
the dependency explicit.

## Escalation
none (first occurrence)
