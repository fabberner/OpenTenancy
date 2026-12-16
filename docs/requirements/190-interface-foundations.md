# Feature: Shared measures of the interface

- **Phase:** 39 – Fixes and foundations of the interface, item 2
- **Status:** Approved 2026-12-09 (decisions 552–556; review proposals F1, C10, A1); done

## Goal
The interface drifts apart because every page sets its own breakpoints, spacing, message durations, section titles, dialog widths and field forms. One set of shared measures ends that and is enforced by a linter.

## Users and roles
All users; developers.

## Flow (main scenario)
1. **Breakpoints (decision 554):** SCSS mixins `phone` (< 600 px), `tablet` (< 960 px) and `desktop`; the 12 breakpoints used today (359 to 1,500 px) are moved to them. The `BreakpointObserver` queries in TypeScript use the same constants (`core/layout/breakpoints.ts`).
2. **Spacing (decision 554):** CSS custom properties `--pm-space-1` … `--pm-space-6` (4, 8, 12, 16, 24, 32 px); `gap`, `margin` and `padding` in component styles use them.
3. **Messages (decision 555):** a `Notify` service (`core/notify.ts`) with `confirm(key)`, `error(key)` and `withAction(key, action)`; `SaveFeedback` uses it; the 30 components that open the snack bar themselves move to it.
4. **Section headers (decision 556):** `pm-section-header` (title, optional help link, actions on the right; wraps on phones) replaces the classes `.header`, `.section-header`, `.section-head`, `.head` and `.heading` in the pages.
5. **Dialogs (decision 553):** `openDialog(dialog, component, { size: 's' | 'm' | 'l', data })` with 28, 40 and 56 rem; all 96 `width:` settings move to a size. Phones keep full screen (requirement 118).
6. **Fields (decision 552):** the outlined appearance goes (organization settings, invitation, search page); the spacing rule for outlined fields goes with it, which fixes the hints that covered the next label (A1).
7. **Linter:** stylelint with `stylelint-config-standard-scss` checks `src/**/*.scss` and the inline styles of components; rules: media queries only through the mixins, no literal colours (only `--mat-sys-*`/`--pm-*`), no local `.warning`/`.error`. Runs in `npm run lint`.

## Edge cases and error cases
- **Print styles and `prefers-*` media queries** stay allowed.
- **Charts** keep their colour tokens (requirement 068).

## Data
None.

## Acceptance criteria
- [ ] `npm run lint` fails for a new `@media (max-width: 700px)` or a hex colour in a component (lint test fixture).
- [ ] No component opens `MatSnackBar` directly (unit test over the sources).
- [ ] No `MatDialog.open` with a `width` (unit test over the sources).
- [ ] Organization settings at 390 px: no hint overlaps a label (screenshot test).

## User documentation
- **Help:** screenshots of the organization settings and of dialogs whose width changed.
- **What's new:** with requirement 191 ("One look for messages, notices and empty sections").

## Not included
- New colours or fonts.

## Open questions
None.

## Implementation plan
- `src/styles/_breakpoints.scss`, `_spacing.scss` (forwarded by `styles.scss`), `core/layout/breakpoints.ts`.
- `core/notify.ts`, `core/dialog/open-dialog.ts`, `core/layout/section-header.ts` with unit tests.
- Mechanical move per module (one commit per module); stylelint config and the source tests last.
- ADR-062: one set of building blocks and measures, enforced by lint and tests.

## Implementation notes (2026-12-09)
- **Breakpoints:**
  - `src/styles/_breakpoints.scss` (`@use 'breakpoints' as bp` – include path `src/styles` in `angular.json`) with `bp.phone`, `bp.tablet`, `bp.from-tablet`, `bp.desktop`.
  - Layouts that depend on the room next to the menu use container queries on the main area (`container: main` on `.content` and `.portal-content`): `bp.content-below(…)` / `bp.content-from(…)`. This covers the template and letter-layout editors, help, inbox, document inbox, calendar and portal report. Their former window widths (700–1,500 px) were turned into the same content widths.
  - TypeScript: `core/layout/breakpoints.ts`.
  - Two documented exceptions:
    - the tour places its popovers beside the element from 1,240 px – a placement, not a page layout;
    - the 360 px rule of the portal bottom bar goes with requirement 195.
- **Spacing:** `--pm-space-1` … `--pm-space-6` (`src/styles/_spacing.scss`). 948 declarations in 242 component styles use them; other values stay until a page is changed.
- **Messages:** `core/notify.ts` (`confirm` 4 s, `error` 8 s, `withAction` 10 s). `SaveFeedback` and 31 components use it. Messages that list names (e.g. recipients without email) count as warnings. The error with a request reference gets a "Close" button so it stays until noted.
- **Section headers:** `pm-section-header` (`core/layout/section-header.ts`; the layout is global in `styles.scss` because it arranges the projected children); 60 title rows moved, their local rules removed.
- **Dialogs:** `core/dialog/dialog-size.ts`, 81 dialogs moved; the global dialog limit is 56 rem. Exceptions (not form dialogs): history side panel, full-screen search, picture viewers, tour offer.
- **Fields:** all filled; the spacing rule for outlined fields is gone.
- **Deviation from decision 554:** instead of stylelint, `core/interface-rules.spec.ts` checks the rules in inline styles and SCSS (stylelint cannot read component styles in template strings without another parser). It checks:
  - media queries only through the mixins;
  - colours only from tokens (exceptions with reasons: paper previews, avatar, photo markers, badge, and three status colours that requirement 191 turns into tones);
  - no `MatSnackBar` outside `Notify`;
  - dialog widths only through `dialogSize`;
  - no outlined fields;
  - section titles only with `pm-section-header`.
- **Budget:** the warning limit for one component's styles rises from 4 to 5 kB (error limit 8 kB unchanged): the spacing tokens are longer than the pixel values they replace, and the shell styles (`app.scss`) passed 4 kB with them.
