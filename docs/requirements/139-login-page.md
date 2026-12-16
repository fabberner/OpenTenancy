# Feature: Login page with a picture of houses

- **Phase:** 22 – One interface and global search, item 9
- **Status:** Approved (2026-12-02, phase 22); done

## Goal
The login page shows at once what the application is about: a drawn row of houses behind the login card, in the colours of the app.

## Users and roles
Everyone who logs in (staff and portal users).

## Flow (main scenario)
1. **Illustration (decision 372):** an SVG drawing of a street with houses of different heights, windows and trees, flat in the colours of the default scheme (blue), its own variant for dark mode; it fills the lower part of the page behind the card; the card stays the focus.
2. **Phones:** the drawing shrinks to a strip at the bottom; it never covers fields or buttons.
3. Made by us (no stock picture, no licence question), stored in `docs/brand/login-background.svg`, copied into the login theme by `scripts/brand-assets.mjs`.

## Edge cases and error cases
- **Reduced motion / high contrast (forced colours):** the drawing is hidden in forced-colours mode; it never moves.
- **Self-hosted installations:** the same theme; no external request.

## Data
None.

## Acceptance criteria
- [ ] Login page shows the drawing in light and dark (screenshots in the self-hosting test and the help).
- [ ] Contrast of the card's text unchanged; axe green on the login page.
- [ ] No external resources (the existing check of the theme).

## User documentation
- **Help:** "Getting started › Sign in" screenshot.
- **What's new:** "A new login page".
- **Website:** screenshot of the login if shown.

## Not included
- A picture per organization.

## Open questions
None.

## Implementation plan
- Draw the SVG (≤ 20 KB), light and dark variant; `propertymanager.css`: background layers, media queries; brand script copies it.

## Implementation notes (2026-12-03)
- **Drawing:** `docs/brand/login-houses.svg` and `login-houses-dark.svg` (8 KB each, the same row of houses; the dark one at night with lit windows), generated once from a fixed seed and copied into the login theme by `scripts/brand-assets.mjs`.
- **Theme:** `propertymanager.css` sets the drawing as the bottom layer of the page background (300 px high, 150 px on phones), with room below the card; no picture in forced-colours mode.
- **Checked:** screenshots of light and dark on desktop and phone; the axe check of the login page.
