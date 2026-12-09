# A call-to-action hidden by ad blockers

- Date: 2026-12-09
- Tags: design

## Symptom
On prod /vi/tu-vi-2027 the button "Lập lá số miễn phí để xem năm 2027 của riêng con" was in the HTML, but the owner
could not see it. His Chrome runs uBlock with EasyList.

## Root cause
The button sat in `<p class="house-ad">`. EasyList's cosmetic filters hide elements by class names such as `.house-ad`,
`*-ad`, `*-banner` and `.sponsor`. `saved-banner` and `pass-banner` were at risk the same way.

## Fix
- Renamed the classes: `house-ad` to `inline-cta`, `saved-banner` to `saved-note`, `pass-banner` to `pass-note`.
- Added a hard check, `src/cssClassPolicy.test.ts`. It fails when a CSS selector or a `className` value in src has an
  ad, ads, advert, banner, sponsor or promo token (split on `-` and `_`).

## How to catch earlier
Never name a class after what an element is for commercially. Name it after its role in the layout.

## Escalation
check (`services/web/src/cssClassPolicy.test.ts`)
