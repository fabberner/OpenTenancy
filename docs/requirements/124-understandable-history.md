# Feature: Understandable history with undo

- **Phase:** 21 – Usability, history and operation, item 4
- **Status:** Approved (2026-12-01, phase 21); done

## Goal
The history of a record reads like a sentence ("Mia Manager changed the rent from 800,00 € to 850,00 €") instead of column names and ids, and an administrator can take back a single change of master data.

## Users and roles
- **See the history:** administrators, as today (requirement 025).
- **Undo:** administrators (recommendation Q-21.3).

## Flow (main scenario)
1. **Where:** a "History" button in the page header (item 3) opens a side panel with the entries, newest first; the audit log page in the settings uses the same entry display. The expansion panel is gone.
2. **One entry:**
   - head: time, person, action in words ("changed", "created", "deleted") and the object ("Ownership of WE 03 – Olivia Ahorn");
   - changed fields with their **form labels** ("Rent", "Valid from") instead of column names;
   - values **formatted like the form**: money, dates, yes/no, enums in words ("Head principle" instead of `HEAD`), and **references by name** ("Property Ahornweg 5" instead of `property id 5`);
   - technical fields are left out (`id`, `tenant_id`, `version`, audit fields, `cover document id` becomes "Cover picture");
   - "created" shows the main fields only (name, address, amounts), not every column.
   - Entries of the same person within one minute on the same object are one entry.
3. **Undo a change:**
   - an entry of action "changed" on a master-data table has "Undo" (administrators);
   - a confirmation lists the fields and the values that come back;
   - the server sets exactly those fields back, checks the record's current values against the entry's new values (if a field was changed again since, it is refused with "Changed again since – undo the later change first"), uses the normal service with its validation and permission, and writes a new audit entry "undone";
   - fields the audit log masks or excludes (IBAN, ID card number, passwords …) cannot be undone; the dialog says which ones stay.
4. **Master-data tables** with undo: property, building, unit, component, contact, lease (data fields, not charges), ownership, cost type, meter (not readings), template texts. Bookings, statements, letters sent, payments and deletions have no undo – bookings are cancelled with the existing functions.

## Edge cases and error cases
- **Validation:** the old value may be invalid today (e.g. a rule added since); then the normal error message is shown.
- **Dependent changes:** undoing a property's country does not change its leases; the confirmation says nothing beyond the fields.
- **Concurrent edits:** the record's version is checked as in every update.

## Data
- `audit_entry`: no change; labels and value formats come from a new display table in the frontend (field → label key, format) and a backend lookup for reference names (`AuditReferenceResolver`: table + id → label, with the user's permissions).
- New action `UNDO` in the audit log (written by the normal update with a marker).

## Acceptance criteria
- [ ] No column names, ids of references or raw enum values appear in the history of property, unit, contact and lease (a unit test checks that every audited column of these tables has a label or is excluded).
- [ ] The history is a side panel from the header; no expansion panel.
- [ ] Undo of a rent change: hand-checked example – rent 800,00 → 850,00 by Mia, undo by Alice: rent 800,00, audit entries "changed" and "undone"; a second undo is refused.
- [ ] Undo is refused when a field was changed again, for masked fields, and for non-admins (403).
- [ ] Backend integration tests for the undo endpoint with tenant isolation.

## User documentation
- **Help:** "Organization settings › Audit log" and a new section "History of a record" (what is shown, how to undo, what cannot be undone).
- **What's new:** "History in words, with undo".

## Not included
- Restoring a whole record to a point in time; restoring deleted records.

## Open questions
Q-21.3, see `phase-21.md`.

## Implementation notes (2026-12-01)
- **Display:** `audit-format.ts` – form labels (`audit.fields.*`, 163 columns, both languages), the record's id hidden, enums through the translations of the forms (`table.column` → prefix), money, dates, yes/no; references (`*_id`) named by the backend (`oldLabel`, `newLabel`); 64 missing table names added. `AuditLabelsIntegrationTest` checks that every audited table has a name and every column of the histories of property, unit, contact and lease a label, in both languages.
- **Undo:** `POST /api/v1/audit-log/entries/{id}/undo` (`AUDIT_UNDO`, administrators), `undoableFields` in every entry; ADR-044; changeset 0112 (action UNDO). Hand-checked in `AuditUndoIntegrationTest`: "Lindenhof" → "Lindenhof Nord" by the manager, undone by the administrator: name "Lindenhof", newest entry UNDO by the administrator; a second undo is refused (`AUDIT_CHANGED_AGAIN`).
- **Deviations:**
  - Undo for property, unit, contact (without personal details, which are masked) and lease data; building, component, ownership, cost type, meter and template texts need their own `UndoTarget` later.
  - Contact references stay numbers ("Contact 27"), as decision 85 requires for the audit log.
  - Entries of the same person within a minute are not merged: each entry keeps its own undo.
  - The hand-checked example uses a rename instead of a rent change: rents are rent terms, which have their own functions in the lease.

## Implementation plan
- **ADR-044:** undo through the audit log – field-level, via the domain services, never by writing audit values directly into tables.
- Backend: `POST /api/v1/audit/entries/{id}/undo` (`AuditUndoController`, `Permissions.AUDIT_UNDO` for ADMIN), per table an `UndoTarget` that maps fields to the service's update command; reference names in `GET …/history`.
- Frontend: `audit-fields.ts` (labels, formats, exclusions), `audit-entry` rewrite, `history-panel` (side sheet), undo dialog; unit tests and an E2E.
