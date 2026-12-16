# Feature: Logging for operation

- **Phase:** 21 – Usability, history and operation, item 8
- **Status:** Approved (2026-12-01, phase 21); done

## Goal
Whoever runs an installation can find out from the logs what happened and why something failed – without the logs holding personal data. Today only 19 of 593 backend classes log, almost all of them jobs; business actions, security events and failed requests leave no trace, and a user's error message cannot be matched to a log line.

## Users and roles
Operators of an installation (self-hosting administrators); no change in the application's roles.

## Flow (main scenario)
1. **Request id:** every request gets an id (taken from `X-Request-Id` of the proxy or generated). It is in every log line of the request (MDC), in the response header and in every error response (`requestId` in the problem details); the error snackbar in the frontend shows "Reference: 4f2c…" for unexpected errors.
2. **Context in every line:** request id, organization id, user id (numbers only), the endpoint's operation id; jobs set the job name.
3. **What is logged (levels):**
   - `ERROR` – unexpected exceptions with stack trace, once (in the exception handler), and failed jobs;
   - `WARN` – refused access (403), optimistic-lock conflicts, email sending failures, storage errors (failed logins stay in Keycloak's own event log);
   - `INFO` – business events with ids and counts, never names: statement sent (id, letters count), bulk run started/finished, payments imported (count, account id), user invited/role changed (user id), portal access granted, backup status, application start with version and profile;
   - `DEBUG` – details for troubleshooting, off by default.
4. **Format:** readable text by default; JSON (Spring Boot structured logging, ECS) with `LOG_FORMAT=json` for log collectors. Documented in the self-hosting README.
5. **No personal data:** names, addresses, emails, IBANs, free texts never go into a log message; records are named by type and id. A test scans log output of the integration tests for the demo data's names, emails and IBANs.

## Edge cases and error cases
- **Access log:** stays in nginx without query strings (CI check exists).
- **Volume:** INFO stays below a few lines per user action; health checks and static files are not logged.
- **Third-party libraries:** levels set in `application.yml` (Hibernate/jOOQ SQL off, Spring Security at WARN).

## Data
None.

## Acceptance criteria
- [ ] Every response has `X-Request-Id`; problem details of 5xx carry `requestId`; the frontend shows it for unexpected errors.
- [ ] Log lines carry request id, organization id and user id (test with a captured appender).
- [ ] The listed business events log at INFO with ids only (tests per event).
- [ ] The personal-data scan over the integration tests' logs finds nothing.
- [ ] `LOG_FORMAT=json` switches to ECS JSON (test of the configuration).

## User documentation
- **Help:** "Installation and operation" – new section "Logs" (where, formats, the reference number in error messages).
- **What's new:** "Reference number in error messages".

## Not included
- A log collector or dashboards (Loki, ELK) in the self-hosting package; metrics (Micrometer endpoints exist).

## Open questions
None.

## Implementation notes (2026-12-01)
- **Backend:** `shared/logging` – `RequestIdFilter`, `LogContext` (MDC keys, `with`, `job`), `OperationInterceptor`, `BusinessEvents`, `StartupLog`, `LogFormatEnvironment` (registered in `META-INF/spring.factories`). `TenantContext` puts organization, user and portal account into the log context; all ten scheduled jobs run in `LogContext.job`. `ApiExceptionHandler` adds `requestId` to every problem, logs unexpected exceptions once and answers 500 with a generic detail; refused access is a WARN in the handler and in the security chain. WARN for failed email attempts (`EmailSender`) and document storage errors (`S3DocumentStorage`).
- **Events:** statement sent and emailed, bulk run started and finished, bank statement imported, invitation sent, roles changed, portal access granted (email or code). Backup problems and job results were logged already.
- **Frontend:** `SaveFeedback` shows "Reference: …" for 5xx problems with a `requestId`.
- **Self-hosting:** `LOG_FORMAT` in `compose.yml` (default `text`), section "Logs" in both READMEs.
- **Deviation:** a 403 from a permission check now answers problem details (with `requestId`) instead of Spring's error body; the status is unchanged.
- **Tests:** `LoggingUnitTest` (request id, context, format switch, event texts, guard patterns), `LoggingIntegrationTest` (header, 403/409/500 with `requestId`, context of the log lines, one ERROR without the message reaching the client), `PersonalDataLogGuard` over all integration tests, frontend `SaveFeedback` spec.

## Implementation plan
- **ADR-045:** logging concept (levels, context, no personal data, formats).
- `shared/logging`: `RequestIdFilter` (MDC, header), `LoggingContext` for jobs (with `TenantContext.callWithTenant`), `BusinessEvents` helper with typed methods.
- `ApiExceptionHandler`: log unexpected exceptions once, `requestId` in problem details; `ProblemCodes` unchanged.
- `application.yml`: levels, `logging.structured.format.console` from `LOG_FORMAT`.
- Frontend `SaveFeedback`/error snackbar: show the reference.
- Test `NoPersonalDataInLogsTest` (appender + demo data values).
