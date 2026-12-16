# Feature: Exports and imports name what is missing, and failures are noticed

- **Status:** Approved (2026-12-14); done

## Goal
- **Today:** an export skips a document whose file is missing without a word, an import counts the rows it leaves out but does not show the number, and a failed export or import is only visible on the settings page. A transfer that ends the application starts again endlessly.
- **Afterwards:** the list names what is missing, whoever started a transfer is told when it fails, and administrators see missing files and a failing automatic export on the overview.

## Decisions
| No. | Decision |
|---|---|
| 593 | An import names the documents and rows it could not take over. What belongs to a user or portal login is left out on purpose (requirement 155) and not counted. |
| 594 | A transfer interrupted by the end of the application starts once more; after the second time it is given up as failed. |
| 595 | Documents whose file is missing are a technical problem for administrators (decision 589) until an export with documents finds every file. |

## Rules
- **Export:** the missing documents are counted and listed in `missing-documents.csv` of the ZIP file (id, property, category, file name).
- **Import:** documents without their file, and other rows with the names of their tables, which match the files in the folder `csv` of the export.
- **Failure:** the one who started the transfer gets a notification, for the schedule all administrators do. The overview shows a failing automatic export until one works or the schedule is switched off.
- **Uploaded file:** deleted after a failed import too; it contains personal data.
- **Order of work:** an expired export that cannot be deleted no longer stops the other transfers.

## Implementation
- Backend: `TransferExporter` (missing files), `TransferImporter` (`Inserted`, `Progress`), `TransferService` (notification, attempts), `data_transfer.attempts` (changeset `0158`), notification kind `TRANSFER_FAILED`, problems `EXPORT` and `DOCUMENT_FILES`.
- Frontend: `settings/transfer-remarks.ts` in the list of transfers.

## Tests
`TransferIntegrationTest` (missing file, rows left out, failed import, interrupted transfer), `ExportScheduleIntegrationTest` (problem on the overview), `transfer-section.spec.ts`.
