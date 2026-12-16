# Phase 29 – Paperless-ngx: bills (phase run)

- **Status:** Done (2026-12-05), approved 2026-12-04 (decisions 432–437); ran right after phase 28 in the same phase run.
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** An invoice from the Paperless inbox becomes a bill in one dialog: the values Paperless knows are filled in, the accountant checks them and saves; the PDF is attached to the bill.

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `165-paperless-bills.md` – bill dialog prefilled from a Paperless document | phase 28 | – |

## Stop points
- None expected.

## Decisions taken on 2026-12-04
| # | Item | Decision |
|---|---|---|
| 432 | 1 | Values come only from Paperless fields: invoice date from the document's date (`created`), invoice number and gross amount from custom fields (names configurable, default "Rechnungsnummer" and "Betrag", the amount a monetary field in EUR), vendor from the correspondent. OpenTenancy does not read the recognised text. |
| 433 | 1 | An unknown correspondent suggests a contact with a similar name; otherwise the user picks one. The assignment is remembered (decision 428). No contacts are created from Paperless. |
| 434 | 1 | Cost type, property and the apportionable share are taken from the vendor's last bill. |
| 435 | 1 | A bill with the same invoice number at the same vendor gives a warning, not a block (as the existing duplicate hint). |
| 436 | 1 | After saving, Paperless only gets the filed tag (decision 427); nothing else is written back. |
| 437 | 1 | The bill is saved only when the user confirms the dialog; no draft status for bills. |

## Open questions
All answered on 2026-12-04.
