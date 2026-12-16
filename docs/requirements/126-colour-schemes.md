# Feature: Colour schemes per organization

- **Phase:** 21 – Usability, history and operation, item 6
- **Status:** Approved (2026-12-01, phase 21); done

## Goal
An administrator chooses the colours of the application for the organization from six tested schemes, e.g. to match the management's letterhead. Light and dark mode stay each user's choice.

## Users and roles
- **Choose:** administrators (settings › organization).
- **See:** everyone of the organization, in the staff area and the portal.

## Flow (main scenario)
1. **Settings › Organization › Appearance:** six schemes as cards with a small preview (toolbar, button, chip, link) in light and dark; the current one is marked. Selecting one applies it at once for the administrator and, after saving, for everyone at their next page load.
2. **Schemes (Q-21.4):** blue (today's OpenTenancy blue, default), green, teal, violet, burgundy, graphite. Each comes from one seed colour through Material's palette generator (as decision 326 did for the blue), with the matching high-contrast overrides.
3. **Portal:** tenants and owners see the organization's scheme.
4. **Before login and on the website** the OpenTenancy blue stays (the login page belongs to Keycloak; the brand stays recognisable).

## Edge cases and error cases
- **Contrast:** every scheme is checked with axe on the main pages in light and dark; the money colours (item 2) and status chips are part of each scheme.
- **Letters and PDFs:** unchanged; their colours come from the letter layout (requirement on letter layouts).
- **Desktop app and mobile apps:** they show the installation's pages, so the scheme applies.
- **Install icon / theme colour:** the web app manifest and `theme-color` keep the blue (icons are shared by all organizations of an installation).

## Data
- `organization.colour_scheme varchar(20) not null default 'BLUE'` with a check constraint (Liquibase).
- `GET /api/v1/me` returns the scheme; the settings endpoint changes it (`Permissions.ORGANIZATION_WRITE`).

## Acceptance criteria
- [ ] Six schemes selectable; the choice applies to staff area and portal of that organization only (tenant isolation test).
- [ ] axe passes for all six schemes in light and dark on overview, a list, a detail page and a dialog (E2E matrix, nightly).
- [ ] Without a choice, the blue applies; switching back works.

## User documentation
- **Help:** "Organization settings" – new section "Appearance" with a screenshot of the scheme cards.
- **What's new:** "Your colours".
- **Website:** feature list entry.

## Not included
- A free colour picker, own logos in the toolbar (the organization logo of letters stays in letters), per-user schemes.

## Open questions
Q-21.4, see `phase-21.md`.

## Implementation notes (2026-12-01)
- **Data:** changeset 0114 – `organization.colour_scheme` (`BLUE` by default, check constraint over the six schemes).
- **API:** `colourScheme` in the organization response and update request (`null` keeps it), in `/me` and the portal `/me`, so staff and portal apply it at the start.
- **UI:** palettes in `src/themes/<scheme>/_theme-colors.scss`, generated from one seed each; `styles.scss` emits only the colour tokens per class `html.scheme-<name>` (blue needs no class), with the high-contrast variant under `prefers-contrast: more`. `applyScheme` in `core/theme/theme.ts`, set from the session; the settings page has the "Appearance" radio group with swatches and applies the scheme at once after saving.
- **Deviation:** the stop point was dropped (decision 367): the preview of the six schemes was published privately with the implementation, changes come as fixes. The logo keeps the OpenTenancy blue.
- **Tests:** `OrganizationIntegrationTest` (default, change, invalid value), unit tests of `applyScheme` and the settings page, E2E (scheme saved and seen in the portal), axe-core over the five new schemes × light and dark on three pages.

## Implementation plan
- `_theme-colors.scss` becomes `themes/*.scss`: six generated palettes (`ng generate @angular/material:theme-color` per seed), compiled into classes `.scheme-blue` … on `<html>`; CSS size checked (only colour tokens per class).
- `core/theme/theme.ts` sets the class from `/me`; the settings page gets the "Appearance" card.
- Artifact page with the six schemes before coding (stop point in `phase-21.md`).
