# Feature: Major updates before the first release

- **Phase:** 18 – Identity and publication, item 1
- **Status:** Approved (2026-11-30); done

## Goal
- **Today:** three Dependabot pull requests with major versions stay open: PostgreSQL 19 (#89), TypeScript 7 in the frontend (#56) and in the desktop app (#183).
- **Afterwards:** each is either done or deliberately postponed with a reason and a Dependabot rule, so no major update stays open without a decision. The database version is final before the first release, which is the cheapest moment: only the NAS and development machines have data.

## Users and roles
- **Maintainer:** decides with this document (Q-M1, Q-M2).
- **Operators (NAS, later self-hosters):** the update to a new PostgreSQL major version runs in `update.sh` without manual steps.
- **Desktop users:** the local app's bundled PostgreSQL follows the same major version.

## Flow
### PostgreSQL 19 (Q-M1)
1. Check that everything works with 19:
   - Testcontainers (`postgres:19`) with all changesets, RLS and the integration tests;
   - the self-hosting images (`infra/self-hosting`, own postgres image) and the backup and restore tests;
   - zonky `embedded-postgres-binaries` 19 for all five desktop platforms.
2. If all work: switch everywhere (Compose, self-hosting, Testcontainers, desktop `prepare-local`, docs).
3. **Upgrade of existing installations:**
   - **Server (`update.sh`):** recognises a cluster of an older major version, makes a dump with the old image, starts the new one on an empty volume and restores the dump; the old volume is kept until the next successful update (the way back).
   - **Desktop (local app):** a cluster of an older major version is upgraded on the first start with the bundled `pg_upgrade` of the new version and the old binaries kept for that purpose; the `before-update` copy (requirement 100) stays the way back. If the bundled binaries lack `pg_upgrade`, the app restores a dump instead (decided during the item, see edge cases).
4. If something does not work yet: stay on 18, close #89 with a reason, and add a Dependabot `ignore` rule for the PostgreSQL major version with a comment when to look again.

### TypeScript 7 (Q-M2)
1. **Frontend:** check Angular 22's supported TypeScript range. If 7 is not supported: close #56 with the reason and ignore the major version in Dependabot until Angular supports it.
2. **Desktop and website:** switch to 7 if `typescript-eslint` and the build tools support it (`npm run lint`, tests, build, E2E); otherwise as for the frontend.

## Edge cases and error cases
- **Upgrade fails on the NAS:** `update.sh` stops, keeps the old volume and starts the old version again; the log names the step.
- **Desktop binaries without `pg_upgrade`:** the zonky packages contain only the server programs. Then the app needs both versions' binaries to dump and restore: the new app bundles the old major version once (size +50 MB) or the old cluster is upgraded through the app's single-user mode with a dump. The item decides the smaller way and documents it in ADR-041.
- **Backups of the desktop app from 18:** restore only into 18 (requirement 100); after the upgrade, the help says that older backups need the previous app version.

## Data
None (same schema; the cluster format changes).

## Implementation plan
- Branch per decision (one pull request for PostgreSQL, one for TypeScript, if both are done).
- PostgreSQL: images and versions, `update.sh` major-version check with dump and restore, test in `infra/self-hosting/test/update-test.sh` from an 18 installation; desktop: version file, upgrade on start, E2E from an 18 data folder.
- TypeScript: versions, lint and build fixes.
- Dependabot: `ignore` rules with comments for what stays.

## Acceptance criteria
- [ ] All tests are green on the chosen versions (backend, frontend, desktop, website, self-hosting tests).
- [ ] An installation with PostgreSQL 18 is upgraded by `update.sh` with its data; the test shows the data afterwards. (if 19)
- [ ] The local desktop app with an 18 data folder starts on 19 with its data. (if 19)
- [ ] No major Dependabot pull request is open without a decision.

## User documentation
- Self-hosting help ("Installation and operation", update section): the major upgrade, its duration and the way back. (if 19)
- Desktop help: older backups after the upgrade. (if 19)
- Otherwise none (`no-docs`, `no-website`).

## Not included
- Other major updates that come up during the phase (handled the same way, each with its own decision).

## Open questions
Q-M1, Q-M2, see `phase-18.md`.

## Implementation notes (2026-11-30)
- **PostgreSQL 19 done** (decision 311): `postgres:19` everywhere (development, Testcontainers, jOOQ code generation, the database image of the self-hosting package); the desktop app bundles zonky 19.0.0.
- **Server upgrade in the image, not in `update.sh`:** since PostgreSQL 18 the official image keeps each major version in `/var/lib/postgresql/<major>/docker`, so a new image on the old volume would start an empty cluster next to the old one. The database image therefore brings the server of the previous major version (`PG_UPGRADE_FROM=18`, about 40 MB) and `pm-upgrade` runs before the official entrypoint:
  - a cluster of the previous version and none of this one: `initdb` with the same superuser, `pg_hba.conf` copied, `pg_upgrade --copy`; the old cluster gets the marker `UPGRADED` and stays as the way back;
  - a cluster that was not shut down cleanly is not touched (message, the container stops);
  - `update.sh` removes upgraded old clusters after the next successful update (`pm-upgrade remove-old`), not after the update that upgraded.
  This works the same for an update with `update.sh`, a manual update on a NAS and the development stack.
- **Backups:** `pm-backup` runs `stanza-upgrade` when the stanza has an older version than the server, and `init` takes a full backup when the latest backup belongs to an older database. `restore.sh` takes the data directory from the image's `PG_MAJOR`; a restore to a time before the upgrade works with the previous version (`update.sh --rollback`).
- **Desktop (deviation):** the zonky binaries contain neither `pg_upgrade` nor `pg_dump`. No local installation was published with 18, so the app moves to 19 without an upgrade path; a data folder of another major version is refused at the start with a message and left unchanged (`DatabaseVersionError`). The upgrade path is due before PostgreSQL 20 (ADR-041).
- **TypeScript 7 postponed** (decision 312): Angular 22.3 accepts TypeScript `>=6.0 <6.1`, typescript-eslint 8.74 `<6.1.0`. Frontend and desktop stay on 6; Dependabot ignores the TypeScript major version there with the reason. The website has no TypeScript dependency of its own.
- **Tests:** `infra/images/postgres/test/upgrade-test.sh` (18 with data, roles, Keycloak database and a backup on a share → 19: data, roles, version, marker, stanza and full backup, `pgbackrest check`, no second upgrade on restart, removal only after its time), in the workflow "Backup"; desktop unit test for the refused data folder; backend, self-hosting and desktop E2E tests on 19.
