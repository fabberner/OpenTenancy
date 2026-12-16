# Feature: Utility statements

- **Phase:** 3 – Utility costs, item 5
- **Status:** Done

## Goal
For a property and billing period the software calculates one statement per lease: costs per cost type with key and share, minus the prepayments, giving an additional payment or credit. The owner's share of vacant periods is shown separately.

## Users and roles
`ADMIN`, `MANAGER` and `ACCOUNTANT` create, calculate and finalize runs; `READONLY` reads.

## Flow (main scenario)
1. "Utility statements" lists runs per property and period with status and deadline.
2. The user creates a run (property, period, default calendar year, Q8). Tabs: costs (bills per cost type with their share in the period, Q4), metering service (item 4), check (warnings: missing readings, missing persons, bills without key …), statements.
3. "Calculate" produces a draft statement per lease with prepayments in the period (Q9) and the owner's vacancy share; the user reviews the lines.
4. "Finalize" fixes the run: statements become ready to send (item 6); balances become charges when sent (Q10).
5. Per statement the proposed new prepayment is shown (Q11) and can be accepted.

## Data
**UtilityStatementRun:** `propertyId`, `periodFrom`, `periodTo`, `status` (DRAFT, FINAL), external totals.
**UtilityStatement:** `runId`, `leaseId` (empty for the owner's vacancy statement), `periodFrom`, `periodTo`, `totalCosts`, `totalPrepayments`, `balance`, `householdServicesLaborCost`, `proposedPrepayment`, `status` (DRAFT, SENT, CORRECTED), `version`, `sentDate`, `documentId`, `balanceChargeId`.
**UtilityStatementLine:** `statementId`, `costTypeId`, `allocationKey`, `totalAmount`, `totalBasis`, `unitBasis`, `amount`, `householdServicesLaborCost`.

## Rules
- **Costs per cost type** = sum of the bill shares in the period (Q4), restricted to the participating units of the rule (Q3) and to the bill's scope (building/unit).
- **Bases per key:** area × days, person-days (vacancy counts one person, Q6), units × days, co-ownership share × days, consumption from meters (Q5), DIRECT from item 4.
- **Share of a lease** = cost × lease basis ÷ total basis, rounded HALF_UP per line (Q12); the vacancy share goes to the owner.
- **Prepayments** = UTILITY_PREPAYMENT and HEATING_PREPAYMENT charges with period in the billing period (charged, not paid – unpaid prepayments stay open items).
- **Hand-calculated example** (reference example of `phase-3.md`, plus prepayments of C: 6 × 60.00 = 360.00, heating C tenant 402.75):
  C's costs 148.77 (property tax) + 74.38 (water) + 402.75 (heating) = **625.90**; prepayments **360.00**; additional payment **265.90**. Owner's vacancy share 151.23 + 75.62 + 366.75 = **593.60**.
- **§ 35a:** the labour share of the bills is distributed with the same key and shown per line.
- A FINAL run cannot be recalculated; corrections follow item 6 (Q13).

## Implementation plan
- **Backend (`accounting`):** changesets `utility_statement_run`, `external_cost_share`, `utility_statement`, `utility_statement_line`; `StatementCalculator` (pure; inputs: units, leases with periods and persons, bills with shares, rules, readings/consumption, external shares; output: statements and lines) with the reference example and edge cases; services, controllers.
- **API:** `/statement-runs` (paged, create), `/statement-runs/{id}` (get, calculate, finalize, delete draft), `/statement-runs/{id}/statements` (list), `/statements/{id}` (lines), `/statements/{id}/prepayment` (accept proposal).
- **Frontend:** runs list, run page with tabs costs / metering service / check / statements, statement detail with lines.
- **Tests:** `StatementCalculatorTest` (reference example, move-in in the middle, two tenants after each other, consumption with interpolation, co-ownership shares, units key, rounding, § 35a), integration tests (run lifecycle, prepayments from charges, isolation, roles); Vitest; E2E: complete run for the demo property.

## Prepayments before the accounting start (added in Phase 7)
Decision 127: for the months of the period before the organization's accounting start, which have no charges, the prepayments agreed in the lease count (`ChargeGenerator.agreedPrepayments`, the same calculation as the charges, partial months by days); months with a prepayment charge keep the charge. The check shows `PREPAYMENTS_FROM_LEASE` per lease. Example: accounting start 1 April 2025, C's prepayment 60.00, lease until 30 June: 3 × 60.00 agreed + 3 × 60.00 charged = 360.00.

## Acceptance criteria
- [x] A run calculates one statement per lease with lines per cost type and the owner's vacancy share.
- [x] Results match the hand-calculated example to the cent.
- [x] Missing data is listed as warnings before finalizing.

## Implementation notes
- **`StatementCalculator`** (pure) splits every unit's period into segments occupied by a lease or vacant and distributes each cost (sum of the bill shares per cost type and bill scope) by the segments' bases: area × days, person-days (a vacant unit counts one person; a lease with several units counts its persons once), units × days, co-ownership share × days, consumption from `MeterConsumptionQuery` (segments chain at their boundaries, so tenant and vacancy add up to the period's consumption). DIRECT lines come unchanged from the metering service.
- **Rules:** the rule of a cost type with the latest `validFrom` on or before the period start applies; without rule the cost type's default key with scope ALL. Bills scoped to a unit go to that unit only; bills scoped to a building to the participating units of that building.
- **Statements** are created for every lease overlapping the period; `billed` is false for leases without prepayment components (flat rate), they are calculated (so others do not carry their share) but not sent. Prepayments = UTILITY_PREPAYMENT and HEATING_PREPAYMENT charges with period start in the billing period, corrections included. The owner's statement collects vacancy shares and costs no unit takes part in (warnings `NO_PARTICIPATING_UNITS`, `ZERO_BASIS`).
- **Proposal** of the new prepayment only for leases that continue after the period; the accepted amount is stored on the statement (`PUT /statements/{id}/prepayment`) and applied when sending (requirement 016).
- **Warnings** (stored with the run as codes and IDs, no personal data): missing area, persons, co-ownership shares, readings; estimated consumption; missing metering service amounts; difference to the metering service total.
- **Finalizing** calculates once more and fixes the run (`FINAL`); final runs cannot be recalculated or deleted. Runs are unique per property and period start; periods are limited to twelve months (database check and `StatementPeriod`).
- The run overview shows the deadline (end of period + 12 months); warnings three months before follow with requirement 016.
- Pages: "Utility statements" (`/accounting/statements`, linked from the payments page) and the run page with the tabs costs, metering service, check and statements; statement details in a dialog.

## Not included
Own heating cost calculation, statements for owners (Phase 5), WEG statements, VAT.

## Open questions
Q3–Q6, Q8–Q12 – see `phase-3.md`.
