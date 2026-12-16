# Feature: Desktop app fully local

- **Phase:** 17 – Distribution, item 4
- **Status:** Done (2026-11-30)

## Goal
- **Today:** the application needs a server (Compose stack with PostgreSQL, Keycloak, SeaweedFS, Caddy).
- **Afterwards (decision 272):** a private landlord installs the desktop app on one computer and works without a server:
  - the app starts its own backend, database and document storage;
  - login is local;
  - there is no portal for tenants and owners.

## Users and roles
- One computer, the people who use it. Several local users with the roles of the application are possible (e.g. a couple managing their houses), but only on this computer (Q-LO1).
- No tenants and owners (no portal; letters and statements go by post or email).

## Flow
1. **First start:** "Use an installation" (item 3) or "Work on this computer".
   - **On this computer:** organization name, your name, email, password (the first administrator), folder for the data (default: the application data folder), and optionally the backup folder.
   - The app creates the database and the folders; the welcome tour starts.
2. **Every start:**
   - the app starts PostgreSQL and the backend in the background (progress bar, usually a few seconds);
   - then the login page of the app; "Stay logged in on this computer" is optional (Q-LO2).
3. **Work:** all functions of the staff area.
   - **Not available:** portal, invitations to the portal and access codes, email notices to the portal, the backup status page of the server.
   - **Instead:** a local backup (see Rules).
4. **Emails** (letters, statements, reminders by email) need an SMTP account. It is entered in the settings, and the password is stored encrypted (Q-LO3); without it, everything works by post (PDF).
5. **Quit:** the app stops the backend and the database cleanly.
6. **Update of the app:** the next start runs the migrations of the new version, after a backup is made first.

## Rules
- **Database:**
  - PostgreSQL in the version of the server installation, as binaries bundled per platform;
  - listens only on a local socket or `127.0.0.1` with a random port, with a generated password;
  - row-level security and all changesets as on the server, with a single organization.
- **Backend:**
  - the same Spring Boot jar with the profile `desktop` and a Java runtime bundled per platform (jlink);
  - listens only on `127.0.0.1` with a random port, and the window talks only to it.
- **Login without Keycloak (ADR-041):**
  - in the profile `desktop` the backend is its own OpenID provider (Spring Authorization Server) with local users;
  - the passwords are stored with Argon2;
  - the frontend keeps its OIDC login unchanged, and the backend keeps checking the tokens as a resource server.
- **Documents:**
  - stored as files in the data folder (new `DocumentStorage` implementation `FileSystemDocumentStorage`);
  - the names are the same random keys as in S3; no names of persons in file names.
- **Backups (Q-LO4):**
  - on every quit and at most daily, a dump of the database (`pg_dump`, custom format) and a copy of new documents go into the backup folder, encrypted with the backup password;
  - the last 30 dumps are kept;
  - the app warns at start if the last backup is older than 7 days or the folder is missing (e.g. an unplugged USB drive); failed backups: requirement 207;
  - "Restore" in the settings restores a chosen dump after confirmation.
- **Updates:** before the migrations of a new version, a backup is made; if the migrations fail, the app restores it and offers the previous version.
- **Security of the computer:** the data folder is the user's own. Disk encryption of the operating system is recommended in the help; the app does not encrypt the database itself (Q-LO5).

## Edge cases and error cases
- **Port in use:** another random port.
- **Database does not start** (e.g. a damaged folder): an error page with "Restore from backup" and the path of the log file.
- **The app crashes:** the next start lets PostgreSQL recover (WAL) and makes no backup before it has started cleanly.
- **Two instances:** the second start brings the window of the first to the front.
- **Data folder on a network drive:** refused (PostgreSQL needs a local file system).
- **Moving to a server later:** an export of database and documents for the server installation's restore. This is not part of this item (Q-LO6).

## Data
- New: table `local_user_credential` (only used in the profile `desktop`: user, Argon2 hash, failed attempts).
- New: an organization setting for the encrypted SMTP password, as decided in ADR-014.
- Otherwise the schema of the server; one organization.

## Implementation plan
- **ADR-041:** local operation – own OpenID provider in the backend, file system storage, bundled PostgreSQL and Java.
- **Backend:**
  - profile `desktop`: Spring Authorization Server (authorization code with PKCE for the bundled frontend, local users, login page in the look of the Keycloak theme, password change in "Your menu");
  - `FileSystemDocumentStorage`;
  - feature switches that hide the portal, invitations and the backup status page;
  - SMTP settings in the organization settings;
  - endpoints for backup and restore, called by the app.
- **Desktop app (`desktop/`, after item 3):**
  - the start mode "on this computer";
  - start and stop of PostgreSQL (binaries per platform, initdb on the first start) and of the backend (bundled runtime, health check);
  - the frontend served by the backend in the profile `desktop` (static files from the jar);
  - backup on quit, warnings, restore.
- **Packages:** the size grows by PostgreSQL (about 40–60 MB per platform) and a Java runtime (about 80 MB); `electron-builder` with the binaries as extra resources per platform.
- **Tests:**
  - backend tests of the profile `desktop` (login, token, permissions, file storage, portal endpoints closed);
  - E2E with Playwright's Electron support on macOS and Linux: first start, a property with a unit, a letter as PDF, quit, restart with the data, a backup and its restore;
  - Windows in the CI job.

## Acceptance criteria
- [ ] On macOS, Windows and Linux the app works without network: first start, login, properties, leases, payments, a utility statement as PDF.
- [ ] Documents are stored in the data folder and survive restarts.
- [ ] A backup is written on quit; restoring it brings back the data of that time.
- [ ] The portal and its functions are not offered; their endpoints are closed.
- [ ] An update of the app runs the migrations after a backup.

## User documentation
- New help chapter "Desktop app on this computer" (de/en): what it is for and what not (no portal), first start, backups and restore, updates, moving to a server, data protection (disk encryption).
- "Getting started" names the two ways; "What's new"; website: comparison of server and desktop.

## Not included
- Portal, sync between computers, several computers on one database.
- Mobile apps.
- Migration from the desktop app to a server (Q-LO6).

## Open questions
Q-LO1 to Q-LO6, see `phase-17.md`.

## Implementation notes (2026-11-30)
Built in three pull requests: the backend profile `desktop` (#184), the desktop app with bundled PostgreSQL and Java (#185), backups, restore, email and the documentation (this one).

- **Login (ADR-041):** Spring Authorization Server from Spring Security 7 as library.
  - Spring Security 7 checks authorization requests before a remember-me filter could run, so "stay logged in" logs in on the login page and continues from there.
  - The ID token gets its `auth_time` from the password factor (`FactorGrantedAuthority`).
  - The tokens carry `name` and `email` as Keycloak's do.
  - The signing key is part of the app's secrets, so a login survives the restarts for backups and email settings.
- **Local users:**
  - administrators create them with a first password and set new ones (which unlocks a locked login); everybody changes their own password under "Your menu";
  - five wrong passwords lock the login for five minutes;
  - the email address is the login name.
- **PostgreSQL:**
  - binaries of `io.zonky.test.postgres:embedded-postgres-binaries` 18.7, SHA-1 checked; repacked from xz to gzip (every tar reads it) with duplicate libraries linked (54 MB);
  - unpacked once per version into the app's folder;
  - cluster with `initdb` and single-user mode (no `psql` needed); only `127.0.0.1`, no Unix socket.
- **Java:** jlink runtime of Temurin 25 with the modules found by `jdeps`; `--strip-java-debug-attributes` instead of `--strip-debug`, which needs `objcopy` on Linux.
- **Packages:** about 350 MB (macOS DMG); each built natively on its own runner (macOS arm64 and x64, Windows x64, Linux x64 and arm64).
- **Backups (deviation):**
  - the bundled binaries have no `pg_dump`, so a backup is taken after the database stopped cleanly. It is a `tar.gz` of the database folder and the documents together with the secrets, encrypted with AES-256-GCM under a key from scrypt over the backup password; the secrets make it restorable on another computer;
  - the result for the user is the same: on quit at most once a day, 30 kept, warning after 7 days or when the folder is missing, restore after the password and a confirmation;
  - a backup restores only into the same major version of PostgreSQL. An app with a new major version will have to upgrade the cluster (`pg_upgrade`) and restore older backups through the previous app.
- **Backup and restore** run in the desktop app (Electron), not through backend endpoints: the database must be stopped for both.
- **Email (deviation):** the SMTP account is a setting of the local installation in the app. The password is encrypted with the operating system's key store (`safeStorage`), not stored as an organization setting in the database. The backend gets it at start; saving restarts it.
- **Updates:** before the first start of a new version the database folder is copied to `before-update`. If the backend does not start, the copy is put back and the user is asked to install the previous version.
- **Not reachable / start failed:** a dialog names the log folder; then the start page shows again.
- **Checked:**
  - backend integration test of the whole login flow;
  - desktop unit tests (secrets, ports, backups);
  - E2E of the local app (first start, password change, restart with the data, update copy, backup, wrong and right password on restore, email settings) from the sources, as packaged macOS app and on Linux arm64 in the Playwright image.
  - Windows is built by the release workflow only. A remaining risk is PostgreSQL started from an elevated administrator account (it refuses to run as administrator).
