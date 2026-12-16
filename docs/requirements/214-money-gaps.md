# Feature: Payments, dunning, deposits, loans and reports – what was planned but not built

- **Phase:** 42 – Planned, not built
- **Status:** Approved (2026-12-15); done
- **Gaps:** L8 (requirement 009), L19 (requirement 008), L20 (requirements 036 and 008), L33 (requirement 070), L40 (requirement 072), L58 (requirement 115), L32 (requirement 068)

## Goal
- **Today:** the open items cannot be filtered by property or dunning level, sorted or totalled per property; the CSV mapping of a bank account can only be tested by importing; one payment for several leases cannot be split; a loan page does not say what is still owed when the fixed interest ends; changing the deposit instalments after a payment recalculates paid instalments too; the import dialog lists all accounts without their properties; the reports have no comparison with earlier years.
- **Afterwards:** each of these works as the original requirements planned.

## Users and roles
Unchanged:
- **Open items:** all staff roles with accounting access read them; export needs `REPORT_EXPORT`.
- **Bank accounts and CSV mapping:** `ACCOUNTING_SETTINGS` (administrators, accountants).
- **Import, assigning and splitting payments:** `ACCOUNTING_WRITE` (administrators, property managers, accountants).
- **Loans:** `FINANCE_READ` reads, `ACCOUNTING_WRITE` writes.
- **Deposits:** `MASTER_DATA_WRITE` or `ACCOUNTING_WRITE` change the deposit.
- **Reports:** as today; "Finances" needs `FINANCE_READ`.

## Gaps

### L8 – Open items: filter, sort, totals per property
**Original plan** (requirement 009, line 13): "'Open items' lists all leases with overdue charges … filterable by property and level, sortable by amount and age. A total per property is shown."

**Today:**
- `GET /open-items` (`accounting/DunningController.java:180`) returns a plain list, highest amount first, without parameters.
- `dunning-page.ts` filters only by age band, on the client (line 183). There is no sorting and no total.
- The response has the property name but no `propertyId`.
- The export `exportOpenItems` (`AccountingExportController.java:124`) ignores every filter, although `dunning.md#open-items` says "Export saves the list with its search, filters and sorting".

**Change:**
- **API (ADR-013):**
  - `GET /open-items` takes `PageQuery` and returns `PageResponse<OpenItemResponse>`. Filters: `propertyId`, `level` (0 = no notice yet, 1–3), `ageBand`. Sort fields: `totalOverdue` (default, descending) and `daysOverdue`.
  - The list is computed in memory as today (`DunningService.openItems`), then filtered, sorted and paged.
  - `OpenItemResponse` gets `propertyId`.
- **Totals:** new `GET /open-items/totals` (operationId `listOpenItemTotals`, `@Tag` of the dunning controller) with the same filters. It returns per property `propertyId`, `propertyName`, `leases` and `totalOverdue`, plus the sum of all, so the totals do not depend on the page.
- **Export:** `exportOpenItems` takes the same filters and sort.
- **Frontend `dunning-page`:**
  - the open items become a `PagedList` with `ot-list-toolbar`;
  - chips **Property** (`PropertyOptions`), **Dunning level** ("No notice", the names of levels 1–3 from the settings) and **Age** (moved from the client filter to the server);
  - sortable headers **Missing** and **Age**;
  - below the table a card **Total per property** (property, leases, missing amount, last row "Total");
  - filters and sort are kept in the URL like the other lists.
- **Dashboard:** the tile "Open items" keeps linking to the page; `e2e/dashboard.spec.ts` counts the rows of the first page (the demo has fewer arrears than one page).

**Example:** Lindenhof with two leases missing 450.00 and 1,210.50 → total 1,660.50 (2 leases); Gartenstraße with one lease missing 95.00 → 95.00; total 1,755.50. Filter "Level 1" leaves only the leases whose last notice has level 1; the totals follow the filter.

### L19 – Bank account: preview of the CSV mapping
**Original plan** (requirement 008, line 48): "settings page bank accounts with CSV mapping and preview of the first rows".

**Today:**
- `managed-bank-account-dialog.ts` has the mapping fields and the savings bank preset (lines 103–160), but no preview.
- A wrong mapping only shows when an import fails with "CSV column not found" or "invalid date" (`CsvStatementParser.java:89`, `:95`, `:82`).

**Change:**
- **API:** `POST /bank-accounts/csv-preview` (multipart: `file` and the part `mapping` as JSON `CsvMappingRequest`).
  - operationId `previewCsvStatement`, `@Tag` of `BankAccountController`, `@PreAuthorize(Permissions.ACCOUNTING_SETTINGS)`, at most 10 MB like the import.
  - It reads the file with the mapping and stores nothing: neither the file nor the mapping (GDPR, as the import).
- **Response `CsvPreviewResponse`:**
  - `columns`: the header names found;
  - `missingColumns`: mapped names not in the header;
  - `rows`: the first 5 data rows, each with `line`, `bookingDate`, `valueDate`, `amount`, `direction`, `counterpartyName`, `counterpartyIban`, `purpose`, `reference` and `error` (`InvalidDate`, `InvalidAmount`) instead of failing the whole file;
  - `error` for the whole file (`Encoding`, `Empty`).
- **Parser:** `CsvStatementParser.preview(content, mapping, limit)` uses the same splitting, column lookup and conversions as `parse`, but collects errors per row.
- **Frontend:**
  - in the CSV part of the dialog a button **Test with a file**: choose a CSV file, then a table of the first rows (date, amount with direction, name, IBAN, purpose) below the mapping;
  - columns not found are listed in an `ot-notice` (tone warning) together with the column names found, so the user can copy the right one;
  - **Test again** reruns it after a change of the mapping;
  - nothing is imported, and the file is not kept after the dialog closes.
- **Logging:** the response contains names and IBANs; nothing of it is logged (quality rules).

### L20 – Splitting one payment across several leases
**Original plans:**
- Requirement 008, line 62 ("Not included"): "splitting one payment across several leases automatically (possible by hand)" – so splitting by hand was expected.
- Requirement 036, line 12: the chapter `payments` has the section "splitting".

**Today:**
- `POST /payments/{id}/allocation` (`PaymentController.java:188`) assigns a payment to exactly one lease or unit account (`AllocationRequest`, line 114).
- `payment.lease_id` / `unit_account_id` hold one debtor.
- The help has no section on splitting.

**Change (see Q214.1, Q214.2):**
- **Who and what:** users with `ACCOUNTING_WRITE` split an **open incoming** payment into 2 to 10 parts. Each part has a lease or a unit account and an amount (> 0). The parts add up to the payment's amount exactly.
- **Data model – the bank transaction stays, the parts become payments:**
  - the original keeps its bank data (account, reference, import) and gets the new status `SPLIT`;
  - every part is a new payment with `source = SPLIT`, `split_from_payment_id` = the original, the same account, booking and value date, counterparty and purpose, no bank reference;
  - each part is assigned to its debtor and allocated by the legal order (decision 28), exactly as an assigned payment today;
  - a part larger than the open amount leaves credit on that lease (decision 29).
- **Property rule (requirement 115):** every debtor must belong to the properties of the payment's account; otherwise `PAYMENT_PROPERTY_MISMATCH` (422), as for a single allocation.
- **Undo:** "Undo split" removes the allocations of all parts and the parts, and opens the original again. A split cannot be changed; it is undone and done again.
- **Where each payment counts:**
  - debtors – lease and unit accounts, portal rent account, owner statements, tax overview, reports, DATEV, dunning – see the **parts** and never the original;
  - the **bank** – duplicate check of imports, community bank movements and balances, transactions for the advisory board – sees the **original** and never the parts;
  - concretely: the queries in `PaymentRepository` (list without parts, duplicate check without parts), `DatevRepository.unassignedPayments` (without status `SPLIT`), `CommunityAccounting.movements` and `transactions` (without parts), and the other queries of the list below are checked one by one.
- **API:**
  - `POST /payments/{id}/split`, body `{ version, parts: [{ leaseId | unitAccountId, amount }] }`, operationId `splitPayment`;
  - `DELETE /payments/{id}/split?version=`, operationId `undoPaymentSplit`;
  - `PaymentResponse` gets `status SPLIT`, `splitFromPaymentId` and, for the original, `parts` (debtor label and amount);
  - problem codes: `PAYMENT_NOT_OPEN` (only open incoming payments), field errors `parts` (`SumEqualsAmount`, `TwoToTen`, `OneDebtor`).
- **Frontend:**
  - in `payment-allocation-dialog.ts` a button **Split between several leases** switches to a list of parts (debtor search with the same filter by the account's properties, amount), with the rest still to be split shown live; **Split and allocate** is enabled when the rest is 0.00;
  - in "All payments" the original shows the status **Split** and its parts as a hint; **Undo split** is in its row menu;
  - the lease account lists the part like any payment, with "part of a payment of 1,010.00 €".

**Example** (hand-calculated, test `PaymentSplitIntegrationTest`):
- A tenant with the flat lease M-000101 (open: base rent 750.00 and prepayment 200.00 of March) and the garage lease M-000102 (open: 60.00 of March) transfers 1,010.00.
- Split 950.00 → M-000101 and 60.00 → M-000102.
- Result: M-000101 base rent 750.00 and prepayment 200.00 paid; M-000102 60.00 paid; both parts ALLOCATED, the original SPLIT.
- The bank balance of the account rises by 1,010.00 once; the DATEV export has two bookings of 950.00 and 60.00 and none of 1,010.00.
- Split instead 900.00 / 110.00: M-000101 base rent 750.00 and prepayment 150.00 paid (50.00 open); M-000102 60.00 paid and 50.00 credit.

**Queries to check:** `PaymentRepository`, `OwnerStatementRepository`, `OwnerPayoutRepository`, `PortalRentAccountQuery`, `BillRepository`, `MonthlyOwnerReportRepository`, `UnitAccountLedger`, `DatevRepository`, `CommunityAccounting`, `finance/LoanRepository`, `finance/TaxOverviewRepository`, `reports/ReportRepository`. Outgoing payments are not split, so the bill, payout and loan links are not affected.

### L33 – Loan: warning with the remaining debt at the end of the fixed interest
**Original plan** (requirement 070, line 40): "Annuity: the instalment is entered (as in the loan contract), not computed. When the plan would not repay the loan, a warning shows the remaining debt at the end of the fixed interest."

**Already done:** an annuity whose instalment does not even pay the first interest is refused when it is recorded (`LoanService.validate`, line 166; `loans.md#good-to-know`).

**Today (gap):**
- The loan page (`loan-page.ts`, tiles at line 100) shows the debt today, the rate, "Fixed interest until" and the principal, but not what is owed when the fixed interest ends.
- A later rate change whose instalment does not cover the interest is accepted; the plan then runs 50 years (`LoanPlan.MAX_MONTHS`) without repaying anything, and nobody is told.

**Change (see Q214.3):**
- **Pure calculation:** `LoanPlan.debtAt(lines, day)` = the remaining debt after the last instalment due on or before the day (the principal before the first one); `LoanPlan.repaid(lines)` = the last line has debt 0.00.
- **`LoanDetailsResponse` gets** `debtAtFixedInterestEnd` (null without "Fixed interest until") and `neverRepaid` (annuity whose plan ends after 600 months with debt left).
- **Loan page, annuities only:**
  - while "Fixed interest until" lies today or later and the debt then is above 0.00: an `ot-notice` (tone warning) "When the fixed interest ends on 31.03.2026, 199,198.80 € are still owed. Plan the follow-up financing in time.";
  - with `neverRepaid`: an `ot-notice` (tone error) "With the instalment of 1,000.00 € the loan is never repaid: the instalment does not cover the interest.";
  - the loans list (`loan-list.ts`) shows a warning icon with the same text for such loans.
- Repayment and bullet loans: no warning (their end is fixed by the repayment or the end date).

**Hand-calculated example** (`LoanPlanTest`, from the example of requirement 070):
- 200,000.00 at 3.600 %, paid out 01.01.2026, first instalment 01.02.2026, 1,000.00 a month, **fixed until 31.03.2026**.
- 01.02.: interest 200,000.00 × 3.6 % ÷ 12 = 600.00, repayment 400.00, debt 199,600.00.
- 01.03.: interest 199,600.00 × 3.6 % ÷ 12 = 598.80, repayment 401.20, debt 199,198.80.
- The last instalment on or before 31.03.2026 is 01.03. → `debtAtFixedInterestEnd` = **199,198.80** → warning.
- **Never repaid:** a rate change to 7.000 % from 01.03.2026 with the instalment unchanged. Period 01.03.–01.04.: interest 199,198.80 × 7 % ÷ 12 = 1,161.993 → 1,161.99 > 1,000.00, repayment 0.00. The debt stays 199,198.80 in every later line → `neverRepaid`.
- **No warning:** 10,000.00 at 3.600 %, instalment 5,100.00, fixed until 31.12.2026:
  - 01.02.: interest 30.00, repayment 5,070.00, debt 4,930.00;
  - 01.03.: interest 14.79, repayment 4,930.00, debt 0.00 → repaid before the end of the fixed interest.

### L40 – Deposit: changing the instalments recalculates only unpaid instalments
**Original plan** (requirement 072, line 50): "Changing instalments after charges were paid: only unpaid deposit charges are recalculated."

**Today:**
- `ChargeService.generate` (line 61) compares the targets of `ChargeGenerator.depositOf` (line 70) with the existing charges per month. Every difference becomes a correction due today – also on a fully paid instalment.
- A paid instalment that shrinks creates credit, which the next allocation spends on the oldest open charges, possibly rent, instead of the deposit.
- No test covers a change after payment (`DepositIntegrationTest`, `ChargeIntegrationTest`).

**Change – rule:**
- Each existing deposit instalment keeps at least what was paid on it. Instalment *i* is the charge of the *i*-th month from the start month; its net amount includes its corrections.
- **Fixed:** a fully paid instalment keeps its amount. A partly paid instalment beyond the new number of instalments keeps its paid amount.
- **Remaining** = deposit amount − the fixed amounts. It is split over the other instalments among the first *n* (the new number), in order: equal parts rounded down to the cent, the last takes the remainder (`DepositCalculation.instalments`).
- **Partly paid:** a partly paid instalment never gets less than its paid amount. If its part would be lower, it gets the paid amount and the rest is split over the following instalments.
- **Later instalments:** instalments beyond *n* that nothing was paid on get 0.00 (a correction if already charged).
- **Applying it:** the new targets go through the existing mechanism: new charges for months not yet charged, corrections due today for differences.
- **Amount lowered below what is paid:** see Q214.4.
- **Where:** new pure function `DepositCalculation.recalculate(amount, instalments, List<Existing>)`, where `Existing` is the month index, net amount and paid amount. `ChargeService.generate` uses it for the deposit keys instead of the plain targets of `ChargeGenerator.depositOf`. Leases without a deposit change behave exactly as today.

**Hand-calculated examples** (`DepositCalculationTest`, `DepositIntegrationTest.changingInstalmentsAfterPayment`), lease from 01.02.2027, deposit 2,040.00:

| Case | Before | Change | New (rule) | Today |
|---|---|---|---|---|
| 1 | 1 instalment 2,040.00, fully paid | to 3 in February | nothing changes (fixed 2,040.00, remaining 0.00) | correction −1,360.00 (credit spent on other charges), later 680.00 + 680.00 |
| 2 | 1 instalment 2,040.00, 1,500.00 paid | to 3 in February | month 1: 680.00 < 1,500.00 paid → 1,500.00 (correction −540.00); remaining 540.00 → March 270.00, April 270.00 | correction −1,360.00, 820.00 paid too much |
| 3 | 3 × 680.00, February paid, March open | to 2 in March | February fixed 680.00; remaining 1,360.00 → March 1,360.00 (correction +680.00); no April instalment | February +340.00, March +340.00 (paid instalment changed) |

### L58 – Import dialog: accounts grouped by property
**Original plan** (requirement 115, line 28): "With 'All properties' every account is listed, grouped by property."

**Today:** `bank-statement-import-dialog.ts:63–70` lists all accounts in one list; accounts without properties are marked "(for all properties)". There are no groups.

**Change:**
- With "All properties" (no `propertyId`), the account field shows one `mat-optgroup` per property, sorted by name. An account linked to several properties appears in each of their groups. A last group **For all properties** holds the accounts without links.
- With a property chosen nothing changes (`accountsFor`).
- The dialog data get the property names: `BankStatementImportData.properties`, from `PropertyOptions` of the payments page.
- If there is only one account it stays preselected.

### L32 – Reports: comparison with earlier years
**Original plans:**
- Requirement 068, line 17: "The filter bar (property, owner, period, comparison) stays when switching tabs and is kept in the URL."
- Line 60: "comparison adds the same period one or more years earlier."

**Today:**
- The filter has property, owner, from and to (`pages/reports/reports.ts`, `ReportFilter`).
- `ReportController` takes `propertyId`, `ownerId`, `from`, `to`.
- There is no comparison.

**Change (see Q214.5):**
- **Filter:** a chip **Comparison** with "None", "1 year earlier", "2 years earlier", "3 years earlier"; query parameter `compare` (1–3) in the URL, kept across tabs like the other filters.
- **No backend change:** the page requests the same report for the same months shifted by 1, 2 or 3 years (from the months of the first answer, so the default periods work too) with the same property and owner.
- **Which charts:** only those with a monthly series:
  - **Letting › Vacancy over time:** the vacancy rate and the lost base rent of each earlier year as a dashed line, labelled with the year (e.g. "2025").
  - **Rents › Expected and received:** the received rent (in time + late) of each earlier year as a dashed line.
  - **Finances** (monthly view): the result of each earlier year as a dashed line.
- **Other charts:** yearly charts already show several years; rent roll and arrears describe one day. They show no comparison, and the chip hint says "Compares the monthly charts".
- **Table view:** "Show as table" of a chart lists the comparison series as further columns, so the numbers can be read and copied.
- **Key figures:** under each key figure of the three charts the value of the first earlier year ("2025: 4.2 %").

**Example:** Letting with the period 2026-01 to 2026-12 and "1 year earlier":
- the page loads the vacancy report for 2025-01 to 2025-12 as well;
- July 2026 shows 25.0 % and the dashed line 2025 shows the July 2025 rate of the same units;
- with "2 years earlier" a second dashed line 2024.

## Implementation plan
1. **L8 – backend:**
   - `DunningService.openItems(filter)` with `OpenItemFilter(propertyId, level, ageBand)`;
   - paging and sorting in `DunningController.openItems` (`PageQuery`, `SortOptions` with `totalOverdue`, `daysOverdue`);
   - `GET /open-items/totals`;
   - `OpenItemResponse.propertyId`;
   - `AccountingExportController.openItems` with the same filters and sort.
2. **L8 – frontend:** `dunning-page.ts/html` (`PagedList`, chips, sort headers, totals card), i18n `dunning.filters.*`, `dunning.totals.*` en/de.
3. **L19 – backend:** `CsvStatementParser.preview`, `CsvPreview` record, `BankAccountController.previewCsv`.
4. **L19 – frontend:** `managed-bank-account-dialog.ts` (test button, preview table, notice), i18n `payments.account.preview.*` en/de.
5. **L20 – Liquibase:** changeset `NNNN-payment-split.xml`:
   - `payment.split_from_payment_id` bigint, FK `payment_split_from_payment_id_fkey` to `payment(id)`, index;
   - `payment_status_check` and `payment_source_check` extended by `SPLIT` (`<sql>` with `<rollback>`).
6. **L20 – backend:**
   - `PaymentStatus.SPLIT`, the source constant `SPLIT` beside `PaymentService.BANK_IMPORT`;
   - `PaymentSplitService` (row lock on the payment, validation, parts, allocation through `PaymentService.allocate(paymentId, version, Debtor)` and `Allocator`, undo);
   - endpoints in `PaymentController`;
   - the query review listed above;
   - the existing `ProblemCodes.PAYMENT_NOT_OPEN` and `PAYMENT_PROPERTY_MISMATCH`.
7. **L20 – frontend:** `payment-allocation-dialog.ts` (split mode), `payments-page` (status, parts hint, undo), lease account part hint, i18n `payments.split.*`, `payments.statuses.SPLIT` en/de.
8. **L33:**
   - `LoanPlan.debtAt`, `LoanPlan.repaid`;
   - `LoanService.details` fills `debtAtFixedInterestEnd` and `neverRepaid`;
   - `LoanDetailsResponse`, and `LoanResponse` for the list;
   - `loan-page.ts`, `loan-list.ts`, i18n `loans.fixedEnd.*` en/de.
9. **L40:** `DepositCalculation.recalculate`, `ChargeService.generate` for the deposit keys (reads the paid amounts of the existing deposit charges, which `charges.findGenerated` already returns as `paidAmount`).
10. **L58:** `bank-statement-import-dialog.ts` (groups), `payments-page.ts` passes the property names, i18n `payments.import.groupAll` en/de.
11. **L32:**
    - `reports.ts` (`compare` in `ReportFilter`, `reportParams`, `filterFromQuery`, `shiftedPeriod`);
    - `reports-page.ts` (chip);
    - `letting-report.ts`, `rents-report.ts`, `finances-report.ts` (second requests, dashed series, key figure lines);
    - i18n `reports.filter.compare.*` en/de.
12. **Help, screenshots, "What's new"** (see below).

## Tests
- **L8:**
  - `DunningIntegrationTest`: filters by property, level and age; sort by amount and age in both directions; paging; totals per property match the example; export with filters.
  - `dunning-page.spec.ts`: chips, sort, totals card.
  - `e2e/dunning.spec.ts`: filter by property and see the total.
- **L19:**
  - `StatementParserTest`: preview of the savings bank sample (5 rows), a column not found, a wrong date format per row, ISO-8859-1 umlauts.
  - `PaymentIntegrationTest` (or `BankAccountIntegrationTest`): the endpoint stores nothing, is refused for `ACCOUNTING_WRITE` without `ACCOUNTING_SETTINGS` (403).
  - `managed-bank-account-dialog.spec.ts`.
- **L20:**
  - `PaymentSplitIntegrationTest`: the example; sum not equal; a debtor of another property (422); payment not open; undo; isolation; reader 403.
  - The same test checks every place: lease account balance, owner statement income, DATEV export (two bookings), community bank movements (once), duplicate check on reimport (skipped once, parts not compared).
  - `payment-allocation-dialog.spec.ts`; `e2e/payments.spec.ts`: split an open payment of the demo between two leases.
- **L33:**
  - `LoanPlanTest`: `debtAt` 199,198.80, never repaid after the rate change, repaid example.
  - `LoanIntegrationTest`: the response fields.
  - `loans.spec.ts`: both notices.
- **L40:**
  - `DepositCalculationTest`: the three cases and the partly paid instalment beyond the new number.
  - `DepositIntegrationTest.changingInstalmentsAfterPayment`: case 1 and case 3 through the API with the charges and allocations.
- **L58:** `bank-statement-import-dialog.spec.ts`: groups, an account in two groups, the group for all properties, the filtered view unchanged.
- **L32:**
  - `reports.spec.ts` (unit): `filterFromQuery` with `compare`, the shifted period of a default period;
  - letting, rents and finances with a dashed series per earlier year;
  - `e2e/reports.spec.ts`: the comparison chip on Letting stays in the URL when switching tabs.

## Acceptance criteria
- [ ] Given open items of two properties, when the user filters by one property or a dunning level, sorts by amount or age, then the list and the totals per property follow; the export contains the same rows.
- [ ] Given a CSV file and a mapping, when the user tests it in the bank account dialog, then the first five rows appear as they would be imported, and columns not found are named; nothing is stored.
- [ ] Given an open payment of 1,010.00 €, when it is split 950.00 / 60.00 between two leases, then each lease's charges are paid as in the example, the bank movements count 1,010.00 once and DATEV books the two parts.
- [ ] Given the example annuity fixed until 31.03.2026, then the loan page warns that 199,198.80 € are still owed then; after a rate change to 7 % it says that the loan is never repaid.
- [ ] Given a deposit paid in full, when the instalments are changed, then no charge of the deposit changes; given the cases 2 and 3, then the charges match the table.
- [ ] Given "All properties" in the import dialog, then the accounts are grouped by property, accounts without properties in the group "For all properties".
- [ ] Given the comparison "1 year earlier", then the vacancy, received rent and finance charts show the earlier year as a dashed line, and the setting stays in the URL.

## User documentation
- **`dunning.md#open-items`** (de/en): filters by property, dunning level and age, sorting by missing amount and age, the totals per property. Screenshot `dunning-open-items.png` regenerated.
- **`payments.md#bank-accounts`** (de/en): step 3 gets "**Test with a file** shows the first rows as they would be imported". New screenshot `payments-csv-mapping.png`, taken in `help-screenshots/payments.spec.ts` with a small fictitious CSV file in the savings bank format.
- **`payments.md` new section "Splitting a payment" `{#split}`** (de/en), after `#check`:
  - when to split (one transfer for a flat and a garage, a job centre paying for several tenants, an owner paying for two flats);
  - step by step, the rule that the parts add up to the payment, undo;
  - "Good to know": each part pays its lease in the legal order, the bank sees one transaction;
  - new screenshot `payments-split.png`.
- **`payments.md#import`** (de/en): with all properties the accounts are grouped by property. Screenshot `payments-import.png` regenerated.
- **`loans.md#plan`** (de/en): the warning with the remaining debt at the end of the fixed interest and the "never repaid" notice; the example with 199,198.80 €. **`#good-to-know`:** a rate change is accepted even if the new instalment does not cover the interest, and the page then says so. Screenshot `loans-plan.png` regenerated (the demo loan's fixed interest ends in five months, so the warning shows).
- **`leases.md#deposit`** (de/en): changing the instalments later changes only instalments not yet paid in full, with case 3 as example.
- **`reports.md#filter`** (de/en): the comparison chip, which charts it affects, the table view with the earlier years. Screenshot `reports-letting.png` stays without comparison.
- **"What's new"** (one entry for the package): open items with filters, sorting and totals; testing a CSV mapping; splitting a payment; the loan warning; the comparison in the reports.
  - The grouped import accounts and the deposit rule are mentioned only in the help: the first is a small layout change, the second makes the recalculation follow the documented rule.
- **Website:** the feature list names open items, bank import and loans already. `website/src/features.ts` gets "split payments" added to the bank import line (de/en) and "comparison with earlier years" to the reports line. Website screenshots only if `npm run website:screenshots` shows a changed page.

## Not included
- Splitting outgoing payments, splitting automatically, or splitting a payment that is already assigned (undo the allocation first).
- The comparison in the Excel/CSV export of the reports (the table view of each chart shows it); comparison for yearly charts, the rent roll and the arrears.
- Proposing a follow-up financing or a new instalment for loans.
- Deposit refunds when the deposit amount is lowered (see Q214.4); that remains the deposit settlement.

## Open questions
- **Q214.1 – Which payments can be split, and into what?**
  - (a) Open incoming payments only, into 2–10 parts for leases **and** WEG unit accounts of the account's properties; the parts must add up to the payment exactly.
  - (b) Like (a) but leases only.
  - (c) Also assigned payments (undo and split in one step).
  - **Recommendation: (a).** An owner paying the house money of two flats in one transfer is as common as a tenant with flat and garage. Requiring the exact sum avoids an unassigned rest; a part bigger than the open amount becomes that lease's credit, as today.
- **Q214.2 – How does a split payment appear in "All payments"?**
  - (a) One row for the bank transaction with the status **Split** and its parts as a hint; the parts appear in the lease and unit accounts.
  - (b) The original hidden and one row per part.
  - **Recommendation: (a).** The list then matches the bank statement line by line, which is what users reconcile against.
- **Q214.3 – When does the loan page warn?**
  - (a) For annuities, whenever a debt remains at the end of the fixed interest (amount and date, tone warning), and an additional error notice when the plan never repays the loan.
  - (b) Only when the plan never repays the loan, with the debt at the end of the fixed interest.
  - **Recommendation: (a).** "Would not repay the loan" is read as "not by the end of the fixed interest", the date after which the terms are unknown. The amount then is what the owner has to refinance, which the reminder task six months before (decision 235) is about.
- **Q214.4 – The deposit amount is lowered below what the tenant has already paid on it.**
  - (a) As today: a negative correction on the last paid instalment; the difference becomes credit on the lease account and pays the next charges.
  - (b) Refuse the change until the deposit is settled or refunded by hand.
  - **Recommendation: (a)** for now, with a sentence in `leases.md#deposit`: refunding the difference is a deposit settlement or a manual payment. It changes nothing that works today.
- **Q214.5 – What does the comparison in the reports show?**
  - (a) 1, 2 or 3 earlier years, each as a dashed line of the chart's main figure (vacancy rate, lost base rent, received rent, result), only in the monthly charts, plus the value of the first earlier year under the key figures.
  - (b) Only the previous year.
  - (c) Full earlier series (e.g. all stacked parts of the earlier year) next to the current bars.
  - **Recommendation: (a).** It fulfils "one or more years earlier" and keeps the charts readable; stacked bars of several years side by side would no longer be legible on a phone.

## Decisions (2026-12-15)
All open questions answered as recommended: Q214.1 → decision 605, Q214.2 → decision 606, Q214.3 → decision 607, Q214.4 → decision 608, Q214.5 → decision 609.

## Implementation notes
- **Changeset:** only `0162-payment-split.xml` was needed. The foreign key is the tenant-safe pair `(split_from_payment_id, tenant_id)` → `payment(id, tenant_id)` named `payment_split_from_payment_id_tenant_id_fkey`, like the other tenant-scoped foreign keys; an extra check `payment_split_check` keeps source `SPLIT` and `split_from_payment_id` together.
- **L8:** `LeasePayer` carries the `propertyId` so that the property filter and the totals need no second query. The dunning page keeps two lists in the address; the open items use the prefix `open` (`openPage`, `openSort`, `openPropertyId`, `openLevel`, `openAgeBand`) through a new `prefix` option of `PagedList`. `GET /open-items` now returns a `PageResponse` (the dashboard reads it with `size=100`).
- **L19:** the endpoint is `POST /bank-accounts/csv-preview` (`previewCsvStatement`, permission `ACCOUNTING_SETTINGS`); its integration test is the new `BankAccountIntegrationTest`. The `line` of a preview row or error counts records of the file, the header being record 1.
- **L20:**
  - A property mismatch of a part answers 409 `PAYMENT_PROPERTY_MISMATCH`, as a single assignment does today (the document says 422).
  - Undoing the split of a payment that is not split answers 409 `PAYMENT_NOT_ALLOCATED`, the code of the single undo.
  - In the split dialog each row offers the suggestions of the payment (leases and unit accounts) before anything is typed; typing searches the leases of the account's properties. Unit accounts are therefore chosen from the suggestions.
  - Query review, debtor side vs. bank side: payment list (parts hidden unless filtered by lease or unit account), duplicate check of the import (parts excluded), DATEV unassigned payments (`SPLIT` excluded) and community movements and transactions (parts excluded) count the bank transaction; lease and unit account balances, credit, owner statements, monthly owner report, tax overview, reports, DATEV lease payments, house money and open items count the parts through their allocations. Owner payouts, bills and loans only read outgoing payments and are not affected. `PaymentSplitIntegrationTest` covers both sides.
- **L33:** `LoanPlan.debtAt` takes the loan terms as its first argument (the plan is computed from them). The list shows a warning icon with the short text `loans.fixedEnd.neverRepaidShort` without the amount; the amount is on the loan page.
- **L40:** the integration test `DepositIntegrationTest.changingInstalmentsAfterPayment` uses the hand-calculated cases 1 and 3 with dates relative to today instead of 1 February 2027, because charges are only generated up to the current month; `DepositCalculationTest` has all cases of the document with fixed values.
