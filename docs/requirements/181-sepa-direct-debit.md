# Feature: SEPA direct debit for rents and house money

- **Phase:** 35 – Money and bills, item 1
- **Status:** Done (2026-12-07), approved 2026-12-07 (decisions 509–515)
- **Replaces in part:** "direct debits and returned debits" under "Not included" of requirement 008

## Goal
Many tenants and owners pay by direct debit. Today the management keeps mandates in folders and builds the debit file in the bank software. Afterwards mandates are kept with the lease or unit account, the monthly run creates the pain.008 file from the charges due, and returned debits are recognised in the bank statement import.

## Users and roles
- Mandates: ADMIN, MANAGER, CLERK, ACCOUNTANT (`ACCOUNTING_WRITE`); mandate PDFs with personal data only with `PERSONAL_DATA_READ`.
- Direct debit runs: `ACCOUNTING_WRITE` (decision 515).

## Flow (main scenario)
1. **Creditor identifier (decision 510):** Settings › Organization gets the creditor identifier (format checked, e.g. `DE98ZZZ09999999999`); a managed bank account can override it (e.g. the WEG account).
2. **Mandate (decision 511):** on a lease (debtor = a tenant) or a WEG unit account (debtor = an owner): account holder, IBAN (checked), BIC optional, mandate reference (generated, unique per creditor, e.g. `M-000001-01`), signature date, kind recurrent, status ACTIVE/REVOKED. "Mandate form (PDF)" creates the form with the mandate text of the organization; the signed copy is uploaded (document category CONTRACT). A mandate is active from its signature date; revoking ends it.
3. **Pre-notification (decision 512):** with the mandate (amount and due day) and whenever the debited amount of a lease changes – a letter or email from the template "Pre-notification of direct debit", sent at least 14 days before the next collection; OpenTenancy reminds with a task.
4. **Run (decisions 512–514):** Accounting › Direct debits › "New run": bank account, month, collection date (default: due date of the rent; at least two bank working days ahead, TARGET calendar). The run lists per mandate the charges due in that month (rent components, house money) and, ticked, open additional payments from statements; older arrears are not included. Staff can untick lines. "Create file" writes the pain.008.001.08 XML (one payment information block per sequence type FRST/RCUR), stores it as document of the run and downloads it; the run becomes CREATED; "Mark as submitted" after the upload in online banking.
5. **Booking:** the collected amounts appear as incoming payment in the next CAMT import (one booking per run or per line, depending on the bank) and are matched to the charges of the run automatically (end-to-end reference = mandate reference + charge).
6. **Returned debits (decision 514):** a CAMT entry with a return reason (e.g. AC04, MD06, AM04) is recognised: the allocation of the original line is undone, the charge is open again, the bank fee (from the statement, if stated) becomes a charge "returned debit fee" of the lease, the mandate gets the reason; the dunning process takes over as for every open charge. MD01/MD06 (no mandate / disputed) suspend the mandate.

## Edge cases and error cases
- Without creditor identifier no run can be created (clear message with link to the settings).
- A mandate without use for 36 months expires (SEPA rule); first use after a new mandate is FRST, then RCUR.
- A lease with several tenants: the mandate names one debtor account; only one active mandate per lease and creditor.
- Changes of charges after the file was created do not change the file; a new run for the difference is possible.
- Amounts are BigDecimal, two decimals; a run with a sum of zero is refused.

## Data
- `organization.creditor_id`, `managed_bank_account.creditor_id`.
- `sepa_mandate` (lease or unit account, debtor name, IBAN, BIC, reference, signed_on, status, revoked_on, last_used_on, document_id, pre-notified amount and date).
- `direct_debit_run` (bank account, month, collection date, status DRAFT/CREATED/SUBMITTED, document_id), `direct_debit_line` (run, mandate, charge, amount, sequence type, end-to-end id, status COLLECTED/RETURNED, return reason).
- Module `accounting`.

## API
- `/sepa-mandates` (CRUD, revoke, form.pdf), `/direct-debit-runs` (create draft, lines, update lines, create file, file download, mark submitted, list).

## Acceptance criteria
- [x] The pain.008 file validates against the XSD pain.008.001.08 and contains the expected amounts (test with a hand-calculated example: two leases, one with heating prepayment change).
- [x] FRST/RCUR sequence and pre-notification rule are applied; arrears are not collected (unit tests).
- [x] A returned debit in a CAMT file reopens the charge, books the fee and marks the mandate (integration test).
- [x] E2E: mandate, run, pre-notification, file download (the import of collected and returned debits is covered by `DirectDebitIntegrationTest`).

## User documentation
- **Help:** new chapter "Direct debit" (`direct-debit.md`, de/en; creditor identifier, mandates, pre-notification, runs, returned debits; legal background SEPA rules, not legal advice); "Payments" (returned debits), "Organization settings" (creditor identifier).
- **What's new**; website feature text.

## Deviations from the plan
- **Roles:** mandates and runs need `ACCOUNTING_WRITE` (ADMIN, MANAGER, ACCOUNTANT); CLERK lacks it and sees mandates and runs only. The mandate form PDF needs `ACCOUNTING_WRITE` or `PERSONAL_DATA_READ`; the full IBAN is shown only to these roles, others see the last four digits.
- **One line per mandate:** a run line collects all open charges of the month of its debtor (`direct_debit_line.charge_ids`), one end-to-end id `OT{run}M{mandate}` per line; a collection is allocated to exactly these charges first.
- **Creditor identifier:** set on the tab "Creditor identifier" of Accounting › Direct debits (organization and per bank account), not in the organization settings; `GET /direct-debit/creditor-id` also lists the accounts.
- **File:** the file is not stored as a document; it is written again from the fixed lines on download (`file_created_at` and `message_id` on the run).
- **Pre-notification:** "Send pre-notifications" emails the lines not announced 14 days before the collection date with this amount; debtors without email are named and marked by hand ("Mark as notified"). No task reminder.
- **Mandate status:** additionally PENDING (no signature date yet) and SUSPENDED (return reasons MD01, MD06, MD07, AC04, AC06, AC13, AG01); reactivation by hand.
- **Batch booking:** an incoming entry with `Btch/PmtInfId` of a created run and the same total is split into one payment per line; the entry itself is set to "not rent-related".
- **Months not charged yet:** charges are generated only up to the current month; a run for a later month plans the amount from the lease's rent components (as the charge generation will create them) or the latest house money of a unit account. The collection then pays the monthly charges of the run's month first.
- **Online mandate:** follows with requirement 185.

## Not included
Bank connection (FinTS/PSD2, stays "Later"), SEPA business-to-business debit, credit transfers (pain.001) for payouts.
