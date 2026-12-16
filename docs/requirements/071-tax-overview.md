# Feature: Tax overview (income from letting, "Anlage V")

- **Phase:** 12 – Reports and landlord finances, item 6
- **Status:** Approved (2026-11-28); done

## Goal
For each property in Germany, owner and year, the application shows the income and the deductible expenses ("Werbungskosten"), grouped like the form "Anlage V". The landlord or their tax advisor can fill in the tax return from it.

It is a preparation, not tax advice and not a tax form (decision 237).

## Users and roles
- **Seeing the overview:** users with `FINANCE_READ`.
- **Export:** additionally `REPORT_EXPORT`.
- **Depreciation data on a building:** users with `ACCOUNTING_WRITE`.
- **Owner portal:** owners do not see the overview in this phase; the owner statement stays their document.

## Flow (main scenario)
1. **Accounting › Tax overview:** choose the year, property and owner. For a private landlord the owner is the organization; with several owners, each owner gets their share.
2. **Income** (by date of receipt, decision 225):
   - base rent received;
   - prepayments received (operating and heating costs);
   - back payments received from utility statements;
   - refunds paid to tenants (negative);
   - other income (e.g. parking).

   Deposits are not income.
3. **Expenses** (by date of payment), grouped by tax category (requirement 067):
   - **Schuldzinsen** from the loans (070), interest of the year;
   - **Geldbeschaffungs- und Kontoführungskosten;**
   - **Grundsteuer;**
   - **umlagefähige Betriebskosten** (paid bills of the operating and heating groups);
   - **Erhaltungsaufwand:** immediately deductible, or spread over 2–5 years (see 5);
   - **Verwaltungskosten;**
   - **Versicherungen;**
   - **Sonstige Werbungskosten;**
   - **AfA** (see 4).
4. **Depreciation (AfA)** (decision 239):
   - new section "Depreciation" on the building: acquisition date, purchase price incl. incidental costs, share of land (amount or percentage), year of completion;
   - the application suggests the linear rate: 2.5 % for completion before 1925, 2 % from 1925, 3 % for completion from 2023;
   - the user can change rate and basis, e.g. with a separate expert opinion;
   - modernization bills (group "Modernization") are added to the basis from the year they were paid;
   - the year of acquisition counts by months (pro rata temporis).
5. **Spreading maintenance** (decision 240): on a maintenance bill the option "Spread over … years" (2–5, § 82b EStDV). The overview then shows the yearly share in each year, and the remaining years.
6. **Each line** can be opened to the bills, payments and loan lines behind it.
7. **Export:** Excel with one sheet per property and a summary sheet, and the note "Preparation for the tax return – no tax advice".

## Rules
- **Inflow/outflow principle:** income by payment date, expenses by payment date of the bill. Recurring payments within 10 days around the turn of the year count to the year they belong to (§ 11 EStG). This is applied to rents and loan instalments only, with a note.
- **Co-owners** (decision 238): amounts of the property are split by ownership shares on the payment date. Loans belong to their owner (requirement 070).
- **Units used by the owner** or vacant with no intention to let: not modelled. The help says that costs may then be only partly deductible.
- **Labels:** the labels follow the form "Anlage V", without line numbers, which change every year.
- **Jurisdiction:** only for properties in Germany (legal area `TAX`); other properties are listed with the hint of requirement 064.
- **Rounding:** sums per line to the cent. AfA is rounded per year to the cent.

## Edge cases and error cases
- **Bill paid without a recorded payment date:** listed under "not paid in the year", with a link to record the payment.
- **No depreciation data:** the line AfA shows "not entered" with a link to the building.
- **Building completed before 1925 bought in 2026:** 2.5 % suggested.
- **Property sold during the year:** income and expenses up to the sale; AfA by months.
- **Spread maintenance bill voided later:** all yearly shares are removed.

## Data
- `building.acquisition_date`, `acquisition_cost`, `land_share_amount`, `completion_year`, `depreciation_rate` (nullable, suggestion when empty), `depreciation_basis_override`.
- `bill.spread_years smallint` (null or 2–5).
- Legal area `TAX` in `LegalArea`.

## Implementation plan
- **Backend:**
  - `finance.TaxOverviewQuery` (income from payments and allocations, expenses from bills by tax category, interest from the loan summary), `Depreciation` (pure function), `SpreadMaintenance` (pure function);
  - endpoint `GET /api/v1/tax-overview?year&propertyId&ownerId`;
  - Excel export (`shared.export`).
- **Liquibase:** changeset for the building and bill columns; demo depreciation data for Lindenhof.
- **Frontend:** page Accounting › Tax overview, building section "Depreciation", bill field "Spread over … years", drill-down dialogs; Transloco de/en.
- **Tests:**
  - **Hand-calculated example**, Lindenhof 2026, owner the organization:
    - income: base rent 48,960.00; prepayments 19,440.00; back payments 412.60; refunds −185.20;
    - expenses: interest 6,962.05 (from the loan example); property tax 1,890.00; operating costs 21,456.00; maintenance 3,600.00 (of it one bill 4,500.00 spread over 3 years from 2026 → 1,500.00 in 2026); management 1,428.00;
    - AfA: basis 450,000.00 − land 90,000.00 = 360,000.00 × 2 % = 7,200.00.

    Each sum is written by hand in the test.
  - Depreciation in the year of acquisition (bought 15.04.2026 → 9 months: 360,000 × 2 % × 9 ÷ 12 = 5,400.00).
  - Co-owners with 1/2 and 1/2.
  - Rent of December paid on 05.01. counts to the old year.
  - Non-German property refused with `LEGAL_AREA_NOT_COVERED`.
  - Vitest; E2E: open the overview for Lindenhof 2026.

## Acceptance criteria
- [ ] Given the hand-calculated example, then every line and the result match the values in the test.
- [ ] Given a maintenance bill of 4,500.00 € spread over 3 years, then 2026, 2027 and 2028 each show 1,500.00 €.
- [ ] Given a building bought on 15.04.2026, then the AfA of 2026 is 9/12 of the yearly amount.
- [ ] Given two co-owners with 1/2 each, then each overview shows half of every property amount.
- [ ] Given a property in Austria, then it is not calculated and the hint explains why.
- [ ] The page and the export say "Preparation for the tax return – no tax advice".

## User documentation
- **Help:** new chapter `tax-overview` (de/en). It covers:
  - what it is for and who may use it;
  - step by step;
  - the depreciation data and spreading maintenance;
  - "good to know": the inflow/outflow principle, the 10-day rule, co-owners, owner use;
  - legal background (§§ 7, 9, 11, 21 EStG, § 82b EStDV; not tax advice), with screenshots;
  - `bills.md` (spreading), `properties.md#buildings` (depreciation).
- "What's new".

## Not included
- ELSTER, line numbers, special and degressive depreciation, holiday flats, commercial letting with VAT, trade tax.

## Implementation notes
- **Backend:**
  - module `finance`: `Depreciation` (pure: suggested rate, basis, AfA of a year by months, the yearly part of spread maintenance), `TaxOverviewRepository`, `TaxOverviewService`, `TaxOverviewController` under `/api/v1/tax-overview`;
  - `GET /api/v1/tax-overview?year&propertyId&ownerId` (`FINANCE_READ`), `GET …/export` (`REPORT_EXPORT`), `PUT …/buildings/{id}/depreciation` (`ACCOUNTING_WRITE`);
  - changeset `0090`: table `building_depreciation` (one row per building, with RLS and audit fields) and `bill.spread_years` (2–5); bills accept `spreadYears` only for cost types of the tax category `MAINTENANCE` (code `MaintenanceOnly`);
  - `LoanQuery.Instalment` carries the label of the loan for the drill-down.
- **Frontend:** page Accounting › Tax overview (`/accounting/tax-overview`) with year, property and owner, income and expense lines in form order that open to their amounts, the depreciation table per building with the dialog to enter the data, the field "Spread for tax" in the bill dialog for maintenance cost types.
- **Demo data:** changeset `0091` adds depreciation data to the first building of Lindenhof (450,000.00, land 90,000.00, completed 1972: 7,200.00 a year).
- **Tests:** `DepreciationTest` (7,200.00; 5,400.00 for 15.04.2026; spread 1,500.00 × 3), `TaxOverviewServiceTest` (hand-calculated year 2026 with the 10-day rule, deposits, spreading, modernization, co-owners 1/2, Austria refused), `TaxOverviewIntegrationTest` (year 2025 through the API, depreciation saving with version, permissions, export, `LEGAL_AREA_NOT_COVERED`), Vitest and E2E `tax-overview`.
- **Corrected example:** the interest "6,962.05 (from the loan example)" of the plan was wrong. The loan example of requirement 070 (200,000.00 at 3.6 %, 1,000.00 a month from 01.02.) pays 6,533.41 interest in its first year, and 6,382.51 with the special repayment of 10,000.00 on 01.07. The tests use their own hand-calculated examples instead of the Lindenhof figures of the plan.
- **Deviations:**
  - The depreciation data are entered from the tax overview (button per building), not in a separate section of the building page.
  - The 10-day rule is applied to rent only: rent paid and due within 22.12.–10.01. counts to the year it is due in (both dates in the short period, as the BFH requires). Loan interest counts by the due date of the instalment.
  - Refunds to tenants are netted in the line "Back payments and refunds from utility statements" instead of a line of their own.
  - Modernization is depreciated with the rate of the first building that has data, for the whole year it was paid.
  - Bills without a payment date are counted in a hint with a link to the bills, not listed one by one.
  - The export has one sheet for the chosen property (one row per amount, sums per line and the result), not one sheet per property with a summary sheet.
