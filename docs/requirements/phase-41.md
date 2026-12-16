# Phase 41 – Portal, phone and interface guideline (phase run)

- **Status:** Approved 2026-12-09 (decisions 569–571), together with phases 39 and 40.
- **Procedure:** phase run; merged when the local checks are green; at the end a report with a second review run (before and after) and the update of the NAS.
- **Scope:** The portals and the accounting lists on phones follow the staff app; a guideline and automatic checks keep the interface consistent.

## Items and order
| # | Item | Review proposals |
|---|---|---|
| 1 | Portals like the staff app: navigation, lists, empty sections, help | B4, A4 |
| 2 | Accounting lists as cards on phones | E1 |
| 3 | Interface guideline, building-blocks page, automatic checks | F2 |

Requirements 195 (`195-portal-like-staff.md`), 196 (`196-accounting-phone-cards.md`) and 197 (`197-interface-guideline.md`).

## Stop points
- None expected.

## Decisions taken on 2026-12-09
| # | Item | Decision |
|---|---|---|
| 569 | 1 | The portals use the navigation of the staff app: a side menu on screens from 960 px, the same menu behind the menu button on smaller screens. Profile and help stay in the user menu as well. Lists, empty sections, notices and status use the building blocks of phase 39; page titles get the help button. |
| 570 | 2 | The accounting lists (payments, direct debits, open items, bills, deposits, loans) show cards on phones like the main lists (requirement 118). |
| 571 | 3 | The rules of the interface are written down in `docs/developer/ui-guidelines.md` (linked from CLAUDE.md); the page `/dev/building-blocks` (dev builds only) shows every building block; an E2E walk over all pages checks the page header, at most one filled button in it, no second tab row and no sideways scrolling at 1,440 and 390 px. |

## Postponed
- One building block for KPI tiles (dashboard, reports, owner portal) – review proposal C9, "later".

## Open questions
All answered on 2026-12-09.
