# Feature: Overview with "To do"

- **Phase:** single feature after phase 31 (asked for by the user on 2026-12-06)
- **Status:** Done (2026-12-06), approved 2026-12-06 (decisions 459–462); design chosen from three drafts (variant B "To do first")
- **Replaces:** the tile layout of requirement 021; figures, rules and charts (requirements 021, 068) stay.

## Goal
The overview looked restless: tiles of different heights left gaps, every figure had its own format and colour, and the vacancy tile carried a long list. The new overview answers "what do I have to do today?" first and shows the key figures calmly.

## Users and roles
- Key figures, deadlines, charts and vacant units: every staff user (decision 69).
- "To do": only rows the user may work on (decision 461):
  - tickets (urgent, new): `MASTER_DATA_WRITE`;
  - tasks (mine, overdue, unassigned): `TASK_WRITE`;
  - dunning drafts, payments to assign: `ACCOUNTING_WRITE`;
  - portal requests: `REQUEST_DECIDE`;
  - Paperless inbox: `DOCUMENT_INBOX` and a connection.
- Users without any of these (READONLY) see no "To do" and no attention count.

## Layout
1. **Heading:** "Overview", below it a greeting by time of day in Europe/Berlin with the first name of the login (decision 459; a login name such as `admin.a` is not used), today's date and "N items need your attention today" (urgent and soon rows).
2. **Key figures** in one card with four equal columns (two by two on phones): vacancy today (rate, "3 of 13 units" – apartments and commercial units, the units of the rate), open items (overdue total, leases in arrears), open tickets (all not done, of which urgent), tasks (overdue). Neutral text colour; each figure links to its list as before.
3. **To do** (left, wide): one row per item with level icon, count, text, area and arrow; rows with 0 left out; "All done" when nothing is open.

   | Level (icon) | Rows, in this order |
   |---|---|
   | urgent (red, exclamation) | my tasks due today or overdue (decision 460), urgent tickets, overdue tasks |
   | soon (orange, clock) | dunning drafts to release, payments to assign, open portal requests |
   | to look at (grey, eye) | new documents in the Paperless inbox, new tickets, tasks without an assignee |

   The level is also read out to screen readers ("Urgent:"); colour is never the only sign.
4. **Deadlines of the next 60 days** grouped by day; statements of the same year and lease ends on the same day become one expandable row, e.g. "4 utility statements 2025 due" (decision 462).
5. **Right column:** the two charts of requirement 068, smaller, and "Vacant units" (up to 8) with the vacancy by type, vacant area and lost base rent.

## Decisions
| # | Decision |
|---|---|
| 459 | The overview greets with the first name and the time of day (Berlin). |
| 460 | "Your due tasks" is the first row of "To do". |
| 461 | "To do" shows only what the user may work on; readers see figures and deadlines only. |
| 462 | Open portal requests and new Paperless inbox documents are part of "To do"; equal statement deadlines and lease ends of one day are summed up. |

## Implementation notes
- No backend change: the counts of open requests and of the Paperless inbox come from the navigation badges (`TaskBadgeService`), the rest from `GET /dashboard`. Requests and the inbox are therefore counted for all properties, like payments to check (help, "Filtering by property").
- Logic in `pages/dashboard/dashboard-todo.ts` (`todoItems`, `attentionCount`, `deadlineDays`, `greetingKey`, `firstName`), unit-tested with the demo figures of organization A.
- Help chapter `dashboard.md` rewritten (anchors `figures`, `todo`, `deadlines`); the "?" of the page opens `#todo`. Screenshot `dashboard-page` also as phone picture.

## Acceptance criteria
- [x] Key figures in one band, four equal columns, two by two on phones (E2E `@mobile`).
- [x] "To do" by urgency, zero rows left out, links with the property filter (unit tests).
- [x] Rows only by permission; readers see no "To do" (unit test, E2E).
- [x] Deadlines by day, statements of one year and lease ends summed up (unit test).
- [x] Greeting by time of day in Berlin, never with a login name (unit test).
- [x] Help (de/en) with screenshots, What's new, website feature text and screenshot.
