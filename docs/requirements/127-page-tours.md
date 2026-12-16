# Feature: Page tours

- **Phase:** 21 – Usability, history and operation, item 7
- **Status:** Approved (2026-12-01, phase 21); done

## Goal
Besides the general tour, each main page can explain itself in a few steps, when the user asks for it.

## Users and roles
All staff; portal users keep their portal tour. Steps for functions the user may not use are left out.

## Flow (main scenario)
1. **Start:** the page's help button ("?") becomes a small menu: "Help for this page" and "Tour of this page". The help page lists all page tours.
2. **Tours (3–5 steps each):**
   - **Property:** groups and sub-tabs (item 3), notes card, "Letter to all tenants", history button;
   - **Lease:** account and payments, rent adjustment, documents and letters;
   - **Accounting:** payments and bank import, open items, bills, dunning;
   - **Utility statement:** settlement period, costs and keys, check and send;
   - **Tickets:** list and board, order a contractor, bills of a ticket;
   - **Letters:** write, templates, serial letters, emails;
   - **Settings:** tabs, users and roles, organization, appearance (item 6).
3. **Nothing pops up on its own;** the first-login offer of the general tour stays as it is.
4. **"Start tour" leaves the user menu** (item 1); the help page keeps it.

## Edge cases and error cases
- **Missing element** (no data, e.g. no leases yet): the step is skipped, as in the general tour.
- **Phone layout:** the tours work there too (steps point into the menu where needed).

## Data
None (tour steps are frontend data; nothing is stored).

## Acceptance criteria
- [ ] Seven page tours, started from the page's help menu and from the help page.
- [ ] Steps without their element are skipped; steps beyond the user's permissions are left out (tested with a READONLY user).
- [ ] Texts in both languages; E2E runs every tour to the end.

## User documentation
- **Help:** "Getting started › Tour" – page tours; each chapter of the seven pages links its tour.
- **What's new:** "Tours for the main pages".

## Not included
- Tours for every page; videos.

## Open questions
None.

## Implementation notes (2026-12-01)
- **Data:** `PAGE_TOURS` and `pageTourSteps` in `core/tour/tour-steps.ts` (three to five steps per page, texts under `tour.pages.<tour>.<step>`); `isPageOfTour` and `pageTourEntry` (the list and its first data row for detail pages).
- **Service:** `TourService.startPage(name)`: opens the page when started elsewhere (repeats the row click while the list renders its rows again), leaves out steps whose element is not shown, switches the tab of a step (`?tab=`) and passes over a step its tab does not show; a page tour never changes the tour state of the user.
- **UI:** `pm-help-link` with `tour="…"` is a menu "Help for this page" / "Tour of this page" on the seven pages; "Tours of the pages" in the help lists all seven.
- **Deviation:** the statement tour points to the last tab (the statements) instead of "Finalize", so it also has its steps on finalized runs; the letters tour explains writing and serial letters centred, because letters are written on contacts, leases and properties.
- **Tests:** unit tests of the tour data (step count, texts in both languages, pages, entry, tab steps) and the help menu; E2E runs all seven tours from the help page to the end, starts the property tour from its help menu, and checks that a READONLY user has no "Write letter" step.

## Implementation plan
- `core/tour/tour-steps.ts` gets named tours (`general`, `property`, …); `TourService.start(name)`.
- `pm-help-link` gains the menu; tour texts under `tour.pages.*` in `en.json`/`de.json`.
