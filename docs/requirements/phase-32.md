# Phase 32 – Operations: service contracts, inspection plan and keys (phase run)

- **Status:** Approved 2026-12-06 (decisions 467–481); phases 32–34 run as one phase run.
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** The daily operation of a building gets its own records: service providers with their trades and the contracts with caretakers, cleaning and maintenance companies (terms, notice deadlines, costs), a plan of all recurring inspections and maintenance with proof (duty to maintain safety, *Verkehrssicherungspflicht*), and a register of locking systems and keys with issue, return and loss.

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `174-service-contracts.md` – trades of service providers, service contracts with terms, notice reminders, price history and bills | – | – |
| 2 | `175-inspection-plan.md` – several inspections per component and per property, catalogue, proof, overview page and PDF, order to the contractor | 1 | – |
| 3 | `176-key-register.md` – locking systems, key types, keys, issue and return with receipt, handover protocols, loss, portal | – | – |

- **Order:** contracts first, because inspections name a contract or service provider as responsible; keys last (independent).

## Stop points
- None expected.

## Decisions taken on 2026-12-06
| # | Item | Decision |
|---|---|---|
| 467 | 2 | The components of requirement 017 are extended: a component can have several inspections, each with interval, lead time (default 30 days), legal basis as text and a responsible (user, service provider or contract). Inspections without component belong to the property or a building (tree check, playground). |
| 468 | 2 | A catalogue of suggested inspections ships with the program (smoke alarms, heating, chimney inspection, elevator, playground, trees, legionella, fire extinguishers, backflow preventer, roof and gutter, lightning protection, gas pipes), marked "Suggestion – not legal advice", every value adjustable. |
| 469 | 2 | Completing an inspection records date, result (in order / defects) and optionally a proof document; with defects a ticket is suggested; inspections without proof are marked "without proof". |
| 470 | 2 | A page "Inspection plan" (Operations) lists all inspections by due date with filters, overdue in red; a PDF per property. |
| 471 | 2 | "Order" on an inspection writes the contractor order (template of requirement 019) to the responsible service provider and records it on the inspection. |
| 472 | 2 | Owners do not see the inspection plan in the portal; proof documents can be shared as before. |
| 473 | 1 | Service providers have several trades (selection list TRADE, shipped values) and an emergency phone number; the contractor choice of tickets filters by trade; no star ratings, internal notes only. |
| 474 | 1 | Service contracts per property, optionally for buildings or units: provider, subject, cost type, start, minimum term, notice period, automatic renewal, amount per period (gross) with a valid-from history, contract document. |
| 475 | 1 | A task reminds 30 days before the last day of notice. |
| 476 | 1 | No automatic bills: "Record bill" on the contract prefills a bill; the statement check warns when a running contract has no bill of its cost type in the period. |
| 477 | 1 | Contracts are written with `MASTER_DATA_WRITE`; all staff roles read them including amounts. |
| 478 | 3 | Simplified key model without a full locking plan matrix: locking system per property (manufacturer, system number, where the security card is kept), key types with a list of locks they open, individual numbered keys. |
| 479 | 3 | Keys are issued to and returned by tenants (lease), owners, service providers or staff with date and a key receipt PDF with signature; handover protocols pick keys from the register and book issue/return on completion; older protocols keep their counts. |
| 480 | 3 | Recording a loss lists the affected locks and optionally creates a ticket "Replace cylinder"; who pays is a note only. |
| 481 | 3 | Tenants see their issued keys in the portal (read only). |

## Open questions
All answered on 2026-12-06.
