# Phase 31 – Actions from documents: ticket and termination (phase run)

- **Status:** Done (2026-12-06, #289, #290), approved 2026-12-05 (decisions 453–458); ran right after phase 30 in the same phase run.
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** A letter in OpenTenancy (from the Paperless inbox, uploaded, scanned or an email attachment) becomes a record in one step: a defect report or contractor's quote becomes a ticket, a tenant's notice of termination sets the lease end and starts the termination process. "Record as bill" (phase 29) becomes available for every stored document, too.

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `170-ticket-from-document.md` – "Create ticket" and "Record as bill" from any document and from the inbox | phase 30 | – |
| 2 | `171-termination-from-document.md` – "Record termination": receipt date, suggested end date (§ 573c BGB), lease end, termination process | 1 | – |

## Stop points
- None expected.

## Decisions taken on 2026-12-05
| # | Item | Decision |
|---|---|---|
| 453 | all | The actions are offered for every stored document (menu of the document) and in the Paperless inbox: "Record as bill", "Create ticket", "Record termination". |
| 454 | 1 | Ticket: title from the document, property/unit from the known suggestions (document's property, Paperless tag), reporter = the contact of the document or the Paperless correspondent; the user picks the ticket type; the document is attached to the ticket. |
| 455 | 2 | Only a tenant's notice of termination; the landlord's notice is outgoing mail with its own rules (§ 573 BGB) and not part of this. |
| 456 | 2 | Receipt date = date the document came in (Paperless "added", otherwise upload date), editable. |
| 457 | 2 | OpenTenancy suggests the end date: residential leases by § 573c BGB, commercial leases by the lease's notice period, otherwise empty; always with "not legal advice – please check". |
| 458 | 2 | Confirming sets the lease end date, starts the process "Termination and move-out" on the lease with its first step done, and stores the document as letter of the lease. |

## Open questions
All answered on 2026-12-05.
