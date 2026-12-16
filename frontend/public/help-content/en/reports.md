# Reports

**Reports** show how your properties develop over time: vacancy and tenant changes, rents and arrears, operating, heating and repair costs, income and expenses. Every chart can be shown as a table and downloaded as a picture.

![Reports](reports-letting.png)

## Who may see it {#permissions}

Every colleague sees the tabs **Letting**, **Rents and arrears** and **Costs**. The tab **Finances** – income, expenses, and the interest and repayment of [loans](loans.md) – is shown to administrators, property managers, accountants and read-only users; clerks do not see financing data.

<!-- decisions 224, 236 -->

## Filter and period {#filter}

The filter bar applies to all tabs and stays in the address, so you can bookmark or send a report:

- **Property** and **Owner**: only the units of this property or of this owner in the period. Clicking the chip opens the choice, × removes the filter.
- **Period**: **This year**, **Last year**, **Last 24 months** or **Custom period** with a from and a to month. With **Default period**, monthly reports show the last 24 months (vacancy) or 12 months (rents, finances), yearly reports the last five calendar years.
- **Comparison**: **None**, **1 year earlier**, **2 years earlier** or **3 years earlier**. The monthly charts then show the same months of each earlier year as a dashed line, labelled with its year: **Vacancy over time** (vacancy rate and lost base rent), **Expected and received** (the rent received in time and late) and, in the monthly view, **Income and expenses** (the result). Under the key figures of these charts stands the value of the first earlier year, for example "2025: 4.2 %". **Show as table** lists the earlier years as further columns, so you can read and copy the numbers.

Each tab starts with its key figures, followed by the sections as cards with a short explanation and the export. Next to every chart, **Show as table** switches to the numbers, and the download button saves the chart as PNG. The colours stay distinguishable with colour vision deficiencies; payment states such as "missing" have their own colours and always come with their label.

<!-- decision 262, requirement 088 -->

## Letting {#letting}

- **Key figures**: the vacancy rate with its change since the start of the period, the vacant units with their area, the lost base rent in the period and the average tenure.
- **Vacancy over time**: the vacancy rate by area per month and the lost base rent. A table lists the properties with their latest rate.
- **Tenure and turnover**: the average tenure of the running and of the ended leases, the move-outs per year, the turnover rate and the average number of vacant days until a unit was let again. The current year is marked "so far".

## Rents and arrears {#rents}

- **Key figures**: the monthly rent (warm) of the let units, the average base rent per m², the share of the rent paid in time in the period and today's arrears.
- **Rent roll**: per lease the units, tenants, area, base rent, prepayments, other rent parts, the total (warm rent), the base rent per m² and the last rent change, with sums per property. Vacant apartments and commercial units are listed as **vacant**.
- **Expected and received**: per month the rent charges by status – **paid in time**, **paid late**, **missing**, **not missing yet** – and a table with one row per lease and one dot per month.
- **Arrears**: the missing amounts by age (up to 30, 31–60, 61–90, over 90 days after the due date) and the leases with their missing amount; the names lead to the account.

![Rents and arrears](reports-rents.png)

## Costs {#costs}

- **Key figures**: operating costs, costs per m² and month, heating costs and repairs of the last complete year, each with the change against the year before.
- **Operating cost development**: operating and heating costs per year by [statement position](cost-types.md#positions), or **Per m² and month** of the let area.
- **Utility costs per let unit**: per unit and year from the final utility statements, per m² and month; units more than 30 % above the average of their property are red.
- **Heating cost development**: heating costs per year with the energy of the fuel bills and the costs per m².
- **Repair cost development**: maintenance per year and property, and the largest repair bills with their ticket.

![Costs](reports-costs.png)

## Finances {#finances}

On top are the income, expenses, result and the open bills of the period. Below, income and expenses per month or per year, by the date of the payment: base rents, prepayments, back payments from statements and other income against the paid bills by [expense group](cost-types.md#expense-groups); the three largest groups have their own colour, the others are shown as **Other expenses**. The line shows the result. Bills that are not paid yet are listed below the chart.

Interest and repayment of [loans](loans.md#plan) appear as expenses on the due date of each instalment, split by the shares of the properties. <!-- requirement 070 -->

## Exporting {#export}

**Export** next to each section saves it as **Excel (.xlsx)** or **CSV** – with the filters of the page, all rows, amounts as numbers and dates as dates. The Excel file starts with the title, the filters and the day of the export; CSV files use semicolons and, in German, the decimal comma, so they open correctly in Excel. The lists of [leases](leases.md#list), [bills](bills.md#list), [payments](payments.md) and [open items](dunning.md#open-items) have the same button.

![Export menu](reports-export.png)

Exports are available to administrators, property managers and accountants. Every export is recorded in the [audit log](audit-log.md) with its kind, filters and number of rows, never with its content. An export has at most 50,000 rows; narrow the filter for larger ones.

<!-- decisions 224, 232; requirement 069 -->

## Charts on the overview {#dashboard-charts}

The [overview](dashboard.md) shows the vacancy of the last 12 months and the income and expenses – or, without access to financing data, the expected and received rent. A click on the title opens the report.

## Good to know {#definitions}

- **Vacant** is an apartment or commercial unit without an activated lease on that day; drafts do not count. Parking spaces, garages and cellars are not in the rate. Units of a WEG community count only if you let them.
- **Vacancy rate** of a month: vacant area × days ÷ total area × days.
- **Lost base rent**: the base rent of the unit's last lease × vacant days ÷ days of the month; units never let lose nothing.
- **Turnover rate**: move-outs of the year ÷ apartments and commercial units.
- **Paid in time**: booked at the latest on the due date plus the days of the setting **Rent counts as missing after** in [dunning](dunning.md#settings).
- **Costs** are split by the service period of the bills, for example a bill for July 2025 to June 2026 half into each year. Income and expenses count on the day of the payment.
- The current area of a unit applies to all months.
- With an owner filter, the reports show the units of the owner with their full amounts, not split by ownership shares.
- The **comparison** uses the same filter and the same months as the current period, shifted by whole years – also for the default period. Yearly charts already show several years, and the rent roll and the arrears describe one day; they show no comparison. The comparison is not part of the Excel and CSV export; use the table view of a chart instead.

<!-- decisions 68, 221, 223–234, 609; requirement 068 -->

## Related chapters {#related}

- [Overview](dashboard.md)
- [Open items and dunning](dunning.md)
- [Cost types](cost-types.md)
- [Utility statements](utility-statements.md)
- [Loans](loans.md)
