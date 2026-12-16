# Feature: Failures and expiries nobody was told about

- **Status:** Approved (2026-12-14); done

## Goal
- **Today:** mailboxes, consumption data, Paperless-ngx and the text recognition can stop without a word, for example after a restore without the old `APP_SECRET_KEY`. Expired confirmations and reports that reached nobody only show on their own pages.
- **Afterwards:** administrators see what does not work on the overview, and whoever has to act gets a notification.

## Decisions
| No. | Decision |
|---|---|
| 596 | Every quarter of an hour the application checks whether the stored passwords can be read. If not, there is one problem for all of them. A password that cannot be read is an error with its own message (`SECRET_UNREADABLE`), never a server error. |
| 597 | Paperless-ngx and the text recognition count as a problem after an hour without an answer, so that a restart tells nobody. |
| 598 | When an online confirmation expires, its sender is told; if that user is gone, the responsible user of the property. |
| 599 | Owner reports and consumption information that reach nobody by portal or email are reported once per run with their number, to everybody who edits master data. |

## Rules
- **Links:** confirmation, contractor and listing links that cannot be read any more are not shown again; they still work for whoever has them.
- **Consumption data:** the page of the metering companies names an unreadable password and unexpected errors too; the third failure in a row notifies, as before.
- **Bulk runs:** a run that stops as a whole gives the user who started it the same task as a finished one; what was not processed counts as failed.

## Implementation
- `SecretBox.readable`, `SecretUnreadableException`, `installation/StoredSecretsJob`; problems `SECRET_KEY`, `PAPERLESS`, `TEXT_RECOGNITION`.
- Notification kinds `CONFIRMATION_EXPIRED`, `OWNER_REPORT_BY_POST`, `CONSUMPTION_BY_POST` (changeset `0159`).

## Tests
`SecretBoxTest`, `StoredSecretsJobIntegrationTest`, `ConfirmationJobIntegrationTest`, `MonthlyOwnerReportIntegrationTest`, `ConsumptionInformationIntegrationTest`, `PaperlessInboxIntegrationTest`, `DocumentOcrIntegrationTest`, `BulkRunIntegrationTest`, `notification-bell.spec.ts`.
