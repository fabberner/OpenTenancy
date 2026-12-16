# Feature: Website that shows the features well

- **Phase:** 18 – Identity and publication, item 4
- **Status:** Approved (2026-11-30); done

## Goal
- **Today:**
  - the screenshots on the website are small and cannot be enlarged;
  - they follow the theme of the machine that made them, so some are dark;
  - the demo data are thin (few properties, short names, empty areas), so pages look bare.
- **Afterwards:**
  - a click on a screenshot opens it large;
  - all screenshots are light; dark mode is shown as a feature of its own;
  - the demo data look like a real small landlord and a small management company, so every feature page shows something meaningful.

## Users and roles
- **Visitors of the website:** look at the screenshots.
- **Users of the help:** see the same demo data in the help screenshots.

## Flow
1. **Large view:**
   - a click or Enter on a screenshot opens it in a dialog over the page (native `<dialog>`, no library, no external request);
   - arrows (and swipe on phones) go to the previous and next screenshot of the page; Esc or a click on the picture or outside it closes it (decision 574);
   - the caption is the screenshot's alt text; the image is loaded in full size only when opened.
2. **Light screenshots:**
   - the website and help screenshot runs force the light theme (`colorScheme: 'light'` and the app's theme setting);
   - a new feature "Light and dark mode" on the website shows one page in both themes side by side (and in the help chapter on the interface).
3. **Demo data (Q-W2):** the existing demo data (profile `dev`) are extended:
   - organization A: about 6 properties of different kinds (multi-family houses, a WEG, a commercial unit, a single-family house), 25 units, realistic leases with history (rent increases, a tenant change, a vacancy), payments over 18 months including a few late ones and a dunning case, a finished utility statement, tickets in all states, letters, documents, a few contact notes;
   - photos of the properties (Q-W1): a few CC0 photos without people or readable house numbers, listed with source in `NOTICE`;
   - names fictitious and varied (no real persons, no celebrities);
   - organization B stays small (tenant isolation tests).

## Edge cases and error cases
- **E2E tests that rely on counts or names of the demo data:** adapted in the same pull request; new data are added, existing records stay where tests use them.
- **Dates:** demo data relative to "today" where pages show current months (open items, due dates), so the screenshots do not look old.
- **Size:** CC0 photos are compressed (WebP, under 200 KB each).

## Data
Only demo data (changesets with context `dev`, ADR-021); no schema change.

## Implementation plan
- Website: a `Lightbox` component (Astro, a small script) on feature and screenshot pages; keyboard and focus handling; tests in the website test suite (open, next, close).
- Screenshot scripts (`help:screenshots`, `website:screenshots`): light theme forced; one extra dark screenshot for the new feature.
- Demo data: new `dev` changesets (no edits of applied ones), a demo photo folder, `NOTICE` entries.
- Feature list `website/src/features.ts` (both languages) with the dark mode feature.
- All help and website screenshots regenerated.

## Acceptance criteria
- [ ] Every screenshot on the website opens large by click or keyboard and closes with Esc; next and previous work.
- [ ] All screenshots on the website and in the help are light, except the deliberate dark example.
- [ ] Every main page of the help shows meaningful data (no empty list where the chapter explains the list).
- [ ] The E2E tests are green with the new demo data.

## User documentation
- Help: all screenshots new; the interface chapter shows light and dark mode.
- "What's new": none for demo data; the website changes (`website/`).

## Not included
- Videos or animated tours on the website.
- Demo data in the production profile (they stay `dev` only).

## Open questions
Q-W1, Q-W2, Q-W3, see `phase-18.md`.

## Implementation notes (2026-12-01)
- **Large view:** every screenshot is a button that opens a native `<dialog>` (`website/src/components/Lightbox.astro`, one per page); arrows, Home/End and a swipe move between the screenshots of the page, Esc, the close button or a click on the picture or outside it close it (decision 574: a click on the zoomed picture zooms out again), the focus returns to the screenshot. The logic is in `src/lib/lightbox.mjs` with `node --test` tests; the site check fails when a screenshot has no button of the large view. Checked in Chromium at phone width (open, next, Esc, focus, no horizontal scroll). On the home page the caption links to the feature area, the picture opens the large view. ADR-038 amended (one small script).
- **Light screenshots:** the website shows light screenshots only; `website:screenshots` takes the dashboard also in dark mode for the new feature area "Light and dark" (both side by side), the other dark pictures are gone. The help screenshots force the light theme (`colorScheme: 'light'`); the help chapter "Getting started" shows the dashboard in dark mode in the section on the appearance.
- **Demo data:**
  - cover pictures of five properties: CC0 photos from Wikimedia Commons (license checked per file through the API, credits in `NOTICE`), cropped so that no house number, licence plate or shop name can be read, under 200 KB each (JPEG; the backend stores pictures as JPEG anyway). They live in the document storage, so a dev-only component `DemoPictures` uploads them once at start (not a changeset); integration test;
  - changeset `0109-dev-seed-showcase`: both offices of the commercial building and the parking space TG 02 are let (fictitious companies and a person) with rent and the payments since the accounting start; the description of the Lindenhof is German. **Deviation:** fewer new leases than planned – WE 03 stays vacant because the reports and E2E tests use it as the vacant flat; the existing demo data already had 8 properties, 21 units and history, so the plan's "about 6 properties, 25 units" was met without more.
- **E2E:** the full suite on a fresh database fails in 8 tests both on `main` and on this branch (date-dependent tests on the 1st of a month: charges, dunning, payments, statement run; mail tests against `bootTestRun`; the backup status needs its status file) – no new failure.
