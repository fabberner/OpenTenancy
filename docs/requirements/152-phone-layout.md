# Feature: Phone layout of all main pages

- **Phase:** 25, item 4
- **Status:** Done (2026-12-03, phase 25)

## Goal
The application is usable on a phone in portrait: every main page and dialog of the staff app and the portals fits 390 px, the search is reachable.

## Users and roles
All users on phones.

## Flow (main scenario)
1. **Search (decision 402):** on phones a magnifier button in the header opens the search dialog (full screen); the field itself stays for wider screens. Same in the portals.
2. **Review:** a Playwright script visits every main page and the main dialogs at 390×844 (staff, tenant portal, owner portal) and reports horizontal overflow, clipped buttons and texts and targets smaller than 40 px; each finding is fixed (tables as cards or scroll inside their container, toolbars wrap, dialogs full screen).
3. **Tests:** the review becomes an E2E test (`@mobile`) that fails on horizontal overflow.

## Edge cases and error cases
- Wide tables (accounting, statements) scroll inside their card instead of the page.

## Data
None.

## Acceptance criteria
- [ ] No page overflows horizontally at 390 px (E2E `@mobile` over the route list).
- [ ] The search opens from the magnifier on a phone (E2E).

## User documentation
- **Help:** "Phone and tablet" and "Portal on phone and tablet" (search magnifier, mobile screenshots updated).
- **What's new:** "Better on phones".

## Not included
- A separate phone app design.

## Implementation plan
1. Magnifier button in both headers.
2. Overflow script → list of findings → fixes per page.
3. E2E test over all routes.

## Implementation notes
- **Search:** the magnifier existed since phase 22 but was not recognised as the search; on phones the header shows a short field "Search" in place of the logo and the portal title (replaced by a magnifier again on 2026-12-07, decision 507).
- **Review:** `e2e/phone-overflow.spec.ts` (`@mobile`) opens 48 staff pages, 13 portal pages and 7 dialogs at 390 × 844 and fails on anything wider than the screen. Material's paged tab bars and inactive tab bodies are excluded; only containers that scroll count as containing.
- **Findings and fixes:**
  - Every non-card table could widen the whole page: absolutely positioned parts of the cells (hidden labels, ripples) escaped the table's own scrolling. The phone tables are positioned now (`styles.scss`); this showed on the bills page as a page that moved sideways into empty space.
  - Three plain tables (tax overview, house money account, its portal view) scroll inside `.pm-scroll-x`.
  - The header shrank to the search field (fixed in item 2).
- **Not changed:** the action buttons of detail pages wrap to two lines on phones; all stay reachable.
- **Screenshots:** all help and website screenshots renewed (header height from item 2, search field).

## Change 2026-12-07 (decision 507)
- **Search on phones:** the short field "Search" left too little room for the portal title ("Mieterporta…"). On the user's request the phone header shows a magnifier at the right again (accessible name and tooltip "Search"); it opens the full-screen search as before. The logo and the portal title are visible on phones again; the staff app shows the logo without the name.
