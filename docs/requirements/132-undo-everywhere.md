# Feature: Undo that is understood, on more records

- **Phase:** 22 – One interface and global search, item 2
- **Status:** Approved (2026-12-02, phase 22); done

## Goal
An administrator can rely on "Undo": an entry already undone says so, the error messages are true, and undo works on the other master data, not only on properties, units, leases and contacts.

## Users and roles
Administrators (only they see the history, decision 364).

## Flow (main scenario)
1. **Undone entries:** an entry that was undone shows "Undone by … on …" and no undo button; the undo entry links back to it. Undoing the undo is possible (it is an ordinary change).
2. **True messages:** the server tells apart "already undone" (`AUDIT_ALREADY_UNDONE`), "a field was changed again later" (names the field and the later entry, which the panel scrolls to) and "cannot be undone".
3. **More records (decision 373):** buildings, addresses and bank accounts of contacts, managed bank accounts, meters (not readings), tickets (title, description, priority, responsible, cost limit – not the status, which has its own history), owners' associations, cost types and allocation rules.
4. **Not undone:** bookings, payments and charges (cancelled instead), deletions, creations, masked values (as before).

## Edge cases and error cases
- **Field changed again, then that change undone:** the earlier entry can be undone (the current value equals its new value again) – covered by a test, because the report of 2026-12-02 named this case.
- **Undo that would break a rule** (e.g. an end date before the start): the domain validation refuses it with its usual message.
- **Record deleted since:** "cannot be undone – the record no longer exists".

## Data
- `audit_entry.undoes_id` (bigint, nullable): the entry an UNDO entry undid; set by the undo service through a transaction setting read by the audit trigger (changeset).
- Index on `undoes_id`.

## Acceptance criteria
- [ ] After undoing an entry it shows "Undone by … on …" and no undo button; a second undo call answers `AUDIT_ALREADY_UNDONE`.
- [ ] Two changes of one field, undo the later, then the earlier: both succeed (integration test).
- [ ] Each table of the list above has an `UndoTarget` with an integration test (change, undo, value restored, UNDO entry written).
- [ ] The changed-again message names the field and jumps to the later entry.

## User documentation
- **Help:** "Audit log › Undo a change" – what can be undone (table), undone entries, messages.
- **What's new:** "Undo on more records".

## Not included
- Undo of deletions and bookings; undo by other roles.

## Open questions
None.

## Implementation plan
- Changeset `NNNN-audit-undoes.xml` (column, index, trigger reads `pm.audit_undoes`); `AuditUndoService` sets it, checks "already undone" first.
- `AuditLogRepository.Entry` gains `undoneBy`/`undoneAt` (left join on `undoes_id`); API fields `undone`, `undoneAt`, `undoneByName`.
- New `UndoTarget`s in the modules (`BuildingUndo`, `ContactAddressUndo`, `ContactBankAccountUndo`, `ManagedBankAccountUndo`, `MeterUndo`, `TicketUndo`, `CommunityUndo`, `CostTypeUndo`, `AllocationRuleUndo`).
- History panel: "Undone" badge, scroll to the later entry; tests (unit, integration, E2E for one flow).

## Implementation notes (2026-12-02)
- **Data:** changeset `0115-audit-undoes` adds `audit_entry.undoes_id`; the trigger fills it from `pm.audit_undoes`, which `AuditUndoService` sets next to `pm.audit_action` for its transaction.
- **Undone:** an entry counts as undone while an UNDO entry names it and that undo is not undone itself (`AuditLogRepository.withUndone`); the API adds `undoesEntryId`, `undoneAt`, `undoneByName`, `undoneByEntryId`. An UNDO entry can be undone (the change applies again).
- **Messages:** `AUDIT_ALREADY_UNDONE`; `AUDIT_CHANGED_AGAIN` carries `field` and `laterEntryId`, and the history panel highlights and scrolls to that entry.
- **Targets:** `BuildingUndo`, `ContactAddressUndo`, `ContactBankAccountUndo` (BIC and account holder; the IBAN is masked), `ManagedBankAccountUndo` (name and BIC; the CSV mapping is not logged), `MeterUndo`, `TicketUndo` (not the status, not the property), `CommunityUndo`, `CostTypeUndo`, `AllocationRuleUndo` (units and key parts stay).
- **Report of 2026-12-02:** undoing the later change and then the earlier one works (integration test); the misleading message came from the undo button still shown on an entry that was undone already.
- **Tests:** `AuditUndoIntegrationTest` (undone state, second undo, undo of the undo, later then earlier with the named field), `UndoTargetsIntegrationTest` (one change and undo per new table), unit tests of the entry, E2E of the undone state.
