# Feature: Payments, bank statement import and matching

- **Phase:** 2 – Tenancies and payments, item 3
- **Status:** Done

## Goal
Incoming rent payments are imported from bank statements and allocated to the open charges, mostly automatically, so the user only handles the exceptions. Cash and other payments can be entered by hand.

## Users and roles
`ADMIN`, `MANAGER` and `ACCOUNTANT` manage bank accounts, import statements, record and allocate payments (Q2); `READONLY` reads.

## Flow (main scenario)
1. Under "Settings → Bank accounts" the user records the organization's bank accounts (IBAN, name, optional properties) and, for CSV, the column mapping (Q9, Q10).
2. Under "Payments" the user uploads a CAMT.053 (XML or ZIP) or CSV file for a recorded account. The import shows: transactions read, already imported (skipped), allocated automatically, to be checked.
3. The list "To be checked" shows unallocated incoming payments with suggestions (lease, charges). The user confirms a suggestion, chooses the lease and charges by hand, or marks the payment as "not rent-related".
4. On the lease detail page the "Account" section (item 2) now shows paid and open amounts per charge, the payments with their allocations and the credit (overpayment).
5. The user records a payment by hand (e.g. cash) for a lease; it is allocated by the same rules.
6. The user can undo an allocation and allocate again.

## Data
**ManagedBankAccount:** `name` (required, max 100), `iban` (required, unique per organization), `bic`, `propertyIds` (optional), `csvMapping` (optional JSON: delimiter, encoding, date format, decimal separator, header lines, column per field).
**BankStatementImport:** `bankAccountId`, `format` (CAMT053, CSV), `fileName`, `fileHash`, `importedAt`, counts (read, skipped, allocated, open). The file itself is not stored (GDPR).
**Payment:** `bankAccountId` (null for cash), `importId` (null for manual), `bookingDate`, `valueDate`, `amount` (> 0), `direction` (IN, OUT), `counterpartyName`, `counterpartyIban`, `purpose` (max 1000), `bankReference` (for duplicate detection), `source` (BANK_IMPORT, MANUAL), `status` (OPEN, ALLOCATED, PARTIALLY_ALLOCATED, IGNORED), `leaseId` (set once the payment is assigned to a lease).
**PaymentAllocation:** `paymentId`, `chargeId`, `amount` (> 0). The sum per payment ≤ payment amount; the sum per charge ≤ charge amount. The part of a payment assigned to a lease but not to charges is the lease's credit and is allocated to the next charges automatically when they are generated.

## Rules
- **Duplicates:** a transaction is skipped if the same account already has a transaction with the same bank reference, or – without reference – the same booking date, amount, counterparty IBAN and purpose. The same file twice is rejected (hash).
- **Only incoming payments are matched** in Phase 2; outgoing ones are imported and listed (Q10).
- **Finding the lease** (Q12), in this order: the purpose contains a lease reference (`M-000123`); the sender IBAN is a bank account of exactly one tenant of an activated lease; the sender name and amount match exactly one lease. Unambiguous → allocated automatically; several candidates → suggestion.
- **Automatic allocation** only if the lease is unambiguous **and** the amount equals the open amount of the lease or its current monthly rent; otherwise suggestion.
- **Order of allocation** (Q11): open fees (DUNNING_FEE) first, then the oldest due charge; within the same due date RENT base rent, other RENT components, DEPOSIT, OTHER.
  Example: open are February (base rent 750.00, prepayment 200.00) and March (the same). The tenant pays 1,200.00: February base rent 750.00, February prepayment 200.00, March base rent 250.00; open remain March base rent 500.00 and March prepayment 200.00.
  Example: additionally a dunning fee of 2.50 is open: 2.50 fee, 750.00 and 200.00 for February, 247.50 for March base rent.
- A payment marked IGNORED is not allocated and not suggested again; the mark can be undone.

## Implementation notes
- **No bank was named (Q9):** CAMT.053 (versions .02 to .08, XML or ZIP) and CSV with a mapping per account are supported; the CSV mapping dialog offers the savings bank format (CSV-CAMT) as a preset. Sample files in the tests are anonymized and fictitious.
- **Allocation by hand** chooses the lease; the amount is then allocated by the legal order (decision 28). Choosing single charges by hand is not offered: the order is binding without a tenant's determination, and allocations can be undone.
- **Corrections** (requirement 007) are netted against the charges of the same month and component, so payments are never allocated to rent that was corrected away.
- **Credit** (the part of an assigned payment not needed for open charges) is allocated whenever the charges of the lease are generated, i.e. after lease changes and every night.
- **Status:** OPEN (not assigned), ALLOCATED, PARTIALLY_ALLOCATED (assigned with credit), IGNORED (not rent-related); outgoing payments stay OPEN and are not matched in Phase 2.
- The balance of the lease account is "charged up to today minus all payments assigned to the lease"; a negative balance is credit.
- Bank accounts are on the payments page (tab "Bank accounts"), not under settings.

## Implementation plan
- **Backend (`accounting`):** changesets for bank accounts, imports, payments and allocations; parsers `Camt053Parser` (StAX, namespaces of the versions `camt.053.001.02` to `.08`, entries with several transactions), `CsvStatementParser` (mapping-driven); `PaymentMatcher` (pure logic, unit-tested) and `AllocationService` (row lock on the lease while allocating, so parallel imports cannot overallocate). Contact IBANs are read through a query interface of `contacts`.
- **API:** `/bank-accounts` (CRUD), `POST /bank-accounts/{id}/imports` (multipart, max 10 MB), `/payments` (paged; filter status, account, period; manual create), `/payments/{id}/allocations` (allocate, undo), `/payments/{id}/ignore`, `GET /payments/{id}/suggestions`.
- **Frontend:** settings page bank accounts with CSV mapping and preview of the first rows; payments page with upload, import result, "To be checked" list and allocation dialog; payments in the lease account section; i18n en/de.
- **Tests:** parser tests with anonymized sample files (CAMT.053 versions, CSV with semicolon/comma and ISO-8859-1), matcher tests (each rule, ambiguous cases), allocation tests with the hand-calculated examples, duplicate tests, integration tests for isolation and roles; Vitest; E2E: upload a CAMT file, one payment allocated automatically, one confirmed by hand.
- **Demo data:** a bank account per organization, tenant IBANs, payments for the past months including one partial payment and one unknown sender.

## Acceptance criteria
- [x] A CAMT.053 file and a CSV file of a recorded account can be imported; importing the same period again skips all transactions.
- [x] Payments with a lease reference or a known tenant IBAN and the matching amount are allocated automatically.
- [x] Ambiguous payments are suggested, never allocated automatically.
- [x] Partial payments and overpayments produce the amounts of the hand-calculated examples; credit is used for the next charge.
- [x] Allocations can be undone; charge and payment amounts stay consistent (sums never exceed amounts).
- [x] An accountant can import and allocate; a reader cannot (403).
- [x] No purpose text, name or IBAN appears in the logs.

## Not included
Bank connection via FinTS/PSD2 (Phase 6), direct debits and returned debits, matching of outgoing payments to bills (Phase 3), refunds of credits, VAT, splitting one payment across several leases automatically (possible by hand).

## Open questions
Q9 (please name your bank(s), ideally with an anonymized sample file), Q10, Q11, Q12 – see `phase-2.md`.
