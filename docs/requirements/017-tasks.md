# Feature: Tasks, follow-ups and maintenance

- **Phase:** 4 – Operations and communication, item 1
- **Status:** Done

## Goal
Nothing that has a deadline is forgotten: the user keeps own to-dos, and the program creates tasks for deadlines it knows (statements, meter calibration, maintenance of building components, lease ends, consent deadlines, subsidy binding). Maintenance of building components (smoke detectors, heating, elevator …) is planned by interval.

## Users and roles
Everyone except `READONLY` creates, edits, assigns and completes tasks; components are master data (`ADMIN`, `MANAGER`); `READONLY` reads (Q2).

## Flow (main scenario)
1. "Tasks" (main navigation, replaces the placeholder "Tickets" together with item 2 under "Operations") lists open tasks by due date with filters: mine / unassigned / all, overdue, due within 14 days, type, property; done and cancelled tasks on a second tab.
2. The user creates a task: title, description, due date, type (CALL, REMINDER, MAINTENANCE, DEADLINE, SEND_BILL), assignee, and optionally the object it concerns (property, unit, lease, contact, ticket); tasks of an object are also shown on its page.
3. The daily job creates tasks for known deadlines (Q1, reference examples in `phase-4.md`); they show their source with a link and close themselves when the reason is gone.
4. On the property page the section "Components" lists the building components per building and unit with maintenance interval, last and next maintenance; completing a maintenance task records the maintenance date and creates the next task.
5. The navigation shows the number of my overdue and due-today tasks.

## Data
**Task:** `type`, `title`, `description`, `dueDate`, `status` (OPEN, DONE, CANCELLED), `assigneeUserId`, `doneAt`, `doneByUserId`, object reference (`propertyId`, `unitId`, `leaseId`, `contactId`, `ticketId` – at most one, typed foreign keys like documents), `source` (MANUAL, GENERATED), `sourceKey` (e.g. `STATEMENT_DEADLINE:run:12`, unique per organization for open generated tasks).
**Component:** `buildingId` or `unitId`, `type` (ComponentType), `name`, `location`, `yearOfInstallation`, `lastMaintenanceDate`, `maintenanceInterval` (MaintenanceInterval), `customIntervalMonths`, `warrantyUntil`, `description`.

## Rules
- **Generators** (daily job, idempotent by `sourceKey`, Q1):
  - statement deadline: per run that is not completely sent, due three months before the deadline; for properties with activated leases but no run for the due period (deadline overview, requirement 016) one task per property and period;
  - meter calibration: per meter in use with `calibratedUntil`, due three months before;
  - maintenance: per component with interval, due on `lastMaintenanceDate` (or year of installation) + interval, listed 30 days before;
  - lease end: per activated lease with end date, due one month before;
  - consent deadline: per DECLARED rent increase, due on the deadline;
  - subsidy binding: per unit with `subsidyBindingUntil`, due six months before.
- A generated task whose reason is gone (statement sent, meter replaced, lease extended, increase decided) is closed automatically as DONE with a note; a changed date moves the due date of the open task.
- Completing a maintenance task asks for the maintenance date (default today), sets `lastMaintenanceDate` and lets the generator create the next task.
- Completed tasks cannot be changed except reopened.

## Implementation plan
- **Backend (`tickets`):** changesets `task`, `component` (with RLS, audit fields); `TaskService`, `TaskGenerator` (pure rules per source: input = facts, output = desired tasks; the job reconciles them with the stored ones), `TaskJob` (ADR-007, daily 03:00 and on startup in dev); query APIs of `accounting` (runs, deadlines), `property` (meters, units, components), `tenancy` (leases, rent increases).
- **API:** `/tasks` (paged, filters, create), `/tasks/{id}` (update, complete, reopen, cancel), `/tasks/summary` (counts for the badge), `/properties/{id}/components`, `/components/{id}` (CRUD).
- **Frontend:** tasks page, task dialog, task section on property/unit/lease/contact pages, components section with dialog on the property page, badge in the navigation.
- **Tests:** `TaskGeneratorTest` (each source with the reference examples, idempotence, auto-close, moved dates), maintenance recurrence, integration (job per organization, isolation, roles); Vitest; E2E: create and complete a task, complete a maintenance task.
- **Demo data:** components of Lindenhof (smoke detectors yearly, heating system yearly, elevator half-yearly), some manual tasks.

## Acceptance criteria
- [x] Users can create, assign, complete and cancel tasks; tasks of an object appear on its page.
- [x] The daily job creates the tasks of Q1 exactly once and closes them when their reason is gone.
- [x] Completing a maintenance task creates the next one from the completion date.

## Implementation notes
- **Generation:** `TaskGenerator` (pure) turns the facts of `accounting.StatementDeadlineQuery`, `property.PropertyDeadlineQuery`, `tenancy.TenancyDeadlineQuery` and the components into desired tasks; `TaskJob` (03:00, and on startup in dev) reconciles them per organization. A generated task appears 30 days before it is due; its `sourceKey` contains the dates it depends on (e.g. `MAINTENANCE:5:2027-03-15`), so a changed date closes the old task (`autoClosed`) and creates a new one, and a task that was ever stored under a key – also if the user closed it – is never created again. Lease-end tasks stay until 30 days after the end, subsidy tasks until the end of the binding. Saving a component and completing a maintenance task reconcile immediately.
- **Titles:** manual tasks have a title; generated tasks store `kind` and `subject` (e.g. the meter number) and are named in the UI language (`tasks.generated.*`).
- **Objects:** a task refers to at most one of unit, lease, contact (plus component for maintenance); the property is always set for objects inside it, so the property page shows all tasks of its units, leases and components.
- **Users:** `app_user.display_name` is taken over from the token (`name`, else `preferred_username`) whenever the application calls `/me`; `GET /users` lists the users for assignments.
- **Permissions:** `Permissions.TASK_WRITE` (`ADMIN`, `MANAGER`, `ACCOUNTANT`); components need `MASTER_DATA_WRITE`.
- **Navigation:** new item "Tasks" with a badge (my open tasks due today or overdue), refreshed after every navigation and change; task lists reload on the same signal.
- Pages and sections: tasks page (open / done and cancelled, filters), task sections on property, lease and contact pages, "Components and maintenance" on the property page.
- E2E tests: the global Playwright timeout was raised to 60 s, because a freshly started stack answers slowly and a timeout skips the tests' clean-up.

## Not included
Email notifications (Q3), configurable lead times, recurring manual tasks, calendar export (iCal).

## Open questions
Q1–Q5 – see `phase-4.md`.
