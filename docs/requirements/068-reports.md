# Feature: Reports and charts

- **Phase:** 12 – Reports and landlord finances, item 3
- **Status:** Done (2026-11-28)

## Goal
- **Development over time:** landlords and managers see how their properties develop: vacancy, tenant changes, rents and arrears, operating, heating and repair costs, income and expenses.
- **Form:** charts with tables, filtered by property, owner and period.
- **Dashboard:** shows the two most important developments at a glance.

## Users and roles
- **All staff roles** see the pages "Letting", "Rents and arrears" and "Costs".
- **"Finances"** needs `FINANCE_READ` (ADMIN, MANAGER, ACCOUNTANT, READONLY; decision 236).
- **Portals:** not here; the owner portal is requirement 073.

## Flow (main scenario)
1. The main menu gets **Reports** with four tabs. The filter bar (property, owner, period, comparison) stays when switching tabs and is kept in the URL.
2. **Letting:**
   - **Vacancy over time:** line chart per month for 24 months (decision 229) with the vacancy rate by area and the lost base rent per month; table per property.
   - **Tenure and turnover** (decision 228):
     - average tenure of ended leases and of running leases (years, one decimal);
     - move-outs per year and turnover rate (move-outs ÷ apartments and commercial units at the start of the year);
     - average vacancy days between two leases of a unit;
     - bar chart per year, table per property.
3. **Rents and arrears:**
   - **Rent roll** (decision 230): table per unit with property, unit, area, tenant, base rent, utility and heating prepayment, other components, total (warm rent), base rent per m², date of the last rent change. Sums per property and overall; vacant units listed with the last base rent.
   - **Expected and received rent:**
     - stacked bar per month with received in time, received late, missing (requirement 066);
     - below it the matrix lease × month (paid, partly paid, open, not yet due) for the chosen 12 months.
   - **Arrears by age:** doughnut by age band (up to 30, 31–60, 61–90, over 90 days) and a list of leases with arrears, oldest due date, dunning level and a link to the account.
4. **Costs:**
   - **Operating cost development:** bar per year by cost type or statement position, from bills by service period. Toggle per m² per month.
   - **Operating costs per let unit** (decision 227):
     - from final utility statements: costs per unit per year and per m² per month, comparing the units of a property and the years;
     - units with more than 30 % above the property average are highlighted.
   - **Heating cost development:** heating and hot water per year: costs, consumption (kWh from fuel bills) and costs per m², line chart.
   - **Repair cost development:** maintenance group (requirement 067) per year and property, bar chart, plus the top 10 bills of the period with their ticket.
5. **Finances** (`FINANCE_READ`):
   - **Income and expenses** per month and per year by payment date (decision 225):
     - income: rent received, prepayments, back payments;
     - expenses: bills paid by expense group, loan instalments split into interest and repayment (requirement 070);
     - the result.
   - **Shown as:** stacked bars with a result line.
   - **Unpaid bills** of the period are listed separately as "open".
   - **Cold and warm rent:** the share of base rent and prepayments in the income.
6. **Dashboard:**
   - two new tiles with small charts: "Vacancy (12 months)" and "Income and expenses (12 months)";
   - the second needs `FINANCE_READ`; without it, the tile shows "Expected and received rent";
   - each links to its report.
7. **Every chart** has "Show as table" and "Download PNG". Excel and CSV come in requirement 069.

## Rules
- **Vacant** as on the dashboard (decision 68): an apartment or commercial unit without an activated lease on that day. Monthly rate = vacant area-days ÷ total area-days of the month.
- **Lost base rent** = base rent of the last lease of the unit × vacant days ÷ days of the month.
- **Received in time** = the payment allocation date is at most the due date plus the days of requirement 066; otherwise "received late".
- **Owner filter:** units the owner owned in the period, by ownership share for amounts in "Finances" (decision 238), and by unit for the other reports.
- **Periods:**
  - monthly reports by default cover the last 12 completed months;
  - yearly reports cover the last 5 calendar years;
  - comparison adds the same period one or more years earlier.
- **Jurisdiction:** reports work for all properties. Heating limits and CO₂ do not matter here.
- **Performance:** each report endpoint must answer within 1 s for 200 units and 10 years of data (test with generated data).

## Edge cases and error cases
- **No data in the period:** an empty state explaining which data the chart needs (for example "Costs per let unit needs final utility statements").
- **Units changed type or area** during the period: area-days use the area valid on each day (unit history in the audit log is not used; the current area applies, documented in "Good to know").
- **Leases over several units:** the rent roll shows the lease once with all its units. Vacancy counts every unit.
- **Partial years:** turnover rates of the current year are marked "so far".
- **Properties in AT/CH:** shown like German ones.

## Data
No table. New read endpoints under `/api/v1/reports/…`:
- `letting/vacancy`
- `letting/turnover`
- `rents/roll`
- `rents/received`
- `rents/arrears`
- `costs/operating`
- `costs/per-unit`
- `costs/heating`
- `costs/repairs`
- `finances/income-expenses`
- `dashboard/charts`

Each takes `ReportFilter` (property IDs, owner ID, from, to, compare years).

## Implementation plan
- **Backend:**
  - new module `reports` (read only, no own tables), one query class per report page, `ReportFilter`, `ReportController`s;
  - `MissingRent` and age bands from requirement 066;
  - performance test with generated data (Testcontainers, 200 units × 10 years, marked as integration test).
- **Frontend:**
  - `pm-chart` component (Chart.js, theme tokens, table view, PNG download);
  - route `/reports/:tab` with filter bar and four tabs;
  - two dashboard tiles;
  - Transloco de/en;
  - `pm-help-link` per tab.
- **Demo data:** changeset `NNNN-dev-seed-history.xml` with three years of history (see `phase-12.md`).
- **Tests:**
  - every query with a hand-calculated example. Vacancy: 3 units of 60/90/50 m², unit C vacant from 01.07.2026 → July rate 50 ÷ 200 = 25.0 %. Turnover: 2 move-outs, 8 units → 25.0 %. Received in time vs late around the days boundary;
  - Vitest for `pm-chart` (table view, empty state) and the pages;
  - E2E: open each tab with the demo data, filter by property, toggle table view.
- **ADR-035:** charts with Chart.js behind one component; reports computed on demand by SQL, no stored aggregates.

## Acceptance criteria
- [ ] Given the demo data, when a manager opens Reports › Letting, then the vacancy chart shows 24 months and the table matches the chart.
- [ ] Given the hand-calculated vacancy example, then the July rate is 25.0 % and the lost base rent is the last base rent × 31 ÷ 31.
- [ ] Given a CLERK, then the tab "Finances" and the dashboard tile "Income and expenses" are not shown and the endpoint answers 403.
- [ ] Given a filter by owner, then only units of that owner in the period are counted.
- [ ] Given dark mode, then charts use the dark colors and stay readable.
- [ ] Given any chart, when "Show as table" is chosen, then the same numbers appear as a table.
- [ ] Each report endpoint answers within 1 s with 200 units and 10 years of data.

## User documentation
- **Help:**
  - new chapter `reports` (de/en) with sections `#letting`, `#rents`, `#costs`, `#finances`, `#dashboard-charts`, `#definitions` (all rules above in words), each with a screenshot;
  - `dashboard.md` (new tiles, screenshot updated);
  - `help-chapters.ts`.
- "What's new".

## Implementation notes
- **Backend:**
  - module `reports` (read only): `Letting` (vacancy, turnover, tenure) and `YearSplit` (bills over years by service period) are pure functions with hand-calculated tests;
  - `ReportRepository` reads units, leases, rent terms, charges with allocations, bills, final statements and payments;
  - endpoints `GET /api/v1/reports/letting/vacancy`, `letting/turnover`, `rents/roll`, `rents/received`, `rents/arrears`, `costs/operating`, `costs/per-unit`, `costs/heating`, `costs/repairs`, `finances` (`FINANCE_READ`) and `dashboard`.
- **Permission:** new `FINANCE_READ` for ADMIN, MANAGER, ACCOUNTANT and READONLY, as decided. `REPORT_EXPORT` follows with requirement 069.
- **Arrears:** `MissingRent.ofLeases` first selects the leases that have an unpaid charge past the days, and computes open items only for them.
- **Performance:** `ReportPerformanceIntegrationTest` uses 10 properties, 200 units, ten years of paid monthly rent charges (48,000 charges and allocations) and 1,200 bills. Every endpoint answers in under one second. The test runs `ANALYZE` after the bulk insert, as autovacuum does in operation; without statistics the planner chose bad plans.
- **Frontend:**
  - Chart.js 4.6.1 behind `pm-chart` (`core/charts/chart.ts`), loaded with a dynamic import (initial bundle +4 kB);
  - colours as tokens `--pm-chart-1…8` with `light-dark()`;
  - table view and PNG download on a white background;
  - page `/reports/:tab` with the filter in the query parameters;
  - two chart tiles on the dashboard.
- **Demo data:** changeset `0086-dev-seed-history.xml` adds:
  - two ended leases in Lindenhof (WE 02 until 2021, WE 03 until the autumn of last year, vacant since);
  - bills of the last three years (Lindenhof only for the years three and two back, because the end-to-end tests check the statement of the previous year);
  - final utility statements of Lindenhof three and two years back.
- **Deviations:**
  - With an owner filter, all reports, including finances, show the units of the owner with their full amounts, not split by ownership share. The share split is part of the tax overview (requirement 071).
  - Expected and received rent in the demo shows only the months since the accounting start of the demo organization (about three months); moving it back would change the account balances the end-to-end tests check.
  - The turnover rate divides by the apartments and commercial units in scope today, not by those at the start of each year: units have no creation date in the data.
  - Heating costs per m² are per year.
  - The vacancy table per property shows the latest rate, the latest vacant units and the lost rent of the period, not the full monthly series (the chart shows it).
  - Loans are not yet in the finance report; requirement 070 adds them.

## Not included
- Exports (requirement 069), owner portal charts (073), forecasts, comparisons with external values.
