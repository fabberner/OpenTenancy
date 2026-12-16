# Testing an installation

The checklist for testing the package on a real machine (requirement 084, decision 255): a Linux virtual machine
and a Synology NAS (x86_64). Work through it after every larger change of the package and before the first customer
installation; record the results with date, machine and version in the implementation notes of requirement 084.

Automated versions of most steps run on every change (`infra/self-hosting/test/`): `install-test.sh`,
`backup-test.sh` and `update-test.sh`. This checklist adds what only a real machine shows: its Docker, its disks,
its network, DSM.

## Machine

- [ ] Machine, CPU architecture, memory, disk and Docker / Compose versions noted.
- [ ] The images are pulled without login (public since the publication, requirement 101).
- [ ] Package fetched with the installer image of the tested version (`VERSION` matches).

## Installation (README, chapter "Installation step by step")

- [ ] `./setup.sh` checks the machine; on the NAS it detects ports 80/443 in use and proposes `external`.
- [ ] Mode `caddy` (Linux): certificate from Let's Encrypt, `https://<host>` works, HSTS header set.
- [ ] Mode `external` (NAS): DSM reverse proxy as in the chapter "Synology NAS", `https://<host>` works.
- [ ] `.env` has mode 600; only Caddy publishes ports (`docker compose ps`).
- [ ] The invitation email arrives; registration with email verification and acceptance work; the empty
      organization opens with the tour.
- [ ] `/auth/admin` from the internet (e.g. a phone without Wi-Fi) gives 403; from the local network the console
      opens.

## Backups (chapter "Backups")

- [ ] Target `s3` (Linux) and target `share` or `sftp` (NAS, e.g. a second device) set up; the first full backup is
      reported by setup; the backup key shown once and confirmed.
- [ ] Settings › Backup shows green with the times of the backups.
- [ ] A change in the application reaches the target within 2 minutes (status "Changes backed up").
- [ ] `docker compose exec backup ot-backup restore-test` passes; the page shows the result.
- [ ] Target unreachable for 20 minutes (e.g. network cable or wrong key): the page turns red, the administrators get
      a task and an email; after the fix the "solved" email follows.

## Restore (chapter "Restore")

- [ ] Delete a property with a document; `backup/restore.sh --time "<before>"` brings both back; `--cleanup`
      removes the old volume.
- [ ] Lost machine: on a second machine with the same `.env`, `backup/restore.sh --latest --new-machine` restores
      everything up to the last change; the users can log in.

## Updates (chapter "Updates")

- [ ] `./update.sh <newer version>` updates; data unchanged; `update-history.log` has the entry.
- [ ] `./update.sh --rollback` returns to the old version and the data of the restore point.
- [ ] NAS: the update through Container Manager with `backup/restore-point.sh` as in the handbook.

## Operation

- [ ] A reboot of the machine: everything starts by itself (`restart: unless-stopped`).
- [ ] `docker compose logs` contain no names, emails, IBANs or file names of documents.
- [ ] Uninstalling as in the handbook leaves the backups on the target.

## Results

| Date | Machine | Version | Result | Notes |
| --- | --- | --- | --- | --- |
| 2026-11-29 | Synology NAS (x86_64, 4 cores, 16 GB, DSM 7.4.1, Docker 24.0.2, Compose 2.20.1) | images built from main (`0.0.0-install-test`, amd64) | `install-test.sh` (mode `external`), `backup-test.sh` (S3 target on the NAS), `update-test.sh`: passed | Found and fixed: root-owned installer files, Compose 2.20 (`pull --policy`, `ps --format`, restore started on the old volume, all volumes created at once), `docker` not in the path of SSH sessions, installer image built without BuildKit. Open: DSM reverse proxy with a real host name and certificate, browser login, `share`/`sftp` target, reboot. |
