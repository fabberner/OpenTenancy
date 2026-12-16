# Phase 26 – Setup assistant, export and import (phase run)

- **Status:** Done (2026-12-04), approved 2026-12-03 (decisions 406–412); starts after phase 25 without further questions.
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** a new management gets going in one guided pass; all data can leave as one ZIP and come back; the data of a property can be prepared in empty Excel/CSV files; files are dropped onto the application.

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `154-setup-assistant.md` – organization, users, templates, email | – | – |
| 2 | `155-full-export.md` – ZIP with CSV per area, documents and a JSON for re-import; import into an empty organization | – | ADR-048 |
| 3 | `156-property-import.md` – one workbook per property (master data, people and leases, meters and bank accounts), interface description | – | – |
| 4 | `157-drop-files.md` – drop files anywhere: documents dialog, import files to the import | 3 | – |

- **Order:** the assistant first (it links the import and the export); the property import before drag & drop, which hands import files to it.

## Stop points
None beyond the usual ones.

## Decisions taken on 2026-12-03
| # | Item | Decision |
|---|---|---|
| 406 | 1 | The setup assistant opens at the first login of the administrator of a new organization; it can be skipped and reopened from the settings at any time and shows which steps are done. |
| 407 | 1 | Steps: organization (name, address, logo, bank details, colours), users (invite with role), templates (letterhead, choose the standard templates), email (sender and test email; the mailbox once phase 27 is there), then pointers to the first property and the import. |
| 408 | 2 | The full export is a ZIP: one CSV per area (opens in Excel), all documents in folders by property, and one JSON file that another OpenTenancy installation can import into an empty organization. |
| 409 | 2 | Only administrators export and import; the export is created in the background and offered for download for 24 hours. |
| 410 | 3 | The property workbook covers master data (property, buildings, units), people and leases (owners with shares, tenants, leases with rent, advance payments, deposit, start) and meters with the last reading and bank accounts; not opening balances. |
| 411 | 3 | The interface description (fields, formats, required, examples) is written as a help chapter and in the developer docs. |
| 412 | 4 | Dropping a file opens a dialog with category, property, unit or contact, pre-filled from the page one is on; for "invoice" a bill (amount, cost type) can be created right away. No reading of the PDF content. |

## Open questions
All answered on 2026-12-03.
