# Feature: One order of tabs, segments and filters

- **Phase:** 40 – One page structure, item 2
- **Status:** Approved 2026-12-09 (decisions 564–566; review proposals B2, B3, C1); done

## Goal
Every page is read the same way from top to bottom, the title is always at the same height, accounting fits in one row of tabs, and lists are always filtered the same way.

## Users and roles
All staff.

## Flow (main scenario)
1. **Order (decision 564):** area tabs (requirement 187) – page header (requirement 192) – second level as segments (`pm-segments`, as on the lease since requirement 134) – filter row (`pm-list-toolbar`) – content.
   - **Documents:** tabs "All documents"/"Inbox" become segments below the header.
   - **Reports:** tabs above the filters, with icons.
   - **Settings:** the five groups are the area tabs; their pages (organization/metering, selection lists/cost types …) are segments; the small "Settings" title goes.
   - **Correspondence, tasks (open/done), DATEV, payments (to check/all/bank accounts), dunning (open items/drafts/sent/settings):** segments instead of a second, stretched tab row.
   - The label of a tab is the title of its page ("Users and roles" in both places).
2. **Accounting (decision 565):** four tabs – **Income** (payments, direct debits, open items and dunning, deposits), **Expenses** (bills, loans), **Statements** (utility, owner, owner reports), **Tax and export** (tax overview, DATEV) – with the pages as segments. The addresses stay; the test ids `to-…` stay on the segments.
3. **Filters (decision 566):** every list restriction is a filter chip of `pm-list-toolbar`: dashboard (property), calendar (property, mine/all), deposits (property, status), tax overview, contact documents (category), dunning (age as chip "Age"). The DATEV client becomes a field of the export form.

## Edge cases and error cases
- **Deep links** to every accounting and settings page keep working (E2E).
- **Phones:** tabs and segments scroll sideways inside their bar; filters wrap.

## Data
None.

## Acceptance criteria
- [ ] The page title has the same distance from the top on all list pages of an area (E2E walk, requirement 197).
- [ ] No page shows two tab rows (E2E walk).
- [ ] No filter outside `pm-list-toolbar` (source test with list of exceptions).

## User documentation
- **Help:** all accounting chapters (new path "Accounting › Income › Payments" etc.), settings chapters, "Getting started › The menu" and "Lists"; screenshots of all affected pages.
- **What's new:** "Accounting in four areas, filters everywhere the same".
- **Website:** screenshots.

## Not included
- New pages or functions.

## Open questions
None.

## Implementation plan
- `core/navigation.ts`: `AREAS` with segment groups; `core/layout/segments.ts`; `pm-area-tabs` renders groups.
- May be split by area: accounting; settings; communication/documents/reports; filters.

## Implementation notes (2026-12-09)
- **Accounting:** `pm-accounting-tabs` shows four areas (`accounting-group-income|expenses|statements|tax`), each linking to its first page, with the pages of the open area as segments below; the addresses and the `to-…` test ids stay. Pages a user may not open are left out, and so is an area without pages.
- **Segments:**
  - the global classes `pm-segments` / `pm-segment` (links or buttons);
  - second-level tab groups (payments, dunning, direct debits, tasks, correspondence, DATEV, rent adjustments, documents, cost types) keep `mat-tab-group` with its keyboard and panels but look like segments through the class `pm-segment-tabs`;
  - the settings show their second level as `pm-segments` links; the small "Settings" title is gone (every page has its help link);
  - the users page is called like its tab ("Users & access").
- **Reports:** the tabs (with icons) are above the title and the filters.
- **Filters:**
  - `pm-filter-chip` and `pm-toggle-chip` take a `FilterSource` (filter values and a setter); `signalFilter()` adapts plain signals, for pages without a list;
  - moved to chips: property of the dashboard; "Mine" and property of the calendar; property and status of deposits; category of a document section; age of open items (label "Age").
- **Deviations:**
  - In the settings the segments stay in the frame, above the title of the page (the pages are the frame's children).
  - The DATEV client stays a field: it is the client of all three tabs (export, clients, accounts), not a filter of a list.
  - Tabs inside content (template editors, owner statement shares, the community tabs) stay tabs.
- **Help:** every path through accounting names its area ("Accounting › Expenses › Bills"); the payments chapter describes the four areas.
