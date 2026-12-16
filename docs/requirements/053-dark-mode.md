# Feature: Dark mode

- **Phase:** 8 – Usability and quality, item 2 (added on 2026-11-25)
- **Status:** Done

## Goal
The application is always light (`color-scheme: light`). Many users work with a dark system setting or in the evening; afterwards the application offers a dark mode for staff and portal users, following the system setting by default and switchable by hand.

## Users and roles
All users (staff and portal); no permissions.

## Flow (main scenario)
1. By default the application follows the system setting of the device (light or dark).
2. The user menu (staff) and the portal menu have **Appearance** with three choices: **System**, **Light**, **Dark**; the choice applies immediately without reload.
3. The choice is remembered in the browser (like the language), so a phone can be dark and the office computer light.
4. The login page (Keycloak) stays as it is.

## Edge cases and error cases
- Elements that must stay light: the signature pad (black signature on white, as on paper), PDF previews and help screenshots (taken in light mode).
- Colors with a fixed meaning (task badge, status chips, warnings) have readable contrast in both modes (WCAG AA, 4.5:1 for text).
- Printing (help chapters, pages) always uses the light theme.
- Browser storage unavailable (private mode): the choice works for the session and falls back to "System" next time.

## Data
None on the server; browser storage key `pm.theme` (`system` | `light` | `dark`).

## Implementation plan
- `styles.scss`: `color-scheme: light dark` by default; classes `theme-light` / `theme-dark` on `<html>` set `color-scheme: light` / `dark` (Material 3 `mat.theme` uses `light-dark()` tokens, so all components follow); print media forces light.
- `core/theme/theme.service.ts`: signal with the choice, storage with try/catch, applies the class; menu entries in the staff toolbar and the portal menu; i18n `theme.*`.
- Review of own styles: remaining fixed colors (`app.scss`, signature pad) and any component that uses fixed colors; the signature pad keeps a white background with dark stroke.
- **Tests:** Vitest for the service (default system, storage, fallback without storage, class on `<html>`); E2E: switching to dark sets the dark surface color and survives a reload; contrast of the task badge in both modes (requirement 042 test now meaningful in dark mode).

## Implementation notes
- `color-scheme` moved from `body` to `html` (`light dark`, or fixed by the classes `theme-light` / `theme-dark`); the Material 3 tokens use `light-dark()`, so all components, menus and dialogs follow. `main.ts` applies the stored choice before the application starts (no light flash).
- The appearance button sits next to the language button in the staff toolbar and in the portal toolbar (icon shows the current choice).
- Pages were checked in dark mode (overview, lists, lease and property pages, help, settings, documents); only the task badge and the signature pad had fixed colors, both intended.

## Acceptance criteria
- [x] Without a choice the application follows the system setting.
- [x] Users can choose System, Light or Dark in the user menu and in the portal; the choice is kept in the browser.
- [x] All pages are readable in dark mode; signature pad and printouts stay light.

## User documentation
Getting started: "Appearance (light and dark mode)" `{#appearance}`; portal chapters: one sentence each; "What's new" entry. Screenshots stay light.

## Not included
Own color themes or brand colors per organization; dark PDFs; a dark Keycloak login page.

## Open questions
None (decision 151).
