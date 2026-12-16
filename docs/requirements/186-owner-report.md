# Feature: Monthly owner report

- **Phase:** 37 – Confirm and report, item 2
- **Status:** Done (2026-12-07), approved 2026-12-07 (decisions 536–539)

## Goal
Owners whose flats are let by the management ask every month how things are going. Afterwards each such owner gets a short report on the 5th: rent received and arrears per unit, vacancy, tickets and costs, bills, due inspections, re-lettings and the payout – in the owner portal and by email.

## Users and roles
- Settings and preview: ADMIN, MANAGER (`MASTER_DATA_WRITE`); template: `TEMPLATE_DESIGN`.
- Owners: see their reports in the owner portal.

## Flow (main scenario)
1. **Recipients (decision 536):** owners (requirement 032 ownerships) of units or properties with lease management (units with leases managed in OpenTenancy); owners of a WEG only are not included. Per owner the report can be switched off (owner contact › "Monthly report"); the organization can switch the feature off as a whole.
2. **Content (decision 537):** per owner and month: per unit target rent and received payments, arrears at month end (with lease number, no tenant names), vacancy days; tickets opened/closed and their bill costs; bills booked for the owner's units/property share; inspections due in the next two months; listings and re-lettings (requirement 180); payout of the owner statement (requirement 032) if one was made; totals.
3. **Timing (decision 538):** a job on the 5th of each month creates the reports of the previous month; staff see "Owner reports" with a preview per owner before the 5th (the report of the current state) and the history.
4. **Delivery (decision 539):** the PDF (template `OWNER_REPORT`, adaptable) is shared in the owner portal (Documents, notification "New monthly report") and sent by email with the PDF according to the owner's notification settings.

## Edge cases and error cases
- An owner with several properties gets one report with a section per property.
- A month without any change still gets a report (rent and vacancy).
- Owners who sold within the month get the report for their days of ownership.

## Data
- `owner_report` (contact, period, document_id, created_at, sent_at), `contact.monthly_report` (boolean, default true), `organization.owner_reports` (boolean).
- Module `accounting` (figures), `communication` (sending).

## API
- `/owner-reports` (list, preview `GET /owner-reports/preview?contactId&period`, PDF), settings on contact and organization.

## Acceptance criteria
- [x] The figures of a hand-calculated example (two units, one vacant half the month, one arrear, one ticket with a bill) are correct (integration test).
- [x] The job on the 5th creates, shares and emails the reports; switched-off owners get none (integration test with fixed day).
- [x] E2E: preview of an owner, the owner sees the report in the portal.

## User documentation
- **Help:** new section in "Owner statements" or own chapter "Owner report" (`owner-report.md`, de/en); "Owner portal"; screenshots.
- **What's new**; website feature text.

## Deviations from the plan
- **Recipients:** ownerships (whole property or unit) overlapping the month of properties that are not archived; in a property with a WEG community only unit owners whose unit has a lease managed here. The owner's days are cut to the month (sold within it → their days only).
- **Figures:** rent target = RENT charges due in the month; received = payments on them booked by the month end; arrears = everything due by the month end (except deposits) still open then; vacancy = days without an activated lease per unit; tickets = reported (reporting date) or done in the month, costs = recorded bills linked to the ticket; bills = recorded bills with an invoice date in the month (owners of a share of the whole property see bills × share; unit owners only their unit's bills); inspections due by two months after the month (never done ones as due now); listings published or let in the month; payouts = owner payouts booked in the month.
- **Delivery:** owners with an active portal account get the PDF shared with their contact (category STATEMENT) and the usual new-document notification (email without content, by their notification settings); owners without portal access get it by email with the PDF; owners without both get it stored only (delivery NONE). One report per owner and month (`owner_report` unique), also when created again.
- **Switches:** the owner switch and the organization switch are on the page "Accounting › Owner reports" (not on the contact form and organization settings); the organization switch only stops the automatic run on the 5th, "Create missing reports now" still works.
- **Staff page:** month by previous/next buttons (default the previous month), preview with the figures as of now and the PDF; administrators and managers (`MASTER_DATA_WRITE`).
- **Template:** `OWNER_REPORT` (adaptable, required variables `sections` and `totals`); the report is written in the owner's correspondence language.
- **Names:** `MonthlyOwnerReport…` classes, because `OwnerReportRepository` is the report appended to the owner statement (requirement 023).

## Not included
Freely configurable report contents, reports for WEG owners.
