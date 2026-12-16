# Feature: Completeness check before calculating a statement

- **Phase:** 24 – Utility statement assistant, item 2
- **Status:** Implemented (2026-12-03, phase 24); done

## Goal
Before a statement is calculated, the flow shows what is missing or unusual – bills, meter readings, persons, heating – and leads straight to the fix, so statements are right the first time.

## Users and roles
Users with `STATEMENT_PREPARE`.

## Flow (main scenario)
Step 2 of the flow (requirement 147) lists the results in four groups, each with state and a fix button (decision 388):
1. **Bills per cost type:** for every cost type allocated in the property – no bill in the period (error if there was one last year, otherwise a hint); sum deviates from the previous period by more than 20 % (warning; threshold from the plausibility settings, requirement 076); bills whose service period lies only partly in the period (hint with the share). Fix: "Record bill" with property, cost type and period filled in; "Open bills".
2. **Meter readings:** missing readings at the start and end of the period and at each change of tenant, per meter (error for meters used by a key). Fix: "Record reading" (dialog) or "Request from tenants" – sends the portal request for meter readings (existing) to the tenants concerned with the due date; their answers appear here when accepted.
3. **Persons:** leases without a number of persons for the whole period when a cost type is split by persons (error). Fix: "Record persons" on the lease.
4. **Heating:** neither external shares nor a heating cost calculation (error when heating costs are allocated); external shares that do not add up to the bill (warning).
- **Continue:** errors must be fixed or explicitly accepted with a note ("accept with note", stored on the run and shown in the check of step 4); warnings and hints can stay.
- **Explanation for tenants (decision 389):** when sending (step 6), the letter gets a sentence with the link to the portal help "Understanding your utility statement" (requirement 136) for tenants with a portal account.

## Edge cases and error cases
- **First run of a property:** no previous year; the comparison is left out with a hint.
- **Meter replaced in the period:** readings of the old meter's removal and the new meter's installation are required instead of start/end.
- **Vacancy:** no persons needed for vacant periods.

## Data
- `statement_run_check_note` (run, check key, note, user, time; tenant-scoped, RLS) for accepted errors.
- Read-only queries over bills, meters, readings, persons, external shares.

## Acceptance criteria
- [x] Each check has an integration test with a hand-made case (missing bill, +25 % deviation, missing reading at a change of tenant, missing persons, no heating source).
- [x] "Request from tenants" creates the portal requests with the due date (integration test) and the accepted answers clear the check (E2E).
- [x] An error accepted with a note appears in step 4's check and in the run's history.
- [x] The letter sentence with the link appears only for tenants with a portal account (unit test of the template data).

## User documentation
- **Help:** "Utility statements › Completeness" (each check, how to fix it, accepting with a note); "Meter readings › Requesting readings from the statement".
- **What's new:** part of requirement 147's entry.

## Not included
- Automatic import of bills or readings from service providers.

## Open questions
None.

## Implementation plan
- `StatementCompletenessService` with one check class per group (pure functions over loaded data, unit-tested), REST `GET /statement-runs/{id}/completeness`, `POST …/check-notes`.
- Frontend step component with groups, fix dialogs reused from bills, meters and leases.
- Letter template data `portalHelpLink` (requirement 136's chapter).

## Implementation notes (2026-12-03)
- **One trial calculation:** `GET /statement-runs/{id}/completeness` runs the calculation and the plausibility comparison without storing anything and sorts their findings (`StatementCompleteness`, unit-tested) into the groups – plus a fifth group **Areas and keys** for missing areas and co-ownership shares, which the calculation also reports. The 20 % threshold is the one of the plausibility settings.
- **Partly covered bills** are not listed as hints: the calculation splits them by days already, and the bills page shows the service period.
- **Accepted errors** use the existing check table of requirement 076 (`utility_statement_check_ack`, subjects `COMPLETENESS:…`) instead of a new `statement_run_check_note`; a note is required; they show in step 4 and, through the audit log of that table, in the history of the run.
- **Request from tenants** creates the existing reading request (requirement 060) for the property with the end of the period as reading date and a due date in 14 days; accepted readings clear the finding at the next check. The E2E test covers the blocking and the fix of the heating error; the request itself is covered by the reading request tests.
- **Fixes** open the bills of the property, the unit, the lease or step 3; recording a bill with property and cost type filled in is left for later.
- **Letter:** `portalHelp` (sentence with the link to `/portal/help/portal-utility-statement`) only for tenants with a portal account (`StatementCompletenessTest`).
