# Feature: Contact notes and communication timeline

- **Phase:** 16 – Communication and data, item 2
- **Status:** Done (2026-11-30)

## Goal
- **Today:** calls, emails from the own mailbox and conversations are not recorded anywhere. Letters and outgoing emails are scattered across their own lists.
- **Afterwards:**
  - staff record a **note** at a property, unit, tenant, owner (contact) or lease: a call, an email (typed or uploaded as `.eml`) or a conversation;
  - each of these objects shows **one communication timeline** with notes, letters, emails and dispatches (decision 268).

## Users and roles
- **Read:** staff with `PERSONAL_DATA_READ` (ADMIN, MANAGER, CLERK). Notes are about persons; ACCOUNTANT and READONLY see neither notes nor the tab.
- **Create, edit, delete:** `LETTER_WRITE` (ADMIN, MANAGER, CLERK).
- **Portals:** never. No portal endpoint reads notes.

## Flow (main scenario)
1. **Tab "Communication"** on the pages of property, unit, contact and lease (requirement 044), with "New note".
2. **New note:**
   - kind: call, email, conversation, other;
   - direction: incoming, outgoing (not for conversation and other);
   - date and time (default now);
   - subject (required, 200 characters), text (optional, 10,000 characters, plain text);
   - concerns: the object of the page, plus optionally further objects. For example, a call of a tenant about the heating of the house is recorded at the tenant and at the property. The dialog proposes the lease, unit and property of a tenant.
   - optional "Create follow-up task" (title, due date, assignee; Q-N3).
3. **Email as `.eml`:**
   - drag the file onto the dialog, or choose it;
   - subject, date, sender and recipients are filled from the file, and the text from its plain-text part (otherwise from the HTML part, converted to text);
   - the sender's email address is matched to a contact and proposed as "concerns";
   - attachments become documents of the first object (category "correspondence"), linked to the note;
   - the `.eml` file itself is stored as a document as well, so the original can be downloaded (Q-N2).
4. **Timeline** (newest first, grouped by month):
   - notes (icon by kind, direction, subject, first lines of the text, author);
   - letters (requirement 019) with link to the PDF;
   - outgoing emails of the outbox with status;
   - dispatches (requirement 092) with read status;
   - filter chips by kind, and a search in subject and text.
5. **Edit and delete:**
   - a note can be changed and deleted by users with `LETTER_WRITE`;
   - changes appear in the audit log (who, when, which field; no texts, decision 71).

## Rules
- **Which objects show a note:**
  - every object it concerns;
  - the property additionally shows notes of its units and leases, the unit those of its leases (filter "only this object" switches it off);
  - a contact shows its notes and those of its leases.
- **Timeline of a property:** letters and emails of its leases and contacts are shown only if they belong to a lease of the property. Letters to a contact without a lease belong only to the contact.
- **Deletion concept (decision 268):**
  - the links of a deleted contact or lease are deleted with it;
  - a note that concerns nothing else is deleted with it, together with its `.eml` and attachment documents;
  - a note that also concerns a property or unit stays there **without** the personal link. Its text can still name the person; the help points this out, and the deletion dialog of a contact names the number of such notes and offers to delete them too (Q-N1).
- **Personal data:** note texts and email contents are never logged; `toString()` of the records is redacted; search runs in the database (`ILIKE`), not in the logs.
- **`.eml` safety:**
  - at most 25 MB, MIME parsed with Jakarta Mail (already a dependency, Angus Mail);
  - HTML is never rendered, only converted to text;
  - attachments go through the same type check as uploads (PDF, JPEG, PNG, WebP; other types are refused with the file name in the message).

## Edge cases and error cases
- **`.eml` without plain-text and HTML part, or unreadable:** "This file could not be read"; the note can still be typed.
- **Attachment of an unsupported type:** the note is stored; the dialog lists the attachments that were not taken over.
- **Sender unknown:** no proposal; the user chooses the objects.
- **No object chosen:** not possible; a note always concerns at least one object.
- **Concurrent edit:** `version` check, 409.

## Data
- **`contact_note`:** `id`, `tenant_id`, `kind` (`CALL`, `EMAIL`, `MEETING`, `OTHER`), `direction` (`IN`, `OUT`, null), `occurred_at` (timestamptz), `subject` (200), `body` (10,000), `email_from`, `email_to` (500 each, only for emails), `eml_document_id` (optional), `task_id` (optional, the follow-up task), audit fields.
- **`contact_note_link`:** `note_id`, exactly one of `property_id`, `unit_id`, `contact_id`, `lease_id` (typed foreign keys, check constraint as in `document`); `ON DELETE CASCADE` on each.
- **Documents:** new category `CORRESPONDENCE` with the reference `contact_note_id` (`ON DELETE CASCADE`) for `.eml` and attachments.
- **Trigger:** after deleting a link, a note without links is deleted (database function, so the deletion of a contact cannot leave orphans).

## Implementation plan
- **Database:** changeset `0104-contact-notes.xml` (tables, RLS, check constraint, trigger function with rollback), document category.
- **Backend (new module `communication` classes `ContactNoteService`, `ContactNoteController`, `ContactNoteRepository`, `EmlParser`, `CommunicationTimeline`):**
  - `POST/PUT/DELETE /api/v1/notes`, `GET /api/v1/notes/{id}`;
  - `POST /api/v1/notes/eml` reads a `.eml` file and returns the proposal (nothing stored), `POST /api/v1/notes` with the file stores note and documents;
  - `GET /api/v1/timeline?propertyId=|unitId=|contactId=|leaseId=&kinds=&q=` (`PageQuery`) merges notes, letters, outgoing emails and dispatches in the database (`UNION ALL` with one sort key);
  - follow-up task through the task service (`tickets` module API);
  - audit entries without texts.
- **Frontend:**
  - component `pm-communication-timeline` (one for all four pages), tab "Communication";
  - `NoteDialog` with `.eml` drop zone;
  - Transloco keys de/en.
- **Tests:**
  - `EmlParserTest` with sample files (plain text, HTML only, quoted-printable, German umlauts in subject and sender name, attachments, broken file);
  - integration: links and the timeline per object (property shows notes of its units and leases), deletion of a contact (note with only this link is deleted, note also at the property stays without the link), permissions (ACCOUNTANT gets 403, no portal endpoint), isolation;
  - Vitest for the dialog and the timeline;
  - E2E: a call note at a tenant, an `.eml` upload with an attachment, both visible on the property timeline.
- **Demo data:** a few notes in organization A (call of Jonas Schulz about the heating, email of a service provider).

## Acceptance criteria
- [ ] Given a tenant, when a clerk records a call at the tenant and the property, then the note appears in the timeline of the tenant, the lease, the unit and the property.
- [ ] When a `.eml` file is uploaded, then subject, date, sender and text are filled in, the sender is proposed as contact, and the attachments are stored as documents of the note.
- [ ] The timeline of a lease shows notes, letters, emails and dispatches in one list, newest first, filterable by kind.
- [ ] ACCOUNTANT and READONLY users see no tab "Communication" and get 403 from the API.
- [ ] When a contact is deleted, then its notes are deleted, except those that also concern a property or unit, which lose the link to the contact.

## User documentation
- New help chapter "Communication" (`communication.md`, de/en): notes, `.eml` upload, timeline, deletion; screenshots of the tab and the dialog.
- Links from "Contacts", "Leases", "Properties", "Letters and email".
- Legal background: notes about persons are personal data (GDPR Art. 5, 17); record only what is needed.
- "What's new" entry; website feature list and screenshots.

## Not included
IMAP or Exchange connection (decision 268); sending emails from a note; telephone system integration; notes visible in the portals; attachments of other types (Word, Excel).

## Open questions
Q-N1 to Q-N3, see `phase-16.md` (answered as recommended, decisions 277–279).

## Implementation notes (2026-11-30)
- **Backend** in `communication`: `NoteService`, `NoteRepository`, `NoteController`, `EmlParser` (Jakarta Mail, HTML converted to text without rendering). Changeset `0104-contact-notes.xml`, demo notes `0105-dev-seed-notes.xml`. Subject, text and addresses are masked in the audit log.
- **Orphan trigger:** a note without links is deleted by the trigger `contact_note_delete_orphan`. When the links of a note change, new links are added before old ones are removed, so a note is never left without links in between.
- **`.eml` in two steps:** `POST /notes/eml` reads the file and proposes the fields (nothing is stored). `POST /notes` stores the note, then `POST /notes/{id}/eml` stores the original and the attachments as documents of the category CORRESPONDENCE.
  - The documents are stored at the first contact, lease or property of the note and refer to it (`document.contact_note_id`).
  - Attachments of types that uploads do not accept are left out and named.
  - The file type `EML` is accepted only for this category.
- **Size (deviation):** a `.eml` file may have 20 MB, the upload limit of the application, instead of 25 MB.
- **Contact deletion (deviation in the mechanics, same result):** `GET /contacts/{id}/notes/summary` returns the IDs of the notes that also concern other objects. The deletion dialog asks "Keep notes" or "Delete notes too"; with the latter, those notes are deleted only after the contact was deleted, so a refused contact deletion (leases, documents) deletes no notes.
- **Follow-up task:** created by the dialog through the task API before the note, at the first contact, lease or property of the note; the note keeps `task_id`.
- **Time field:** a text field "HH:MM" instead of `type="time"`, which browsers show in the format of the operating system (e.g. "AM" on a German page).
- **Timeline:** notes, letters, emails (without those of letters, which appear with their letter) and dispatches are read with one query each and merged by time. "Only this object" switches off the notes and letters of units and leases.
- The confirm dialog got an optional label of the second button (`cancelKey`).
