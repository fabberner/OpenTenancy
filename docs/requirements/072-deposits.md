# Feature: Deposit management

- **Phase:** 12 – Reports and landlord finances, item 7
- **Status:** Approved (2026-11-28); done

## Goal
Deposits are tracked from the agreement to the repayment: instalments, interest, an overview of all deposits, and a deposit settlement at move-out with a letter to the tenant (decision 241).

## Users and roles
- **Deposit data and interest:** users with `MASTER_DATA_WRITE` or `ACCOUNTING_WRITE`, as today.
- **Settlement:** created with `ACCOUNTING_WRITE` and finalized with `ACCOUNTING_APPROVE`, like other financial approvals.
- **Overview:** all staff roles see it.

## Flow (main scenario)
1. **Lease › Deposit:** besides type, amount, institute and IBAN, a new field **Instalments** (1–3, default 1; for residential leases in Germany 3 is suggested in the hint, § 551 (2) BGB).
2. **Charges:** with instalments, the deposit becomes 1–3 charges of type deposit.
   - The first is due at the start of the lease; the others with the second and third monthly rent, with their due dates (requirement 066).
   - Amounts are rounded to the cent; the last instalment takes the remainder.
3. **Received:** the deposit is "received" when all deposit charges are paid. For bank guarantees and sureties there are no charges; they are received by date only, as today.
4. **Interest:** "Record interest" enters the interest credited to the deposit account per year (date, amount, from the bank statement). The deposit balance is the amount plus the interest.
5. **Overview** (Accounting › Deposits):
   - all deposits with lease, unit, type, agreed and received amount, interest, balance and status;
   - status: agreed, partly received, received, settlement in progress, repaid, kept;
   - sums per property;
   - filters by property and status;
   - export (requirement 069).
6. **Deposit settlement** (lease ended, or move-out recorded), a wizard:
   1. **Balance:** deposit balance (amount + interest).
   2. **Open items:** the tenant account's open items are suggested as deductions; each can be removed.
   3. **Other deductions:** e.g. damage, with reason, amount and an optional linked handover protocol or ticket.
   4. **Retention for the pending utility statement:** an amount with reason, e.g. "Utility statement 2026 still pending". The settlement says that it will be released after that statement.
   5. **Result:**
      - payout amount = balance − deductions − retention;
      - the tenant's IBAN (from the contact or entered);
      - a letter "Deposit settlement" (PDF from a document template, de/en).
   6. **Finalize:** the deductions are booked against the open items (allocations from the deposit), the payout becomes an outgoing amount to transfer, and the status becomes "repaid" or "settlement in progress" while a retention is held.
7. **Releasing the retention:** after the utility statement, "Release retention" offsets a back payment, pays out the rest and creates a second letter.

## Rules
- **Balance** = deposit amount received + recorded interest − deposits already offset. The deposit is not income (requirement 071).
- **Offsetting** open items from the deposit creates payment allocations of origin "deposit" on the lease account. The open items are then paid and dunning stops for them.
- **Retention:** one amount per settlement. Its release happens at most once and creates a final letter.
- **Germany:** the letter mentions § 551 BGB only for Germany; for other jurisdictions the letter has no legal reference (requirement 064).
- **Guarantees and sureties:** the settlement records only the return of the document (date), unless a claim is made against the guarantor, which is entered as "claim made" with amount.

## Edge cases and error cases
- **Deductions above the balance:** the payout is 0, and the remaining claim stays open on the lease account (the dunning process applies).
- **Settlement before the end of the lease:** not offered.
- **Lease with several tenants:** the letter goes to all tenants of the lease; the payout IBAN is chosen.
- **Changing instalments** after charges were paid: only unpaid deposit charges are recalculated.
- **Existing deposits without charges per instalment:** they keep their single charge.

## Data
- `deposit.instalments smallint NOT NULL DEFAULT 1` (1–3).
- `deposit_interest` (deposit_id, date, amount).
- `deposit_settlement`: deposit_id, status `DRAFT`/`FINAL`/`RETENTION_RELEASED`, balance, retention_amount, retention_reason, payout_amount, payout_iban, letter_document_id, finalized_at, finalized_by.
- `deposit_deduction`: settlement_id, kind `OPEN_ITEM`/`OTHER`, charge_id, reason, amount, linked handover_protocol_id or ticket_id.
- Document template type `DEPOSIT_SETTLEMENT` (de/en); payment allocation origin `DEPOSIT`.

## Implementation plan
- **Backend:**
  - `tenancy.DepositService` (instalments, interest, overview query);
  - `accounting.DepositSettlementService` (wizard data, finalize with allocations, release);
  - `ChargeGenerator` for instalments;
  - template and messages;
  - controllers.
- **Liquibase:** changeset `NNNN-deposits.xml`; demo: two leases with instalments, one settled deposit with retention.
- **Frontend:** lease deposit section (instalments, interest list), overview page, settlement wizard (four steps as the lease contract wizard), release dialog; Transloco de/en.
- **Tests:**
  - instalments: 2,040.00 € in 3 → 680.00 / 680.00 / 680.00; 1,000.00 € in 3 → 333.33 / 333.33 / 333.34;
  - **settlement by hand:** balance 2,040.00 + interest 3.12 = 2,043.12; open rent 450.00; damage 280.00; retention 300.00 → payout 1,013.12;
  - **release:** utility back payment 186.40 → payout 113.60;
  - finalize creates allocations and closes the open items;
  - guarantee without money;
  - permission tests;
  - Vitest;
  - E2E: settle the demo deposit and open the letter.

## Acceptance criteria
- [ ] Given a deposit of 2,040.00 € in 3 instalments starting 01.02.2027, then three charges of 680.00 € are due on 01.02., at the rent due date in March and in April.
- [ ] Given the settlement example, then the payout is 1,013.12 € and the open rent of 450.00 € is paid from the deposit.
- [ ] Given the retention is released with a back payment of 186.40 €, then 113.60 € is paid out and a second letter is stored.
- [ ] Given deductions above the balance, then the payout is 0 and the rest stays open.
- [ ] The overview lists all deposits with status and sums per property.

## User documentation
- **Help:**
  - `leases.md#deposit` extended (instalments, interest);
  - new section `leases.md#deposit-settlement` (de/en, screenshots of the overview and the wizard);
  - `templates.md` (new template);
  - `payments.md` (allocations from the deposit).
- "What's new".

## Not included
- Separate trust account bookkeeping or automatic interest calculation, deposit insurance products, SEPA transfer files.

## Implementation notes
- **Backend:**
  - module `accounting`: `DepositCalculation` (pure: instalments, settlement, release), `DepositRepository`, `DepositService`, `DepositController`;
  - endpoints: `GET /api/v1/deposits` (all staff) and `/deposits/export` (`REPORT_EXPORT`); per lease `GET …/deposit/account`, `POST`/`DELETE …/deposit/interest` (`MASTER_DATA_WRITE` or `ACCOUNTING_WRITE`), `PUT`/`DELETE …/deposit/settlement` (`ACCOUNTING_WRITE`), `POST …/settlement/finalize` and `…/settlement/release` (`ACCOUNTING_APPROVE`);
  - `ChargeGenerator` creates 1–3 deposit charges (the first due on the start date, the others at the rent due date of the second and third month, described "1/3" …); guarantees and sureties no longer get a deposit charge;
  - offsets are payments of the new source `DEPOSIT` allocated to the charges; other deductions become manual charges of type `OTHER` first;
  - letters: shipped letter templates `DEPOSIT_SETTLEMENT` and `DEPOSIT_RELEASE` (de/en) in the new template category `DEPOSIT` with the placeholders `deposit.*`, written to all tenants of the lease via `communication.DepositLetters`.
- **Liquibase:** changeset `0092` (`deposit.instalments`, tables `deposit_interest`, `deposit_settlement`, `deposit_deduction` with RLS and audit fields, payment source `DEPOSIT`, template category `DEPOSIT`); demo `0093` (Clara Winter: 1,830.00 with interest, ready to be settled; Paul Brandt: final settlement with a retention of 250.00; the coming Gartenstraße lease: 3,540.00 in 3 instalments).
- **Frontend:** field "Instalments" in the deposit dialog; the deposit card of the lease shows received, interest, balance and status, the interest entries, the settlement with its letters and the release; settlement wizard as a vertical stepper (balance, open items, other deductions, retention, result) with live preview; page Accounting › Deposits with filters, sums per property and export.
- **Tests:** `DepositCalculationTest` (680.00 × 3, 333.33/333.33/333.34, settlement 1,013.12, release 113.60, deductions above the balance), `DepositServiceTest` (status, received, held), `ChargeGeneratorTest` (instalments 01.02./03.03./05.04.2027), `DepositIntegrationTest` (the whole example through the API, guarantee, rules and permissions, overview and export), Vitest `deposits.spec.ts`, E2E `deposits`.
- **Deviations:**
  - The letters are letter templates (category `DEPOSIT`, adaptable under Letters › Templates) instead of a document template type; the deductions are listed as lines in the text.
  - The wizard has five steps (balance, open items, other deductions, retention, result) instead of the four of the lease contract wizard; finalizing happens from the last step for users with `ACCOUNTING_APPROVE`, others save a draft.
  - Handover protocols and tickets can be stored on a deduction through the API; the wizard does not offer to link them yet.
  - The release offsets the open back payments of utility statements (charges of type statement balance) automatically; it is not tied to one statement.
  - The overview's balance is what is still held: 0 once repaid or kept, the retention while a final settlement holds one.
  - Only one demo lease has instalments (the coming Gartenstraße lease, not yet activated, so without charges).
