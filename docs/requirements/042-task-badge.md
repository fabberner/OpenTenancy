# Feature: Readable task badge

- **Phase:** 8 – Usability and quality, item 1
- **Status:** Done

## Goal
The red badge with the number of due tasks in the navigation is hard to read: it uses the Material 3 color pair `error`/`on-error`, which in dark mode is light red with a dark red number – it looks like a black number on red. The number must be easy to read in both modes.

## Users and roles
All staff users (the badge shows their own due tasks).

## Flow (main scenario)
1. The navigation shows "Tasks" with a badge of the number of open, due tasks.
2. The badge is a red pill with a white, bold number in light and dark mode; above 99 it shows "99+".

## Edge cases and error cases
- No due tasks: no badge (as today).
- High contrast: the contrast of number and background is at least 4.5:1 (WCAG AA) in both modes.
- Screen readers: the badge has a label "3 due tasks" (not only the number).

## Data
None.

## Implementation plan
- `app.scss`: `.badge` gets own tokens `--pm-badge-bg` (#B3261E, contrast 6.5:1 to white) and `--pm-badge-fg` (#FFFFFF) for both color schemes instead of `--mat-sys-error`/`--mat-sys-on-error`; font weight 600; "99+" in the template; `aria-label` via Transloco (`tasks.badgeLabel`).
- Check other uses of `.badge` (portal navigation) and use the same tokens.
- **Tests:** Vitest for "99+" and the label; Playwright: computed colors of the badge in light and dark mode (`page.emulateMedia({ colorScheme: 'dark' })`) – contrast ratio computed in the test ≥ 4.5.

## Implementation notes
- The cause was not only the color pair: as list item meta (`matListItemMeta`) the number took the grey trailing text color of the Material list, which overrides a simple `.badge` rule. The badge rule is now more specific than the list's rule; red #B3261E with a white, bold number in both modes.
- No help screenshot shows the badge (the demo administrator has no due tasks), so no screenshot changed.

## Acceptance criteria
- [x] In light and dark mode the badge shows a white number on red with contrast ≥ 4.5:1.
- [x] More than 99 due tasks show "99+"; screen readers announce the number of due tasks.

## User documentation
"What's new" entry; the tasks chapter screenshot of the navigation is regenerated (both languages).

## Not included
Other color changes of the theme.

## Open questions
None.
