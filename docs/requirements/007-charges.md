# Feature: Charges (rent receivables)

- **Phase:** 2 – Tenancies and payments, item 2
- **Status:** Done

## Goal
For every activated lease the monthly rent becomes a receivable (charge) per rent component automatically, so the user sees at any time what each tenant owes, without entering anything per month. Charges are what payments are allocated to (item 3) and what dunning is based on (item 4).

## Users and roles
`ADMIN`, `MANAGER` and `ACCOUNTANT` create manual charges and corrections (Q2); `READONLY` reads. Generated charges are created by the system.

## Flow (main scenario)
1. Activating a lease creates the charges from the start month up to and including the current month; a nightly job creates the charges of the new month for all active leases.
2. The lease detail page shows the section "Account": charges per month with component, amount, due date, paid amount and open amount, plus the balance of the lease.
3. Changing the rent or the lease period with retroactive effect creates correction charges for months already charged (Q8); future months simply use the new values.
4. The user records a manual charge (type OTHER, e.g. key replacement) with amount, due date and description.
5. The deposit agreed in the lease becomes a charge of type DEPOSIT, due on the start date (Q5).

## Data
**Charge:** `leaseId`, `type` (RENT, DEPOSIT, STATEMENT_BALANCE, DUNNING_FEE, OTHER), `rentComponentType` (for RENT), `origin` (GENERATED, CORRECTION, MANUAL), `periodFrom`, `periodTo` (for RENT: one calendar month or the part of it the lease covers), `amount` (may be negative only for corrections), `dueDate`, `description` (required for OTHER, max 500).
Paid and open amounts are derived from the payment allocations (item 3); until then the open amount equals the amount.

## Rules
- **One charge per lease, component type and month** for generated charges (unique key), so the generator can run any number of times without creating duplicates.
- **Due date** (Q6): the third working day of the month – Monday to Friday, not counting nationwide public holidays; for the first month of a lease not before the start date.
  Example: January 2027 – Friday 1 January is New Year's Day, Monday 4 is day 1, Tuesday 5 day 2, so the rent is due on Wednesday 6 January 2027.
- **Partial months** (Q7): amount = monthly amount × days covered ÷ calendar days of the month, rounded HALF_UP to cents, computed per component.
  Example: move-in on 17 February 2027, base rent 750.00, utility prepayment 200.00. February has 28 days, 12 of them are covered: base rent 750.00 × 12 ÷ 28 = 321.428… → **321.43**; prepayment 200.00 × 12 ÷ 28 = 85.714… → **85.71**; total 407.14.
  Example: rent term change on 16 June 2027 from 800.00 to 830.00 base rent: 800.00 × 15 ÷ 30 = **400.00** plus 830.00 × 15 ÷ 30 = **415.00**, one charge of 815.00 for June.
- **Corrections** (Q8): if a change affects months that are already charged, the generator computes the target amount per month and component and creates a correction charge for the difference.
  Example: March 2027 was charged with 750.00 base rent; the rent is changed retroactively to 780.00 from 1 March: correction **+30.00** for March, due on the date of the change.
  Ending a lease retroactively on 15 March: target for March 750.00 × 15 ÷ 31 = 362.903… → 362.90, already charged 750.00, correction **−387.10**; nothing is removed.
- Charges are never changed or deleted once generated; manual charges can be changed or deleted while no payment is allocated.
- Drafts get no charges; deleting an activated lease is no longer possible once it has charges (item 1).

## Implementation notes
- **Accounting start (addition to the approved plan):** existing leases that started years ago would otherwise get charges for every month since their start and show large, fictitious arrears. Administrators can therefore set an *accounting start* month in the organization settings; charges (including deposits due earlier) are generated only from that month on. Empty (the default) keeps the approved behaviour: from the start of each lease. Months before the accounting start are ignored by the comparison, so setting it later never creates corrections. The demo organizations start two months before the migration date.
- **Synchronous regeneration:** `LeaseChanged` is handled in the same transaction as the change of the lease, so the lease page shows new charges and corrections immediately and a failure rolls the change back. The generator locks the lease row, so concurrent changes and the nightly job are serialized.
- **Comparison per type, component and month:** generated charge plus its corrections are compared with the target; a missing month is generated, a difference becomes a correction due on the day of the change. Several OTHER lines of a rent term become one charge with their descriptions joined.
- **ADR-007** is implemented: Spring `@Scheduled` (02:00 Europe/Berlin) with ShedLock (`shedlock` table); jobs enumerate organizations through the `SECURITY DEFINER` function `organization_ids()` and bind each with `TenantContext.callWithTenant`. In development (`app.charges.generate-on-start`) the job also runs once at startup.
- The balance is "charged up to today"; paid and open amounts become real with requirement 008.

## Implementation plan
- **ADR-007:** Spring `@Scheduled` + ShedLock (`shedlock` table, RLS exception in `RowLevelSecurityCoverageTest` and audit-field exception). The job runs at 02:00 Europe/Berlin, iterates over organizations and binds each with `TenantContext.callWithTenant`.
- **Backend (`accounting`):** changeset `charge`, `ChargeGenerator` (pure calculation: lease terms + period → target charges; no database access, fully unit-tested), `ChargeService` (compares target and existing charges, inserts missing ones and corrections), `WorkingDays` (nationwide holidays incl. Easter-dependent ones). `tenancy` publishes a `LeaseChanged` event after commit; `accounting` regenerates that lease.
- **API:** `GET /leases/{id}/charges` (paged, sort by due date), `POST /leases/{id}/charges` (manual), `PUT`/`DELETE /leases/{id}/charges/{chargeId}` (manual only), `GET /leases/{id}/balance`.
- **Frontend:** section "Account" on the lease detail page with balance, charge table and dialog for manual charges; i18n en/de.
- **Tests:** `ChargeGeneratorTest` with the examples above and month boundaries (31/30/28/29 days, leap year 2028, lease ending on the last day), `WorkingDaysTest` (New Year, Easter 2027 and 2028, 1 May on a weekend, Christmas), integration tests for idempotence, corrections, tenant isolation and roles, job run for two organizations; Vitest; E2E: activating a lease shows charges since its start.
- **Demo data:** generated on application start in `dev` (the generator runs once at startup), so demo charges always reach the current month.

## Acceptance criteria
- [x] Activating a lease that started three months ago creates the charges of all four months, per component, with correct due dates.
- [x] Running the generator twice creates no duplicates.
- [x] Partial months and retroactive changes produce the amounts of the hand-calculated examples.
- [x] The job creates the charges of a new month for all organizations and leases.
- [x] Manual charges can be created by an accountant; generated charges cannot be edited.
- [x] Charges of another organization are not visible (404).

## Not included
Payments and allocations (item 3), dunning fees (item 4), statement balances (Phase 3), state public holidays, interest, VAT (Q3).

## Open questions
Q5, Q6, Q7, Q8 – see `phase-2.md`.
