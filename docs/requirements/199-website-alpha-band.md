# Feature: Alpha band on the website

- **Status:** Approved (2026-12-12); done

## Goal
- **Today:** the product website gives no sign that OpenTenancy is still being tested.
- **Afterwards (decision 573):** every page of the website shows a striped yellow band "Alpha-Version" / "Alpha version" across the top right corner, until the first stable release.

## Behaviour
- The band sits in the corner directly below the header and moves with the sticky header, so it stays visible while scrolling and never covers the navigation, the language switch or the phone menu.
- It is not a link and lets clicks through to the page below it.
- Smaller on phones (up to 720 px wide); not printed.
- Switched on by `ALPHA` in `website/src/i18n.ts`; with the first stable release `ALPHA` and the check below are removed.

## Tests
- `scripts/check-site.mjs` (part of `npm run build`) reports every page without the band.
