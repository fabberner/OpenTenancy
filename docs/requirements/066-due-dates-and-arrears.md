# Feature: Due dates per lease and missing rent

- **Phase:** 12 – Reports and landlord finances, item 1
- **Status:** Done (2026-11-28)

## Goal
- **Due date per lease:** each lease has its own due date for the monthly rent. The default is the third working day (§ 556b BGB), and individual agreements like "on the 15th" can be entered.
- **When rent counts as missing:** the staff, the dashboard, the reports and the tenant in the portal see the same thing. A rent counts as missing only after a configurable number of days after its due date, because transfers take a few days to appear in the bank statement.

## Users and roles
- **Due date:** set in the lease form by users with `MASTER_DATA_WRITE`; after activation also by users with `LEASE_APPROVE`, as for other contract terms.
- **Days until "missing":** an organization setting (Settings › Organization › Accounting), changed by users with `ACCOUNTING_SETTINGS`.
- **Tenants** see their missing rent in the tenant portal.

## Flow (main scenario)
1. **Lease form, section "Rent":** a new field "Due date" with the options:
   - **"3rd working day of the month"** – the default for properties in Germany;
   - **"1st of the month"** – the default elsewhere (decision 198);
   - **"Working day …"** (1–10);
   - **"Day of the month …"** (1–28, or "last day").
2. Charges of months that are not yet due get the new due date when the field is changed. Charges already due keep theirs, so dunning and history stay as they were.
3. **Organization setting** "Rent counts as missing … days after the due date" (0–15, default 3).
4. **Dashboard, open items list, reports and portal** use the same rule: a charge is *missing* when it is not fully paid and its due date plus the days lies before today.
5. **Tenant portal:**
   - **Home:** when something is missing, a notice at the top: "Rent for December 2026 missing: 870,00 € – due on 03.12.2026", plus older months ("Missing in total: 1.740,00 € for 2 months").
   - **Rent account:** shows the missing months marked.
   - **Wording:** the text is friendly. Transfers can take a few days, and the notice says so. If a payment is already in the account but not yet assigned, it says "Payment received, still being assigned".
6. **Arrears by age:** the open items list gets a column "Age" and a filter by age band (up to 30, 31–60, 61–90, over 90 days after the due date). The reports (requirement 068) use the same bands.

## Rules
- **Due rule** = `THIRD_WORKING_DAY` (German working days, decision 23) | `FIRST_OF_MONTH` | `WORKING_DAY(n)` | `DAY_OF_MONTH(n)` | `LAST_DAY`. It is stored on the lease as `rent_due_rule` and `rent_due_day`.
- **Empty field:** new leases get the jurisdiction's default preselected (`RentDueLaw`). Existing leases keep "empty", which means the jurisdiction default as today, so nothing changes for them.
- **Scope:** the rule applies to rent charges (all rent components). Deposit charges keep their own due date (start of lease, requirement 072), and one-off charges keep the date entered.
- **First month:** the due date is never before the start of the lease, as today.
- **Dunning** keeps its own grace days (requirement 007). The days until "missing" only decide what is shown, not when a dunning letter is proposed.
- **House money (WEG)** keeps its due date (decision 105); the setting applies to rent only.

## Edge cases and error cases
- **`DAY_OF_MONTH(31)`** is not offered. "Last day" covers that.
- **Changing the rule** after charges were already paid in advance: only unpaid, not-yet-due charges are moved.
- **Portal with several leases:** the notice per lease.
- **Credit in the account** larger than the missing amount: no notice, because the balance covers it.
- **Days setting 0:** missing from the day after the due date.

## Data
- `lease.rent_due_rule varchar(20)` (null = jurisdiction default) and `lease.rent_due_day smallint`, with a check that the day is set exactly for `WORKING_DAY` (1–10) and `DAY_OF_MONTH` (1–28).
- `organization.rent_missing_after_days smallint NOT NULL DEFAULT 3` (0–15).
- No new table.

## Implementation plan
- **Backend:**
  - `RentDueRule` (value type with `dueDate(YearMonth)` using `WorkingDays`), used by `ChargeGenerator` instead of `RentDueLaw` when the lease has a rule;
  - `LeaseService` moves the due date of unpaid future charges when the rule changes;
  - `MissingRent` query (one rule, used by dashboard, open items, portal and reports);
  - open items with age and age band;
  - portal endpoint `GET /portal/leases/{id}/missing-rent`;
  - organization settings field.
- **Liquibase:** one changeset for the lease columns and the organization column.
- **Frontend:**
  - lease form field with explanation;
  - organization setting;
  - open items age column and filter;
  - portal notice on home and account;
  - Transloco keys de/en.
- **Tests:**
  - unit tests of `RentDueRule` with a calendar by hand: December 2026 – 3rd working day = Thursday 03.12.2026; working day 1 = 01.12.; day 15 = 15.12.; last day = 31.12.; for January 2027 – 3rd working day = Wednesday 06.01.2027 (01.01. holiday, 02./03.01. weekend, then 04., 05., 06.);
  - `ChargeGenerator` integration test (changing the rule moves only future unpaid charges);
  - missing rule with days 0 and 3 around the boundary;
  - the portal shows only the own lease (portal scope test);
  - Vitest for form and notice;
  - E2E: tenant `tenant.a` sees the missing rent of the demo data.

## Acceptance criteria
- [ ] Given a lease with "Day of the month 15", when charges are generated for January 2027, then the rent is due on 15.01.2027.
- [ ] Given an existing lease without rule, then its charges keep the third working day (Germany).
- [ ] Given the rule changes on 10.12.2026 from "3rd working day" to "15th", then the December charge (due 03.12., unpaid) keeps 03.12. and January moves to 15.01.
- [ ] Given "missing after 3 days" and an unpaid rent due 03.12.2026, then it is shown as missing from 07.12.2026, not on 06.12.
- [ ] Given a tenant with a missing rent, when they open the portal, then the home page shows the month, amount and due date.
- [ ] Given a payment received but not assigned, then the portal says it is being assigned instead of "missing".
- [ ] The dashboard tile "Open items", the open items list and the portal show the same missing amounts.

## User documentation
- **Help:**
  - `leases.md#rent-due` (new section, de/en);
  - `organization-settings` (the days setting);
  - `payments` or `dunning` (difference between "missing" and dunning grace days);
  - `portal-tenant.md#account` (the notice, with a screenshot of the portal home with a notice, also mobile).
- "What's new".

## Implementation notes
- **Rule storage:** `lease.rent_due_rule` is `WORKING_DAY`, `DAY_OF_MONTH` or `LAST_DAY` with `rent_due_day`. "3rd working day" and "1st of the month" are the default (empty) or `WORKING_DAY 3` and `DAY_OF_MONTH 1`. For properties outside Germany, working days skip weekends only, not the German holidays.
- **Moving due dates:** charges exist up to the current month only, so a changed rule applies to all later months automatically. An unpaid, not yet due charge of the current month is moved by the charge generator (`ChargeService.generate`, `LeaseChanged`).
- **Shared rule:** `MissingRent` (accounting) is used by the dashboard (`OpenItemsQuery`), the open items list (`DunningService.openItems`, now with `daysOverdue` and `ageBand`) and the portal endpoint `GET /portal/leases/{id}/missing-rent`.
- **Deviations:**
  - The setting "Rent counts as missing after (days)" is stored with the dunning settings (`dunning_policy.rent_missing_after_days`) and edited in **Open items and dunning** › **Settings**, next to the grace days, instead of Settings › Organization. The difference between both values is visible in one place, and `ACCOUNTING_SETTINGS` already applies there.
  - The portal does not show "Payment received, still being assigned": a payment that is not assigned has no lease, so it cannot be shown to a tenant. The notice says instead that payments appear a few days after they arrive.
  - The age filter of the open items list works in the browser: the list is not paged.
  - The help screenshot of the notice and the E2E test create a manual charge for the demo tenant and delete it afterwards; the demo data stays without arrears for Jonas Schulz.

## Not included
- Reminder emails to tenants about missing rent (dunning stays the way to remind).
- Due dates per rent component.
