# Feature: Common page building blocks

- **Phase:** 22 – One interface and global search, item 3
- **Status:** Approved (2026-12-02, phase 22); done

## Goal
Every detail and list page is built from the same pieces, so actions, titles, cards and links are always in the same place and look the same – in the staff app and in the portals.

## Users and roles
All staff and portal users.

## Flow (main scenario)
1. **Page header (`pm-page-header`):** one component for all pages:
   - line 1: the way back – a breadcrumb where there is a hierarchy (property › building › unit), otherwise "← <parent page>" with its name (never "Back");
   - line 2: picture (optional), title, status chips, help button; the page actions on the right (at most one filled main action, the others as text buttons, more than three in a "More" menu; on phones all in the menu except the main action);
   - line 3: change info and history link (requirement 131).
   Today there are three placements of actions (right of the title, below the title, mixed); all pages move to this one.
2. **Info card (`pm-info-card`):** title inside the card in one style (title medium, 500), label column of one width per page (the widest label, max. 220 px) so values line up across cards; values that link to records use the record link style.
3. **Record links:** one style for links to other records (primary colour, no underline, underline on hover and focus); breadcrumbs and record links look alike. Plain text links in help texts stay underlined.
4. **Buttons:** at most one filled main action per page; "Add …" in a section is always a text button with "+"; destructive actions only in the header or in row menus.
5. **Empty states (`pm-empty-state`):** icon, one sentence and – if the user may – the button that fills the section ("No sales recorded." + "Record sale").
6. **Full width and tiles:** overview pages use the full width: cards are laid out in a grid of columns of at least 360 px (`auto-fill`), so wide screens show two or three cards side by side; the notes card takes one column like the others instead of the full width. Tables keep the full width.

## Edge cases and error cases
- **Long titles:** wrap to two lines, actions stay right (on phones below).
- **Pages without parent** (dashboard, lists): no back line.

## Data
None.

## Acceptance criteria
- [ ] All detail pages (property, building, unit, lease, contact, ticket, request, statement run, owner statement, loan, community, process) use `pm-page-header`; a unit test lists the pages and fails for a detail route without it.
- [ ] Cards on a page share the label width (screenshot test on contact and lease).
- [ ] At 1,600 px the property and unit overviews show cards in three columns; at 1,000 px in two; on phones in one.
- [ ] Every section that can be empty shows `pm-empty-state`; the axe checks stay green.

## User documentation
- **Help:** "Getting started › How pages are built" (new section: header, way back, actions, cards), screenshots of all detail pages that change (`npm run help:screenshots`).
- **What's new:** "A tidier layout on all pages".

## Not included
- New functions on the pages; the portal navigation (item 5).

## Open questions
None.

## Implementation plan
- `core/layout/page-header.ts`, `info-card.ts`, `empty-state.ts` with unit tests and a Storybook-like demo page in the E2E app (`/dev/building-blocks`, only in dev builds) for screenshots.
- Global styles: `.record-link`, card grid `.tiles`.
- Move the pages over one module at a time (commits per module), then the portal pages.
- Unit test that walks the routes for `pm-page-header` (detail routes listed in a table in the test).

## Implementation notes (2026-12-02)
- **Components:** `core/layout/page-header.ts` (`Crumb[]`: one entry → "← parent", several → breadcrumb; slots `pageHeaderPicture`, title, `pageHeaderActions`, `pageHeaderInfo`), `empty-state.ts`, `info-card.ts`.
- **Pages:** 16 detail pages use the page header (property, unit with breadcrumb, lease, contact, ticket, request, statement run, owner statement, loan, community, community statement, meeting, budget, unit account, process, sale); a unit test fails when one of them loses it.
- **Global styles:** `.facts` with one label width (13 rem, 9 rem on phones), record links (primary, underline on hover; help texts excluded), `.tiles` (columns of at least 360 px), card titles in title-medium 500.
- **Overviews:** property, unit, contact and lease show their cards and the notes card in `.tiles`; tables stay full width.
- **Empty states:** sales (with the text button "+ Record sale"), processes, contracts, occupants, reading requests, house rules, loans, pictures, communication, external shares, leases of a sale.
- **Deviation:** no "More" menu for more than three actions; on phones the actions move below the title instead (*superseded by decision 561: a "More" menu holds the actions beyond three; on phones only the main action and "More" are shown*). Existing cards keep `mat-card` and get the common look through the global styles; `pm-info-card` is used by the portal pages (item 5).
- **E2E:** full Chromium run against `bootTestRun --spring.profiles.active=dev`: 170 passed; the 8 failures are the known environment failures (backup status, letters and users mail, charges, dunning), two order-dependent tests that pass alone (page tours, portal registration) and the condominium budget tests, which fail on `main` too.
