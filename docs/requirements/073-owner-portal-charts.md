# Feature: Charts in the owner portal

- **Phase:** 12 – Reports and landlord finances, item 8
- **Status:** Approved (2026-11-28); done

## Goal
Owners of rented units see the development of their units in the owner portal as charts (decision 233). This covers income and expenses, vacancy and costs, in addition to the owner statements they already receive.

## Users and roles
- **Portal users with ownership of rented units:** the owner portal, rental management (decision 89).
- **WEG owners without rented units managed by the organization:** see nothing new.
- **Tenants:** see nothing new here; their missing rent is requirement 066.
- **Staff:** need no new permission. Whether owners see charts is an organization setting, "Show charts in the owner portal", default on (decision 233).

## Flow (main scenario)
1. **Owner portal › new page "Development"**, linked from the home page and from each unit.
2. **Income and expenses per year** (last 5 years) and per month (last 12 months), by payment date:
   - rent received for the owner's units by share;
   - bills paid for them, by expense group;
   - management fee;
   - result.

   These are the same amounts as in the owner statements.
3. **Vacancy:** vacant days per year and unit, lost base rent.
4. **Costs per unit:** operating and heating costs per m² per month from the final utility statements, per year.
5. **Units:** a filter by unit if the owner has several.
6. **Every chart** has the table view and "Download PNG" as in the staff reports. There is no Excel export in the portal.

## Rules
- **Portal scope** (ADR-019): only the owner's units in the periods of their ownership, with their share. A test covers every endpoint (`PortalScopeCoverageTest`).
- **Tenant names** are not shown in the charts: units are named by their number and location.
- **Same source as the staff reports:** the queries of requirement 068, restricted to the portal scope.
- **Mobile:** the page is used on phones. Charts stack, and tables scroll horizontally in their container.

## Edge cases and error cases
- **Owner since this year:** periods before the ownership are empty and marked "before your ownership".
- **Organization setting off:** the page and the link are hidden and the endpoints answer 404.
- **Owner of WEG units only** without rental management: the page is hidden.

## Data
- `organization.owner_portal_charts boolean NOT NULL DEFAULT true`.
- Portal endpoints `GET /api/v1/portal/owner/development/…`.

## Implementation plan
- **Backend:** portal controller using the report queries with the `PortalScope` restriction; setting field.
- **Frontend:** portal page "Development" with `pm-chart` (phone layout), links from home and unit pages, setting in the organization settings; Transloco de/en.
- **Tests:**
  - portal scope: owner A sees only their units and share;
  - another owner's unit gives 404;
  - the setting off hides everything;
  - the amounts equal the owner statement of the same period for the demo owner `owner.a` (hand-checked example from the demo data);
  - Vitest;
  - E2E with `owner.a` on desktop and phone width.

## Acceptance criteria
- [ ] Given `owner.a`, when they open "Development", then they see charts for their units only, with their share.
- [ ] Given the same period, then the yearly result equals the result of the owner statements.
- [ ] Given the organization switches the setting off, then the page and the link disappear.
- [ ] Given a phone width, then charts and tables fit the screen without horizontal page scrolling.

## User documentation
- **Help:**
  - `portal-owner.md#development` (new section, de/en, screenshot desktop and mobile);
  - `organization-settings` (the setting);
  - `portals-staff` (what owners see).
- "What's new".

## Not included
- Exports in the portal, charts for WEG owners (house money, reserves), comparisons with other owners.

## Implementation notes
- **Backend:**
  - `accounting.OwnerDevelopment` runs the owner statement calculation (requirement 023) for each of the last five years and twelve months, without corrections, opening balances and payouts: income, expenses by expense group (plus house money of let WEG units), the management fee with VAT and the result of the owner's share;
  - `reports.OwnerReports` gives the owner's apartments and commercial units, the vacant days and lost base rent per year and unit (`Letting.vacancy`) and the costs per m² and month from the final statements (`ReportService.costsPerUnit`), restricted to the owner;
  - `GET /api/v1/portal/owner/development?unitId` (`PortalDevelopmentController`), 404 when the setting is off, the user owns no let unit, or the unit is not theirs; listed in `PortalIsolationIntegrationTest.COVERED`;
  - `GET /api/v1/portal/me` has the new flag `development`;
  - changeset `0094`: `organization.owner_portal_charts` (default true), in the organization settings API.
- **Demo data:** changeset `0095` lets W1 in "Ahornweg 5" of Olivia Ahorn (`owner.a`) to a fictitious tenant from 2024 with payments since the accounting start, so `owner.a` sees the page. Without it, `owner.a` owns only a WEG unit without rental management and would see nothing (rule of this requirement).
- **Frontend:** portal page `/portal/development` with the unit filter, years/months toggle, the income and expenses chart (income up, expense groups and fee down, result line), vacant days and costs per m² per unit and year; links from the home page owner card and "My properties"; checkbox "Show charts in the owner portal" in the organization settings.
- **Tests:** `OwnerDevelopmentIntegrationTest` (hand example 850.00 − 120.00 − 35.70 = 694.30, equal to the owner statement of the month; isolation; setting off; tenant), Vitest `portal-development.spec.ts`, E2E `owner-development` on desktop and phone width.
- **Deviations:**
  - Vacant days count over the whole year, also before the ownership began; the finance periods before the ownership are marked and named below the chart.
  - Vacancy and costs are per unit as a whole (not by share); income and expenses are by share as in the owner statement.
  - The link is on the home page owner card and the page "My properties", not on each unit page.
