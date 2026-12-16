# Feature: Bulk functions

- **Phase:** 5 – Professional management, item 5
- **Status:** Done

## Goal
A management company with hundreds of units does the yearly routines in one go instead of lease by lease: index rent increases for all eligible leases, comparative rent increases for a property, utility statements for all properties of a year, and accepting the new prepayments. Each bulk run shows what it will do first, then runs in the background and reports per lease or property what happened.

## Users and roles
`ADMIN` and `MANAGER` start bulk runs; `ACCOUNTANT` only the statement runs (requirement 022); `CLERK` and `READONLY` see the results.

## Flow (main scenario)
1. **Index rent increases:** on "Rent adjustments" the user filters index leases that are eligible on a date (e.g. all with a possible increase by 1 July 2027), selects them (all or some) and starts "Create increases". Preview: per lease current and new base rent, effective date, or the reason why it is skipped. After confirming, a draft increase is created per lease; then "Letters" produces the serial letters (one PDF for printing or one email per lease, requirement 019); "Record receipt" sets the receipt date for all selected drafts at once (by post: one date for all; by email: the sending time) and makes them effective (requirement 010).
2. **Comparative rent increases:** for one property the user enters the new rent as € per m² or as percentage, the justification text (e.g. the rent index field) and the receipt date planned; the preview shows per lease the proposed rent, capped by the capping limit and the waiting periods, or the reason for skipping. Drafts, letters and receipt as above; the consent is still recorded per lease (tenants answer individually).
3. **Utility statements for many properties:** on "Utility statements" the user chooses a period and properties (default: all with activated leases and no run for the period) and starts "Create and calculate". The result list shows per property the run with its warnings (check tab of requirement 015); the user opens runs with warnings, fixes them, and then selects runs to "Finalize", "Create letters" (one merged PDF for printing or emails) and "Record sending" (one sending date for all).
4. **New prepayments:** for selected sent statements "Accept proposed prepayments" applies the proposals at once (requirement 016).
5. "Bulk runs" lists all runs with kind, user, start, status (running, done, failed), progress, and per item the result (done, skipped with reason, failed with error code).

## Rules
- **Same rules as single actions:** a bulk run calls the existing services per item; every rule (waiting periods, capping limit, one open increase per lease, deadline for statements) applies unchanged. A failing item does not stop the run; it is reported and can be retried alone.
- **Preview first:** every bulk run has a dry run that computes the result without saving; the run itself uses the same selection (the preview's item list is stored and confirmed, so leases changed in between are recomputed and reported).
- **One item, one transaction:** each item is processed in its own transaction; a run can be stopped; items done stay done.
- **Idempotent:** starting the same run twice skips items already done (e.g. a lease that already has an open increase, a property that already has a run for the period).
- **Background execution (Q18):** runs go to a job queue (ADR-018) processed by the application with progress; the user can leave the page and gets a task (requirement 017) "Bulk run finished: 47 done, 3 skipped" when it is done.
- **Limits:** at most 1,000 items per run.

## Data
**BulkRun:** `kind` (INDEX_INCREASES, COMPARATIVE_INCREASES, RECORD_INCREASE_RECEIPT, STATEMENT_RUNS, STATEMENT_FINALIZE, STATEMENT_LETTERS, STATEMENT_SENDING, PREPAYMENT_ACCEPTANCE), `parameters` (JSON: date, percentage, justification …), `status` (PREVIEW, QUEUED, RUNNING, DONE, STOPPED, FAILED), `startedBy`, `startedAt`, `finishedAt`, counts.
**BulkRunItem:** `runId`, `targetType`, `targetId`, `status` (PENDING, DONE, SKIPPED, FAILED), `resultCode`, `resultId` (e.g. the created increase), `message parameters` (no personal data).

## Implementation plan
- **Backend (new package `shared.bulk` + adapters in `tenancy` and `accounting`):** changesets `bulk_run`, `bulk_run_item`; `BulkRunner` (job, ADR-007/ADR-018: every 10 seconds picks queued runs with `FOR UPDATE SKIP LOCKED`, processes items one by one under the user and tenant who started the run, `TenantContext.callAsUser`); one `BulkAction` per kind with `preview(parameters, selection)` and `execute(item)`, delegating to `RentIncreaseService`, `StatementRunService`, `StatementLetterService` etc.
- **Comparative rent proposal:** `ComparativeRentProposal` (pure: target €/m² or percentage, rounded down to whole cents, limited by the capping limit and current rent; with hand-calculated examples).
- **API:** `/bulk-runs` (paged list), `/bulk-runs/previews` (create preview for kind, parameters and selection), `/bulk-runs/{id}/start`, `/bulk-runs/{id}/stop`, `/bulk-runs/{id}/items` (paged), `/bulk-runs/{id}/items/{itemId}/retry`.
- **Frontend:** selection checkboxes and bulk action bars on "Rent adjustments" and "Utility statements", preview dialog, bulk runs page with progress (polling every 2 seconds while open); i18n en/de.
- **Tests:** each `BulkAction` with skip reasons, proposal examples, runner (stop, retry, idempotency, failure of one item, tenant and user binding), 500-lease performance test for index increases (< 60 s), isolation, roles; Vitest; E2E: index increases for the demo index leases from preview to effective rent terms.
- **Demo data:** a second index lease and a second property with a finished period, so the bulk runs have more than one item.

## Implementation notes
- **Database** (changeset `0047`): `bulk_run` (kind, parameters as JSON, status, started by/at, finished at; in the audit log) and `bulk_run_item` (target, label, status, result code, result ID, details as JSON with amounts, dates and counts only; not in the audit log, see `AuditLogCoverageTest`). Counts are computed from the items. Task kind `BULK_RUN_FINISHED` added.
- **Infrastructure** `shared.bulk`: `BulkAction` per kind with `preview`, `execute`, default selection, labels and an optional document; `BulkRunService` previews each item in a read-only transaction of its own and stores the preview; `BulkRunner` (every 10 seconds, ShedLock, `app.bulk.delay`) processes queued runs per organization as the user who started them (`TenantContext.callAsUser`), up to `app.bulk.budget` (2 minutes) per job, then the next job continues. Each item is claimed with `FOR UPDATE SKIP LOCKED` and executed in its own transaction; a failure rolls the item back and marks it `FAILED` with the problem or validation code of the single action. Unconfirmed previews are deleted after a day. When a run is done, `BulkRunFinished` gives the user a task with the counts.
- **Actions:** `tenancy.RentIncreaseBulkActions` (index increases to the maximum of the latest index value, comparative increases with `ComparativeRentProposal`, recording the receipt of drafts), `communication.IncreaseLetterBulkAction` (letters from the shipped templates, by email only for leases with an email address, letters by post as one PDF), `accounting.StatementBulkActions` (create and calculate runs, finalize, letters by post or email, record sending, accept proposed prepayments). The previews use the same checks as the single actions (`RentIncreaseService.indexProposal`, `comparativeProposal`, `declarationProposal`; `declare` and its preview share one check).
- **Additional kind** `INCREASE_LETTERS` (deviation from the data model of this document): the serial letters of rent increases are a bulk run of their own, so their letters by post can be printed as one PDF from the run.
- **Prepayment acceptance** works on final runs before sending, because accepted prepayments become rent terms when a statement is sent (requirement 016); the plan said "sent statements".
- **Permissions:** `BULK_EXECUTE` (ADMIN, MANAGER, ACCOUNTANT) plus the permission of the single action: `LEASE_APPROVE` for rent increases and their letters and receipt, `STATEMENT_PREPARE` for creating statement runs, `ACCOUNTING_APPROVE` for finalizing, letters, sending and prepayments. Every role reads runs and items.
- **UI:** selection and bulk bar on "Rent adjustments" and "Utility statements", a dialog with parameters, preview per item and start, the pages "Bulk runs" and of a run (progress polled every two seconds while running, stop, retry of failed items, letters as PDF).
- **Demo data** (changeset `0048`): Café Linde (M-000004) is a second index lease (Neumann's flat is subsidized, so its preview shows the skip), Altbau Gartenstraße has bills of 2025. There is no seeded finished run; the E2E test produces one.
- **Performance:** 500 index increases (preview and run) take about 8 seconds in the test.

## Acceptance criteria
- [x] Every bulk run shows a preview with result per item before anything is saved.
- [x] Bulk results equal the single actions (same rent terms, charges, statements, letters).
- [x] A failing item is reported with reason; the others are processed; it can be retried.
- [x] Runs continue when the user leaves the page; the user gets a task when the run is done.
- [x] Hand-calculated examples for the comparative rent proposal pass.

## Not included
Bulk changes of master data (e.g. changing all prepayments by a percentage outside a statement), bulk dunning (exists as dunning run, requirement 009), scheduling bulk runs for a later date, modernization increases (§ 559), undo of a whole run.

## Open questions
Q18–Q19 – see `phase-5.md`.
