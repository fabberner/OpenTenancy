# Feature: Owner statements and owner reports

- **Phase:** 5 – Professional management, item 2
- **Status:** Done

## Goal
A property management company accounts to each owner for the money it collected and spent on their behalf: rent received, bills paid, the management fee and the payouts, with the owner's balance carried forward (owner statement, "Eigentümerabrechnung" in rental management). An owner report adds the state of the property: rent roll, vacancy, arrears and open tickets. Private landlords use the same statement as an income and expense overview for their tax return (Anlage V).

## Users and roles
`ADMIN`, `MANAGER`, `CLERK` and `ACCOUNTANT` create and calculate statements; `ADMIN`, `MANAGER` and `ACCOUNTANT` finalize and send them (requirement 022); `READONLY` reads.

## Flow (main scenario)
1. Under "Accounting → Owner statements" the user chooses a property and a period (month, quarter or year; Q6) and creates a statement; it is calculated as draft for every owner of the property in the period.
2. The draft shows per owner: opening balance, income by lease and rent component, expenses by cost type and bill, management fee, owner's share, payouts, closing balance; a check tab lists warnings (unallocated payments of the property, bills without payment, shares not adding up to 1/1).
3. "Finalize" fixes the figures; the closing balance becomes the opening balance of the next statement for the owner and property.
4. "Letter" creates the PDF per owner (statement plus owner report as appendix, Q10) and stores it as document of the owner contact; it can be printed or emailed (requirement 019).
5. The user records payouts to owners: an outgoing payment (bank import) is linked to an owner and property (Q8), like the link of outgoing payments to bills (decision 49).
6. Under "Settings → Management fees" or in the property dialog the user enters the fee per unit type (Q9).

## Rules
- **Cash basis (Q6):** income is what was received in the period: allocations of incoming payments to charges of the property's leases with the payment's booking date in the period, by charge type and rent component. Deposits are held in trust and not income (shown as information). Expenses are bills of the property whose linked outgoing payment has a booking date in the period (bills without payment link count with their `paidDate`).
- **Owner's share (Q7):** income and expenses of units with own owners go to those owners; everything else (bills of the property or a building, leases of units without own owners) is split by the shares of the whole-property owners. Shares are taken on the booking date of each item, so an owner change during the period (sale) splits correctly; the fee by month. A lease covering units with different owners is split by the number of units, with a warning.
- **Rounding:** each owner's share HALF_UP to cents; the rounding remainder goes to the largest share (first owner in order if equal), so the shares add up to the total exactly.
- **Management fee (Q9):** monthly net fee per unit type of the property, times the months of the period; VAT 19 % on top; a unit counts in a month if it belongs to the property in that month (vacancy included). The fee is split like expenses.
- **Balance:** opening balance (closing balance of the previous FINAL statement, else 0.00) + share of income − share of expenses − share of fee − payouts to the owner in the period = closing balance. A positive closing balance is owed to the owner, a negative one is owed by the owner.
- **Hand-calculated example** (reference example of `phase-5.md`): see there.
- A FINAL statement is never changed; later bookings in a finalized period appear in the next statement as "corrections of earlier periods" (by the booking date of the change, Q6).

## Data
**OwnerStatement:** `propertyId`, `periodFrom`, `periodTo`, `status` (DRAFT, FINAL), `finalizedAt`.
**OwnerStatementShare:** one per owner: `statementId`, `ownerContactId`, `openingBalance`, `income`, `expenses`, `managementFee`, `managementFeeVat`, `payouts`, `closingBalance`, `documentId`, `sentDate`.
**OwnerStatementLine:** `shareId`, `kind` (INCOME, EXPENSE, FEE, PAYOUT, CORRECTION), references (`leaseId`, `chargeType`, `rentComponentType`, `billId`, `costTypeId`, `paymentId`), `totalAmount`, `shareAmount`.
**ManagementFee:** `propertyId`, `unitType`, `monthlyNetAmount`, `validFrom`.
**OwnerPayout:** `paymentId` (outgoing payment, at most one payout per payment), `ownerContactId`, `propertyId`; the amount is the payment's amount.

## Implementation plan
- **Backend (`accounting`):** changesets `owner_statement`, `owner_statement_share`, `owner_statement_line`, `management_fee`, `owner_payout`; `OwnerStatementCalculator` (pure; inputs: owners with shares and scopes, income allocations, paid bills, fee rules, payouts, previous balances; output: shares and lines) unit-tested with the reference example, the 1/3 rounding case, a mid-period owner change, a unit with its own owner and a lease covering units of two owners; `OwnerStatementService` (create, calculate, finalize, letter), `OwnerReportQuery` (rent roll, vacancy, arrears and open tickets of the property at the end of the period through the existing query APIs).
- **PDF:** template `owner-statement.html` (summary, income per lease, expenses per bill, fee, payouts, balance; appendix owner report), texts in `messages*.properties`.
- **API:** `/owner-statements` (paged, create), `/owner-statements/{id}` (get, calculate, finalize, delete draft), `/owner-statements/{id}/shares/{shareId}/letter`, `/owner-statements/{id}/letters` (all for printing), email via the existing email action; `/payments/{id}/owner-payout` (link/unlink); `/properties/{id}/management-fees`.
- **Frontend:** owner statements list and detail (tabs per owner, check), payout link dialog on outgoing payments, management fee section in the property page; i18n en/de.
- **Tests:** calculator tests with hand-calculated examples (see above), integration tests (cash-basis selection by booking date, deposits excluded, finalize and carry forward, later booking appears as correction, isolation, roles), PDF content; Vitest; E2E: statement for the demo property, finalize, download the PDF.
- **Demo data:** management fees for "Wohnanlage Lindenhof", one payout to each owner, a FINAL statement for the previous quarter.

## Implementation notes
- **Calculation** (`OwnerStatementCalculator`, pure): income = incoming payments assigned to leases of the property with booking date in the period, split into categories by their allocations (base rent, prepayments, other rent components, statement balances, dunning fees, other); the unallocated rest of a payment is the tenant's credit (category CREDIT); allocations to deposit charges are left out. Expenses = recorded bills of the property with paid date in the period (the paid date is set from the linked outgoing payment, requirement 012). Lines are aggregated per lease and category, per bill and per unit type of the fee, each with the owners' distribution of the item's date; each line total is split by the remainder rule.
- **Corrections:** every payment, bill and payout of a statement is stored with its effect per owner (`owner_statement_item`). A new statement compares the current effects of all items dated between the start of the first final statement and its own start with what the final statements reported; differences (late payments, voided bills, removed payouts) become correction lines. Changing the category of an already reported payment (e.g. credit later allocated to rent) does not create a correction.
- **Owners:** shares that do not add up to 1/1 are scaled to 1 with a warning; items without any owner are left out with a warning (check tab).
- **Management fee:** for every unit of the property and month of the period (units have no validity dates, so all current units count every month); the VAT is computed per fee line (unit type and owner distribution).
- **Periods:** whole months, at most twelve, no overlaps per property; finalizing recalculates and requires that no later statement of the property is final.
- **Letters:** stored with the owner contact (category STATEMENT) when first requested; the owner report shows the state on the letter date. Contact documents are otherwise visible to roles with sensitive personal data only; the owner statement reads its own letters through `DocumentArchive.readGenerated`. Emails go to the owner's email address (`EmailDispatch.toContact`, source `OWNER_STATEMENT`).
- **Payouts and fees** are maintained in the section "Owner accounting" on the property page (`ACCOUNTING_WRITE`); a payout makes the outgoing payment ALLOCATED, unlinking opens it again.
- **Deviation:** the demo data contain fees and two payouts but no final statement; it is created in the app (and by the end-to-end test for a property of its own).

## Acceptance criteria
- [x] The statement matches the hand-calculated reference example, including rounding and carry forward (`OwnerStatementCalculatorTest`).
- [x] Income follows payments received in the period (cash basis); deposits are not income.
- [x] Shares of whole-property owners and of unit owners are separated correctly.
- [x] A FINAL statement is unchangeable; its closing balance opens the next one; later bookings appear as corrections.
- [x] The PDF with owner report is stored with the owner contact and can be emailed.

## Not included
WEG management (house money, reserves, owners' meetings; Phase 6), VAT on rent (Q12), automatic payouts (SEPA transfer files), tax forms (Anlage V itself), owner portal (Phase 6), forecasts and budgets.

## Open questions
Q6–Q10 – see `phase-5.md`.
