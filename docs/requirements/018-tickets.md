# Feature: Damage reports and contractor orders (tickets)

- **Phase:** 4 – Operations and communication, item 2
- **Status:** Done

## Goal
Damage reports and repair orders no longer get lost in emails: every report is a ticket with place, priority, status, contractor and history, from the call of the tenant to the contractor's invoice.

## Users and roles
`ADMIN` and `MANAGER` create and process tickets; `ACCOUNTANT` and `READONLY` read (Q2).

## Flow (main scenario)
1. "Tickets" (navigation "Operations") lists tickets with filters status, priority, property, contractor and search; open tickets first, by priority and age.
2. The user records a report: property and optionally building, unit or component; title, description, priority (LOW, NORMAL, HIGH, URGENT), reporting contact (optional, Q7), reported on; photos as documents.
3. The ticket page shows the data, the history (status changes, comments, assignments, orders) and allows: comment, change status (Q6), assign a user, set a contractor.
4. Order (Q8): the user creates the contractor order from the template "contractor order" (requirement 019) – as PDF or email – with access details and an optional cost limit; the order is recorded in the history. Until item 3 is merged the order is recorded without letter.
5. The contractor's invoice is recorded as bill (requirement 012) and linked to the ticket; the ticket shows the linked bills and their sum.
6. Follow-ups are tasks (requirement 017) attached to the ticket.

## Data
**Ticket:** `propertyId`, optional `buildingId`/`unitId`/`componentId`, `number` (T-000001 per organization), `title`, `description`, `priority`, `status` (NEW, IN_PROGRESS, WAITING, DONE, CANCELLED), `reportedByContactId`, `reportedAt`, `assigneeUserId`, `vendorContactId`, `costLimit`, `orderedAt`, `doneAt`.
**TicketEvent:** `ticketId`, `type` (CREATED, STATUS, COMMENT, ASSIGNED, VENDOR, ORDERED, BILL_LINKED), `text`, `oldValue`, `newValue`, `documentId` (order letter), audit fields as author and time.
**Bill:** new optional `ticketId`.

## Rules
- Status changes follow Q6; DONE and CANCELLED tickets can be reopened (back to IN_PROGRESS); every change creates an event.
- The place must belong to the property; a component must belong to the building or unit.
- Tickets of archived properties are read-only.
- Comments and descriptions can contain personal data and are never logged.

## Implementation plan
- **Backend (`tickets`):** changesets `ticket`, `ticket_event`, `bill.ticket_id`; `TicketService` (status machine, events), controller; ticket number sequence per organization (like lease references).
- **API:** `/tickets` (paged, filters, create), `/tickets/{id}` (get, update), `/tickets/{id}/events` (list, comment), `/tickets/{id}/status`, `/tickets/{id}/order`; documents with a new reference `ticketId`.
- **Frontend:** tickets list, ticket page with history and documents, ticket dialog, ticket section on property and unit pages, bill dialog with ticket selection.
- **Tests:** status machine, events, number sequence, isolation, roles; Vitest; E2E: record a ticket, assign a contractor, finish it.
- **Demo data:** two tickets in Lindenhof (dripping tap NEW, heating failure IN_PROGRESS with contractor).

## Acceptance criteria
- [x] Tickets can be recorded with place, priority and reporter and processed through the statuses with history.
- [x] A contractor can be ordered; bills can be linked to the ticket.
- [x] Tickets and tasks of a property are visible on its page.

## Implementation notes
- **Status machine** (`TicketStatus`): NEW → IN_PROGRESS, WAITING, DONE or CANCELLED; IN_PROGRESS ⇄ WAITING; both → DONE or CANCELLED; DONE and CANCELLED reopen to IN_PROGRESS; no ticket returns to NEW. The API returns `nextStatuses`, the UI offers only these. Recording an order moves a NEW ticket to IN_PROGRESS.
- **Closed tickets** cannot be edited or ordered (`TICKET_CLOSED`) but can still be commented; tickets of archived properties are read-only (`PROPERTY_ARCHIVED`).
- **Numbers:** `T-000001`, counted per organization under a transaction-scoped advisory lock (`ticket.number`, unique per organization).
- **Place:** at most one of building and unit; a component sets the place if none is given. A component fits a building ticket if it lies in the building (also in one of its units), and a unit ticket if it lies in the unit or belongs to the unit's building (e.g. the heating).
- **History** (`ticket_event`): author and time are the audit fields; assignments and contractors are stored as names at the time of the change, the cost limit of an order in `newValue`, the access note in `text`. Linking a bill publishes `accounting.TicketBillLinked`; the ticket records `BILL_LINKED` in the same transaction.
- **Bills:** `bill.ticket_id` (ticket of the same property, else `TicketOfProperty`); the ticket shows its bills and the gross sum of the bills that are not void. The ticket page records a contractor invoice through the bill dialog with ticket and contractor preset (accountants too).
- **Tasks and documents:** `task.ticket_id` (follow-ups; the property is taken from the ticket); `document.ticket_id` with `/tickets/{id}/documents` (photos, default category PICTURE).
- **Order letter:** until requirement 019 the order is recorded in the history without letter (`ticket_event.document_id` is prepared for it).

## Not included
Tenant self-service (Phase 6), contractor portal, cost approval by owners (Phase 5), SLA times.

## Open questions
Q2, Q6–Q8 – see `phase-4.md`.
