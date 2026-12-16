# Phase 40 – One page structure (phase run)

- **Status:** Approved 2026-12-09 (decisions 561–568), together with phases 39 and 41.
- **Procedure:** phase run; merged when the local checks are green.
- **Scope:** Page header, navigation, filters, row actions and wording of the frontend review of December 2026.

## Items and order
| # | Item | Review proposals |
|---|---|---|
| 1 | One page header on every page; actions under "More"; one view switch; uniform data cards | B1, C6, C7, C8 |
| 2 | One order of tabs, title, segments and filters; accounting in four groups; filters as chips | B2, B3, C1 |
| 3 | Row actions and the wording of buttons | C5, D1 |

Requirements 192 (`192-page-header-everywhere.md`), 193 (`193-navigation-order.md`) and 194 (`194-row-actions-wording.md`).

## Stop points
- Item 2 is the largest change (all list pages); it may be split into several pull requests by area.

## Decisions taken on 2026-12-09
| # | Item | Decision |
|---|---|---|
| 561 | 1 | Every page – lists included – uses `pm-page-header`: title, help and status chips left, actions right in the same row. At most one filled main action, at most three visible actions; the others and always Archive and Delete are in a "More" menu. On phones only the main action and "More". This replaces the deviation noted in requirement 133. |
| 562 | 1 | Switching between views (table/tiles, list/board, month/week) is one building block at the right end of the filter row. |
| 563 | 1 | Data cards have a title, labels of at most 40 % of the card width (below one another in narrow cards) and their actions in one row below; ticket and request show their data in such cards too. |
| 564 | 2 | Order on every page: area tabs (left, with icon) – page header – second level as segments – filter row – content. Never two tab rows, no stretched tabs; the label of a tab is the title of its page. |
| 565 | 2 | Accounting has four tabs with segments below: **Income** (payments, direct debits, open items and dunning, deposits), **Expenses** (bills, loans), **Statements** (utility, owner, owner reports), **Tax and export** (tax overview, DATEV). The addresses stay. |
| 566 | 2 | Every restriction of a list is a filter chip of `pm-list-toolbar`; inputs that belong to an action (e.g. the DATEV client of an export) are fields of that form, not filters. |
| 567 | 3 | A row shows its most frequent action as icon with tooltip; everything else is in the "⋮" menu, Delete and Discard only there. |
| 568 | 3 | Buttons: "New …" in the page header creates a record of its own; "Add …" in a section attaches something to the current record; "Record …" captures an event or a receipt (payment, bill, meter reading, termination). "Create" only for generated files ("Create PDF"); verbs in the infinitive ("Export", "Import"). German: "Neue/r/s …", "… hinzufügen", "… erfassen", "PDF erstellen", "Exportieren". |

## Open questions
All answered on 2026-12-09.
