# Feature: Desktop app – choose the installation at every start

- **Phase:** 19 – Design and usability, item 9
- **Status:** Implemented (2026-12-01); done

## Goal
- **Today:** the desktop app opens the installation used last; to change it, the user uses the menu "Switch installation" (Cmd/Ctrl+Shift+O), which shows the start page.
- **Afterwards:** at every start the app shows the start page, where the user chooses a server installation or the installation on this computer. The last one used is preselected, so one press of Enter opens it. Switching from the menu stays.

## Users and roles
Users of the desktop app (staff); no permissions.

## Flow
1. **Start:**
   - The start page lists the installations: servers and "On this computer".
   - The last one used comes first and has the focus; Enter or a click opens it.
2. **Option "Open this installation directly next time"** (Q-A1):
   - When checked, the app skips the start page at the next start, as it does today.
   - It is unchecked by default.
   - The menu "Switch installation" always leads back to the start page, where the option can be unchecked.
3. **Switching from the menu:** unchanged (Cmd/Ctrl+Shift+O, which already stops a running local installation); the menu item is renamed "Choose installation…".

## Edge cases and error cases
- **One installation only:** the start page is still shown, unless the option is checked, because the user may want to add a second one.
- **First start:** unchanged (the start page offers to add a server or set up this computer).

## Data
- **Desktop settings** (`settings.json`): a new field `openDirectly` (boolean, default false). `lastId` stays.

## Acceptance criteria
- [ ] Without the option the start page appears at every start, with the last installation first and focused.
- [ ] With the option the last installation opens directly.
- [ ] Desktop unit tests (settings, start decision) and E2E (`desktop/e2e`): start page at start, Enter opens the last one, the option.

## User documentation
- **Help:** "Installation and operation › The desktop app" and "Desktop app on this computer" (both languages), with the screenshot of the start page (`desktop` `help:screenshots`).
- **What's new:** "Desktop app: choose at start".

## Not included
- Two installations open at the same time in two windows.

## Open questions
Q-A1, see `phase-19.md`.

## Implementation plan
- **Desktop:**
  - `main.ts` `start()` decides by `openDirectly`;
  - `static/start.html`/`start.js`: order, focus, the checkbox (preload API `pm:set-open-directly`);
  - menu label;
  - texts in `i18n.ts`.
- **Tests:** Vitest for the settings store and the start decision; Playwright Electron E2E.

## Implementation notes (2026-12-01)
- **Option wording:** one option for the app, "Open the last installation directly at start" (`openDirectly` in `settings.json`), shown below the list when there is at least one installation; the plan's per-installation wording is the same in effect because only the last one opens.
- **Start decision** in `startInstallation()` and the order in `startList()` (`installations.ts`, unit tests); the last installation's **Open** button gets the focus, so Enter opens it.
- **E2E:** `desktop.spec.ts` (start page at the next start, Enter, the option), `certificates.spec.ts` and `local.spec.ts` set the option before their restarts. The text expectation "No OpenTenancy installation answers" in `desktop.spec.ts` was still the one from before the rename (requirement 103) and is fixed here.
