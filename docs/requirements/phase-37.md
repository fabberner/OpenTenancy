# Phase 37 – Confirm and report (phase run)

- **Status:** Approved 2026-12-07 (decisions 531–539); part of the phase run 35–37.
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** Documents are confirmed by link (simple electronic confirmation with a proof page), including the SEPA mandate; owners get a monthly report of their units automatically.

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `185-confirmation-link.md` – handover protocol, key receipt, house rules, consent to a rent increase, SEPA mandate and free documents confirmed by link or in the portal | requirements 020, 176, 079, 010, 181 | ADR-058 (extended) |
| 2 | `186-owner-report.md` – monthly report per owner in the owner portal and by email | requirements 032, 150 | – |

## Stop points
- None expected.

## Decisions taken on 2026-12-07
| # | Item | Decision |
|---|---|---|
| 531 | 1 | Confirmable: handover protocol, key receipt, house rules (acknowledgement), consent to a rent increase (§ 558b BGB, text form), SEPA mandate and freely chosen documents. Not the lease: fixed-term leases over one year need the written form (§ 550 BGB); the help says so. |
| 532 | 1 | The recipient opens the link (email) or the portal, reads the document, types the name, ticks and optionally signs with the finger; no login needed. |
| 533 | 1 | Proof: a page appended to the PDF with time, typed name, shortened IP address, device and the SHA-256 of the confirmed document; the confirmed PDF is filed with the lease or contact; no cryptographic or qualified signature. |
| 534 | 1 | Links are valid 14 days with a reminder after 7; staff can withdraw or resend; declines are recorded with reason. |
| 535 | 1 | The SEPA mandate of requirement 181 can be given online through such a link. |
| 536 | 2 | Recipients: owners whose units or properties we manage for letting; owners of a WEG only get none. |
| 537 | 2 | Content: rent received (target and actual) and arrears per unit (lease number, no tenant names), vacancy, tickets (count, costs), bills and expenses, due inspections, re-lettings, payout from the owner statement if any. |
| 538 | 2 | Automatically on the 5th of the following month; staff can preview and switch the report off per owner; no approval. |
| 539 | 2 | Owner portal with notification and email with PDF according to the notification settings; new adaptable template "Owner report". |

## Open questions
All answered on 2026-12-07.
