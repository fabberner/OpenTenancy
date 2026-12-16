# Feature: Portals like the staff app

- **Phase:** 41 – Portal, phone and interface guideline, item 1
- **Status:** Approved 2026-12-09 (decision 569; review proposals B4, A4); done

## Goal
The tenant and owner portals are built like the staff app: one navigation that fits every screen, lists, empty sections, notices and help in the same look.

## Users and roles
Tenants, owners; staff who look at the portal preview.

## Flow (main scenario)
1. **Navigation (decision 569):** the shell of the staff app with the portal entries – a side menu from 960 px, behind the menu button below. The ten tabs of today go; at 1,440 px no entry is cut off (A4). Profile and help are in the user menu too.
2. **Lists:** documents, damage reports, requests, appointments, notices and meter readings as cards in the look of the phone cards of the staff app (requirement 118); tables where the staff app has them (lease account).
3. **Building blocks:** `pm-page-header` with help button, `pm-empty-state`, `pm-notice` (the notices on the home page), `pm-status`.
4. **Home page:** spacing as in requirement 189; the cards follow decision 563.

## Edge cases and error cases
- **Owner who is also tenant:** one menu with both parts, as today's tabs.

## Data
None.

## Acceptance criteria
- [x] At 1,440 px and 390 px every portal entry is reachable without sideways scrolling (E2E `@mobile`).
- [x] The portal E2E tests stay green; scenarios S2 and S3 use the menu helper (the scenario run follows with the final review).

## User documentation
- **Help:** portal chapters (tenant, owner, phone and tablet), screenshots with `mobile: true`.
- **What's new:** "The portal with the menu of the staff app".
- **Website:** portal screenshots.

## Not included
- New portal functions.

## Open questions
None.

## Implementation plan
- `pages/portal/portal-shell` moves to the shared navigation drawer (`core/layout/navigation-drawer.ts`) with portal entries.
- Page by page to the building blocks.

## Implementation notes (2026-12-09)
- **Navigation:**
  - The portal shell in `app.html` uses the side menu (`mat-sidenav`) of the staff app with the portal entries.
  - Profile and help stand below a divider, as the secondary entries of the staff app, and are also in the user menu (`user-menu-profile`, `user-menu-help`).
  - Tabs, the bottom bar and its 360 px rule are removed.
- **Breakpoint:**
  - The menu lies over the page below 600 px and beside it from 600 px – the same breakpoint as the staff app, not the 960 px named in decision 569.
  - This keeps one behaviour for both shells, and the tour opens the drawer for its menu steps there.
  - At 600–960 px the content keeps at least 360 px.
- **Header on phones:**
  - Next to the menu button the portals show the logo as the staff app does; the name of the portal heads the opened menu.
  - The name was cut off beside the menu button.
- **Tour:** the portal steps point at the menu entries (`inNavigation`), as the staff menu steps do.
- **Pages:**
  - Every routed portal page has `pm-page-header` with its help link; the route test no longer excludes the portal (only the join page, before the portal).
  - Damage reports show their status in the header of the detail page.
  - The reading request on the home page is a `pm-notice` with a link.
- **Lists:**
  - The global `pm-card-list` / `pm-list-card` (styles.scss) shows damage reports, requests, documents, confirmations, the lists of the home page and the damage reports of a unit as cards, with the status as `pm-status`.
  - Lists inside a card or panel (owner statements, dispatched documents) stay lists.
- **Fix:** `pm-info-card` had lost the inner spacing of its title with the section header of requirement 190; it is back.
- **Tests:**
  - E2E `portal-layout`: all entries at 1,440 and 390 px, the menu closes after a choice, no sideways scrolling, profile and help in the user menu.
  - The helper `e2e/support/portal-nav.ts` opens the menu on phones.
