# Feature: DATEV export

- **Phase:** 5 – Professional management, item 3
- **Status:** Done

## Goal
The bookkeeping stays with the tax advisor (vision: "DATEV export instead of in-house bookkeeping"). The software exports the postings of a period in the DATEV format, so the tax advisor imports them into DATEV Kanzlei-Rechnungswesen without typing: rent receivables, payments received, bills and outgoing payments, each with its accounts.

## Users and roles
`ADMIN` and `ACCOUNTANT` set up the accounts and export (requirement 022); the other roles do not see the export.

## Flow (main scenario)
1. Under "Settings → DATEV" the administrator enters per DATEV client (Q11): consultant number, client number, chart of accounts (SKR 03 or SKR 04), account length, start of the fiscal year, and which properties belong to the client (default: one client for the whole organization).
2. On the same page the accounts are mapped (Q13): revenue account per rent component and charge type, expense account per cost type, financial account per managed bank account, clearing accounts (unassigned payments, owner payouts), deposit liability account; personal account ranges for tenants (debtors) and vendors (creditors).
3. Under "Accounting → DATEV export" the user chooses client and period (one month or several, within one fiscal year) and sees a preview: number of postings per kind, total, warnings (missing account mapping, payments not assigned, periods exported before).
4. "Export" downloads a ZIP with the posting batch (`EXTF_Buchungsstapel.csv`) and the master data of debtors and creditors (`EXTF_Debitoren_Kreditoren.csv`); the export is logged.

## Rules
- **Postings (accrual basis with personal accounts, Q13):**
  | Event | Debit | Credit | Date | Document field |
  |---|---|---|---|---|
  | Charge (rent component, statement balance, fee, other) | debtor of the lease | revenue account of the component/type | due date | lease reference + month |
  | Correction charge (negative) | revenue account | debtor | due date | as above |
  | Deposit charge | debtor | deposit liability account | due date | lease reference |
  | Allocation of an incoming payment, credit on a lease | financial account | debtor | booking date | bank reference |
  | Incoming payment not assigned to a lease | financial account | clearing account | booking date | bank reference |
  | Bill | expense account of the cost type | creditor of the vendor | invoice date | invoice number |
  | Outgoing payment linked to a bill | creditor | financial account | booking date | invoice number |
  | Owner payout (item 2) | owner clearing account | financial account | booking date | bank reference |
  | Other outgoing payment | clearing account | financial account | booking date | bank reference |
- **Personal accounts:** each lease gets a debtor number (range start + sequence, assigned on first export and kept); each vendor contact a creditor number. Posting texts carry references only (lease reference, invoice number); names appear only in the master data file (GDPR, data minimization).
- **No VAT** (Q12): all postings without tax key; commercial leases with VAT option cannot be represented yet and are listed as a warning.
- **Repeat exports:** a period can be exported again (the file is generated from the current data); the preview warns "already exported on …" and lists postings created after that export with a date in the period (Q14). Undone allocations appear as reversal postings dated on the day of the undo.
- **Format:** DATEV format version 700, category 21 (posting batch) and 16 (debtors/creditors), semicolon-separated, Windows-1252, decimal comma, header record with consultant and client number, fiscal year start, account length, period and "not locked" (the tax advisor locks the batch in DATEV). The exact field list and format versions are taken from the current public DATEV format description during implementation.

## Data
**DatevClient:** `name`, `consultantNumber` (1001–9999999), `clientNumber` (1–99999), `chartOfAccounts` (SKR03, SKR04), `accountLength` (4–8), `fiscalYearStartMonth`, `debtorRangeStart`, `creditorRangeStart`, `propertyIds`.
**DatevAccountMapping:** `clientId`, `kind` (RENT_COMPONENT, CHARGE_TYPE, COST_TYPE, BANK_ACCOUNT, CLEARING_UNASSIGNED, CLEARING_OWNER_PAYOUT, CLEARING_OTHER, DEPOSIT_LIABILITY), `key`, `accountNumber`.
**DatevPersonalAccount:** `clientId`, `leaseId` or `vendorContactId`, `accountNumber`.
**DatevExport:** `clientId`, `periodFrom`, `periodTo`, `exportedAt`, `exportedBy`, `postingCount`, `totalAmount`, `fileHash`.

## Implementation plan
- **Backend (`accounting`, sub-package `datev`):** changesets for the four tables; `PostingCollector` (reads charges, allocations, payments, bills, payouts of the client's properties in the period through existing repositories), `PostingRules` (pure: event → debit/credit/date/text, unit-tested per row of the table above), `DatevWriter` (pure: header and records in the exact format, unit-tested against a reference file checked into the tests), `DatevExportService`.
- **API:** `/datev/clients` (CRUD), `/datev/clients/{id}/accounts` (get, put), `/datev/clients/{id}/preview?from=&to=`, `/datev/clients/{id}/exports` (create → ZIP download, list).
- **Frontend:** settings page DATEV (clients, account mapping with the lists of components, cost types and bank accounts), export page with preview and warnings, export history; i18n en/de.
- **Tests:** posting rules per event, writer against the reference file (header fields, encoding, number format), personal account numbering stable across exports, repeat export warnings, isolation, roles (`CLERK`, `MANAGER`, `READONLY` get 403); E2E: export a month of the demo organization and check the file name and the posting count.
- **Demo data:** one DATEV client for organization A with an example mapping (marked as example in its name, not as recommendation).

## Implementation notes
- **Format source:** the public DATEV developer pages are rendered by JavaScript and could not be read automatically. Header fields (31), the 125 columns of the posting batch (category 21, version 13) and the 254 columns of the debtor/creditor file (category 16, version 5) follow the open-source implementation `ledermann/datev` (format 7.0), which follows the DATEV description; the column lists are in `backend/src/main/resources/datev/`. The DATEV function overview confirms the required posting fields (amount, debit/credit indicator, account, contra account, document date). **The tax advisor's test import is the decisive check (Q11, decision 80).**
- **File rules:** semicolon, Windows-1252, CRLF; texts in double quotes, numbers and dates without; amounts with decimal comma; every line has every column; posting texts at most 60 characters, document field 1 only `a-z A-Z 0-9 $ & % * + - /`, at most 36 characters; all postings with indicator "S" (account = debit, contra account = credit), currency EUR, not locked.
- **Postings:** as in the table above, with one simplification: an incoming payment assigned to a lease is one posting of its full amount (bank to debtor) on its booking date, independent of its allocations, because the allocation is matching within the debtor (OPOS), not a posting. Undoing an allocation therefore changes nothing in the export (no reversal postings needed); unassigning a payment from its lease changes the next export.
- **Scope:** the client's properties (or all properties of no other client) for charges, lease payments, bills, bill payments and payouts; payments without lease and other outgoing payments for the bank accounts mapped in the client (plus cash if the cash account is mapped).
- **Debtors** carry the lease reference as short name and the tenants' names (joined with " / ") and the property address; **creditors** the vendor's company or person name and current address.
- **Permission** `DATEV_EXPORT` (ADMIN, ACCOUNTANT) for settings, preview and export (requirement 022 matrix).
- **Deviation:** the classes live in the package `accounting` (prefix `Datev`) instead of a sub-package, because they use package-private repositories of the module.

## Acceptance criteria
- [x] The exported batch contains one posting per event of the table with the mapped accounts, dates and document fields.
- [x] The file matches the DATEV format (reference file test); the tax advisor's import is the final check (manual, see Q11).
- [x] Missing mappings block the export with a list of what is missing.
- [x] Debtor and creditor numbers stay the same across exports.
- [x] Repeat exports warn and list late postings.

## Not included
VAT (Q12), cash-basis postings (only accrual, Q13), DATEV Unternehmen online upload (the file is imported by the tax advisor), DATEV document images (Belegbilder), posting locks (Festschreibung) by the application, cost centres, other formats (Lexware, Addison).

## Open questions
Q11–Q14 – see `phase-5.md`.
