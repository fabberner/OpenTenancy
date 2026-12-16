# Feature: Notes visible on the overview

- **Phase:** 21 – Usability, history and operation, item 5
- **Status:** Approved (2026-12-01, phase 21); done

## Goal
Notes on properties, units, contacts (tenants, owners) and leases exist today as "New note" in the communication tab, where they are easy to miss. Afterwards the overview of each record shows its notes, important ones can be pinned, and a note is added in one click.

## Users and roles
- **Read:** everyone who sees the record's communication today.
- **Add, pin, edit, delete:** as for notes today (master-data write permission); personal data in notes follow the existing rules.

## Flow (main scenario)
1. **Notes card** on the overview of property, unit, contact and lease:
   - pinned notes first (with a pin icon), then the three newest;
   - "Add note" opens the existing note dialog; "All notes" leads to the communication tab, filtered to notes.
2. **Pin:** a note can be pinned and unpinned in the card and in the communication timeline; at most five pinned notes per record (a sixth asks to unpin one).
3. **Lists:** the property and contact lists show a small note icon when the record has pinned notes, with the first pinned note as tooltip.

## Edge cases and error cases
- **Notes on child records:** a property's card shows only its own notes; the communication tab keeps the switch "Only this object".
- **Long notes** are cut after three lines with "Show more".

## Data
- `contact_note_link` (a note linked to a property, unit, contact or lease): new column `pinned_at timestamptz null`, so a note is pinned per object (Liquibase changeset, audit fields unchanged).

## Acceptance criteria
- [ ] The overview of property, unit, contact and lease shows the notes card; adding a note there shows it at once.
- [ ] Pin and unpin; the sixth pin is refused with a message; pinned notes come first.
- [ ] The list icon appears for records with pinned notes.
- [ ] Unit, integration and E2E tests; axe passes.

## User documentation
- **Help:** "Communication" (notes, pinning), the overview sections of the detail chapters; screenshots.
- **What's new:** "Notes on the overview".

## Not included
- Reminders on notes (tasks do that), notes in the portal.

## Open questions
None.

## Implementation notes (2026-12-01)
- **Data:** changeset 0113 – `contact_note_link.pinned_at`; a note is pinned per object it concerns.
- **API:** `GET /notes/card` (pinned notes by pin time, then the three newest others), `PUT`/`DELETE /notes/{id}/pin` with the object (`NOTE_PIN_LIMIT` for a sixth, 404 for a note not linked to the object), `pinned` in timeline entries of notes linked to the object, `pinnedNotes` (a count, no content) in the property and contact lists.
- **UI:** `pm-notes-card` on the overview of property, unit, contact and lease (users with access to personal data, as the notes themselves); pin/unpin in the card and the timeline; "Show more" for long notes; "All notes" opens the communication tab; a pin icon in the property and contact lists.
- **Deviation:** "All notes" opens the communication tab without pre-selecting the type "Note" (its filter is local to the timeline); the timeline shows the notes first anyway when the filter "Note" is chosen.
- **Tests:** `NoteIntegrationTest` (pin per object, card order, timeline flag, list count, limit of five, 404, accountant 403), unit tests of the card, the timeline action and the list icon, E2E (add, pin, list icon, clean-up).

## Implementation plan
- Changeset `NNNN-note-pinned.xml`; `NoteService.pin/unpin`, endpoint `PUT/DELETE …/notes/{id}/pin`; list queries get `hasPinnedNote`.
- Frontend `notes-card.ts` used by the four overviews; timeline action "Pin".
