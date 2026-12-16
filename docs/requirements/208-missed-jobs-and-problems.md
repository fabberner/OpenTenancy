# Feature: Nightly jobs make up for missed runs and show their problems

- **Status:** Approved (2026-12-14); done

## Goal
- **Today:** rents, house money, dunning proposals, tasks and reminders are made by jobs between 1:45 and 7:15. If the application is off or the computer asleep at that time, the run is lost; a notification that is due on exactly one day never comes. If a job fails, only the log knows, and one faulty lease keeps all rents of the organization from being charged.
- **Afterwards:** a missed job runs at the next start, a failed one is tried again, one faulty record no longer stops the others, and administrators see what does not work until it does.

## Decisions
| No. | Decision |
|---|---|
| 588 | Every nightly job is made up for, also those that write to tenants and owners (monthly reports, consumption information, reminders of confirmations). Nothing is sent twice. |
| 589 | Technical problems are shown to administrators on the overview until they are solved, and once by the bell and by email. |

## Rules
- **Due:** a job is due when one of its times has passed since its last complete run, checked every minute. Several missed nights are one run.
- **Order:** made-up jobs run in the order of the night, so the dunning run sees the new rents.
- **Days count:** reminders of due tasks and statement deadlines are written for every missed day (at most 62). A task that became overdue in the meantime is only reported as overdue.
- **Owner reports:** every missed month is made up for.
- **Consumption information:** also for data that arrives up to two months late, but not for months before the first information of the organization.
- **Each record by itself:** leases, WEG communities, debtors, process schedules, owners, units and applicants are processed in their own transaction.
- **Retry:** after 10 minutes, after an hour, then every four hours. Administrators are told after the second failure.
- **First start:** a new organization starts with the next night; an existing one makes up for the last day.

## Implementation
- Backend package `shared/jobs`: interface `NightlyJob`, runner `NightlyJobs`, tables `job_state` and `operating_problem` (changeset `0156`), `GET /api/v1/operating-problems` (`ORGANIZATION_ADMIN`), notification kind `OPERATING_PROBLEM`; ADR-064.
- Frontend: `core/problems/operating-problems.ts` on the overview.

## Tests
`NightlyPlanTest`, `NightlyJobsIntegrationTest` (missed runs, retries, problem and notification, faulty record), `DailyOccasionsTest`, `MonthlyOwnerReportIntegrationTest`, `ConsumptionPeriodsTest`, `operating-problems.spec.ts`.
