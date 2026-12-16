# Phase 35 – Money and bills (phase run)

- **Status:** Approved 2026-12-07 (decisions 509–521); part of the phase run 35–37.
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** Rents and house money are collected by SEPA direct debit from OpenTenancy (mandates, monthly pain.008 file, returned debits); electronic invoices (XRechnung, ZUGFeRD) are read and become bills with little typing.

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `181-sepa-direct-debit.md` – mandates, pre-notification, monthly direct debit run as pain.008 file, returned debits from the CAMT import | requirement 008 (payments), 029 (house money) | ADR-055 |
| 2 | `182-e-invoices.md` – XRechnung and ZUGFeRD from upload, mailboxes and Paperless; vendor, ticket and cost type proposed; readable PDF view | requirement 016 (bills), 163 (Paperless), 139 (mailboxes) | ADR-056 |

## Stop points
- None expected.

## Decisions taken on 2026-12-07
| # | Item | Decision |
|---|---|---|
| 509 | 1 | Direct debit for rents (leases) and house money (WEG unit accounts). |
| 510 | 1 | One creditor identifier per organization; a managed bank account can have its own (e.g. the account of a WEG). |
| 511 | 1 | Mandates on paper: OpenTenancy creates the mandate PDF with the mandate reference; the signed copy is uploaded. Giving a mandate online follows with requirement 185. |
| 512 | 1 | SEPA core direct debit only; collected on the due date of the rent; the file must be created at least two bank working days before; pre-notification once with the mandate and on every change of the amount, 14 days before. |
| 513 | 1 | A run collects the charges due in its month; additional payments from statements only when ticked; older arrears never automatically. |
| 514 | 1 | One run per account and month as pain.008.001.08 file to upload in online banking (no bank connection); returned debits are recognised in the CAMT import by the return reason, the bank fee is charged on, the charge is open again and dunning applies. |
| 515 | 1 | Runs are created with ACCOUNTING_WRITE; no second approval. |
| 516 | 2 | XRechnung (UBL and CII) and ZUGFeRD/Factur-X from profile BASIC, read with the library Mustang (Apache-2.0). |
| 517 | 2 | Channels: upload, attachments of the connected mailboxes and the Paperless inbox; detected automatically. |
| 518 | 2 | Vendor by VAT ID, IBAN or name (unknown: propose a new service provider); ticket by the buyer or order reference (e.g. `T-000123`); property by the delivery address; cost type from the contract or the vendor's last bill; the bill dialog always opens prefilled for checking. |
| 519 | 2 | The XML stays the original; a readable PDF view is created beside it; mandatory fields and arithmetic are checked with warnings, not refusals. |
| 520 | 2 | The labour cost (§ 35a EStG) is taken only when the invoice states it clearly. |
| 521 | 2 | Sending e-invoices is not included. |

## Open questions
All answered on 2026-12-07.
