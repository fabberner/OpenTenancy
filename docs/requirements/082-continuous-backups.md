# Feature: Continuous backups

- **Phase:** 14 – Self-hosting package, item 3
- **Status:** Implemented (2026-11-29), approved with the answers of `phase-14.md`; done

## Goal
- **Restore to a point in time:** an installation can be restored to any point in time of the last weeks, with a loss of at most about one minute of data, also after the machine is lost completely.
- **Tested regularly:** the backup is tested by itself every month.
- **Deletions reach the backups:** deleted data disappears from the backups after a known period.

## Users and roles
- **Installer:** chooses the target and keeps the key (setup, Q11, Q14).
- **Administrator on the machine:** runs `restore.sh`.
- **Nobody in the application:** no one triggers backups or restores from the application. The status is shown in item 4.

## Flow (main scenario)
1. **Setup:** `setup.sh` asks for the target and initializes the encrypted pgBackRest repository (`stanza-create`). It then takes the first full backup and checks that WAL archiving works (`pgbackrest check`).
   - **S3:** endpoint, bucket, keys.
   - **SFTP:** host, user, key.
   - **Share:** a mounted path that must not be on the data disk.
2. **Continuous operation:**
   - **WAL:** PostgreSQL archives every WAL segment at once, at least every 60 s.
   - **Database backups:** `backup` takes a full backup every Sunday and a differential backup on the other days (Q13).
   - **Documents:** copied to the target every 5 minutes.
   - **Status:** after every job the status file is updated.
3. **Monthly restore test:** the latest backup is restored into a temporary directory inside the `backup` container and started as a second PostgreSQL process on a private port.
   - **Checks:** the Liquibase changelog matches, the row counts of the main tables are within the expected range of the live database, and a sample of 20 document keys exists in the document copy.
   - The temporary data is then removed, and the result goes into the status.
4. **Restore after an accident** (`backup/restore.sh --time "2026-12-03 14:32"` or `--latest`):
   - shows what will happen and asks for confirmation;
   - stops backend and Keycloak, restores into a new volume and switches `db` to it, keeping the old volume;
   - restores missing documents from the copy;
   - starts the stack and checks health;
   - prints how to remove the old volume after the administrator checked the data (`restore.sh --cleanup`).
5. **Machine lost** (`restore.sh --latest --new-machine`): on a new machine with the same `.env`, which needs the backup key, the same steps run against the target.

## Rules
- **One image `propertymanager-postgres`** (postgres:18 + pgBackRest + rclone + supercronic for the schedule), used by two services:
  - **`db`:** PostgreSQL with `archive_mode=on`, `archive_command='pgbackrest --stanza=pm archive-push %p'`, `archive_timeout=60s`, `wal_level=replica`;
  - **`backup`:** the same image with the job schedule; it mounts the data volume and the socket directory of `db`, so pgBackRest backs up locally without SSH.
- **Repository:**
  - one pgBackRest repository on the target, encrypted with `repo1-cipher-type=aes-256-cbc` and the key from `.env` (Q14);
  - compression `zst`;
  - retention `repo1-retention-full=4` (Q11), configurable as `BACKUP_RETENTION_FULL`.
- **Keycloak** uses the database `keycloak` in the same cluster, so it is in the same backup and restored to the same point in time.
- **Documents:**
  - `rclone sync storage:pm-documents target:documents/current --backup-dir target:documents/deleted/<date>`. Overwrites cannot happen (ADR-004), so only deletions move into `deleted/<date>`;
  - a daily clean-up removes `deleted/<date>` folders older than the database retention, and with them the deleted data (Q11);
  - a restore to time T takes the files from `current` plus all `deleted/<date ≥ T>` folders, so every file the restored database references is there.
- **Targets:**
  - **S3:** any S3-compatible service; pgBackRest and rclone natively.
  - **SFTP:** pgBackRest `repo1-type=sftp`, rclone `sftp`.
  - **Share:** a mounted path, `repo1-type=posix`.
  - Setup and the jobs refuse a share on the same device as the data volume (`stat -c %d`).
- **`BACKUP_TARGET=none`** (Q12): archiving is off (`archive_mode=off`) and no jobs run. The status file says `none`, and item 4 shows the red warning.
- **Status file** `/backup-status/status.json`:
  - **Written by:** the backup jobs, on a shared volume that the backend mounts read-only.
  - **Content:** last full and differential backup (time, size, duration, result), WAL archived up to, last restore test (time, result, checks), last document copy (time, files, result), disk usage of the data volume, target type, retention, version of the format.
  - It holds only counts, sizes and times, no personal data.
- **Logs** of the jobs go to the container log in JSON lines without file names or row contents; pgBackRest log level `info`.

## Edge cases and error cases
- **Target unreachable:**
  - archive-push fails, so PostgreSQL keeps WAL locally and tries again;
  - the status shows the age of the archive, and item 4 warns after 15 minutes;
  - the disk check warns before the disk fills;
  - a limit `max_wal_size`/`archive` does not drop WAL; the handbook explains what to do.
- **Wrong or lost key:** `pgbackrest check` fails at setup or after a change, and the status says "key wrong". A lost key means no restore after a machine loss, which the handbook says clearly (Q14).
- **Restore time older than the oldest backup:** `restore.sh` refuses and names the oldest possible time.
- **Restore time in the future or during a running update:** refused.
- **Restore test fails:** the status says so with the failed check, item 4 warns, and the live database is untouched.
- **Disk full during the restore test:** the test needs space for one copy of the database. It is skipped with "not enough space for the restore test", which counts as a failed test.
- **Documents bucket grows large:** `rclone sync` compares listings and sizes, and objects are never changed, so only new objects are copied.

## Data
- No change in the application database.
- New files: the status file (format above), the pgBackRest configuration generated from `.env`, and the restore points of item 5 (`pg_create_restore_point`).

## Implementation plan
- **Image** `infra/images/postgres/`: Dockerfile, `entrypoint` wrapper (generates `pgbackrest.conf` from the environment, refuses missing keys), `jobs/` (`backup.sh full|diff`, `documents.sh`, `cleanup.sh`, `restore-test.sh`, `status.sh`), `crontab` for supercronic from `BACKUP_SCHEDULE_*`.
- **Package:**
  - `infra/self-hosting/compose.yml` gets the `backup` service and the volumes `backup-status` and `pg-socket`;
  - `backup/restore.sh` with `--time`, `--latest`, `--new-machine`, `--cleanup`, `--dry-run`;
  - the setup steps for the backup target.
- **CI job** `backup-restore` (in `ci.yml`, on pull requests that touch `infra/`):
  - setup with a SeaweedFS container as the S3 target;
  - create data through the API and upload documents, then take a full backup;
  - note time T, then delete a property and a document;
  - restore to T and check that the property and the document are back;
  - run the restore test script and check the status file.

  It runs locally with the same script now.
- **Tests:**
  - `shellcheck`;
  - the CI job as the end-to-end test;
  - unit tests (bats) for the date logic of the document restore (`current` + `deleted/≥T`) and for the target-on-data-disk check.
- **Docs:**
  - handbook chapters "Backups" and "Restore" (de/en);
  - deletion concept section "Backups" (deleted data leaves the backups after at most five weeks);
  - ADR-031 stays as accepted, with implementation notes added at the end.

## Acceptance criteria
- [x] Given a configured S3 target, when the stack runs, then WAL segments arrive on the target within 2 minutes of a change and a full backup exists after setup.
- [x] Given a deleted property at time T+1, when `restore.sh --time T` runs, then the property, its documents (also deleted ones) and the Keycloak users of time T are back, and the old volume is kept until `--cleanup`.
- [x] Given a document deleted more than the retention period ago, then it no longer exists on the target.
- [x] Given the monthly schedule, when the restore test runs, then the status file contains its result, and a broken backup gives a failed result without touching the live database.
- [ ] Given a share on the data disk, when setup runs, then it refuses.
- [x] Given a wrong key, then `pgbackrest check` fails and the status says "key wrong".
- [x] Given `--new-machine` on a fresh machine with the old `.env`, then the installation is restored with all data up to the last archived WAL.
- [x] The CI job `backup-restore` passes locally (and in CI once Actions works).

## User documentation
- **Handbook** chapters "Backups" (what is saved, where, how long, the key) and "Restore" (step by step, after an accident and after losing the machine).
- **Help:** item 4 shows the status in the application and item 5 adds the help chapter, so this item has no visible change in the application: label `no-docs`, with the handbook in the pull request.

## Not included
- Backups triggered or restored from the application.
- Several targets at once (pgBackRest supports `repo2`; possible later).
- Object lock / immutable backups (ADR-004, GoBD).
- Backing up the `.env` itself. It must be kept with the key, and the handbook says so.

## Implementation notes
- **Image** `infra/images/postgres/`:
  - `bin/pm-entrypoint` writes `/etc/pgbackrest/pgbackrest.conf` (mode 640) from the environment and then runs one of two roles:
    - `PM_ROLE=db`: the official entrypoint with `archive_mode`, `archive_command`, `archive_timeout=60` and `wal_level=replica`, or `archive_mode=off` for `none`;
    - `PM_ROLE=backup`: the first initialization (stanza, first full backup, check) and `supercronic` with the schedule from `BACKUP_SCHEDULE_*`.
  - `bin/pm-backup` holds the jobs: `init`, `full`, `diff`, `documents`, `cleanup`, `check`, `restore-test`, `status`, `oldest`, `validate-time`, `restore-db`, `restore-documents`. They log JSON lines with no file names or row contents.
  - `bin/pm-backup-lib.sh` holds the pure logic: folders for a restore and for the clean-up, retention days, the device check, the range check and JSON strings.
  - The image adds `jq`.
- **Status** `/backup-status/status.json` (format 1):
  - `target`, `retentionFull`;
  - `fullBackup` and `diffBackup` (time, size, duration, result; a failed attempt after the last success counts);
  - `oldestRestorePoint`, `walArchive` (`lastArchivedAt`, `lastFailedAt`, from `pg_stat_archiver`);
  - `repository` (`ok`, `failed` or `key-wrong`), `restoreTest` (with its checks), `documents`;
  - `disk` (`totalBytes`, `freeBytes`, `dataBytes`).
  
  The status is written every 10 minutes and after every job.
- **Package:**
  - `compose.yml` gets the service `backup` (same image), the volumes `pg-socket`, `backup-state` and `backup-status`, and `db-data` with the name `PM_DB_VOLUME` from `.env`;
  - `backup-share.yml` for the target `share`;
  - `backup/restore.sh` with `--time`, `--latest`, `--new-machine`, `--cleanup`, `--dry-run` and `--yes`;
  - `setup.sh` asks for the target, checks that a share is not on the disk of the data, generates `BACKUP_KEY`, waits for the first full backup and shows the key once with confirmation (the last 6 characters).
- **Restore:** `restore.sh` validates the time (not before the oldest backup, not in the future, not during an update). It then:
  1. stops backend, Keycloak, backup and db;
  2. restores into a new volume `<project>_db-data-<time>`, removing `--pg1-path` from the restore command;
  3. switches `PM_DB_VOLUME` and keeps `PM_DB_VOLUME_PREVIOUS`;
  4. starts db and storage, copies the documents of `current` and all `deleted/<time ≥ T>` folders back without overwriting;
  5. starts everything and takes a new full backup.
- **Tests:**
  - `infra/images/postgres/test/lib-test.sh` (17 checks, also in CI);
  - `infra/self-hosting/test/backup-test.sh`, as the workflow `backup.yml`, job "Self-hosting · backup and restore", on changes to `infra/` or the schema. It passed locally on 2026-11-29 (Docker Desktop, arm64) with an S3 target (SeaweedFS behind TLS). It checks:
    - the first full backup at setup;
    - WAL on the target within 2 minutes;
    - refused times before the oldest backup and in the future;
    - a restore to T that brings back the property, the document row, the document file and the Keycloak user, and keeps the old volume;
    - the restore test with 10 or more checks;
    - `key-wrong` with a wrong key;
    - the clean-up of a 2020 folder while folders within the retention stay;
    - `--cleanup`;
    - `--latest --new-machine` with the last archived change.
  - The install test runs with `BACKUP_TARGET=none` and checks the status `none`.
- **Deviations:**
  - The document copy is encrypted with the backup key (rclone crypt, decision 256). The plan only required the database repository to be encrypted.
  - The unit tests are POSIX sh scripts instead of bats (no extra tool in CI and in the image).
  - The CI job is a separate workflow `backup.yml` with a path filter instead of a job in `ci.yml`.
  - The test data is written directly into the database, storage and Keycloak admin API instead of through the application API: the production realm has no password-grant client for scripts.
  - SFTP and share were not tested end to end; they follow in the NAS test of item 5. pgBackRest needs HTTPS for S3, so an S3 target without TLS is not supported.
  - rclone comes from Debian (1.60).
