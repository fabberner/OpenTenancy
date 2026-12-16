# Feature: Backup and system status in the application

- **Phase:** 14 – Self-hosting package, item 4
- **Status:** Implemented (2026-11-29), approved with the answers of `phase-14.md`; done

## Goal
Administrators see in the application whether their data is safe, and learn about a problem by task and email before it becomes a loss. A backup that silently stops is the most common way to lose data.

## Users and roles
- **ADMIN** in a self-hosted installation: sees Settings › Backup and gets the task and the emails (Q15). New permission `INSTALLATION_STATUS_READ`, only ADMIN, and only when `app.installation.mode=self-hosted`.
- **All other roles and the portals:** see nothing about backups.
- **Development** (`app.installation.mode=development`, default): the page says "No backup in the development environment", and there are no warnings.

## Flow (main scenario)
1. The administrator opens Settings › Backup.
2. The page shows a traffic light and five cards:
   - **Database backup:** last full and last differential backup with time, size and result; WAL archived up to "2 minutes ago".
   - **Restore test:** last test with date, result and checks; the next date.
   - **Documents:** last copy, number of files.
   - **Storage:** free space on the data disk with a bar; the backup target type (S3/SFTP/share, without credentials) and the retention ("points in time back to 05.11.2026").
   - **Version:** the installed version (item 1).
3. Below, a short "What to do" for the current problem with a link to the handbook section.
4. When a problem starts, every active administrator gets the task "Backup problem: <problem>" and an email.
5. While the problem lasts, there is a reminder every 24 hours. When it is solved, the task disappears and an email "solved" follows (Q16).

## Rules
- **Sources:**
  - **Status file** `/backup-status/status.json` (item 3), read-only;
  - **`pg_stat_archiver`:** `last_archived_time` and `failed_count`, readable by the application role, so there is a second opinion if the backup container is down;
  - **Disk usage** from the status file.

  When the file is missing or older than 30 minutes, that is a problem in itself ("backup service not running").
- **Problems and thresholds** (Q16):

  | Problem | Condition | Level |
  |---|---|---|
  | `NO_TARGET` | target `none` | red, permanent |
  | `ARCHIVE_LAG` | WAL archive older than 15 minutes | red |
  | `NO_FULL_BACKUP` | no successful full backup for 8 days | red |
  | `RESTORE_TEST_FAILED` | last restore test failed | red |
  | `RESTORE_TEST_MISSING` | no restore test for 35 days | yellow |
  | `DISK_LOW` | data disk more than 85 % full | yellow (red above 95 %) |
  | `STATUS_STALE` | status file missing or older than 30 minutes | red |
  | `DOCUMENTS_LAG` | document copy older than 1 hour | yellow |
- **Checks:** a job every 5 minutes (ShedLock) evaluates the problems once for the installation. Each problem has a state in the installation table `installation_alert` (code, since, last notified, solved at). This table is an exception from RLS: it belongs to the installation and has no personal data.
- **Notifications:**
  - **Task:** of kind `BACKUP` for all active ADMIN users of every organization of the installation (one organization by Q8), computed from the open alerts like other computed tasks.
  - **Email:** through the outbox, with templates `BACKUP_PROBLEM` and `BACKUP_SOLVED` in de/en (document templates, requirement 056) in the administrator's language.
- **API:**
  - `GET /api/v1/system/backup-status` (`INSTALLATION_STATUS_READ`) returns the cards and the open problems;
  - there is no changing endpoint: nothing is triggered from the application;
  - the target's credentials and paths never leave the backup container: the file names only the target type.

## Edge cases and error cases
- **Clock differences** between containers: all times are UTC in the status file and in the database, with one clock (the host).
- **Several problems at once:** one task per problem, one email per problem start; the reminder bundles all open problems into one email.
- **No active administrator:** the problem stays recorded and is shown to the next administrator. The handbook recommends a second administrator.
- **Status file unreadable** (format of a newer version): shown as `STATUS_STALE` with "unknown status format". The format has a version, and the backend accepts its own and older versions.
- **Restore** to an earlier time: `installation_alert` is restored too. The job re-evaluates within 5 minutes, and problems that no longer exist are marked solved without an email.

## Data
- New table `installation_alert`: `id`, `code`, `since`, `last_notified_at`, `solved_at`, audit fields. No `tenant_id`; listed as an exception in `RowLevelSecurityCoverageTest`, with the reason.
- New permission `INSTALLATION_STATUS_READ` (ADMIN) in `RolePermissions`.
- New `TaskKind.BACKUP`.
- New email templates `BACKUP_PROBLEM` and `BACKUP_SOLVED`.

## Implementation plan
- **Backend:**
  - module `installation` with `BackupStatusReader` (file + `pg_stat_archiver`, tolerant parser with format version), `BackupProblems` (pure rules, thresholds as configuration), `InstallationAlertRepository`, `BackupMonitorJob` (ShedLock, every 5 minutes), `BackupStatusController`;
  - task provider for `TaskKind.BACKUP` in `tickets`;
  - email templates via the existing `EmailTemplates`.
- **Liquibase:** changeset `NNNN-installation-alert.xml` (next free number).
- **Frontend:**
  - page `settings/backup` (ADMIN and self-hosted only, `CurrentUserService` flag `canSeeInstallationStatus`): traffic light, five cards, "What to do" with handbook links;
  - menu entry in Settings;
  - task label;
  - Transloco keys de/en;
  - `<pm-help-link chapter="installation-and-operation" anchor="backup-status" />`.
- **Tests:**
  - unit tests for every threshold, with times given by hand, e.g. archive 14:59 old → no problem, 15:01 → `ARCHIVE_LAG`;
  - parser tests with sample files (current, missing fields, newer format);
  - integration tests: job opens an alert, sends one email, sends a reminder after 24 h with a fixed clock, solves and sends "solved", and creates no task for MANAGER;
  - Vitest for the page;
  - E2E with a sample status file mounted in the test backend (`bootTestRun` with `APP_INSTALLATION_MODE=self-hosted` and a status file path).
- **Demo data:** in development mode a sample status file in `infra/`, so the page can be seen in the dev stack with `APP_INSTALLATION_MODE=self-hosted`. The default stays "development".

## Acceptance criteria
- [x] Given a self-hosted installation with a healthy backup, when an ADMIN opens Settings › Backup, then they see green, the times of the last backups, the restore test, the disk space and the version.
- [x] Given a WAL archive 16 minutes old, when the job runs, then every ADMIN gets the task "Backup problem: WAL archive behind" and exactly one email; after 24 more hours a reminder; after the archive catches up, the task disappears and a "solved" email follows.
- [x] Given a MANAGER, then the menu entry, the page and the endpoint are not available (403).
- [x] Given `BACKUP_TARGET=none`, then the page is red with "No backup target configured" permanently.
- [x] Given development mode, then the page says there is no backup in the development environment and no job sends anything.
- [x] Given a missing status file, then `STATUS_STALE` is raised after 30 minutes.
- [x] The API response and the emails contain no credentials, paths or personal data.

## User documentation
- **Help:** new section `installation-and-operation.md#backup-status` (de/en), created here with the backup status and completed in item 5. It covers the page, the traffic light, every problem with "what to do", and who gets the emails.
- **Screenshots:** `installation-and-operation-backup-status` with a sample status file.
- `users-and-roles`: the new permission in the table.
- "What's new" entry.

## Not included
- Monitoring CPU, memory, email delivery or Keycloak (possible later in the same page).
- Pushing alerts to external systems (Prometheus, Slack).
- Starting backups or restores from the application.

## Implementation notes
- **Backend** (module `installation`):
  - `BackupStatusReader` reads the status file tolerantly: unknown members are ignored, a newer `format` gives `STATUS_STALE`. It also reads `pg_stat_archiver`.
  - `BackupProblems` holds the pure rules; the thresholds are `app.backup.*`.
  - `InstallationAlertRepository` (changeset `0101`), `BackupMonitor` and `BackupMonitorJob` (every 5 minutes, ShedLock, `app.backup.cron`), `BackupStatusController` (`GET /api/v1/system/backup-status`, `INSTALLATION_STATUS_READ`).
  - `tickets.BackupTasks` opens one task of kind `BACKUP` per alert and administrator (source key `backup:<alert>:<user>`, left alone by the nightly reconciliation) and closes it when solved.
  - Email templates `backup-problem` (start and reminder) and `backup-solved` (document templates, group emails), source `INSTALLATION`.
  - The task subject and the email texts are in the organization's language.
- **Rules as implemented:**
  - `ARCHIVE_LAG` needs a failed attempt newer than the last success, and the last success older than 15 minutes. An installation without changes archives nothing and is not behind.
  - `RESTORE_TEST_MISSING` and `DOCUMENTS_LAG` use the oldest restore point until the first test or copy, so a new installation is not yellow at once.
  - `STATUS_STALE` for a missing file counts from the start of the application.
  - The backup job keeps `lastSuccessAt` of the document copy (`pm-backup`).
- **Frontend:** page `settings/backup` (`BackupStatusPage`) with traffic light, problems with what to do, five cards (database, restore test, documents, storage, version), link in Settings for `canSeeInstallationStatus`, task label `BACKUP`, Transloco keys de/en.
- **Package:** the backend mounts the volume `backup-status` read-only with `APP_BACKUP_STATUS_FILE`.
- **Tests:**
  - `BackupProblemsTest`: every threshold at its edges (e.g. failing since 14:59 minutes → nothing, 15:01 → `ARCHIVE_LAG`; disk 85/86/96 %; full backup 8 days ± 1 minute);
  - `BackupStatusReaderTest`;
  - `BackupMonitorIntegrationTest`: start with one task and one email for ADMIN, nothing for MANAGER; no repetition; reminder after 24 h; solved with the task done and a "solved" email; API 200 for ADMIN, 403 for MANAGER;
  - `BackupStatusDevelopmentIntegrationTest`;
  - Vitest `backup-status-page.spec.ts`;
  - E2E `backup-status.spec.ts`, with the status file written by the test and the job off (`APP_BACKUP_CRON=-`).
- **Help:** chapter `installation-and-operation` with `#backup-status` and `#backup-problems` (de/en) and the screenshot `installation-and-operation-backup-status`, the permission in `users-and-roles`, and a "What's new" entry.
- **Deviations:**
  - Monitoring is switched on by the status file instead of `app.installation.mode` (ADR-037 implementation notes).
  - The emails use the organization's language, not each administrator's: users have no language of their own.
  - The integration test checks the start, reminder and solved flow with `NO_FULL_BACKUP` from the status file. `ARCHIVE_LAG` is covered by the unit test, because `pg_stat_archiver` cannot be set in a test.
  - After a restore to an earlier time, solved problems send the "solved" email as well; the monitor cannot tell a restore from a fix.
  - The next restore test is shown as the 1st of the next month (the default schedule).
