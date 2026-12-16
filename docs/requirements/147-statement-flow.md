# Feature: Utility statement as a guided flow

- **Phase:** 24 – Utility statement assistant, item 1
- **Status:** Implemented (2026-12-03, phase 24); done

## Goal
A utility statement is prepared step by step on one page that says what to do next, instead of a run page with tabs the user has to know.

## Users and roles
Users with `STATEMENT_PREPARE`; others see the run read-only with the same steps.

## Flow (main scenario)
The run page becomes a flow with six steps (decision 387), shown as a step bar at the top (desktop: horizontal with names; phones: "Step 3 of 6 · Costs and keys" with a menu):
1. **Property and period:** choose property and period (max. 12 months; suggestion: the previous calendar year after the last run); creates the run (today's "New run" dialog moves here).
2. **Completeness:** the checks of requirement 148 with their fixes; "Continue" is possible with open warnings, not with errors.
3. **Costs and keys:** today's "Costs" and "External shares" tabs: bills per cost type with their share in the period, allocation key per cost type, links to change a rule or a bill; heating costs.
4. **Calculate and check:** "Calculate", then the plausibility check (requirement 076) with the results per lease (balance, change to last year); recalculation after fixes.
5. **Letter and preview:** the letter template, a preview of one statement per lease (switchable), the new prepayment proposal (requirement 016).
6. **Send:** finalize, send by post/email/portal (today's send dialog as a step), deadlines; afterwards the run is "finalized" and the steps are read-only.

- Each step shows its state (open, done, warning) and a one-line explanation with a help link.
- The run remembers the furthest step; completed steps stay clickable; going back to step 3 after calculating marks step 4 as "recalculate".
- The list of runs shows the step of each draft ("Step 4 of 6").

## Edge cases and error cases
- **Run created before this change:** opens at the step its state implies (calculated → 5, finalized → 6 read-only).
- **Correction of a finalized run** (requirement 015): opens a correction run in the same flow.
- **Several users:** the version check as today; the page reloads the step on conflict.

## Data
`statement_run.current_step` (smallint, default 1; existing runs set by the changeset from their state).

## Acceptance criteria
- [x] A run goes through all six steps to sending in the E2E test with the demo data; results identical to today's run (same statements, same amounts – compared in an integration test against the hand-calculated example of requirement 015).
- [x] Old runs open at the right step (integration test of the changeset mapping).
- [x] Read-only users see the steps without actions.

## User documentation
- **Help:** "Utility statements" rewritten along the six steps, screenshots of each step (`utility-statements-step-<n>.png`), "Getting started › Tour" step for statements updated.
- **What's new:** "Utility statements step by step".
- **Website:** feature text and screenshot.

## Not included
- Changes to the calculation itself.

## Open questions
None.

## Implementation plan
- `statement-run-page` becomes `statement-flow-page` with child components per step (moving today's tab contents); `mat-stepper` non-linear with custom header.
- Changeset for `current_step`; `PATCH /statement-runs/{id}/step`.
- The calculation and sending services stay unchanged (tests guard it).

## Implementation notes (2026-12-03)
- **Step 1:** creating a run stays a dialog in the list of runs (property and period with the suggestion); the run then opens at step 2 and step 1 shows property and period read-only – a run cannot change them.
- **Step 2** shows the completeness warnings of the last calculation until requirement 148 adds its checks.
- **Page:** the run page itself became the flow (custom step bar, no `mat-stepper`); calculation and sending are unchanged – the hand-calculated example of requirement 015 (`StatementIntegrationTest`) passes with the step assertions added.
- **Steps on the server:** `current_step` (changeset 0122, `PUT /statement-runs/{id}/step`) only grows; calculating sets step 4, finalizing step 6; `StatementFlowMigrationTest` checks the mapping of old runs (final → 6, calculated → 5, others → 2).
- **Recalculate:** changing the metering service shares after calculating marks step 4 with "calculate again".
