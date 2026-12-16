# Feature: Undelivered emails are noticed, and their deadlines stay open

- **Status:** Approved (2026-12-14); done

## Goal
- **Today:** an email is tried three times in about six minutes and then given up without telling anybody. A utility statement sent that way still counts as sent and its deadline as met; dunning notices and invitations get lost the same way.
- **Afterwards:** the application tries for about a day, tells the person who sent the email, and a statement whose email failed keeps its deadline open until it has been delivered.

## Decisions
| No. | Decision |
|---|---|
| 590 | A failed email is tried again after 1, 5 and 30 minutes, 2, 6 and 12 hours. An address that is invalid or refused for good (SMTP 5xx) is given up at once. |
| 591 | Who sent an email is told when it is given up (bell and email); for emails of jobs the responsible user of the property, otherwise everybody who may write letters. If the mail server takes no emails at all, administrators see it as a technical problem (decision 589). |
| 592 | A statement whose email failed stays sent, with its sending date and charge, but is shown as not delivered and its deadline is open again – until the email is sent or somebody records that the letter went by post. |

## Rules
- **Not delivered:** the latest email of the record is given up, or has failed at least three times and is still tried.
- **Deadline:** undelivered statements do not count as sent. The task of the deadline, closed by the application, is opened again by the next nightly job.
- **Sent by post:** the date lies between the sending date and today. After the deadline, the dialog says that an additional payment can usually no longer be claimed (§ 556 (3) BGB); the charge is not changed, because who is responsible for the delay is for the landlord to judge.
- **Mail server:** reported when an email failed three times because the server cannot be reached or refuses the login; solved by the next email that is sent. Notifications and notices of the installation do not count.
- **Invitations:** administrators are told, and the list of invitations shows it.

## Implementation
- Backend: `EmailFailure` (retries, reasons), `EmailJob` (event `EmailsNotDelivered`, problem `EMAIL`), `EmailDeliveries` for other modules, `utility_statement.posted_date` (changeset `0157`), `POST /api/v1/statements/{id}/posting`, notification kinds `EMAIL_FAILED` and `INVITATION_FAILED`.
- Frontend: statement run, statement deadlines, invitations, outbox with reasons in plain words and the tab in the URL.

## Tests
`EmailFailureTest`, `EmailJobTest`, `LetterIntegrationTest`, `StatementSendingIntegrationTest` (open deadline, reopened task, by post), `letters.spec.ts`, `statements.spec.ts`, `users-page.spec.ts`.
