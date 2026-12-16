# Feature: Occasions for staff notifications

- **Phase:** 23 – Notifications, item 2
- **Status:** Implemented (2026-12-03, phase 23); done

## Goal
Staff learn of new tickets and requests, replies, due tasks, statement deadlines and rent arrears without looking for them.

## Users and roles
Staff with the permission for the record; recipients as below.

## Flow (main scenario)
Occasions (decision 380) and recipients (decision 381):

| Occasion | When | Recipients |
|---|---|---|
| New ticket or request from the portal | on submission | responsible of the property; none set: all users with `TASK_WRITE` (tickets) or `REQUEST_DECIDE` (requests) |
| New reply in a ticket or request | portal user or another staff member writes | responsible of the ticket / request handler; else as above; never the author |
| Task due tomorrow / overdue | daily at 06:00 | assignee of the task; unassigned: responsible of its property |
| Statement deadline in 4 weeks | daily check, once per run | responsible of the property; else users with `STATEMENT_PREPARE` |
| Rent arrears after a dunning run | after the run | responsible of the property; else users with `ACCOUNTING_WRITE` |

- Each occasion is a `kind` with its texts (de/en) and its link.
- Occasions are idempotent: the daily jobs do not notify twice for the same task, deadline or run (unique key per kind and record and day).

## Edge cases and error cases
- **No recipient at all** (no responsible, nobody with the permission): nothing is sent; the event is logged (WARN with ids).
- **Recipient lost the permission:** checked at sending; no notification.

## Data
Uses requirement 143; unique index `(kind, record_table, record_id, occasion_date)` for daily occasions.

## Acceptance criteria
- [x] Each occasion produces notifications for the right recipients (integration test per row of the table).
- [x] Daily jobs are idempotent (run twice, one notification).
- [x] The author of a reply is never notified.

## User documentation
- **Help:** "Notifications › Occasions" table; chapters "Tickets", "Requests", "Tasks", "Utility statements", "Dunning" each with a "Good to know" line.
- **What's new:** part of requirement 143's entry.

## Not included
- Occasions for owners' associations (meetings, resolutions) – later.

## Open questions
None.

## Implementation plan
- Calls of `NotificationService.notify` in `TicketService`, `PortalRequestService`, message services, `DunningService`; jobs `TaskDueNotificationJob`, `StatementDeadlineNotificationJob`.
- Recipient resolution in `NotificationRecipients` (responsible user, permission lookup through `RolePermissions`).

## Implementation notes (2026-12-03)
- **Overdue tasks** notify once, on the day after the due date, not every day while they stay overdue.
- **Request handler:** requests have no handler of their own; replies go to the responsible user of the property, else everyone with `REQUEST_DECIDE` (the author skipped). Requests are named by their id (`#12`), they have no number.
- **Rent arrears:** one notification per property and day with the number of new dunning proposals.
- **Recipient without permission** (e.g. a reader as responsible user): nobody is notified and the event is logged with ids.
- **Jobs:** `DailyOccasions` at 6:00 Europe/Berlin (before the summary at 7:00) instead of two separate jobs.
