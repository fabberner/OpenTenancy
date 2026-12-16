# Feature: Ticket and bill from a document

- **Phase:** 31 – Actions from documents: ticket and termination, item 1
- **Status:** Done (2026-12-06, phase 31), approved 2026-12-05 (decisions 453, 454)

## Goal
A letter becomes work: a tenant's defect report, a contractor's quote or a neighbour's complaint becomes a ticket with the letter attached, and an invoice uploaded or received by email becomes a bill – from wherever the document is, not only from the Paperless inbox.

## Users and roles
- "Create ticket": users who may create tickets (`MASTER_DATA_WRITE`: ADMIN, MANAGER, CLERK).
- "Record as bill": `ACCOUNTING_WRITE` (ADMIN, MANAGER, ACCOUNTANT), as requirement 165.
- In the Paperless inbox additionally `DOCUMENT_INBOX`.

## Flow (main scenario)
1. **Where:** the menu of a document (documents sections of property, unit, contact, lease; "Documents" › "All documents") and the actions of an inbox document offer "Create ticket" and "Record as bill" (decision 453). Documents of tickets and bills do not offer the action that already applies to them.
2. **Create ticket:** the ticket dialog opens prefilled:
   - title = the document's description or title (Paperless), otherwise the file name without extension;
   - property and unit = those of the document; for a contact or lease document the lease's property and unit; in the inbox the Paperless tag suggestion (requirement 164);
   - reporter = the contact of the document, the lease's first tenant, or in the inbox the contact assigned to the correspondent (decision 454);
   - description = the first 500 characters of the recognized text (requirement 167) when there is one, editable;
   - ticket type, priority: chosen by the user.
   Each prefilled field shows "From the document" / "Suggested".
3. **Saving:** the ticket is created; a stored document is linked to the ticket as additional reference (it stays where it was – the property's or lease's documents still list it); an inbox document is filed with the ticket (stored as ticket document, tags switched, filing recorded with `ticket_id`).
4. **Record as bill from a stored document:** the bill dialog (requirement 165) opens with the document as attachment instead of an upload; values from the recognized text are **not** parsed (decision 432 stays); vendor = document's contact if it is a service provider; the bill links the existing document instead of storing a copy.

## Edge cases and error cases
- **Document of an archived property:** actions not offered (read-only).
- **Document already linked to a ticket:** "Create ticket" still possible (a letter can concern two tickets), the dialog says "Already linked to T-000012".
- **Document already the document of a bill:** "Record as bill" shows "Belongs to bill …" with a link instead.
- **Inbox document filed concurrently:** 409 as in requirement 164.

## Data
- `ticket_document` (tenant-scoped, RLS, audit fields): `ticket_id`, `document_id` (both FK cascade), unique pair – links an existing document to a ticket without moving it.
- `paperless_filing.ticket_id` (FK set null).
- `bill.document_id` (exists) may point to a document of another target (the bills module already reads it by ID).

## Acceptance criteria
- [x] Create ticket from a property document: prefill, saved ticket lists the document, the property still lists it (integration test, E2E).
- [x] Create ticket from an inbox document: filed with the ticket, tags switched (integration test with `FakePaperless`).
- [x] Record as bill from an uploaded PDF: the bill links the existing document, no copy stored (integration test).
- [x] CLERK sees "Create ticket" but not "Record as bill"; ACCOUNTANT the opposite (Vitest).
- [x] Ticket detail shows linked documents next to its own (Vitest).

## User documentation
- **Help:** "Documents" (actions), "Tickets" (from a letter), "Bills" (from a stored document), "Paperless-ngx" (inbox actions).
- **Screenshots:** document menu with actions; prefilled ticket dialog.
- **What's new:** "Tickets and bills from documents".
- **Website:** feature list entry.

## Not included
Parsing values from the recognized text; creating contacts from a letter.

## Implementation plan
1. **Changeset** `0132-ticket-document.xml` (`ticket_document`, `paperless_filing.ticket_id`).
2. **Backend:** `GET /documents/{id}/ticket-proposal`, `POST /tickets` accepts `documentId` (links it), `GET /tickets/{id}` lists linked documents; `PaperlessInboxService` ticket filing (`/paperless/documents/{id}/ticket-proposal`, `/ticket-filing`); bills: `POST /bills` accepts `documentId` of an existing document.
3. **Frontend:** document menu actions in `document-section` and `documents-page`; ticket dialog `prefill`; inbox actions; bill dialog with existing document.
4. **Tests, help, screenshots** as above.

## Implementation notes
- **No ticket type:** tickets have a priority, no type; the user chooses the priority (and place, component, assignee) in the ticket dialog.
- **Inbox:** "Create ticket" saves the ticket first, then files the Paperless document with the ticket as target (`ticketId` in the filing request, category from the suggestion or LETTER); the filing record points to the stored document, so `paperless_filing.ticket_id` was not needed.
- **Link:** `ticket_document` (changeset 0132, audit log, exported with the data) lists a stored document with a ticket; the ticket's documents section shows its own and linked documents. Deleting a linked document in the ticket section deletes the document itself (it is the same document).
- **Bills:** `BillRequest.documentId` already existed; it now also accepts documents of the property's leases and tickets and documents of contacts (e.g. an invoice stored with the vendor). The dialog shows the document's name instead of an upload; for a contact document the contact is suggested as vendor.
- **Menu:** the document rows have "More actions" (create ticket, record as bill, send to Paperless – the paper plane of requirement 169 moved into it), in the documents sections and in "All documents".
