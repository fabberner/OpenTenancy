# Feature: Automatic export into a folder

- **Status:** Approved (2026-12-13); done

## Goal
- **Today:** administrators start the full export (requirement 155) by hand and download it within 24 hours.
- **Afterwards:** an installation writes the same export by itself every day, week or month into a folder, for example a mounted cloud storage.

## Decisions
| No. | Decision |
|---|---|
| 583 | The automatic export has everything the export by hand has; the documents can be left out. Single areas cannot be chosen, because such a file could not be imported. It is for servers and for the desktop app. A password is optional; without one the application warns. A script for database dumps is not needed: `backup/restore.sh` and the restore points cover it. |
| 584 | It runs at 5:00 (Europe/Berlin) every day, on Sundays or on the first of the month; the default is weekly. A time missed while the application was off is made up for. Switching it on writes the first export right away, so a mistake shows immediately. The newest 1 to 100 exports stay (default 4); only files the organization wrote itself are deleted. |
| 585 | The folder is never entered in the web application, because that would let an administrator write to any path of the server. On a server the operator sets it with `./setup.sh export-folder PATH`, in the desktop app the user chooses it in the menu. |
| 586 | A failed run notifies all administrators (bell, and email by their preference) and is tried again the next day. |

## Rules
- **Who:** administrators (`ORGANIZATION_ADMIN`), as for the export by hand.
- **File:** `opentenancy-export-<date>-<time>.zip`. It appears under its name only when it is complete; until then it ends in `.partial`.
- **Password:** 10 to 100 printable ASCII characters without spaces, because ZIP programs encode other characters differently. It is stored encrypted with `APP_SECRET_KEY` and never returned. A changed password applies to new files only.
- **Protected file:** a ZIP with AES-256 that holds the export as its only entry, because ZIP encryption leaves the names of the entries readable (ADR-063). The import asks for the password.
- **Switching on** needs a folder that exists and can be written to. While it is on, the settings can be changed even if the folder is missing.
- **Not exported:** the settings of the automatic export themselves.

## Edge cases
- **Drive not connected:** the run fails with "folder not reachable" and the next day is tried again; nothing is written to another disk.
- **Disk full:** the unfinished file is removed, the run fails.
- **`APP_SECRET_KEY` changed:** the run fails and asks for the password again; it never writes without a password somebody asked for.
- **Several organizations:** each has its own settings; files of others in the same folder are never touched.
- **Other folder chosen:** the files in the earlier folder stay.

## Data
Table `export_schedule` (one row per organization, changeset 0155); every run is a `data_transfer` of the kind `AUTOMATIC` with its `file_name`.

## Implementation
- **Backend:** `ExportScheduleService`, `ExportFolder`, `ExportFrequency`, `EncryptedZip` (zip4j) in the module `transfer`; the job is `TransferRunner`. Whether a run is due follows from the last run and the time the settings were saved; nothing else is stored.
- **API:** `GET` and `PUT /transfers/schedule`, `POST /transfers/schedule/run`; header `X-Export-Password` for `POST /transfers/imports`.
- **Server:** `export-folder.yml` mounts the folder and adds the backend to its group.
- **Desktop app:** menu "Folder for the export …"; the local installation now has an `APP_SECRET_KEY` (created at the next start, part of its backups), so it can also store the passwords of mailboxes and of Paperless-ngx.

## Tests
- `ExportFrequencyTest` (times, making up, next day after a failure), `ExportFolderTest`, `EncryptedZipTest`, `ExportScheduleIntegrationTest` (runs, files kept, password, import, failure and notification, permissions).
- `export-schedule.spec.ts`, `transfer-section.spec.ts`, `protected-zip.spec.ts`.
- `infra/self-hosting/test/lib-test.sh`; `desktop/test/local.spec.ts` and `desktop/e2e/local.spec.ts`.
