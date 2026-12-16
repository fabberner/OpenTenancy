# Feature: Appointments and key register – what was planned and not built

- **Phase:** 42 – Planned, not built
- **Status:** Approved (2026-12-15); done
- **Gaps:** L3, L4, L44, L75, L5, L42, L43 (rows of the audit sheet of 2026-12-15), plus the edge case "deleting an object deletes its appointments only after confirmation"; from requirement 177 (lines 15, 19, 24, 25, 28, 49, 56; decisions 482, 486; `phase-33.md` line 23) and requirement 176 (lines 16, 17, 22, 29)

## Goal
- **Today:** appointments can only be planned from the calendar and from a ticket, time slots only offered on a ticket or a lease. After saving, nobody is told which contacts could not be invited, although the help says so. The dialog does not warn about overlapping appointments. The help shows the calendar month and the offer dialog only. In the key register, locks cannot be linked to a unit or building, "Add keys" adds exactly one key, and the key types show no counts. A lease that ends with keys still issued shows no warning, and the move-out process has no step for the keys.
- **Afterwards:** appointments are planned where the work is – lease, unit, property, inspection, handover protocol – and slots offered on a request and a handover; the dialog names contacts without email and warns about overlaps; deleting an object asks before its upcoming appointments are cancelled. The key register links locks to places, adds several keys at once and counts them; the lease page and the move-out process remind of keys not yet returned.

## Users and roles
- Plan, change, cancel appointments and offer slots: `TASK_WRITE` (everyone except READONLY), as in requirement 177; frontend flag `CurrentUserService.canEditTasks()`.
- Key register, issue, return: `MASTER_DATA_WRITE` (ADMIN, MANAGER, CLERK), as in requirement 176; frontend `canEditMasterData()`. Everyone reads.
- Deleting objects: the permissions of each object as today.

### L3 – "Not invited (no email)"

**Original plan.** Requirement 177 line 25: "A contact without email: no invitation; the appointment says 'Not invited (no email)'."

**Today.** The backend returns the names: `AppointmentService.Saved(appointment, notInvited)` (line 100), `AppointmentController.SavedResponse.notInvited` (line 130). `pages/calendar/appointment-dialog.ts` (`save()`) closes the dialog with the result and ignores `notInvited`; the participant chips do not show it either, although `ParticipantResponse` has `hasEmail` and `invitedAt`. The help claims it: `calendar.md:22` "Contacts without an email address are named after saving – call them."

**Change.**
- After saving (create or update) with `invite` on and a non-empty `notInvited`, the dialog closes and `Notify.error` says "Not invited (no email): Anna Beispiel, Max Muster – please tell them yourself." (`appointments.notInvited`).
- In the dialog of an existing appointment, a contact chip whose participant has `hasEmail = false` shows the suffix "· not invited (no email)" (`appointments.noEmail`). Contacts just added from the search carry no email information (`core/contacts/contact-search.ts`, `ContactOption`); for them the message after saving is enough.
- No backend change.

### L4 – Appointments and slots from the objects

**Original plan.** Requirement 177 line 15 and decision 482: "New appointment" on the calendar page "or on a ticket, lease, unit, property, inspection or handover protocol" with "place (… default the address of the object)". Line 19 and decision 486: offer slots "on a ticket, a portal request or a planned handover". Deviation line 56: "requests and handovers can link an offer through the API; no button yet". `phase-33.md` line 23.

**Today.** `AppointmentDialog` is opened only by `calendar-page.ts` (`create`, `open`) and `ticket-detail-page.ts:216` (`planAppointment`); `OfferDialog` only by `ticket-detail-page.ts:236` and `calendar/lease-offers.ts` (lease tab **Meters**). The API already takes `propertyId`, `unitId`, `leaseId`, `inspectionId`, `handoverProtocolId`, `portalRequestId` on `AppointmentRequest` and `ticketId`, `handoverProtocolId`, `portalRequestId` on `OfferRequest`.

**Change (frontend only).** One helper `openAppointmentDialog(dialog, data)` exported from `appointment-dialog.ts` (the ticket page uses it too), and on each page the action "Plan appointment" (`appointments.plan`, icon `event`) with these defaults:

| Page | Where (decision 561: at most three visible header actions) | Title | Place | Links | Contacts prefilled |
|---|---|---|---|---|---|
| Lease (`lease-detail-page.html`) | page **More** menu | lease reference | address of the property, units | `leaseId`, `propertyId`, `unitId` if one unit | current tenants (Q216.2) |
| Unit (`unit-detail-page.html`) | new page **More** menu | unit name | address of the property, unit name | `unitId`, `propertyId` | none |
| Property (`property-detail-page.html`) | page **More** menu | property name | address of the property | `propertyId` | none |
| Inspection (`inspection-list.ts`, row menu) | row menu | inspection name | address of the property (and unit) | `inspectionId`, `propertyId`, `unitId` | its contractor, if set |
| Handover protocol, draft (`handover-editor-page.html`) | new page **More** menu | "Move-in handover" / "Move-out handover" + lease reference | address of the property, units | `handoverProtocolId`, `leaseId`, `propertyId` | current tenants (Q216.2) |

"Offer appointments" (`appointments.offer`, icon `event_available`) opens the existing `OfferDialog`:
- **Request** (`request-detail-page.html`): visible header button while the request is open (`open()`) and it has a `leaseId`; data `leaseId`, `portalRequestId`, `propertyId`, title = request type label, place = property address. Owner requests (no lease) get no button – offers go to the tenants of a lease.
- **Handover protocol, draft:** in the same **More** menu; data `leaseId`, `handoverProtocolId`, title and place as above.

All actions are shown with `canEditTasks()` and not on archived properties; the dialogs are lazy-loaded as on the ticket page. The calendar reloads its data when opened next; the object pages do not list appointments (not part of the original plan).

### L44 – Hint for overlapping appointments

**Original plan.** Requirement 177 line 24: "Overlapping appointments of a participant are allowed; the dialog shows a hint."

**Today.** No overlap check anywhere (`appointment-dialog.ts`, `AppointmentService`).

**Change (frontend only).**
- While the dialog is open, it loads `getCalendar` for the chosen day (`from = to = day`, `mine = false`, existing endpoint, all staff may read) whenever the day changes, and compares in the browser.
- Overlap: another appointment with status `PLANNED`, not the one being edited, whose time range intersects the chosen one (`start < otherEnd && otherStart < end`; an all-day appointment covers the whole day), and that shares a participant – a chosen staff user (`userId`) or a chosen contact (`contactId`).
- The hint is an `ot-notice` (tone `info`) above the buttons: "Overlaps: 10:00–11:00 Heizungswartung (Max Muster, Mia Manager)" – one line per overlapping appointment, naming only the shared participants (`appointments.overlaps`). Saving stays possible.
- The comparison is a pure function `overlapping(appointments, candidate)` in `calendar/calendar.ts`.

### L75 – Help screenshots of the calendar

**Original plan.** Requirement 177 line 49: "screenshots (calendar month/week, dialog, portal slots, mobile)".

**Today.** `help-screenshots/calendar.spec.ts` shoots only `calendar-month.png` and `calendar-offer.png`; `portal-tenant.md#appointments` has no picture.

**Change.** In `help-screenshots/calendar.spec.ts`:
- `calendar-week.png`: the calendar after switching to **Week** (demo appointments of `0141`), in `calendar.md#calendar`.
- `calendar-month.png` with `mobile: true` (the list view on phones) → `calendar-month.mobile.png`.
- `calendar-dialog.png`: **New appointment** with a title, a staff member and a contact, area = dialog, in `calendar.md#create` (after the overlap hint and the "not invited" mark exist, so the picture shows the current dialog).
- `portal-tenant-appointments.png` with `mobile: true`: login `tenant.a`, `/portal/appointments`, the open demo offer with its three slots (changeset `0141`), in `portal-tenant.md#appointments`.
- `images/mobile.json` is updated by the tool.

### Edge case – deleting an object with appointments

**Original plan.** Requirement 177 line 28: "Deleting an object deletes its appointments only after confirmation; past appointments stay as history."

**Today (really missing).** Changeset `0140-appointments.xml` lines 43–50: deleting a unit, lease, ticket, inspection or handover protocol sets the link of its appointments to empty (`ON DELETE SET NULL`); the appointments stay planned and the invited contacts are not told. Deleting a property deletes all its appointments (`ON DELETE CASCADE`) without asking and without a cancellation to the invited contacts. The delete confirmations of property, unit, lease, inspection and handover draft say nothing about appointments.

**Change (see Q216.1).**
- **Confirmation:** before the existing delete confirmation of property, unit, lease, inspection and handover draft, the page asks the new endpoint for the upcoming appointments of the object; if there are any, the confirmation text adds "2 upcoming appointments are cancelled; invited contacts are told." (`appointments.deleteCancels`, with count).
- **Backend:** `GET /api/v1/appointments/upcoming?propertyId=|unitId=|leaseId=|inspectionId=|handoverProtocolId=` (exactly one parameter; `operationId = "listUpcomingAppointments"`, `@Tag(name = "Appointments")`, readable by all staff) returns the planned appointments of the object that start now or later.
- **On delete:** the owning services publish a shared event `org.opentenancy.shared.appointment.ObjectDeleting(String objectType, long objectId)` before deleting (`PropertyService.delete`, `UnitService.delete`, `LeaseService.delete`, `InspectionService.delete`, `HandoverService.delete`); `AppointmentService` listens in the same transaction and cancels the upcoming planned appointments of the object as `cancel` does today (status `CANCELLED`, cancellation email with .ics to the invited contacts through the outbox, staff notified). Open offers linked to a deleted handover draft are withdrawn the same way. Past appointments stay (links emptied as today); for a property they are deleted with it as today (a property can only be deleted without units, so it has no history worth keeping).
- Tickets cannot be deleted; nothing changes for them.

### L5 – Warning on the lease page: keys still issued

**Original plan.** Requirement 176 line 29: "Lease ends while keys are issued: the lease page shows a warning …"

**Today.** `lease-detail-page.html` shows warnings for missing tenants and deposit only (lines 81–90); the held keys are listed in the tab **Meters** (`ot-held-keys`, `keys/lease-keys.ts`) without any warning.

**Change (frontend only).** When the lease has an end date and its status is `TERMINATED` or `ENDED`, and `listLeaseKeys` returns at least one key, the page shows below the other warnings an `ot-notice` tone `warning` (`data-testid="warning-keys-issued"`): "3 keys are still issued to this lease, which ends on 31.03.2027." / "… which ended on …" (`leases.warnings.keysIssued`, `keysIssuedEnded`), with a link "Keys" to the tab **Meters** where they are listed. It disappears when the keys are returned (by the register or the move-out protocol).

### L42 – Move-out process step "Return keys"

**Original plan.** Requirement 176 line 29: "… the move-out process step 'Return keys' lists them."

**Today.** The shipped template `TERMINATION` in `backend/src/main/resources/processes/shipped.json` has the step "Move-out handover protocol with meter readings and keys" (action `HANDOVER` / `MOVE_OUT`) but no key step; no action kind lists keys.

**Change.**
- New action kind `RETURN_KEYS` (no parameter). New step in `TERMINATION`, right after the move-out protocol: "Take back all keys of the register" / "Alle Schlüssel aus dem Schlüsselbuch zurücknehmen", `offsetDays` 0, `fromStart` false, `optional` true (properties without key register skip it), assignee `RESPONSIBLE`, description "Keys still issued to the lease are listed here." / "Noch an das Mietverhältnis ausgegebene Schlüssel stehen hier."
- **Ticks itself off:** `KeyService` publishes `ProcessSignal.lease("RETURN_KEYS", null, leaseId, null, null)` after a return (`giveBack`) or a completed move-out protocol (`onHandoverCompleted`) when the lease has no issued key left.
- **Lists the keys:** `pages/processes/process-steps.ts` shows `<ot-held-keys [leaseId]>` under an open step with action `RETURN_KEYS`; the step button leads to the property tab **Keys** (`stepAction` in `processes.ts`: `page(['/properties', propertyId], 'keys')`). `ACTION_KINDS` gets `RETURN_KEYS: []` so own templates can use it; i18n `processes.actions.RETURN_KEYS` ("Return keys" / "Schlüssel zurücknehmen").
- Processes already running keep their steps; own copies of the template are not changed (decision 158).

### L43 – Locks with places, several keys at once, counts

**Original plan.** Requirement 176 line 16: locks are "free names, optionally linked to a unit or building"; line 17: "'Add keys' creates several at once"; line 22: "the tab lists key types with the number of keys in stock/issued/lost and the holders".

**Today.** The API supports all of it (`KeyController.LockRequest(name, buildingId, unitId)`, `AddKeysRequest(count 1–50)`, `KeyService.validate` checks the places). The UI does not: `keys/key-dialogs.ts` (`KeyTypeDialog`) edits locks as a text area of names (line 255) and so even drops existing links when a type is saved; `keys/key-register.ts:385` adds `count: 1`; the key type header shows no counts.

**Change (frontend only).**
- **Locks:** `KeyTypeDialog` lists the locks as rows: **Name** and **Place** (select: "–", the buildings, the units of the property; one of them), a remove button, and **Add lock**. Existing links are kept. Buildings come from `getProperty`, units from `listUnits` (loaded by `KeyRegister` and passed in `KeyTypeDialogData`). The register shows "Opens: House door (Haus A), Flat 3 (W3), Cellar 3".
- **Add keys:** the button opens a small `AddKeysDialog` (in `key-dialogs.ts`): **Number of keys** 1–50, default 1; it calls `addKeys` with that count.
- **Counts:** the header of each key type shows "2 in stock · 1 issued · 1 lost" (only counts above zero; destroyed keys not counted) – computed from `type.keys`, `keys.counts.*`.

## Implementation plan
1. **Backend (appointments):** `AppointmentRepository.upcoming(Links, Instant now)`; `AppointmentService.upcoming(...)` and `@EventListener onObjectDeleting(ObjectDeleting)` (cancel as `cancel` does; withdraw open offers of a handover protocol via `AppointmentOffers`); `AppointmentController` endpoint `listUpcomingAppointments` (exactly one parameter, else 400 `FieldValidationException("objectId", "ExactlyOne")`).
2. **Backend (shared and owners of objects):** `shared/appointment/ObjectDeleting` record (types `PROPERTY`, `UNIT`, `LEASE`, `INSPECTION`, `HANDOVER_PROTOCOL`; no personal data); publish it in `PropertyService.delete`, `UnitService.delete`, `LeaseService.delete`, `InspectionService.delete`, `HandoverService.delete` before the row is deleted.
3. **Backend (keys and processes):** `KeyService` signals `RETURN_KEYS`; `KeyRepository.issuedCount(leaseId)`; new step in `processes/shipped.json`. No changeset (action kinds are free text; the shipped hash changes on its own).
4. **OpenAPI:** regenerate `backend/openapi.yaml`.
5. **Frontend:** `appointment-dialog.ts` (notInvited notify, no-email mark, overlap hint, exported `openAppointmentDialog`); `calendar/calendar.ts` (`overlapping`); entry points in `lease-detail-page.html/.ts`, `unit-detail-page.html/.ts`, `property-detail-page.html/.ts`, `inspection-list.ts`, `handover-editor-page.html/.ts`, `request-detail-page.html/.ts`; delete confirmations of the same pages (the handover draft is deleted in `handover/handover-section.ts:221`) ask `listUpcomingAppointments` first; `lease-detail-page` keys warning; `process-steps.ts`, `processes.ts`; `key-dialogs.ts`, `key-register.ts`.
6. **i18n en/de:** `appointments.notInvited`, `appointments.noEmail`, `appointments.overlaps`, `appointments.deleteCancels`, `leases.warnings.keysIssued`, `leases.warnings.keysIssuedEnded`, `processes.actions.RETURN_KEYS`, `keys.addKeysTitle`, `keys.fields.place`, `keys.addLock`, `keys.counts.IN_STOCK|ISSUED|LOST`, `keys.noPlace`.
7. **Help, screenshots, "What's new", website** (see below).

## Tests
- `AppointmentIntegrationTest`: `listUpcomingAppointments` returns planned future appointments of a unit only (not past, not cancelled, not of another unit); two parameters → 400; deleting a unit with an upcoming appointment with an invited contact → appointment `CANCELLED`, a cancellation email in the outbox, the past appointment of the unit kept with empty unit link; deleting a handover draft withdraws its open offer; isolation (other organization not seen).
- `KeyIntegrationTest`: returning the last issued key of a lease completes the open `RETURN_KEYS` step of a running `TERMINATION` process; returning one of two keys does not; a completed move-out protocol returning all keys completes it.
- `ProcessIntegrationTest`: positions after the move-out step shift by one (update the indexes used for `TERMINATION`); the shipped template contains the new step in both languages.
- Vitest: `calendar.spec.ts` (`overlapping`: same staff user, same contact, all-day, touching ends do not overlap, cancelled and own appointment ignored; dialog shows the hint; `notInvited` shows the notify; chip mark for `hasEmail = false`); a spec for each new entry point at least for lease and handover (dialog opened with the links and defaults); `processes.spec.ts` (`stepAction` for `RETURN_KEYS`); key dialogs (lock rows send `buildingId`/`unitId`, existing links kept; add-keys count; counts text); lease page keys warning.
- E2E (`e2e/calendar.spec.ts`): plan an appointment from a lease page with a contact without email → the "not invited" message appears; `e2e/keys.spec.ts`: add three keys at once and see "3 in stock".
- Help: `help-content.spec` after the help changes.

## Acceptance criteria
- [ ] Given a contact without email among the participants, when the appointment is saved with invitation, then the user sees "Not invited (no email): <name>", and the reopened appointment marks that contact.
- [ ] Given a lease, unit, property, inspection or draft handover protocol, then "Plan appointment" opens the dialog with title, place and links of the object; the saved appointment carries the link.
- [ ] Given an open request of a tenant or a draft handover protocol, then "Offer appointments" offers slots to the tenants of the lease; the offer carries the request or protocol.
- [ ] Given a staff member with an appointment 10:00–11:00, when a new appointment 10:30–11:30 with the same staff member is entered, then the dialog shows the overlap hint and saving still works.
- [ ] Given a unit with an upcoming appointment, when the unit is deleted, then the confirmation names the appointment and, after confirming, it is cancelled and the invited contacts get a cancellation; past appointments stay.
- [ ] Given a terminated lease with an issued key, then the lease page warns; after the key is returned the warning is gone and the step "Take back all keys of the register" of the running move-out process is done.
- [ ] Given a key type, then locks can be linked to a building or unit, "Add keys" adds the chosen number, and the header shows the counts in stock, issued and lost.
- [ ] The help shows the calendar week, the appointment dialog, the portal slot booking and the phone view.

## User documentation
- `calendar.md` (en, de): `#create` – step 1 lists the places ("**Plan appointment** on a lease, unit, property, inspection, handover protocol or ticket – title, place and participants are filled in"), step 4 stays true, new sentence on the overlap hint; `#offer` – step 1 "on a ticket, a request of a tenant, a draft handover protocol or in the lease"; `#good-to-know` – deleting an object cancels its upcoming appointments after confirmation; screenshots `calendar-week.png` in `#calendar`, `calendar-dialog.png` in `#create`, `calendar-month.mobile.png`.
- `portal-tenant.md#appointments` (en, de): screenshot `portal-tenant-appointments.png` (+ mobile).
- `leases.md`, `units.md`, `properties.md`, `inspection-plan.md`, `handover-protocols.md`, `requests.md` (en, de): one sentence each with a link to `calendar.md#create` or `calendar.md#offer`; `leases.md#end`: the keys warning.
- `keys.md` (en, de): `#register` step 3 (locks as rows with **Place**), step 4 (**Add keys** with a number), counts per key type; `#good-to-know`: the lease warning and the process step; screenshot `keys-register.png` retaken (counts and places).
- `processes.md` (en, de): `#automatic` table row "Return keys | the last key issued to the lease is returned"; `#shipped` table: "return keys" in the list of "Termination and move-out".
- **What's new** (one entry): "Plan appointments from leases, units, properties, inspections and handover protocols; offer appointments on requests and handovers; overlap hint; key register with places of locks, several keys at once and counts; reminder of keys not returned." Website: `website/src/features.ts` texts of calendar and keys (both languages) and `npm run website:screenshots` if the calendar or keys pages are shown there; otherwise label `no-website`.

## Not included
- Lists of appointments on the object pages; recurring appointments; a backend overlap check.
- Appointment slots for owners (offers go to the tenants of a lease, decision 486).
- Changing existing running processes or own process templates.
- An action "Destroyed" for keys (deviation of requirement 176 stays).
- Using the unit link of locks to filter the keys offered in a move-in protocol (requirement 176 offers all keys in stock of the property; unchanged).

## Open questions
- **Q216.1 – Deleting an object with upcoming appointments.** Options: (a) keep them as today (unlinked, still planned, nobody told; for a property silently deleted); (b) cancel the upcoming ones after the confirmation names them, with a cancellation to invited contacts, and keep past ones (for a property they go with it); (c) delete them all.
  *Recommendation: (b)* – it is the closest to "deletes its appointments only after confirmation; past appointments stay", and invited people are not left waiting.
- **Q216.2 – Participants prefilled from a lease or handover protocol.** Options: (a) the current tenants of the lease are prefilled as contacts (and invited by email by default, as all contacts); (b) nothing is prefilled.
  *Recommendation: (a)* – a handover or a visit concerns the tenants; the user can remove them before saving.
- **Q216.3 – "Return keys" step optional.** The new step of "Termination and move-out" is optional and ticks itself off when the last key of the lease is returned.
  *Recommendation: as proposed* – organizations without key register skip it.

## Decisions (2026-12-15)
All open questions answered as recommended: Q216.1 → decision 614, Q216.2 → decision 615, Q216.3 → decision 616.

## Implementation notes
- **Deleting objects (L-edge case, decision 614):** the property's upcoming appointments are cancelled (cancellation emails go to the outbox) before the property and its appointments are deleted, so invited contacts are told in this case too. Staff taking part get a notification "cancelled" – `cancel` from the calendar still does not notify staff; only the deletion does, as this plan asks. If the count of upcoming appointments cannot be loaded, the delete confirmation simply shows no extra line.
- **Request page:** `RequestResponse` has no archive flag, so the **Offer appointments** button on a request is not hidden for archived properties (it is shown for open requests with a lease and `canEditTasks()`); the backend refuses offers on archived properties as before.
- **Inspection:** besides address and unit, the place adds the inspection's own place (e.g. "Heizungskeller") when it has one.
- **Current tenants (decision 615):** tenants without an end date or with an end date today or later, so a tenant who moves in later is included.
- **Return keys step (decision 616):** a completed move-out protocol also ticks the step off when no key of the register was ever issued to the lease ("all keys returned" holds then); the step is the 7th step of "Termination and move-out", right after the move-out protocol.
- **Wording:** the English key warning puts the number last ("Keys still issued to this lease, which ends on …: 1"), so it needs no plural form.
