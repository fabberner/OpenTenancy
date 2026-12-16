# Feature: Light and dark mode in the user menu

- **Phase:** 19 – Design and usability, item 4
- **Status:** Implemented (2026-12-01); done

## Goal
- **Today:** the toolbar has its own button for the appearance (system, light, dark) next to the language and the user menu, both for staff and in the portal.
- **Afterwards:** the appearance is chosen in the user menu at the top right, under the user's name and picture. The toolbar is quieter.

## Users and roles
All users, staff and portal; no permissions.

## Flow
1. **The user menu** (name, picture of item 5) contains:
   - **"Appearance"** with the three choices "System", "Light" and "Dark" as radio items (`menuitemradio`, the current one checked);
   - "Profile picture" (item 5);
   - "Change password", where offered today;
   - "Log out".
2. **The logout button** next to the menu stays (Q-U1).
3. **Saving:** the choice is kept as today, in the browser (`core/theme/theme.ts`).
4. **The language** stays a visible button in the toolbar, because it must also work for someone who cannot read the current language (Q-U1).

## Edge cases and error cases
- **Portal:** same menu, same place.
- **Desktop app:** unchanged, the app shows the web page.
- **Login page:** has no user menu; it follows the system setting (Keycloak theme, as today).

## Data
None.

## Acceptance criteria
- [ ] The theme button is gone from the toolbar; the user menu offers "Appearance" with three choices, the current one marked.
- [ ] Keyboard: the menu items are reachable and announced as radio items.
- [ ] The choice survives a reload.
- [ ] E2E: the existing theme test (`theme-menu`) adapted for staff and the portal.

## User documentation
- **Help:** "Getting started › Appearance" (both languages) with the new way and screenshot.
- **What's new:** together with item 1.

## Not included
- Saving the appearance in the user account on the server (it stays per browser).

## Open questions
Q-U1, see `phase-19.md`.

## Implementation plan
- **Template:** `app.html` (staff toolbar and portal toolbar): remove the theme button, add a menu section with radio items in `userMenu`, reusing `ThemeService.choices`.
- **Tests:** unit test of the menu (choices, checked state); E2E adapted.

## Implementation notes (2026-12-01)
- The toolbar button and its menu are gone; the user menu (staff and portal) starts with **Profile picture**, then the group **Appearance** with three `menuitemradio` items (`aria-checked`, a check mark), then tour, about and password.
- E2E `theme.spec.ts` checks the radio items in the menu; the help screenshot of the dark overview opens the user menu instead of the button. Help: "Getting started" (toolbar, appearance) and the portal chapters (both languages); "What's new" in the entry "New look".
