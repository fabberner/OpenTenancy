# Feature: Documentation – payments and dunning

- **Phase:** 7 – User documentation, item 4
- **Status:** Done

## Goal
A new user can import bank statements, match incoming payments, record outgoing payments and run the dunning process.

## Chapters
| Chapter (id) | Sections |
|---|---|
| `payments` | bank accounts, import of CAMT.053 and CSV (column mapping per bank account), automatic matching and suggestions, manual assignment, splitting, credit, outgoing payments and their link to bills, rent account of a lease |
| `dunning` | dunning settings (levels, fees, deadlines, minimum amount, grace days), dunning proposals, approval, letters and email, arrears relevant for termination |

## Good to know (special cases and decisions to document)
- All transactions are imported; only incoming payments are matched to leases (decision 27).
- Automatic matching only for an unambiguous lease and amount; everything else is a suggestion; overpayments become credit on the lease (decision 29).
- Order of allocation without the tenant's determination: fees first, then the oldest due charge; within one due date base rent before prepayments (decision 28; § 366, § 367 BGB).
- Outgoing payments are suggested for bills by amount and IBAN (decision 49).
- Dunning: three levels, configurable fee (default 0 €), deadline (14 days), minimum amount and grace days; no default interest (decision 30). Approval of dunning by MANAGER/ADMIN (decision 71).
- Arrears relevant for termination (§ 543 (2) no. 3 BGB) are a hint only (decision 31).
- Unit accounts of WEG owners use the same matching and dunning (decision 106, link to chapter `weg-house-money`).

## Screenshots (both languages)
Import dialog with column mapping, list of payments to check with suggestions, assignment dialog, rent account, dunning proposal list, dunning letter preview.

## Context help
Payments, bank statement import, dunning.

## Implementation plan
As in requirement 034: chapters from requirements 008, 009 and the decisions above, with a worked example of the allocation order; screenshot scenarios in `frontend/help-screenshots/payments.spec.ts` (with a small CAMT test file of the demo data); `HelpLinkComponent` in the listed pages; glossary terms.

## Acceptance criteria
- [x] Import, matching, outgoing payments and dunning are described in both languages with screenshots.
- [x] Every special case listed above appears under "Good to know" with its source comment, including an allocation example.
- [x] The "?" buttons of the listed pages open the matching sections.

## Implementation notes
- Chapters `payments` ("Payments and bank accounts") and `dunning` ("Open items and dunning") in both languages with the allocation example of requirement 008 and the dunning defaults.
- Permissions as implemented since Phase 5: own bank accounts and dunning settings `ACCOUNTING_SETTINGS` (administrators, accountants); import, allocation and dunning approval administrators, property managers and accountants.
- The import screenshot shows the import form only (the demo data contain no bank statement file); the payment list shows the demo payment to check.
- "?" buttons on the payments page and the open items and dunning page.

## Not included
Bank connection (postponed, see roadmap "Later").
