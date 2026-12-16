# Feature: One page header on every page

- **Phase:** 40 – One page structure, item 1
- **Status:** Approved 2026-12-09 (decisions 561–563; review proposals B1, C6, C7, C8); done

## Goal
Title, help, status and actions are in the same place on every page, list or detail, on every screen size.

## Users and roles
All staff, tenants and owners.

## Flow (main scenario)
1. **Page header (decision 561):** every routed page uses `pm-page-header`; list pages without a parent have no back line. Actions are declared as a list (`PageAction`: label, icon, kind main/normal/destructive, handler or link, visibility); the header shows the main action filled, up to two more as text buttons and everything else in "More" (`more_vert`). Archive and Delete are always in "More". On phones: the main action and "More".
2. **Pages that move:** all list pages (107 own title rows), the inspection plan (main action in its own row), payments (main action in the filter row), the ticket (filled button in a second row, "History" below it), the request (decision buttons only at the bottom – the page gets its header, the decision stays at the form), settings, reports, calendar.
3. **View switch (decision 562):** `pm-view-switch` (icon and text, icon only on phones) at the right end of the filter row: properties (table/tiles), tickets and tasks (list/board), calendar (month/week).
4. **Data cards (decision 563):** `pm-info-card` for all data cards: title in the card, facts in the shared grid (requirement 189), actions in one row below. Property, unit, lease, contact, ticket, request, loan, service contract and the portal pages use it.

## Edge cases and error cases
- **Actions that depend on rights or state** are hidden, never shown disabled without reason; "More" disappears when it would be empty.
- **Long titles:** wrap to two lines; actions stay right (below on phones).

## Data
None.

## Acceptance criteria
- [ ] Unit test over all routes: every page renders `pm-page-header` (exceptions: login, public pages, help).
- [ ] At most one filled button in every page header (E2E walk, requirement 197).
- [ ] Property on a phone: the first screen shows title, main action, "More" and the first card.

## User documentation
- **Help:** "Getting started › How pages are built" (the "More" menu, the view switch); every chapter whose instructions name the place of an action ("on the right of the title", "below the list") is checked; screenshots of all pages.
- **What's new:** "Every page built the same way".

## Not included
- Navigation and filters (requirement 193).

## Open questions
None.

## Implementation plan
- `core/layout/page-header.ts`: `actions` input, overflow logic, phone layout; `core/layout/view-switch.ts`; `pm-info-card` extended.
- Move module by module (one commit each); the E2E tests that click header buttons by test id keep their ids (inside "More" the menu item gets the same test id).

## Implementation notes (2026-12-09)
- **Page header:**
  - 32 list pages with a title row of their own and 12 with a standalone title moved to `pm-page-header`.
  - Also moved: dashboard (greeting in the info line), bulk run, metering services, loans; the settings pages for templates and process templates got a way back instead of their own back links.
  - A unit test over all routes checks it; exceptions with reasons: public pages, sign-in, help, the full-screen walk-through of site inspections, the frame of the settings (requirement 193). The portal pages follow with requirement 195.
- **Main action in the header:** inspection plan ("Plan inspection", from the list into the header; in a property it is a "+" text button of the section) and payments ("Import bank statement", from the filter row).
- **"More":**
  - property: circular, archive/restore, delete;
  - lease, contact, owner statement: delete;
  - ticket: order letter, plan appointment, offer appointments;
  - listing: copy link, stop, ad text, withdraw.
  The owner statement keeps one filled action ("Finalize", after it "Letters"); "Calculate" is a text button.
- **Deviation from decision 561 (asked for no list of actions):**
  - Actions stay projected into the header. Every page declares its "More" menu itself (an icon button `page-more` with `mat-menu`), because menu items projected into a menu of another component do not belong to that menu (keyboard and closing).
  - On phones the header shows its (at most three) actions below the title; text actions other than the main action show only their icon, and their text stays the accessible name. Title, main action and "More" fit the first screen this way; a very long main action may wrap the row.
- **View switch:** `core/list/view-switch.ts` (`pm-view-switch`) at the right end of the filter row: properties (table/tiles), tickets and tasks (list/board, before next to the main action), calendar (month/week).
- **Data cards:** the ticket shows its data in a card; the first card of a property has its title ("Master data", as on the unit); card actions stay on one line each and wrap as whole buttons.
- **Tests:**
  - E2E helper `moreAction(page, testId)` for actions in "More";
  - the unit test of the site inspection waited too briefly for the local copy (flaky under load).
