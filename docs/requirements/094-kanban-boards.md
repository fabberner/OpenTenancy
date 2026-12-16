# Feature: Kanban boards for tasks and tickets

- **Phase:** 16 – Communication and data, item 3
- **Status:** Done (2026-11-30)

## Goal
- **Today:** tasks and tickets are lists. Tasks know only open, done and cancelled, so work that has started or waits for someone cannot be seen.
- **Afterwards (decision 269):**
  - tasks and tickets can be shown as boards with columns, and moved between columns by drag and drop;
  - tasks get the statuses "in progress" and "waiting".

## Users and roles
- **View:** all staff users.
- **Move tasks:** `TASK_WRITE` (everyone except READONLY, as today).
- **Move tickets:** the permission that changes the ticket status today (`TASK_WRITE`).
- Without the permission, the board is read-only (no dragging, no status menu).

## Flow (main scenario)
1. **Switch "List" / "Board"** on the pages "Tasks" and "Tickets". The browser remembers the choice (`localStorage`, a convenience).
2. **Task board** with four columns:
   - open, in progress, waiting, done;
   - "done" shows the tasks done in the **last 30 days**;
   - cancelled tasks are not on the board (list tab "Done and cancelled" as today).
3. **Ticket board** with the columns new, in progress, waiting, done (last 30 days); cancelled tickets are not shown.
4. **Card:**
   - title, due date (red when overdue), assignee (initials), object (property, unit), type or priority, source icon for generated tasks;
   - a click opens the existing dialog (tasks) or the ticket page.
5. **Moving:**
   - drag a card to another column;
   - on touch screens, and for keyboard users, a menu "Move to …" on each card;
   - Angular CDK drag and drop, with keyboard support and an announcement for screen readers.
6. **Filters:** the same chip bar as the list (mine, unassigned, all; property; type or priority; overdue) applies to the board.
7. **Column counts** in the column header; at most 100 cards per column, then "Show all n in the list".

## Rules
- **New task statuses:**
  - `IN_PROGRESS` and `WAITING` count as **not done**: they keep the due date, are shown in the list tab "Open", count for the task badge and for the dashboard, and are closed automatically like open tasks when the reason of a generated task is gone (requirement 017);
  - moving to "done" is the existing completion. A maintenance task asks for the maintenance date, as today.
  - Moving from "done" back to any other column reopens the task.
- **Tickets:** only the transitions of `TicketStatus.next()` are allowed.
  - Nothing moves back to "new", and a done ticket can only be moved to "in progress" (reopened); the board shows the columns that are not allowed as disabled while dragging.
  - Moving to "done" or out of it notifies the reporting tenant as a status change does today (decision 95).
- **Order within a column:** by due date (tasks) or priority and age (tickets), the same as the list; no manual order (Q-K1).
- **Concurrency:** a move sends the `version`; on a conflict the card jumps back and the message says that someone else changed it.
- **Phone:** the board scrolls horizontally, one column wide; the list stays the default on phones.

## Edge cases and error cases
- **Done in the last 30 days:** based on `done_at` (tasks) or the time of the last status change to done (tickets).
- **A generated task closed by the job while it is on the board:** the next refresh moves it; a move of the stale card gets the conflict message.
- **Filters that hide the target column's cards:** dropping still works; the counts follow the filter.

## Data
- **`task.status`:** check constraint extended by `IN_PROGRESS` and `WAITING`; `TaskStatus` enum likewise.
- **Ticket:** no change (`IN_PROGRESS`, `WAITING` exist).
- **Index** `task (tenant_id, status, done_at)` for the done column.

## Implementation plan
- **Database:** changeset `0105-task-board-statuses.xml` (check constraint replaced, with rollback; index).
- **Backend (`tickets`):**
  - `TaskStatus` extended; `TaskService.changeStatus(id, status, version)` (`PUT /api/v1/tasks/{id}/status`), reusing completion and reopening;
  - every query that treats `OPEN` as "not done" (badge, dashboard, generator reconciliation, lists, reports) changes to "not done" (`OPEN`, `IN_PROGRESS`, `WAITING`) via one condition `TaskStatus.ACTIVE`;
  - board endpoints `GET /api/v1/tasks/board` and `GET /api/v1/tickets/board` (filters, max. 100 cards per column, counts), ticket moves through the existing status endpoint.
- **Frontend:**
  - shared component `pm-kanban-board` (columns, cards slot, CDK drag and drop, "Move to" menu, live region);
  - board views on the pages "Tasks" and "Tickets", view switch;
  - task dialog and list show the new statuses;
  - Transloco keys de/en.
- **Tests:**
  - `TaskGeneratorTest` and integration: generated tasks in progress or waiting are still reconciled and closed; badge counts all three active statuses;
  - status change with version conflict, done column only 30 days, ticket transitions refused outside `next()`, permissions;
  - Vitest for the board (drop calls the endpoint, revert on error, menu move);
  - E2E (`@core`): move a task from open to in progress to done on the board; move a ticket to waiting.

## Acceptance criteria
- [ ] Given open tasks, when a user drags one to "in progress", then it is stored with that status, stays in the list tab "Open" and still counts for the badge.
- [ ] A maintenance task dragged to "done" asks for the maintenance date and creates the next maintenance task.
- [ ] The done column shows only tasks and tickets done in the last 30 days.
- [ ] A READONLY user sees the boards without being able to move cards.
- [ ] Cards can be moved without a mouse (keyboard and the "Move to" menu).
- [ ] A ticket moved to "done" notifies the reporting tenant as before.

## User documentation
- "Tasks" and "Tickets" help chapters: section "Board" `{#board}` with screenshots; the new task statuses.
- "What's new" entry; website feature list and screenshots.

## Not included
Own columns or a manual order; boards for processes or requests; swimlanes; WIP limits.

## Open questions
Q-K1, see `phase-16.md` (answered as recommended, decision 280).

## Implementation notes (2026-11-30)
- **Statuses:** changeset `0106-task-board-statuses.xml` adds `IN_PROGRESS` and `WAITING` and widens `task.status` to 20 characters. `TaskStatus.ACTIVE` (open, in progress, waiting) replaces "open" in every query: list tab "Open", badge, dashboard figures, deadlines, reconciliation of generated tasks, and closing of process, request and notice tasks.
- **Moving:** `PUT /tasks/{id}/status` moves a task. Done is the completion (maintenance date) and cancelled is the cancellation; moving a done task reopens it in the target column. Tickets keep their status endpoint and its permission `MASTER_DATA_WRITE`; the board offers only the transitions of `TicketStatus.next()`.
- **No board endpoints (deviation, same result):** each column is one request to the existing lists with the new parameters `status` (tasks) and `doneWithinDays` (tasks and tickets, done since n days), 100 cards per column. So the board uses the same filters as the list.
- **Frontend:**
  - `pm-kanban-board` (`core/board`): CDK drag and drop, the menu "Move to …", an announcement for screen readers, a fixed place for the loading bar so cards do not move while a column reloads, and columns side by side with horizontal scrolling on phones;
  - `pm-task-board` and `pm-ticket-board`;
  - the choice of list or board is remembered per browser (`localStorage`, `viewPreference`).
- **E2E:** the CDK needs several mouse moves before a drag starts, so the test moves the mouse in steps. Under parallel load the menu test retries when the board reloads between opening and choosing.
