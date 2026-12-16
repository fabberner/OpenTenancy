# Phase 39 – Fixes and foundations of the interface (phase run)

- **Status:** Approved 2026-12-09 (decisions 552–560), together with phases 40 and 41.
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase"); merged when the local checks are green (GitHub Actions is blocked).
- **Scope:** The frontend review of December 2026 (26 proposals; 25 approved, the KPI tiles postponed). Phase 39 fixes the visible faults and lays the shared foundations that phases 40 and 41 build on.

## Items and order
| # | Item | Review proposals | New ADRs |
|---|---|---|---|
| 1 | Visible faults of the interface | A2, A3, A5, A6, A7 | – |
| 2 | Shared measures: breakpoints, spacing, notifications, section headers, dialog sizes, one field form | F1, C10, A1 | ADR-062 |
| 3 | Building blocks for status, notices, empty sections and tables | C2, C3, C4, C11 | – |

Requirements 189 (`189-interface-fixes-3.md`), 190 (`190-interface-foundations.md`) and 191 (`191-status-notice-empty.md`).

## Stop points
- None expected. All items change only the frontend; no database changes.

## Decisions taken on 2026-12-09
| # | Item | Decision |
|---|---|---|
| 552 | 2 | Every form field uses the filled appearance; the outlined appearance and its spacing rule go. |
| 553 | 2 | Dialogs have three widths: small 28 rem, medium 40 rem, large 56 rem; phones keep full screen. |
| 554 | 2 | Three breakpoints – phone below 600 px, tablet below 960 px, desktop – as SCSS mixins; spacing from the tokens 4, 8, 12, 16, 24 and 32 px. Stylelint refuses other media queries, literal colours and local `.warning`/`.error` styles. *Changed during implementation (requirement 190): `core/interface-rules.spec.ts` checks these rules instead of Stylelint.* |
| 555 | 2 | Short messages come from one service: confirmations stay 4 s, errors 8 s, messages with an action (e.g. "Reload") 10 s. |
| 556 | 2 | Section titles with their actions are one building block, `pm-section-header`. |
| 557 | 3 | A status is shown by `pm-status` in one of five tones (neutral, info, success, warning, error), always as text in a chip, never outlined grey; the tone per status value is defined in one place. |
| 558 | 3 | Notices are `pm-notice` in four tones (info, warning, error, success) with icon; red only for errors that block an action. |
| 559 | 3 | Every section and table without content shows `pm-empty-state`; the page navigation of a list appears only when there is more than one page. |
| 560 | 3 | Every table sits on the shared card surface. |

## Open questions
All answered on 2026-12-09.
