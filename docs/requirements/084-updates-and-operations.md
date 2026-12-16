# Feature: Updates, rollback and operations handbook

- **Phase:** 14 – Self-hosting package, item 5
- **Status:** Implemented (2026-11-29) except the test on real machines; approved with the answers of `phase-14.md`

## Goal
- **Safe updates:** an administrator updates an installation with one command, with a safe way back.
- **Help without the application:** everything they need is in a handbook that does not depend on the application running.
- **In the application:** administrators find the operation topics in the help.
- **Tested:** the package is tested in a Linux VM and on the owner's Synology NAS (x86_64) over SSH (Q19, decision 255).

## Users and roles
- **Administrator on the machine:** runs `update.sh` and, if needed, the rollback.
- **ADMIN in the application:** reads the help chapter and sees the version (items 1, 4).

## Flow (main scenario)
1. The administrator reads the "What's new" of the new version, e.g. `1.1.0`.
2. Runs `./update.sh 1.1.0`, which:
   - checks that the stack is healthy, the version exists in the registry, it is newer than the installed one, and the disk has room;
   - pulls the new images;
   - **restore point:** runs a differential backup and `pg_create_restore_point('before-update-1.1.0')`, and notes the time and the old version in `update-history.log`;
   - updates the package files from the new installer image: `compose.yml`, scripts and realm. `.env` is kept; new variables are added with defaults and listed;
   - sets `PM_VERSION=1.1.0`, runs `docker compose up -d --wait` (Liquibase migrates on start) and checks health and `/api/v1/system/version`;
   - prints "Updated to 1.1.0" and the rollback command.
3. **When something is wrong:**
   - `update.sh` itself rolls back if the health check fails within 10 minutes;
   - or the administrator runs `./update.sh --rollback` later, which restores to the restore point (item 3) and sets the old version again (Q18). The script names the time and says that data entered since the update is lost, and asks for confirmation.

## Rules
- **Only forward:** `update.sh` refuses older versions. Skipping versions is allowed, because Liquibase migrates through all of them. The handbook names versions with special steps, if a release ever needs one.
- **Major versions** (`2.0.0`) need `--major` and a confirmation, and "What's new" states what changes.
- **Rollback = point-in-time restore** to the restore point plus the old image version, never an old image on the migrated database (Q18).
- **Without a backup target** (`none`): `update.sh` refuses unless `--without-backup` is given, and then says that there is no way back.
- **Keycloak updates** come with the package version. Keycloak migrates its database itself, and the same restore point covers it.
- **Logs:** `update-history.log` (versions, times, results) next to `.env`, without personal data.

## Edge cases and error cases
- **Image pull fails** (no network, version missing): nothing has changed yet, so the script stops with the reason.
- **Migration fails:** the backend does not become healthy. `update.sh` restores to the restore point and starts the old version, then reports the failed changeset from the backend log; that log has no personal data, because `logServerErrorDetail` is off.
- **Interrupted update** (SSH connection lost): `update.sh` writes its step to a state file. On the next start it offers to continue or roll back.
- **Disk too small** for the new images and the restore point: refused before anything changes.
- **NAS without a shell for scripts:** the handbook describes the update in Container Manager (change the version, rebuild the project). The restore point then needs `backup/restore-point.sh` run once through the DSM task scheduler, and the handbook shows this.

## Data
No database change. New files `update-history.log` and `.update-state` in the installation directory.

## Implementation plan
- **Package:** `update.sh` (steps as above, `--rollback`, `--major`, `--without-backup`, `--dry-run`), `backup/restore-point.sh`, the merging of new `.env` variables (`lib.sh`).
- **Handbook** `infra/self-hosting/README.md` and `README.de.md`, complete:
  - requirements and sizing;
  - installation (item 2) and NAS notes;
  - TLS modes and publishing the portal (security notes: updates, strong passwords, the administration console only locally);
  - backups and the key (item 3), and restore after an accident or a lost machine;
  - updates and rollback;
  - monitoring (item 4);
  - SMTP test, logs and troubleshooting;
  - uninstalling, and what remains on the backup target.
- **Help** `installation-and-operation` (de/en), structure as in CLAUDE.md:
  - **what it is for:** operating your own installation;
  - **who:** administrators;
  - **step by step:** backup status, what to do on a warning, the version, updates in short with a link to the handbook;
  - **good to know:** retention and deletion, the key, why there is no update check;
  - **legal background:** GDPR (backups are processing, deletion periods), GoBD (backups are no archive); not legal advice;
  - **related chapters.**

  Plus entries in `help-chapters.ts`, a link from `organization-settings` and "What's new".
- **Tests:**
  - an update test script in CI and locally: install version A (locally built images tagged `0.0.1-test`), create data, update to B with an additional test changeset, check the data, `--rollback`, check A and the data;
  - a forced failing migration with automatic rollback;
  - `shellcheck`.
- **Real machines (Q19):**
  - the owner's Synology NAS (x86_64) over SSH, and a Linux VM instead of a rented server;
  - each: install, backup, restore test, update and rollback after the checklist in the handbook (`infra/self-hosting/TESTING.md`);
  - results in the implementation notes. Without these machines the checklist is delivered and the tests are listed as open in the phase report.

## Acceptance criteria
- [x] Given an installation of version A with data, when `update.sh B` runs, then the stack runs B, the data is unchanged, and `update-history.log` has the entry.
- [x] Given a migration that fails, when `update.sh` runs, then the installation is back on A with the data of the restore point, and the script names the problem.
- [x] Given an update to B, when `update.sh --rollback` runs after confirmation, then the installation is on A with the data of the restore point.
- [x] Given an older version, then `update.sh` refuses.
- [ ] Given the handbook, then installation, restore and update can be done without reading the code; checked by the install test on a fresh machine.
- [x] Given an ADMIN, when they open the help, then the chapter "Installation and operation" exists in German and English with anchors, and the backup page links to it.
- [ ] The checklist `TESTING.md` exists and was worked through on the Linux server and the NAS, or is listed as open (Q19).

## User documentation
- **Help:** new chapter `installation-and-operation` (de/en) with the screenshot from item 4; link from `organization-settings`; "What's new" entry.
- **Handbook:** `infra/self-hosting/README.md`, `README.de.md`, `TESTING.md`.

## Not included
- Automatic updates or update notices in the application (Q17).
- Downgrades without restore.
- Zero-downtime updates: the application is unavailable for one to three minutes during the update, and the handbook says so.

## Implementation notes
- **`update.sh VERSION`:**
  - **Checks:** a calendar version newer than the installed one (`version_newer` in `lib.sh`; a release sorts after its alpha versions), a healthy stack, 5 GB free, and a backup target or `--without-backup`.
  - **Downloads first:** it fetches the installer image of the version and pulls its images with the new `compose.yml` before anything changes (own Compose files from `PM_COMPOSE_EXTRA` are taken along).
  - **Restore point:** it stops Caddy, frontend, backend and Keycloak, then takes the restore point with `pm-backup restore-point` (differential backup, `pg_create_restore_point`, WAL switch, waits until the WAL is on the target).
  - **Package and `.env`:** it saves the package files in `.update-backup/<old version>/` without the SSH key, copies the new files, and adds new settings to `.env` (`merge_env`; placeholders get a new secret). It removes `APP_SETUP_ORGANIZATION_NAME` and `APP_SETUP_ADMIN_EMAIL` and sets `PM_VERSION`.
  - **Start and automatic rollback:** it starts and checks health and `/api/v1/system/version` within `PM_UPDATE_TIMEOUT` (600 s). On failure it names the failed changeset from the backend log and rolls back.
  - **Records:** `update-history.log` (time, result, from, to, restore point) and `.update-state` (step; an interrupted update continues with the same command).
- **`update.sh --rollback`:**
  - restores the package files of the old version;
  - runs `backup/restore.sh --time <restore point>`, i.e. a new volume with the old one kept until `--cleanup`, and the old image version;
  - names the time and asks first.
- **`backup/restore-point.sh`** creates a restore point by hand (DSM task scheduler) and records it in `update-history.log`.
- **Handbook** `README.md` / `README.de.md`:
  - contents, sizing, updates, monitoring, security and publishing the portal;
  - troubleshooting (also SMTP), uninstalling, and the files of the installation.
- **`TESTING.md`:** the checklist for the real machines.
- **Help:** chapter `installation-and-operation` completed with `#version`, `#updates`, retention, key, no update check, and the legal background (GDPR Art. 32, GoBD); linked from `organization-settings`; "What's new" entry.
- **Tests:** `infra/self-hosting/test/update-test.sh` passed locally on 2026-11-29 (Docker Desktop, arm64). Version A is `2000.1.1`; B (`2000.1.2`) and C (`2000.1.3`) are the backend image with one changeset and the version changed. It checks:
  - an older version is refused;
  - the update to B keeps the data, runs the changeset, writes the history and removes the setup variables;
  - `--rollback` returns to A without the changeset and without the data entered after the update;
  - the update to C (`SELECT 1 / 0`) fails, names `9999-update-test` and returns to A with the data.

  It runs in the workflow `backup.yml` after the backup test; shellcheck covers all new scripts.
- **Deviations:**
  - No `--major`: calendar versions (decision 250) have no major versions; special steps of a version are named in "What's new".
  - The rollback restores to the time of the restore point (taken right after `pg_create_restore_point`, with the application stopped), not to the named point; the result is the same.
  - **NAS test (2026-11-29, follow-up PR):** on the owner's Synology NAS (DSM 7.4.1, x86_64, Docker 24.0.2, Compose 2.20.1) over SSH, `install-test.sh` (mode `external`), `backup-test.sh` and `update-test.sh` passed with amd64 images built from main. Fixed on the way:
    - the installer image gives the files to the owner of the target folder (they belonged to root on Linux);
    - `update.sh` pulls image by image and reads the state with `docker ps` (Compose 2.20 lacks `pull --policy` and templates in `ps --format`);
    - `restore.sh` removes the stopped containers so Compose 2.20 starts them on the restored volume, and `--new-machine` accepts an empty volume;
    - `lib.sh` adds `/usr/local/bin` to the path on DSM, and the installer image builds without BuildKit;
    - the handbook names the Docker access on DSM and port 8090.
  - **Still open:** the DSM reverse proxy with a real host name and certificate, the browser login, the targets `share` and `sftp`, a reboot of the NAS, and a Linux VM (`TESTING.md`).
