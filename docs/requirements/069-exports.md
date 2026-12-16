# Feature: Exports of reports and lists

- **Phase:** 12 – Reports and landlord finances, item 4
- **Status:** Done (2026-11-29)

## Goal
Landlords, managers and accountants take reports and the main lists into Excel, for their own evaluations, the tax advisor or the owner.

## Users and roles
- **New permission `REPORT_EXPORT`:** ADMIN, MANAGER, ACCOUNTANT (decision 224).
- **Finance reports** additionally need `FINANCE_READ`.
- **Contacts:** the export keeps its own permission `CONTACT_EXPORT` (requirement 045).

## Flow (main scenario)
1. Every report table (requirement 068) and these lists get a button **Export** with "Excel (.xlsx)" and "CSV":
   - units, leases, open items, bills, payments, deposits (requirement 072), loans (070).
2. The export contains exactly what the user sees: the current filters, sorting and columns, all pages, up to 50,000 rows.
3. **Excel:**
   - one sheet with a title row (report, filters, date of export, organization);
   - headers, amounts as numbers with the € format, dates as dates;
   - frozen header row and autofilter;
   - for reports with a chart, a second sheet with the chart data.
4. **CSV:** UTF-8 with BOM, semicolon, German number format in a German UI and English in an English UI, one header row.
5. **Charts:** "Download PNG" exists from requirement 068. Printing uses the browser (print stylesheet: filters as text, charts and tables, no navigation).
6. The file name names the content and the date, e.g. `rent-roll_2026-11-28.xlsx`, in the UI language.

## Rules
- **Audit log:** every export writes an entry (user, export type, filters, row count). No content is logged.
- **Personal data:** exports contain names of tenants and owners where the list shows them, never contact details (phone, email, date of birth), except in the contact export with its own permission.
- **Computed in the backend** with the same queries as the screens, so screen and file never differ. The frontend does not build files.
- **Limit:** above 50,000 rows the export refuses with "Narrow the filter – at most 50,000 rows".

## Edge cases and error cases
- **Values starting with `=`, `+`, `-` or `@`** in text cells (for example a description): escaped against formula injection in CSV and stored as text in Excel.
- **Empty result:** the file has the title and header rows only.
- **Long-running export** (over 5 s): it is still synchronous. If needed later it becomes a bulk run (ADR-018).

## Data
No table; audit entries of type `EXPORT`.

## Implementation plan
- **Backend:**
  - `shared.export` with `TableExport` (columns with type: text, amount, date, number, percentage) and two writers: fastexcel and commons-csv, both already dependencies;
  - endpoints `GET …/export?format=xlsx|csv` next to each report and list endpoint, `@PreAuthorize(REPORT_EXPORT)`;
  - audit entry;
  - formula escaping.
- **Frontend:** `pm-export-button` (menu Excel/CSV, download with the file name from the response), placed in the report tables and the six lists; print stylesheet for reports; Transloco de/en.
- **Tests:**
  - writer tests (number and date formats, BOM, escaping of `=SUM(…)`);
  - an export of the rent roll compared to the screen query;
  - permission tests (CLERK 403, ACCOUNTANT ok, finance export without `FINANCE_READ` 403);
  - audit entry without content;
  - Vitest for the button;
  - E2E: export the rent roll as Excel and read it back with the test's Excel reader.

## Acceptance criteria
- [ ] Given the rent roll filtered to Lindenhof, when exported as Excel, then the file has the same rows and sums as the screen, amounts as numbers and dates as dates.
- [ ] Given a CSV export in German, then amounts use the decimal comma and the file opens in Excel with umlauts correct.
- [ ] Given a description `=HYPERLINK(…)`, then it is exported as text, not as a formula.
- [ ] Given a CLERK, then no export button is shown and the endpoint answers 403.
- [ ] Every export creates an audit entry without content.

## User documentation
- **Help:**
  - `reports.md#export` (new section) and one sentence in each list chapter (`units`, `leases`, `payments`, `bills`, `dunning`);
  - `users-and-roles` (the new permission);
  - screenshot of the export menu.
- "What's new".

## Implementation notes
- **Backend:**
  - `shared.export`: `ExportTable` (typed columns: text, amount, number, percent, date), `ExportWriter` (fastexcel and commons-csv), `ExportLog` (table `report_export` with audit trigger, changeset `0087`), `Exports` and `ExportResponses` (file name, at most 50,000 rows);
  - report exports through one endpoint `GET /api/v1/reports/export?kind=…&format=…&language=…` with the filter of the page (`ReportExports` builds the tables from the same service methods as the screens);
  - list exports `GET /leases/export`, `/bills/export`, `/payments/export`, `/open-items/export` with the parameters of the lists;
  - texts of the files in `messages*.properties` (`export.*`), language from the parameter `language`.
- **Permission:** `REPORT_EXPORT` for ADMIN, MANAGER and ACCOUNTANT. The finance report export also needs `FINANCE_READ`.
- **Frontend:** `pm-export-button` (menu Excel/CSV, file `<name>_<date>.<ext>`), placed at every report section and in the lists of leases, bills, payments (all payments) and open items.
- **Deviations:**
  - The units list has no export of its own: there is no list of all units, only the units of one property. The rent roll export contains every apartment and commercial unit with its lease or as vacant.
  - Deposits and loans get their export with requirements 072 and 070.
  - The Excel file has one sheet; charts are downloaded as PNG from the screen (requirement 068) instead of a second sheet with the chart data, because the sheet holds the same numbers as the table.
  - There is no print stylesheet: the browser prints the page as it is. The export and the PNG cover the needs.
  - The CSV of a report contains only the header and the data rows; the title and filter lines are in the Excel file only, so that the CSV can be imported directly.
  - Payments are exported without the sender's IBAN.

## Not included
- Scheduled exports by email, PDF reports, DATEV changes.
