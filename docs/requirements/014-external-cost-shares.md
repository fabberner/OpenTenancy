# Feature: Heating and hot water costs from the metering service

- **Phase:** 3 – Utility costs, item 4
- **Status:** Done

## Goal
Heating and hot water costs are calculated by the metering service (e.g. according to HeizkostenV). The user takes over the result per unit and occupant period, so the statement contains them directly (decision 6).

## Users and roles
`ADMIN`, `MANAGER` and `ACCOUNTANT` record; `READONLY` reads.

## Flow (main scenario)
1. In a statement run (item 5) the tab "Metering service" shows all units of the property with their lease periods in the billing period.
2. The user enters per unit and occupant period the heating and hot water amounts and the § 35a labour share from the metering service statement, and attaches its PDF.
3. The sum of the entered amounts is compared with the total of the metering service statement (entered once); a difference is shown as warning.

## Data
**ExternalCostShare:** `runId`, `unitId`, `leaseId` (empty for vacancy), `periodFrom`, `periodTo`, `costTypeId` (heating, hot water), `amount`, `householdServicesLaborCost`, `documentId`; per run the `externalTotal` per cost type for the comparison.

## Rules
- Occupant periods are proposed from the leases (start/end within the billing period); vacant periods are borne by the owner.
- Amounts are taken over as entered (key DIRECT); no recalculation.
- Example: metering service total heating 4,000.00 €; entered A 1,250.40, B 1,980.10, C (tenant) 402.75, C (vacant) 366.75 = 4,000.00 → no warning.

## Implementation plan
- **Backend (`accounting`):** changeset `external_cost_share` (belongs to the run of item 5, so it is implemented together with the run table), service, controller.
- **API:** `/statement-runs/{id}/external-shares` (list proposal, save all).
- **Frontend:** tab in the statement run page with an editable table per unit and period.
- **Tests:** proposal of occupant periods (move-in/out, vacancy), sum check; Vitest; E2E as part of item 5.

## Acceptance criteria
- [x] Occupant periods are proposed from the leases including vacancy.
- [x] Entered amounts appear unchanged in the statements; a difference to the metering service total is warned.

## Implementation notes
- Implemented together with the run table of requirement 015 (same PR), as planned.
- `GET /statement-runs/{id}/external-shares` returns the cost types with key DIRECT (with bills in the period or saved amounts; otherwise all active DIRECT types), the occupant periods of all apartments and commercial units as proposal (vacancy without lease) and the saved amounts; `PUT` replaces amounts and totals (amounts of zero are not stored).
- The comparison with the metering service total is the warning `EXTERNAL_TOTAL_DIFFERENCE` of the calculation and is shown live in the tab ("Entered … · Difference …").
- The metering service PDF is attached as a property document (category BILL) via the documents section; a separate link per run was not needed.
- Bills of DIRECT cost types are only shown for comparison; without entered amounts the calculation warns `MISSING_EXTERNAL_SHARES`.

## Not included
Import of metering service files (formats differ per provider), own heating cost calculation (later).

## Open questions
Q7 – see `phase-3.md`.
