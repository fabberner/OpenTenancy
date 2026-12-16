# Interface guideline

How pages of the staff app and the portals are built.

- **Source:** the frontend review of December 2026, phases 39–41, decisions 552–571.
- **Living reference:** the page `/dev/building-blocks`, routed in development builds only (`ng serve`). It shows every building block below in light and dark mode.
- **Checks:** the rules marked ✔ are checked automatically; see [Checks](#checks).

## Page structure

Every page has the same order from top to bottom (decision 564):

1. **Area tabs.** The tabs of an area such as Accounting (`ot-area-tabs`): on the left, with an icon, never stretched.
2. **Page header.** `ot-page-header`, required on every routed page ✔:
   - way back (breadcrumb or "← parent"), title, help link and status chips on the left;
   - actions on the right.
3. **Second level** as segments (`nav.ot-segments` with `a.ot-segment`), or as `mat-tab-group.ot-segment-tabs` for the tabs of one page.
4. **Filter row.** `ot-list-toolbar` with `ot-filter-chip`s; the view switch at its right end.
5. **Content.**

**Never two rows of tabs** ✔. The label of a tab is the title of its page.

### Actions in the page header (decision 561)

- At most **one filled** main action ✔, at most **three** visible actions in all.
- Everything else goes into the page's own **"More" menu**:
  - an icon button with `data-testid="page-more"`, a tooltip and its own `mat-menu` (declared by the page, so the items belong to the menu);
  - **Archive** and **Delete** are always there.
- On phones the secondary text buttons show their icon only; their text stays the accessible name.

### Row actions (decision 567)

- A table row shows its most frequent action as an icon button with a tooltip.
- Everything else is in the "⋮" menu of the row; **Delete** and **Discard** are only there.

## Building blocks

| Need | Building block | Rule |
|---|---|---|
| Page title, way back, actions | `ot-page-header` (`core/layout/page-header.ts`) | Every routed page ✔ |
| Section title with its actions | `ot-section-header` | No hand-made title rows ✔ (decision 556) |
| A status (Active, Overdue …) | `ot-status [value] [hint]` or `[tone]` (`core/status`) | Five tones; the tone per value is defined in `status-tones.ts`, never per page (decision 557). `[hint]` explains the status from `<area>.statusHints` ✔ (decision 633) |
| A text that may be cut | `otTruncated` (`core/layout/truncated.ts`) | Shows the full text as tooltip only while it is cut (one line or a line clamp); a tap shows it on touch screens |
| A button disabled for a known reason | `disabledInteractive` + `[matTooltip]` with the reason | Not for busy/saving or an invalid form, whose fields explain it ✔ (requirement 221) |
| A user filter | `UserOptions` (`core/list/user-options.ts`) | "Me" first, "Unassigned" where it applies, deactivated users last; the URL keeps `me` / `none` / the ID |
| A notice on a page | `ot-notice tone="info\|success\|warning\|error"` | No hand-made notice paragraphs ✔; red only for errors that block an action (decision 558) |
| A section or list without content | `ot-empty-state [text]`; in tables `td.mat-cell.empty` | ✔ (decision 559) |
| Facts of a record | `ot-info-card [title]` with `dl.facts` | Labels at most 40 % of the card (decision 563) |
| Search and filters of a list | `ot-list-toolbar` + `ot-filter-chip` | Every restriction is a chip (decision 566). Pages without a `PagedList` use `signalFilter` |
| Table ↔ tiles, list ↔ board | `ot-view-switch` | At the right end of the filter row (decision 562) |
| Lists on phones | `table[otPhoneCards="<title column>"] [phoneHidden]` | Main and accounting lists (requirements 118, 196). Plain tables name their columns with `data-column` on `th` |
| Lists of links in the portal | `ul.ot-card-list > li > a.ot-list-card` | Icon, title, meta line, `ot-status` at the end (requirement 195) |
| Short messages | `Notify` (`core/notify.ts`): `confirm` 4 s, `error` 8 s, `withAction` 10 s | Never `MatSnackBar` directly ✔ (decision 555) |
| Dialogs | `dialog.open(X, { ...dialogSize('s'\|'m'\|'l') })`: 28 / 40 / 56 rem | ✔ (decision 553) |
| Page navigation of a list | `mat-paginator` | Hidden while everything fits on one page (`core/list/paginator-visibility.ts`) |

## Measures

- **Breakpoints (decision 554):**
  - phone below 600 px, tablet below 960 px, desktop from 960 px;
  - in SCSS only through `@use 'breakpoints' as bp` (`bp.phone`, `bp.tablet`, `bp.from-tablet`, `bp.desktop`, and `bp.content-below` / `bp.content-from` for the main area) ✔;
  - in TypeScript through `PHONE_QUERY`, `TABLET_QUERY` and `DESKTOP_QUERY` (`core/layout/breakpoints.ts`).
- **Spacing:** the tokens `--ot-space-1` … `--ot-space-6` (4, 8, 12, 16, 24 and 32 px), not literal values.
- **Colours:** only theme tokens (`--mat-sys-*`, `--ot-tone-*`), never literal colours ✔. Both light and dark mode must work.
- **Form fields:** the filled appearance only ✔ (decision 552).
- **Tables:** on the card surface ✔ (decision 560); amounts right-aligned with the class `number`.

## Wording (decision 568)

| Button | Meaning | German |
|---|---|---|
| **New …** | In the page header: creates a record of its own | "Neue/r/s …" |
| **Add …** | In a section: attaches something to the open record | "… hinzufügen" |
| **Record …** | Captures an event or a receipt (payment, bill, meter reading, termination) | "… erfassen" |
| **Create …** | Only for generated files | "PDF erstellen" |
| **Export**, **Import** | Verbs in the infinitive | "Exportieren", "Importieren" |

German short labels ending in "anlegen" are refused ✔.

## Phones

- **Staff app and portals** use the same side menu: beside the page from 600 px, behind the menu button below.
- **Main lists** show cards (`otPhoneCards`); other wide tables scroll inside their own frame (`.ot-scroll-x`). The page never scrolls sideways ✔.
- **Header actions** wrap below the title; secondary actions show their icon only.
- **Screenshots:** help pictures of pages used on phones also get a phone picture (`shoot(…, { mobile: true })`).

## Checks

| Check | Where | What |
|---|---|---|
| Source rules | `src/app/core/interface-rules.spec.ts` (unit tests) | Breakpoints, colours, `Notify`, `dialogSize`, field appearance, notices, empty states, section headers, wording |
| Explanations | `src/app/core/forms/hints.spec.ts` | Field hints, tooltips of icon buttons, a `[hint]` on every status chip, a hint for every status in both languages, a reason on disabled buttons (exceptions with a reason) |
| Page header | `src/app/core/layout/page-header.spec.ts` | Every routed page – portal included – uses `ot-page-header`; exceptions with a reason |
| Interface walk | `e2e/interface-walk.spec.ts` (tag `@core`) | Follows every link as admin, tenant and owner at 1,440 and 390 px. Checks: a page header, at most one filled button in it, at most one row of tabs, tables on the card surface, no sideways scrolling. Lists the routes no link reaches |
| Phone overflow | `e2e/phone-overflow.spec.ts` | The main pages at 390 × 844 |

A new page passes these checks without new exceptions. An exception names its reason in the test.
