# Feature: Process templates and running processes

- **Phase:** 10 – Portal self-service and processes, item 5
- **Status:** Done

## Goal
Recurring procedures of a property management have many steps with deadlines, for example a move-out, the annual utility statement or a repair, and today the steps live only in people's heads. Process templates describe them once. A started process turns the steps into tasks with deadlines and assignees, offers a button to the right function for each step, completes steps automatically when the function was used, and shows the progress on the lease, unit, property or ticket. There is no BPMN engine (agreed on 2026-11-25): no conditions and no branches, only an ordered checklist with deadlines.

## Users and roles
- **ADMIN, MANAGER, CLERK and ACCOUNTANT** start, complete, skip and cancel processes (`PROCESS_RUN`).
- **ADMIN and MANAGER** edit process templates and the yearly schedules of a property (`PROCESS_TEMPLATE_WRITE`).
- **READONLY** sees processes and their progress.
- The assignee of a step sees it as a task. Whether they may also *do* the linked function, e.g. write the letter, follows the function's own permission.

## Concepts
- **Process template:** code, name, description and object type:
  - LEASE, UNIT, PROPERTY or TICKET;
  - OWNERSHIP_CHANGE for requirement 063.

  It holds an ordered list of steps. The ten shipped templates come in German and English (UI language). An own copy is created when a template is changed, as for document templates, with "Reset" and the hint "newer shipped version" (decision 158). Organizations can add their own templates.
- **Step:**
  - title and description (a checklist text, Markdown-like lines);
  - **deadline:** a number of calendar days from a **reference date**. The reference date is the process start or a date of the object: the lease start, move-in, end or move-out date, the end of the statement period, the ticket date, the transfer date of a sale or the date of the schedule;
  - **assignee rule:** the property's responsible user, the person starting the process, a fixed user, or nobody;
  - **optional** (can be skipped with a reason) and **waits for the previous step**: then it becomes a task only when the previous step is done or skipped;
  - **action:** a link to a function, with parameters (list below);
  - **automatic completion:** an event of that function, if the action has one.
- **Process:** a started template on one object. The steps are copied when it starts, so later template changes do not affect running processes. Its status is RUNNING, DONE (all steps done or skipped) or CANCELLED (with a reason). The progress is "4 of 9 steps".
- **Schedule** (yearly and half-yearly processes, Q20): per property, a template with a first date and an interval in months (12 or 6). The task job starts the process 30 days before each date, with that date as the reference date.

## Actions (links to functions)
| Action | Opens | Completed automatically when |
|---|---|---|
| `WRITE_LETTER(template)` | letter dialog for the object with the template preselected | a letter with that template is written for the object |
| `HANDOVER(kind)` | new handover protocol (move-in or move-out) | the protocol of that kind is completed for the lease |
| `RECORD_READINGS` | reading dialog of the lease's meters | readings with a date ≥ the reference date exist for all meters of the leased units |
| `READING_REQUEST` | reading request dialog (requirement 060) | the reading request started from the step is closed |
| `ACTIVATE_LEASE` | lease page | the lease is activated |
| `DEPOSIT(received / returned)` | deposit section | the received or returned date is set |
| `LANDLORD_CONFIRMATION` | confirmation form (requirement 061) | a confirmation is created for the lease |
| `PORTAL_INVITE` | portal box of the tenants | all current tenants have an active portal account or an open invitation |
| `UPLOAD_DOCUMENT(category)` | upload on the object | a document of that category is uploaded to the object after the step became open |
| `DUNNING(level)` | dunning page filtered to the lease | a dunning notice of that level is approved for the lease |
| `ACCOUNT_SETTLED` | rent account | the lease has no overdue open charges |
| `RENT_INCREASE` | new rent increase for the lease | a rent increase of the lease is declared |
| `RENT_INCREASE_EFFECTIVE` | rent increase | it becomes EFFECTIVE (or the step is skipped when rejected) |
| `STATEMENT_RUN(create / finalize / send)` | statement runs of the property | a run of the process period is created, finalized, or all its statements are sent |
| `OWNER_STATEMENT` | owner statements | an owner statement of the property covering the period is final |
| `CREATE_TICKET` | new ticket on the object | a ticket is created from the step (linked to the process) |
| `TICKET_DONE` | ticket | the process's ticket is done |
| `OPEN_PAGE(page, tab)` | a page or tab of the object | never (manual) |
| `NONE` | – | never (manual) |

Every step can be completed by hand as well (Q22). A step completed automatically shows "completed by letter of 12.03.2027" with a link.

## Shipped templates (Q19)
The days are relative to the reference date in brackets; negative values are before it.

**1. New letting** (lease; reference: lease start)
1. Signed lease contract received – `UPLOAD_DOCUMENT(LEASE_CONTRACT)`, −14
2. Check the WBS (subsidized units only, optional) – `OPEN_PAGE(lease, subsidy)`, −14
3. Activate the lease – `ACTIVATE_LEASE`, −7
4. Deposit received (first instalment) – `DEPOSIT(received)`, 0
5. Move-in handover protocol with meter readings – `HANDOVER(MOVE_IN)`, 0
6. Landlord confirmation (§ 19 BMG, within two weeks) – `LANDLORD_CONFIRMATION`, +14
7. Inform the metering service of the new tenant (optional) – `NONE`, +14
8. Invite the tenants to the portal (optional) – `PORTAL_INVITE`, +14
9. Welcome letter (optional) – `WRITE_LETTER(MOVE_IN_CONFIRMATION)`, +14

**2. Termination and move-out** (lease; reference: lease end)
1. Check the termination (receipt, form, notice period) and enter the end date – `OPEN_PAGE(lease)`, from start +3
2. Confirm the termination in writing – `WRITE_LETTER(TENANT_LETTER)`, from start +7
3. Announce the pre-inspection (optional) – `WRITE_LETTER(APPOINTMENT)`, −30
4. Pre-inspection: agree on repairs and decorative repairs (optional) – `NONE`, −21
5. Plan the re-letting (optional) – `OPEN_PAGE(unit)`, −21
6. Move-out handover protocol with meter readings and keys – `HANDOVER(MOVE_OUT)`, 0 (move-out date if set)
7. Record the forwarding address – `OPEN_PAGE(contact, addresses)`, +7
8. Inform the metering service of the change (optional) – `NONE`, +7
9. Settle and return the deposit; a reasonable amount may be kept until the utility statement – `DEPOSIT(returned)`, +180, waits for step 6

**3. Dunning** (lease; reference: process start)
1. Check open items and unallocated payments – `OPEN_PAGE(lease, account)`, 0
2. Payment reminder – `DUNNING(1)`, +1
3. Second reminder – `DUNNING(2)`, +15, waits for step 2
4. Final reminder – `DUNNING(3)`, +29, waits for step 3
5. Check termination without notice for arrears (§ 543 (2) no. 3, § 569 (3) BGB; optional) – `NONE`, +35, waits for step 4
6. Arrears settled – `ACCOUNT_SETTLED`, +60

Note: a process whose last open step is "Arrears settled" and gets settled is done; when step 6 is completed early (the tenant paid), the open reminder steps can be skipped in one action, "Skip remaining optional and dunning steps".

**4. Rent increase** (lease; reference: process start)
1. Check the permissibility (last change, capping limit, waiting period, index or comparative rent) – `OPEN_PAGE(lease, rent)`, 0
2. Declare the rent increase – `RENT_INCREASE`, +7
3. Consent received or increase effective – `RENT_INCREASE_EFFECTIVE`, +90, waits for step 2
4. No consent: decide on legal action within the deadline (§ 558b (2) BGB; optional) – `NONE`, +100, waits for step 2
5. Inform the owner (optional) – `WRITE_LETTER(CONTACT_LETTER)`, +100

**5. Utility statement** (property; reference: end of the statement period; schedulable yearly)
1. Meter readings at the end of the period – `READING_REQUEST`, −14
2. All bills of the period recorded – `OPEN_PAGE(property, costs)`, +60
3. Heating cost statement of the metering service entered (optional) – `OPEN_PAGE(property, costs)`, +90
4. Create and check the statement run – `STATEMENT_RUN(create)`, +120
5. Finalize the statements – `STATEMENT_RUN(finalize)`, +150, waits for step 4
6. Send the statements (deadline: 12 months after the period) – `STATEMENT_RUN(send)`, +180, waits for step 5
7. Adjust the prepayments (§ 560 (4) BGB; optional) – `OPEN_PAGE(property, leases)`, +210

**6. Repair** (ticket; reference: ticket date)
1. Assess the damage (contact the reporter, photos) – `OPEN_PAGE(ticket)`, +1
2. Obtain quotes (optional) – `NONE`, +7
3. Owner approval above the cost limit (optional) – `WRITE_LETTER(CONTACT_LETTER)`, +10
4. Order the contractor – `WRITE_LETTER(CONTRACTOR_ORDER)`, +3
5. Announce the appointment to the tenants (optional) – `WRITE_LETTER(APPOINTMENT)`, +5
6. Check the completed work – `NONE`, +21, waits for step 4
7. Record the contractor's bill (optional) – `OPEN_PAGE(property, costs)`, +35
8. Close the ticket – `TICKET_DONE`, +35
9. Report an insured damage to the insurance (optional) – `NONE`, +7

**7. Annual inspection** (property; reference: schedule date; schedulable yearly)
1. Announce the inspection to the tenants (optional) – `WRITE_LETTER(APPOINTMENT)`, −14
2. Walk-through with checklist: roof and gutters, facade, windows, staircase and lighting, basement, heating room, playground, outdoor areas and trees, fire safety (escape routes, smoke detectors) – `NONE`, 0
3. Check the due maintenance of components – `OPEN_PAGE(property, meters)`, 0
4. Take condition pictures (optional) – `UPLOAD_DOCUMENT(PHOTO)`, 0
5. Record defects as tickets – `CREATE_TICKET`, +3
6. Inspection report to the owner or advisory board – `UPLOAD_DOCUMENT(PROTOCOL)`, +14

**8. Recording repair needs** (property; reference: process start)
1. Collect needs from inspection, tickets and component ages – `OPEN_PAGE(property, tickets)`, 0
2. Estimate costs or obtain quotes – `NONE`, +30
3. Prioritize: urgent, this year, later – `NONE`, +35
4. Rental properties: get the owner's approval (optional) – `WRITE_LETTER(CONTACT_LETTER)`, +45
5. WEG: prepare the proposal for the owners' meeting or the budget (optional) – `OPEN_PAGE(property, weg)`, +45
6. Create tickets for the approved measures – `CREATE_TICKET`, +60

**9. Meter reading** (property; reference: reading date of the schedule; schedulable yearly)
1. Open the reading request for the tenants – `READING_REQUEST`, −14
2. Approve the reported readings – `OPEN_PAGE(requests, meter readings)`, +14
3. Read the missing meters yourself – `NONE`, +21
4. Pass the readings to the metering service (optional) – `NONE`, +28

The reading request closes when step 3 is completed.

**10. Shut-off valves** (property; reference: schedule date; schedulable every 6 months, Q23)
1. Announce the short water interruption to the tenants (optional) – `WRITE_LETTER(APPOINTMENT)`, −7
2. Operate the main and floor shut-off valves (close fully, open fully, check for leaks) – `NONE`, 0
3. Record the check (protocol or note) – `UPLOAD_DOCUMENT(PROTOCOL)`, +3
4. Defective valves: create a ticket (optional) – `CREATE_TICKET`, +3

## Flow (main scenario)
1. On a lease, unit, property or ticket page, the user clicks "Start process", chooses a template of the matching object type, checks the reference date and the assignees, and starts it.
2. The process section on the page, in the new tab "Processes", shows:
   - a progress bar and the steps with status, deadline and assignee;
   - the action button, e.g. "Write letter";
   - "Done", "Skip" and "Reassign".
3. Steps without "waits for the previous step" become tasks right away; the others become tasks when their previous step is finished. The tasks have kind `PROCESS_STEP`, the step title as title, the process object as object, and a link back to the process.
4. The user clicks the action button, uses the function, and the step completes itself when the function's event arrives. Completing the task in the task list completes the step too.
5. When all steps are done or skipped, the process is DONE. A process can be cancelled with a reason: its open tasks are cancelled.
6. **Suggestions (Q20):** hints that start nothing by themselves:
   - a new activated lease without a "New letting" process shows "Start new letting";
   - a lease that gets an end date shows "Start termination and move-out";
   - a new ticket with priority HIGH shows "Start repair".
7. **Processes overview:** the new menu item "Processes" (under "Tasks") lists the running processes with object, template, progress, next deadline and overdue steps, with filters for template, property, status and assignee.
8. **Templates:** "Settings › Process templates" lists the templates and opens the step editor. In the editor, steps can be dragged to a new order, and each step is edited in a form: title, description, reference date, days, assignee rule, optional, waits, action and parameters. There is also a preview of the deadlines for an example date.
9. **Schedules:** the property page (tab "Processes") holds the yearly and half-yearly schedules: template, first date and interval.

## Rules
- **Moving dates:** when the reference date changes (e.g. the lease end is moved), the deadlines of the open steps move with it, and their tasks too. Done steps keep their dates.
- **Object rules:**
  - a process belongs to exactly one object, and its property is always stored, so the property page shows the processes of its leases, units and tickets;
  - one RUNNING process per template and object, otherwise "This process is already running";
  - archived properties allow no new processes, and the running ones stay visible.
- **Automatic completion** only applies to open steps of running processes of the same object, and only for events after the step became open (or after the start, for steps without waiting). One event completes at most one step per process: the first open step with that action.
- **Deleted results:** if the result of an automatically completed step is deleted (e.g. a letter draft), the step stays done, and the link shows "deleted".
- **Template changes and processes:** template changes do not affect running processes. Deleting an own template is possible only if no process is running with it.
- **Audit:** templates, processes and steps are in the audit log.

## Edge cases and error cases
- **Deleted lease:** a process on a lease that is deleted (only drafts can be deleted) is deleted with it.
- **Inactive assignee:** a fixed-user assignee who is deactivated falls back to the responsible user, otherwise to nobody, as for generated tasks.
- **No responsible user:** the step task stays unassigned.
- **Already done:** an event that happened before the process started, e.g. the lease was already activated, does not complete the step automatically. Instead the start dialog lists steps that already look done ("Lease already activated") and completes them with one confirmation.
- **Overlapping schedules:** two schedules of the same template on the same property are refused.
- **Late schedule:** a schedule date in the past starts the process at once, on the next job run.

## Data
- **ProcessTemplate** (tenant-scoped, own copies and own templates only):
  - `code`, `objectType`, `name`, `description`;
  - `steps` (jsonb: list of step definitions);
  - `shippedHash`;
  - audit fields.

  Shipped templates live in `resources/processes/*.json` with names and texts in German and English.
- **ProcessSchedule:** `propertyId`, `templateCode`, `firstDate`, `intervalMonths`, `active`, `lastStartedFor`.
- **Process:**
  - `templateCode`, `name` (copy), `objectType`;
  - `leaseId` / `unitId` / `propertyId` / `ticketId` (`propertyId` always);
  - `referenceDate`, `status`;
  - `startedBy`, `startedAt`, `finishedAt`, `cancelReason`, `scheduleId`.
- **ProcessStep:**
  - `processId`, `position`, `title`, `description`;
  - `action` (jsonb: kind and parameters);
  - `referenceKind`, `offsetDays`, `dueDate`, `assigneeRule`, `assigneeId`;
  - `optional`, `waitsForPrevious`, `status` (WAITING, OPEN, DONE, SKIPPED);
  - `completion` (MANUAL, AUTOMATIC), `completedBy`, `completedAt`, `skipReason`;
  - `resultType`, `resultId`, `taskId`.
- **Task:** kind `PROCESS_STEP`, a link `processStepId`.
- **Events** (new, published by the modules): `LetterWritten`, `HandoverCompleted`, `MeterReadingsRecorded`, `ReadingRequestClosed`, `LeaseActivated`, `DepositChanged`, `LandlordConfirmationCreated`, `PortalAccountActivated`, `DocumentUploaded`, `DunningNoticeApproved`, `AccountSettled`, `RentIncreaseChanged`, `StatementRunChanged`, `OwnerStatementFinalized`, `TicketCreated`; the existing `TicketStatusChanged` and `LeaseChanged` are reused.

## Implementation plan
- **ADR-030** "Process templates instead of a BPMN engine": templates plus copied steps; steps as tasks; completion by application events; no conditions or branches; new module `processes`.
- **Database:**
  - changeset `0078-processes.xml`: `process_template`, `process_schedule`, `process` and `process_step` with RLS, audit, checks and foreign keys within the organization; `task.process_step_id`;
  - changeset `0079-processes-dev.xml`: demo processes.
- **Backend (module `processes`):**
  - `ShippedProcessTemplates` (classpath JSON, both languages);
  - `ProcessTemplateService` and `ProcessTemplateController` (`/process-templates`; own copy, reset, compare);
  - `ProcessService`: start, complete, skip, reassign, cancel, recalculate the deadlines;
  - `ProcessController` (`/processes` paged with filters; `/processes/{id}`; `/processes/{id}/steps/{stepId}/…`; `/leases/{id}/processes` and the same for units, properties and tickets);
  - `ProcessDeadlines` (pure: reference dates and offsets);
  - `StepCompletion` (pure: which open step an event completes);
  - `ProcessEventListener` (`@TransactionalEventListener` for the events above);
  - `ProcessScheduleJob` in the nightly `TaskJob` run (ShedLock, `TenantContext.callWithTenant`);
  - `ProcessSuggestions` for the hints;
  - the modules publish the new events (small changes in `communication`, `tenancy`, `property`, `accounting`, `documents`, `tickets`, `portal`);
  - `TaskService` creates, updates and closes the step tasks; completing a `PROCESS_STEP` task calls `ProcessService`.
- **Frontend:**
  - the shared component `pm-process-section` (progress, steps, actions) on the lease, unit, property and ticket pages (new tab "Processes");
  - the start dialog with the "already done" check;
  - the processes overview page;
  - settings pages for the template list and the step editor (CDK drag and drop, form per step, preview);
  - the schedule section on the property page;
  - the suggestion hints;
  - each action button opens the existing dialog or page with the parameters (e.g. the letter dialog with the template code);
  - Transloco keys in both languages, including the shipped template texts.
- **Tests:**
  - `ProcessDeadlines` and `StepCompletion` (pure): offsets, a moved reference date, waits, optional steps, one event for one step;
  - integration tests per action event (each completes the right step and only for the same object);
  - start with "already done";
  - task sync (complete the task, complete the step, cancel the process);
  - schedules (start 30 days before, no duplicates, a past date);
  - permissions;
  - template copy, reset and newer shipped version;
  - Vitest for the section and the editor;
  - E2E: `manager.a` starts "Termination and move-out" on a lease, writes the confirmation letter from the step (completed automatically), completes the handover from the step, moves the lease end (the deadlines follow), and sees the progress on the unit page and in the overview; an admin changes a template and resets it.

## Acceptance criteria
- [ ] Given a started "Termination and move-out" on a lease ending 31.03.2027, then step 6 is due on 31.03.2027 and step 3 on 01.03.2027, and the tasks exist with these dates.
- [ ] Given the lease end moved to 30.04.2027, then the open steps move by 30 days and the done steps keep their dates.
- [ ] Given a letter with template `TENANT_LETTER` written for the lease, then step 2 is completed automatically with a link to the letter. The same letter for another lease completes nothing.
- [ ] Given a step that waits for the previous one, then no task exists for it until the previous step is done or skipped.
- [ ] Given a yearly schedule for "Meter reading" on 31.12., then the process starts on 01.12. and only once per year.
- [ ] Given a changed template, then running processes keep their steps, and new processes use the changed steps.
- [ ] READONLY sees processes but cannot start or complete them.

## User documentation
- New chapter `processes`: what it is for, who may do it, step by step (start, work through steps, automatic completion, cancel), templates and the editor, schedules, the ten shipped templates with their steps, "Good to know" (moving dates, one process per object, events before the start), and legal background (deadlines named in the templates, not legal advice).
- Chapter `tasks`: process steps as tasks.
- Chapters `leases`, `units`, `properties` and `tickets`: the "Processes" tab.
- Screenshots: `processes-section`, `processes-overview`, `processes-template-editor`, `processes-start`.
- "What's new": "Processes: checklists with deadlines for move-outs, statements, repairs and more".

## Not included
- BPMN, conditions, branches, loops and parallel gateways.
- Processes across several objects, except the owner change of requirement 063.
- Processes in the portal (tenants do not see processes; they see the requests and tickets that come from them).
- Time tracking.
- Email notifications per step: the task badge stays the reminder.
- Calendar export.

## Open questions
Q19–Q23 – see `phase-10.md`.

## Implementation notes
- **Database:** changeset `0079-processes.xml` (not 0078, which went to requirement 061): `process_template`, `process`, `process_step`, `process_schedule` with RLS, audit fields, checks and foreign keys; `task.process_step_id`; one RUNNING process per template and object as a partial unique index.
- **Templates:** `resources/processes/shipped.json` holds the ten templates in German and English; `ShippedProcessTemplates` hashes each template for the "newer shipped version" hint. The first save of a shipped template stores an own copy in the language of the editor; **Reset** deletes it. Own templates get the code `OWN_…`.
- **Signals (ADR-030):** instead of one event class per function, the modules publish one record `shared.process.ProcessSignal(action, param, object…, resultType, resultId)` after the change: `LetterService` (WRITE_LETTER with the template code), `HandoverService` (HANDOVER), `LeaseService` (ACTIVATE_LEASE; DEPOSIT received/returned when the date is first entered), `LandlordConfirmations`, `DocumentService` (UPLOAD_DOCUMENT with the category), `DunningService` (DUNNING with the level), `RentIncreaseService` (RENT_INCREASE declared/effective; an index increase sends both), `ReadingRequestService` (READING_REQUEST create/close), `StatementService` and `StatementSendingService` (STATEMENT_RUN create/finalize/send, "send" when no draft is left in the run), `TicketService` (CREATE_TICKET, TICKET_DONE). `ProcessSignalListener` applies them in a savepoint (`Propagation.NESTED`), so a failure is logged without personal data and never undoes the function.
- **Step matching:** `StepCompletion` (pure, unit-tested) takes the first open step by position with the same action kind and an empty or equal parameter, on the same object; property processes also take signals of their leases' tickets and documents in the property.
- **Deadlines:** `ProcessDeadlines` (pure, with the example 31.03.2027 − 30 = 01.03.2027); `LeaseChanged` moves the open steps of LEASE_START/LEASE_END and their tasks, done steps keep their dates (integration test).
- **Tasks:** `tickets.ProcessTasks` opens, moves and closes the step tasks (kind PROCESS_STEP, type DEADLINE); completing such a task publishes `ProcessStepTaskDone`. `TaskResponse.processId` links a task back to its process.
- **Start dialog:** `GET /processes/preview` returns the steps with deadlines and `alreadyDone` for lease steps whose function was already used (activation, deposit dates, completed handover, document categories, letters by template code); `doneSteps` in the start request completes the confirmed ones by hand.
- **Schedules:** `ProcessScheduleJob` (03:30, ShedLock `process-schedules`) starts each schedule 30 days before its next date (`Schedules`, pure); only PROPERTY templates can be scheduled.
- **API:** `/process-templates` (list, get, create, save, reset, delete), `/processes` (paged with filters, get, preview, start, step completion, skip, assignee, cancellation), `/properties/{id}/process-schedules`; permissions `PROCESS_RUN` and `PROCESS_TEMPLATE_WRITE`.
- **Frontend:** `pm-process-section` (tab "Processes" on lease, unit and property pages, section on the ticket page) with `pm-process-steps`, the start dialog, the process page `/processes/:id`, the overview `/processes` (menu below "Tasks"), `pm-process-schedule-section` on the property, and Settings › Process templates with the step editor (CDK drag and drop, deadline preview for an example date). Suggestions are computed on the page: lease with end date → termination, activated lease started at most 60 days ago → new letting, ticket with priority HIGH → repair; they disappear when such a process ran.
- **Deviations:**
  - the actions `RECORD_READINGS`, `PORTAL_INVITE`, `ACCOUNT_SETTLED`, `OWNER_STATEMENT` and `RENT_INCREASE_EFFECTIVE` are not separate kinds: the shipped steps use `OPEN_PAGE` (manual) or `RENT_INCREASE(effective)` instead; "Skip remaining optional and dunning steps" is not offered – optional steps are skipped one by one;
  - `CREATE_TICKET` completes with any new ticket of the property (or unit), not only a ticket created from the step;
  - the "already done" check covers lease processes only;
  - action buttons other than letters open the page and tab of the function (letter dialog with the template preselected; serial letter for property processes) instead of opening each function's dialog;
  - demo processes (planned changeset `0079-processes-dev.xml`) were not added; the screenshots start and cancel a process themselves;
  - overlapping schedules of the same template are refused by a unique constraint, not by date overlap.

