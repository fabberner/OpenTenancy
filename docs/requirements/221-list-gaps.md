# Feature: Lists, filters and small interface promises

- **Phase:** 42 – Planned, not built
- **Status:** Approved (2026-12-15); done
- **Gaps:** L21 (requirement 043, table lines 31, 33, 36), L16 (requirement 062, line 161), L22 (requirement 174, lines 15, 17), L23 (requirement 175, line 22), L34 (phase-19.md line 10, Q-T1 line 67, decision 330; requirement 110 line 64), L59 (requirement 112, lines 25–26), L60 (requirement 121, lines 16, 28), L61 (requirement 125, line 18)

## Goal
- **Today:** several lists lack filters their requirement promised (audit log, tickets, letters, processes, contacts, service contracts, inspection plan). Status chips, shortened texts and disabled buttons explain nothing. The audit log and ticket assignees show names without the profile picture. Long country names have no tooltip. The pin icon in the property and contact lists only gives a count.
- **Afterwards:** every list has the filters of its requirement as chips of `ot-list-toolbar`. A status chip says what the status means, a shortened text shows in full, and a disabled button says why. The audit log and tickets show avatars. The pin icon shows the first pinned note to those who may read notes.

## Users and roles
- No new permissions. Every list keeps the permission it has today (audit log `AUDIT_READ`; tickets, letters, processes, contacts, contracts and inspections for all staff roles).
- Note contents in the list tooltip only for users with `PERSONAL_DATA_READ` (ADMIN, MANAGER, CLERK), as notes themselves (`NoteController` is `PERSONAL_DATA_READ`, decision 71). Other roles keep the count (Q221.4).

## Shared building blocks (used by several gaps)
- **`UserOptions`** (`frontend/src/app/core/list/user-options.ts`, new, like `PropertyOptions`): the staff users of `listUsers` as options of a filter chip, sorted by name. Deactivated users come last with the suffix "(deactivated)" (key `list.deactivatedUser`), because old records can still name them. `assigneeOptions(withUnassigned)` adds "Me" (`list.me`) first and, if asked, "Unassigned" (`tasks.unassigned`). The URL keeps `me`, `none` or the user id. The page turns `me` into `CurrentUserService.userId()`.
- **`otTruncated`** (`frontend/src/app/core/layout/truncated.ts`, new directive): sets a `matTooltip` with the element's full text only while the text is cut (`scrollWidth > clientWidth`, or `scrollHeight > clientHeight` for line clamps). It is checked on `mouseenter` and `focusin`. A tap shows it on touch screens, as `ot-field-info` does. Used by L34 and L60.

### L21 – Audit log, tickets and letters filters
**Original plan** (requirement 043, table): "Tickets | title, reporter | status, property, **assignee**, urgent" (line 31); "Letters | subject, recipient | template category, **status, period**" (line 33); "Audit log | **object ID** | period, **user**, object type, action" (line 36).

**Today:**
- **Audit log:** `AuditLogController.java:120-123` already accepts `userId` and `recordId`. `audit-log-page.ts:134` only uses `from`, `to`, `table` and `action`, and the toolbar has no search field.
- **Tickets:** `TicketController.java:195-204` has no assignee parameter, and `TicketRepository.Filter` (line 114) has none either. `tickets-page.ts:270` only filters status, priority and property.
- **Letters:** `LetterController.java:216-222` filters lease, contact, ticket, rent increase and channel. `letters-page.ts:186` only has `channel`. A letter has no status of its own; an email letter has the delivery status of its email (`LetterRepository.EMAIL_STATUS`, values QUEUED, SENT, FAILED).

**Change:**
- **Audit log:**
  - The toolbar gets the search field "Search object ID" (`audit.searchRecord`). The page sends it as `recordId` when it is a whole number (`optionalId`); any other text is ignored and nothing is filtered.
  - A chip **User** (`name="userId"`, options from `UserOptions` without "Me"/"Unassigned") sends `userId`.
  - Both are kept in the URL like the other filters.
  - No backend change.
- **Tickets:**
  - `listTickets` gets `assigneeId` (Long) and `unassigned` (Boolean; true: only tickets without assignee). `TicketRepository.Filter` gets both: `TICKET.ASSIGNEE_ID.eq(…)` or `TICKET.ASSIGNEE_ID.isNull()`.
  - The page gets the chip **Assignee** (`name="assignee"`, options `assigneeOptions(true)`), kept in the URL. The board (`ticket-board.ts`, `boardFilter`) gets the same filter.
- **Letters:**
  - `listLetters` gets `from`, `to` (ISO dates; creation date in Europe/Berlin, as `AuditLogRepository.java:118-123` does) and `emailStatus` (`EmailStatus`).
  - With a status, only email letters with that delivery status are listed; post letters have none (Q221.2).
  - The letters tab gets `ot-period-chip` (label "Period") and the chip **Status** with the existing texts `letters.emailStatuses.*`. All are kept in the URL (`filters: ['channel', 'from', 'to', 'emailStatus']`).

### L16 – Processes overview by assignee
**Original plan** (requirement 062, line 161): "lists the running processes … with filters for template, property, status and assignee."

**Today:** `ProcessController.java:290-297` has `status`, `templateCode`, `propertyId`, `leaseId`, `unitId`, `ticketId`, `saleId`. `processes-page.ts:207` has `status`, `templateCode`, `propertyId`.

**Change:**
- `listProcesses` gets `assigneeId` (Long). `ProcessRepository.Filter` gets it as condition: `exists (select 1 from process_step where process_id = process.id and status in ('OPEN','WAITING') and assignee_id = :id)`. A process counts as the user's when it has a step still to do that is assigned to them (Q221.5).
- The page gets the chip **Assignee** (`name="assignee"`, `assigneeOptions(false)`), kept in the URL.

### L22 – Contacts by trade, service contracts by provider and trade
**Original plan** (requirement 174, line 15): "The contact list filters by trade." Line 17: "'Operations → Contracts' lists all contracts of the organization (filters property, service provider, trade, status; search)."

**Today:**
- **Contacts:** `ContactController.java:55-56` already accepts `trade` (`ContactRepository.java:90-93`). `contact-list-page.ts:86` has no trade chip.
- **Contracts:** `ServiceContractController.java:190-191` already accepts `contactId` and `trade`. `service-contract-list.ts:226` only filters status and property.

**Already done:** the search of the contract list (`service-contract-list.ts:66`, subject, provider, contract number and property).

**Change:**
- **Contacts:**
  - Chip **Trade** (`name="trade"`, options: the entries of selection list `TRADE` from `SelectionLists.entries('TRADE')`, shown as in the contact dialog), kept in the URL.
  - Choosing a trade lists only service providers with that trade.
  - The export (`exportContacts`, `ContactTransferController.java:107-111`) gets `trade` too, because it promises "with its search and filters".
- **Contracts:** chips **Service provider** (`name="contactId"`) and **Trade** (`name="trade"`).
  - Provider options: new `ServiceProviderOptions` (`core/list/service-provider-options.ts`), from `listContacts` with `types=SERVICE_PROVIDER`, `size=100`, `sort=name`. That is the same limit as `PropertyOptions`.
  - On the property tab both chips stay, because a property can have several providers.

### L23 – Inspection plan by kind and responsible
**Original plan** (requirement 175, line 22): "filters property, kind, status (overdue, due, planned, without proof), responsible; search."

**Today:** `InspectionController.java:174-176` already accepts `kind` and `responsibleUserId`. `inspection-list.ts:309` only uses `status` and `propertyId`.

**Change:**
- **Kind** chip (`name="kind"`):
  - Options are the catalogue keys (`InspectionCatalogue.ENTRIES`, texts `inspections.catalogue.*`), "Maintenance" (`MAINTENANCE`, the inspections migrated from component maintenance; new key `inspections.catalogue.MAINTENANCE`) and "Own inspection" (`inspections.ownInspection`).
  - "Own inspection" sends `kind=OWN`. `InspectionRepository` turns `OWN` into `INSPECTION.KIND.isNull()`.
- **Responsible** chip (`name="responsibleUserId"`, `assigneeOptions(false)`) sends `responsibleUserId`. Only users can be chosen (Q221.3).
- Neither list keeps its filters in the URL today (it is also a property tab), and that stays so.

### L34 – Tooltips on status chips, shortened texts and disabled buttons
**Original plan** (decision 330; requirement 110, flow item 4; Q-T1): "Truncated texts in tables, status chips (meaning of the status), disabled buttons with a known reason." Phase 19 (line 10) reports: "status chips, truncated texts and disabled buttons open". Requirement 110 line 64: "they need their texts first and stay for a later item".

**Today:**
- `core/status/status.ts` has no tooltip input; 57 `ot-status` uses in the templates.
- Shortened texts with `text-overflow: ellipsis` and no tooltip:
  - `list-toolbar.ts:194` (the value of an active chip, for example "Status: open, overdue, waiting …");
  - `inbox-page.ts:351` (sender, subject);
  - `calendar-page.ts:297`;
  - `statement-run-page.scss:111` (step names);
  - `requests-page.ts:200` (preview clamped to two lines).
- 408 `[disabled]` bindings exist; none says why.

**Change:**
1. **Status chips:**
   - `ot-status` gets the input `hint`. With a hint, the chip shows it as `matTooltip` on hover and on tap, and sets `aria-description` with the same text. The chip does not become a tab stop: a status in every row would add one stop per row. The help explains the statuses too.
   - Texts: per status group a sibling `statusHints` object with one sentence per value, in both languages. Examples:
     - `leases.statusHints.ENDING`: "Notice was given or an end date is set; the lease runs until that date."
     - `tickets.statusHints.WAITING`: "Waiting for someone else, for example the contractor or the tenant."
   - There are 40 groups with about 150 values (`*.statuses`, `letters.emailStatuses`, `tickets.statusFilters`, `requests.statusFilters`). `dev.blocks` and the import row statuses are left out. Every `ot-status [value]` in the templates passes `[hint]` (Q221.1).
2. **Shortened texts:** `otTruncated` is added to the five places above. `ui-guidelines.md` gets a row "A text that may be cut | `otTruncated`".
3. **Disabled buttons:**
   - A button disabled for a known reason gets `disabledInteractive` (Angular Material, so the tooltip works on a disabled button) and `matTooltip` with the reason.
   - No tooltip when the reason is shown elsewhere: busy or saving, or a form that is invalid (the field errors explain it).
   - The buttons found on 2026-12-15, with their reasons (keys under the page's area, both languages):
     - `dunning-page.html:242` – no approved notices;
     - `listing-page.html:175` – no applicant selected;
     - `statement-runs-page.ts:135` – no statement selected;
     - `rent-adjustments-page.html:49,58` – no open or draft increases;
     - `lease-contract-section.ts:78` – enter the signing date first;
     - `lease-contract-wizard.ts:141,316` – data missing (the gaps are listed in the step);
     - `letter-dialog.ts:211` – German copy only for English letters with a template in both languages (as `germanCopyPossible()` decides);
     - `direct-debit-page.html:285` – the creditor ID is missing;
     - `direct-debit-page.html:340,366`, `selection-lists-page.ts:81`, `document-section.html` (`!canEdit()`) – "Your role may not change this";
     - `kanban-board.ts:120` – "Not possible from <status>";
     - `rent-components-editor.ts:122` – a rent needs at least one line;
     - `house-rules-dialog.ts` – at least one / at most *n* sections;
     - `offer-dialog.ts:114` – at least one time slot;
     - `drop-files-dialog.ts` – choose a property first;
     - `statement-positions-editor.ts` (`!editable()`) – the statement is final;
     - `user-roles-dialog.ts:145` – the last administrator keeps the role;
     - `sale-wizard.ts:313` – enter the transfer date;
     - `process-object-dialog.ts:117` – choose the object;
     - `circular-dialog.ts:329,339` and `serial-letter-dialog.ts:124,134` – choose template and recipients.
   - Buttons added later follow the rule through the check below.

### L59 – Avatars in the audit log and for ticket assignees
**Original plan** (requirement 112, lines 25–26): pictures shown in "notes, tasks and ticket assignees" and "the audit log (who)".

**Today:**
- `audit-entry.ts:37-41` shows `userName` as text. The entry is also used by the history panel (`history-panel.ts:64`).
- The ticket list shows `assigneeName` as a hint (`tickets-page.ts:203-204`). The ticket page shows it as text (`ticket-detail-page.html:134-136`).
- Requirement 112's implementation notes name tasks but not tickets or the audit log.

**Change:**
- **Audit entry:** `ot-avatar` (size 24) before the name. For staff it gets `[userId]="e.userId"` and `[name]="e.userName"`. For portal entries it gets `[contactId]="e.portalContactId"`, the portal picture of the contact, as the portal status of a contact shows it. System entries get no avatar.
- **Ticket list and ticket page:** `ot-avatar [userId]="assigneeId" [name]="assigneeName"` before the assignee name, as `tasks-page.html:140-144` does.
- Notes stay without picture (requirement 112 notes: they have author names only). That is not part of this gap.

### L60 – Long country names shortened with a tooltip
**Original plan** (requirement 121, line 16): "a name that does not fit is shortened with '…' and shown in full as tooltip. Same for nationality and language selections." Line 28: "the tooltip shows the full name only when it was shortened."

**Today:**
- The "one line" part is done: `styles.scss:969-980` sets `white-space: nowrap` on options with a flag, and a panel of `max-content` up to the screen width.
- Nobody shows a tooltip.
- On a phone, a long name in the panel runs out at the panel edge without "…".

**Change:**
- **Trigger:** the selected value of every select with flags uses a `mat-select-trigger` with `<ot-flag/>` and a `<span otTruncated class="ot-flag-name">`. The span gets `overflow: hidden; text-overflow: ellipsis` and is a flex child with `min-width: 0`. The places are:
  - `address-form.ts:152` (country; the trigger is new);
  - `contact-form-dialog.html` (nationality, which has a trigger; correspondence language);
  - `organization-settings-page.html`, `users-page.html`, `document-templates-page.ts`, `template-dialog.ts`, `circular-dialog.ts` (languages).
- **Options:** the name in an option gets the same span. `styles.scss` keeps `max-content` up to `calc(100vw - 32px)`; beyond that the name is cut with "…" and shows the tooltip.

### L61 – The first pinned note as tooltip of the list icon
**Original plan** (requirement 125, line 18): "The property and contact lists show a small note icon when the record has pinned notes, with the first pinned note as tooltip."

**Today:**
- `ContactRepository.java:98-101` and `PropertyRepository.java:106-107` return only the count `pinnedNotes`.
- The tooltip says "Pinned notes: 2" (`notes.listIcon`) in `contact-list-page.html:82`, `property-list-page.html:131` and `property-tile.ts:44` (`title`).
- The implementation notes of requirement 125 call it "a count, no content".

**Change:**
- `ContactSummaryResponse` and `PropertySummaryResponse` get `pinnedNote` (string, optional).
- It holds the subject of the note pinned last at the record, the same note the notes card shows first (`NoteRepository.java:447` orders by `pinned_at desc`). The subject is followed by " – " and the start of the text, at most 150 characters in all, cut at a word with "…".
- It is filled only when the caller has `PERSONAL_DATA_READ`. `listContacts` and `listProperties` take the `UserAuthentication`, as `ContactController.get` does. The repositories select it only then, so other roles never receive it.
- The tooltip shows `pinnedNote` plus, with more than one pinned note, "(+ n more)" (`notes.listIconMore`). Without `pinnedNote`, the count text stays.
- The property tile changes `title` to `matTooltip`.

## Implementation plan
1. **Shared building blocks:**
   - `core/list/user-options.ts`;
   - `core/list/service-provider-options.ts`;
   - `core/layout/truncated.ts`;
   - the `hint` input on `core/status/status.ts`;
   - i18n keys `list.me`, `list.deactivatedUser`.
2. **Backend filters:**
   - `TicketController.list`, `TicketRepository.Filter`/`list` (`assigneeId`, `unassigned`);
   - `LetterController.list`, `LetterRepository.Filter`/`list` (`from`, `to`, `emailStatus`);
   - `ProcessController.list`, `ProcessRepository.Filter`/`conditions` (`assigneeId`);
   - `InspectionRepository` (`kind=OWN`);
   - `ContactTransferController.export` (`trade`).
   - Every new parameter gets a `@Parameter` description. `openapi.yaml` is regenerated by `OpenApiSpecificationTest`.
3. **Pinned note:** `ContactRepository.list`, `PropertyRepository.list` (optional subquery), `ContactSummary`, `PropertySummary` and the responses; controllers pass whether the user may read personal data.
4. **Frontend lists:**
   - `audit-log-page.ts`, `tickets-page.ts` and `ticket-board.ts`, `letters-page.ts`/`.html`, `processes-page.ts`, `contact-list-page.ts`/`.html`, `service-contract-list.ts`, `inspection-list.ts`;
   - the i18n labels: `audit.searchRecord`, `audit.filters.user`, `tickets.filters.assignee`, `letters.filters.period`, `letters.filters.status`, `processes.filters.assignee`, `contacts.filters.trade`, `serviceContracts.filters.provider`, `serviceContracts.filters.trade`, `inspections.filters.kind`, `inspections.filters.responsible`, `inspections.catalogue.MAINTENANCE`.
5. **Avatars:** `audit-entry.ts`, `tickets-page.ts`, `ticket-detail-page.html`.
6. **Tooltips (L34):**
   - `statusHints` texts for all groups (en, de), and `[hint]` on all 57 `ot-status` uses;
   - `otTruncated` on the five places;
   - `disabledInteractive` with `matTooltip` on the listed buttons, with reason keys;
   - the row in `docs/developer/ui-guidelines.md`.
7. **Flag selects (L60):** triggers and option spans in the listed templates; `styles.scss` (`.ot-flag-name`).
8. **Help** (both languages), screenshots, and the "What's new" entry.

## Tests
- **Backend integration:**
  - `TicketIntegrationTest`: filter by assignee and by "unassigned"; combined with status.
  - `LetterIntegrationTest`: period on the Berlin day boundary (a letter at 23:30 UTC on 31 Dec counts as 1 Jan); `emailStatus=FAILED` lists only failed email letters, never post letters.
  - `ProcessIntegrationTest`: `assigneeId` finds a process by an open step and by a waiting step, but not by a done or skipped step.
  - `InspectionIntegrationTest`: `kind=SMOKE_ALARMS`, `kind=OWN`, `responsibleUserId`.
  - `AuditLogIntegrationTest`: `userId` and `recordId` (the endpoint exists; the test pins it).
  - `ContactTransferIntegrationTest`: export with `trade`.
  - `NoteIntegrationTest`: `pinnedNote` in contact and property lists for MANAGER; empty for ACCOUNTANT and READONLY while `pinnedNotes` stays; the newest pin wins; cut at 150 characters.
- **Vitest:**
  - `user-options.spec.ts` (order, deactivated last, "Me" and "Unassigned");
  - `truncated.spec.ts` (tooltip only when cut, line clamp);
  - `status.spec.ts` (hint as tooltip and `aria-description`);
  - list specs: chip sends the parameter and is kept in the URL (`audit.spec.ts`, `tickets.spec.ts`, `letters.spec.ts`, `processes.spec.ts`, `contact-list-page.spec.ts`, `service-contracts.spec.ts`, new `inspection-list.spec.ts`);
  - avatar in `audit.spec.ts` and `tickets.spec.ts`;
  - the list icon with note and with count.
- **Rule checks** (`core/forms/hints.spec.ts`, which already scans templates for tooltips):
  - every `<ot-status [value]` has `[hint]` (exceptions with a reason);
  - every `statuses.X` has `statusHints.X` in `en.json` and `de.json`;
  - every `[disabled]` binding whose condition is not busy/saving/invalid has `matTooltip` and `disabledInteractive` (exceptions listed by file with a reason).
- **E2E:**
  - `tickets.spec.ts`: filter "Assignee: Me", reload keeps it (requirement 043 asked for reload and back for filters).
  - Phone viewport (390 px): the property dialog with country "Vereinigtes Königreich" shows flag and name on one line, the name ends in "…", and hovering shows the full name. This is the E2E requirement 121 asked for.
  - `notes.spec.ts`: the list icon of a pinned note shows its subject.

## Acceptance criteria
- [ ] The audit log filters by user and finds an object by its ID; both survive a reload.
- [ ] Tickets filter by assignee ("Me", "Unassigned", a user) in list and board.
- [ ] Letters filter by period and by delivery status.
- [ ] The processes overview filters by assignee.
- [ ] The contact list (and its export) filters by trade; the contract list by service provider and trade.
- [ ] The inspection plan filters by kind and responsible user.
- [ ] Every status chip explains its status on hover and tap; screen readers read the explanation.
- [ ] Shortened texts in the listed places show their full text as tooltip only when shortened.
- [ ] Each listed disabled button names its reason on hover; the rule check fails for a new one without a reason.
- [ ] The audit log and the ticket list and page show the avatar (picture or initials) of the user.
- [ ] A long country, nationality or language name that does not fit ends in "…" and shows in full as tooltip.
- [ ] Users with access to personal data see the first pinned note in the list tooltip; accountants and read-only users see the count.

## User documentation
- **Help (de and en):**
  - `audit-log.md#list` (filter by user, search by object ID);
  - `tickets.md#list` and `#board` (assignee filter);
  - `letters.md#sent` (period and status);
  - `processes.md#overview` (assignee);
  - `contacts.md#list` (trade; the export follows the filters, `#export`);
  - `service-contracts.md#list` (service provider, trade);
  - `inspection-plan.md#plan` (kind, responsible);
  - `communication.md#notes-card`: the sentence "without their content" becomes "with the first pinned note for users who may read notes";
  - `getting-started.md#status` ("Point at a status – or tap it – to see what it means") and `#lists` (shortened texts and disabled buttons explain themselves).
- **Screenshots** (both languages): `audit-log-page.png`, `tickets-list.png`, `tickets-detail.png`, `contacts-list.png`, `service-contracts-list.png`, `inspection-plan-list.png`, `processes-overview.png`; letters if `letters-emails.png` shows the letters tab.
- **What's new:** one entry "More filters and explanations in lists" (filters, status explanations, avatars, note preview). The country tooltip is a fix and gets no entry (decision 579). Same-day anchors sort in reverse alphabetical order.
- **Website:** label `no-website` (no feature of the feature list changes).

## Not included
- Filters not named in the gaps, for example the letter template category of requirement 043.
- Tooltips on every link or text (Q-T1: "not on every text link").
- Pictures for notes (no author ID in note responses; not part of L59).
- A responsible filter for service providers or contracts on the inspection plan (Q221.3).
- Provider options beyond the first 100 service providers by name (as `PropertyOptions`).

## Open questions
- **Q221.1 – Which status chips get an explanation?**
  - (a) All chips that show a status value of the API, about 150 texts in two languages.
  - (b) Only the main lists (leases, tickets, tasks, processes, statements, payments).
  - **Recommendation: (a).** Decision 330 says "status chips" without limit, and a rule check can only hold if it applies everywhere.
- **Q221.2 – What is the "status" of a letter?**
  - (a) The delivery status of email letters (Queued, Sent, Failed); post letters have none and drop out when a status is chosen.
  - (b) A new status for letters (for example "printed", "sent by post").
  - **Recommendation: (a).** No letter status exists, and (b) would be new scope.
- **Q221.3 – Does "Responsible" on the inspection plan also offer service providers and contracts?**
  - (a) Users only, which the API already supports.
  - (b) Users, service providers and contracts, which needs a new parameter and a mixed option list.
  - **Recommendation: (a).** The contract list already filters by provider.
- **Q221.4 – Who sees the note text in the list tooltip?**
  - (a) Only users with access to personal data (ADMIN, MANAGER, CLERK), as for notes themselves; others see the count.
  - (b) Everybody who sees the list.
  - **Recommendation: (a).**
- **Q221.5 – When does a process count as a user's for the assignee filter?**
  - (a) When a step still to do (open or waiting) is assigned to the user.
  - (b) Only when an open step is.
  - **Recommendation: (a).** A user also wants to see the processes where a step will come to them.

## Decisions (2026-12-15)
All open questions answered as recommended: Q221.1 → decision 633, Q221.2 → decision 634, Q221.3 → decision 635, Q221.4 → decision 636, Q221.5 → decision 637.

## Implementation notes
- **Status hints:** the hint texts sit next to each status group, named after it: `statusHints`, `letters.emailStatusHints`, `portal.ticketStatusHints`, `statements.deadlines.stateHints`; `templates.status` and `templates.statusText` share `templates.statusHints`. `tickets.statusFilters` and `requests.statusFilters` got no hints: they are options of a filter chip, never an `ot-status`. Groups shown only as text (for example `reletting.applicantStatuses`, `bulk.runStatuses`) got none either; the rule check covers every `statuses`, `emailStatuses` and `ticketStatuses` group and every `ot-status [value]`.
- **Disabled buttons:**
  - Material lets clicks through a button, menu item or checkbox with `disabledInteractive`; a global guard (`core/layout/disabled-interactive.ts`, in `app.config.ts` and the unit-test providers) stops clicks on `aria-disabled="true"` elements, so the action never runs. Unit tests check disabled controls with `testing/disabled.ts` (`isDisabled`).
  - `user-roles-dialog.ts`: the dialog has no "last administrator" logic – the backend refuses that case – so the reason shown is "Choose at least one role", which is the condition the button has.
  - `statement-positions-editor.ts`: the `[disabled]="!editable()"` binding was dead (the editable branch is only rendered when editable; a final statement shows a read-only list), so it was removed instead of getting a reason.
  - `lease-contract-wizard.ts`: the clause checkbox names its two reasons (required clause; cosmetic repairs only for a renovated flat), the attachment checkbox "only PDF", the step button "data is missing".
  - `direct-debit-page.html`: the two settings fields show the role reason as a tooltip on the form field; besides the listed places the run's line checkboxes (role), **Pre-notify** and **Create file** (no lines), the split of a payment (2 to 10 parts), document selection actions, deleting a retained document, the sale-consent checkbox of a community and removing the last entry of a selection list name their reasons too.
  - The rule check in `hints.spec.ts` treats a condition part as self-explaining when it is work in progress (`busy()`, `saving()` …) or form state (`invalid`, `!valid()`, `pristine`, `.trim()`); the remaining existing buttons are listed by file and condition in three groups with their reason: moving the first/last entry, a reason shown on the page, a form not complete yet.
- **Truncated texts:** the tooltip text leaves out icons (their ligature names); a tap inside a button, link or option does nothing extra, so the row or menu action wins. Flag selects use `mat-select-trigger` with `.ot-flag-value` + `.ot-flag-name` (`styles.scss`); the circular dialog's template select got a trigger too. The selection-list page's "Add country" select got the same option spans.
- **Assignee filters:** `assigneeFilter` asks for the signed-in user only when "Me" is chosen. Only tickets offer **Unassigned**; processes (a process has no single assignee) and the inspection plan (decision 635) offer **Me** and the users.
- **Process test:** `ProcessIntegrationTest` assigns open steps in the database: reassigning an open step through `PUT /processes/{id}/steps/{stepId}/assignee` fails with a 500 (`DuplicateKeyException` on `task_tenant_id_source_key_key`: the step's task is closed and a new one inserted with the same source key). This is an existing bug outside this item; it is reported, not fixed here.
- **Backend:** controller parameters are documented with `@Schema` where the controller already did so. The pinned-note text is built in SQL (subject – start of the body, 150 characters) and shortened at a word by `Strings.shorten`.

- **Letters period (merge with requirement 218):** the period of the letters tab (L21) came with requirement 218, which built the same `ot-period-chip` with the URL keys `from`/`to` and the backend parameters `from`/`to`. This item keeps those and adds only the email **Status** chip (`emailStatus`); the duplicate period code of this item was dropped in the merge. The inbox of 218 got `otTruncated` on sender and subject in its new row layout, and its selection checkbox names its limit ("At most n messages at once").
- **Screenshot specs:** `help-screenshots/operations.spec.ts` now waits for the ticket rows (it had shot the empty state while the list loaded) and `help-screenshots/processes.spec.ts` opens the template select only once the templates are loaded (it failed with a timeout otherwise).
- **Found, not fixed (outside this item):** `e2e/processes.spec.ts` "manager runs Termination and move-out" expects the waiting handover step at `process-step-8`; since requirement 216 added the key step, it moved one position. `letters.categories.SALE` and `SALE_CONSENT` have no texts (console warnings).
