# Feature: Security fixes of December 2026

- **Phase:** 38 – Security
- **Status:** Approved 2026-12-08 (decisions 542–551); done

## Goal
Fix the findings of the security analysis of December 2026: public functions must not be blocked by a few requests, confirmation proofs must record the confirming person's network, the Keycloak administration must stay closed to the internet behind every proxy, files must never run as a page of the application, and the backend must not hold more database rights than it needs.

## Users and roles
- Operators of installations (self-hosting package, desktop app): items 1, 2, 4.
- Administrators: import (item 3), Paperless and mailboxes (item 5).
- Every login: two-factor sign-in (item 6).
- Applicants, recipients of confirmation links, contractors: items 1 and 3 (no visible change).

## Items and plan

### 1 – Client address behind the reverse proxies (decisions 542, 543)
- Backend: `server.forward-headers-strategy: native`.
- Caddy (`infra/self-hosting/caddy/Caddyfile`): `trusted_proxies_strict`; the proxies to Keycloak and the frontend set `X-Forwarded-For {client_ip}`.
- `update.sh` and `setup.sh` switch on brute-force protection for the master realm.
- Tests:
  - an integration test over a real port: two clients behind the proxy have separate limits, and a confirmation records the client's network;
  - `install-test.sh` in mode `external`: a forged `X-Forwarded-For` gets 403 on `/auth/admin`.

### 2 – Updates and scans (decision 544)
- Jackson 2 to 2.22.3; Keycloak to 26.8.2-4.
- Frontend and postgres images rebuilt; `gosu` with its reason in `.trivyignore`.
- npm overrides for `cross-spawn` and `tar`; the gitleaks allowlist for `scripts/sonar-local.sh`.
- `scripts/ci-local.sh` runs Trivy (jar, images; critical fails) and gitleaks.

### 3 – Safe file responses (decisions 545, 546)
- `TransferImporter` determines the type by content (`FileType.sniff`); other files are stored as `application/octet-stream` and counted in the import result.
- One `ResponseBodyAdvice` in `shared/api` for `byte[]` and `Resource` bodies sets `nosniff` and the sandbox CSP and makes everything except JPEG, PNG, WebP and PDF an `attachment`.
- Tests:
  - an imported HTML file is served by the public listing picture as `attachment` with sandbox;
  - a coverage test over all handler methods with binary results.

### 4 – Migrations without superuser (decision 547)
- Role `pm_owner` (`LOGIN NOSUPERUSER BYPASSRLS NOCREATEDB NOCREATEROLE`) owns schema `public` and runs Liquibase. It keeps `BYPASSRLS` (decision 547, changed during implementation), so migrations, audit triggers and SECURITY DEFINER functions behave as before; no changeset is needed.
- One idempotent script `infra/postgres/owner-role.sql` creates the role and gives it the schema and all its objects (tables, sequences, functions, types, text search configurations; objects of extensions stay), and sets the default privileges for `app_rw`. It is used by:
  - the init scripts of development and Testcontainers (`02-owner-role.sh`);
  - the database image (`pm-owner-role`, also in its init script);
  - `update.sh`, before the backend of the new version starts, with a new secret `PM_OWNER_PASSWORD` in `.env`;
  - `backup/restore.sh`, after a restore of a backup from before the switch.
- Tests migrate as `pm_owner`; `MigrationOwnerIntegrationTest` checks ownership and rights; `install-test.sh` and `update-test.sh` (from a simulated older installation) check ownership and that the backend has no superuser password.
- The desktop app keeps its own local cluster and owner (no server, ADR-041).
- Self-hosting README: roles.

### 5 – Outgoing addresses (decision 548)
- A check in `shared` refuses loopback, link-local, multicast and the subnets of the container's own network interfaces, on save and before each connection (Paperless, IMAP, SMTP).
- Profile `desktop` allows loopback.
- Problem code `ADDRESS_NOT_ALLOWED` with texts in both languages.

### 6 – Logs, mailbox notice, two-factor sign-in (decisions 549–551)
- nginx: `map $uri $log_uri` writes tokens of `/api/v1/public/…`, `/api/v1/calendar/feed/…` and the public frontend routes as `***`; the CI check of the access log also checks tokens.
- After an OAuth sign-in, a notice email to the mailbox (email source `MAILBOX`, changeset 0154). Mailboxes are now in the audit log, with the encrypted password or token left out (`audit_column_rule` EXCLUDE); changeset 0125 had kept them out because of it.
- User menu: "Two-factor sign-in", linking to the account page of Keycloak (`/realms/<realm>/account/account-security/signing-in`); the realm allows setting up OTP.

## Edge cases and error cases
- **Installations in mode `external` whose proxy sends no `X-Forwarded-For`:** the proxy's address counts as before. The README requires the header.
- **A LAN client can name another private address:** this only matters inside the LAN.
- **Imported files that are neither picture nor PDF:** they stay downloadable; previews of them are not shown.
- **A failed ownership switch:** `update.sh` stops before the new backend starts; the old version keeps running.
- **Paperless on the same Docker host in another network:** it is allowed; only the installation's own network is refused.

## Data
- New database role `pm_owner` and secret `PM_OWNER_PASSWORD` (item 4, no changeset).
- Changeset 0154 (item 6): email source `MAILBOX`; mailboxes in the audit log without the column `secret`.
- No new tables.

## Acceptance criteria
- [ ] Given two clients behind the proxy, when one of them uses up the application limit, then the other can still apply.
- [ ] Given a confirmation through the proxy, when it is confirmed, then the proof shows the client's network.
- [ ] Given mode `external`, when a client sends `X-Forwarded-For: 10.0.0.1`, then `/auth/admin` answers 403.
- [ ] Given an imported HTML file in a listing, when the public picture is requested, then it is an attachment with sandbox CSP.
- [ ] Given an updated installation, then the backend has no superuser credentials, and all functions work, including the public links.
- [ ] Given a Paperless address `http://db:5432` or `http://127.0.0.1`, when it is saved, then it is refused with a message.
- [ ] Given a link token in a request, then the access log shows `***` instead.
- [ ] Given a signed-in user, when they open "Two-factor sign-in", then they reach the page where an authenticator app is set up.
- [ ] Trivy finds no fixable critical findings and gitleaks finds nothing in the local checks.

## User documentation
- Item 3: "Moving data" (import result), both languages, What's new.
- Item 5: Paperless-ngx and mailboxes (allowed addresses), What's new.
- Item 6: the mailbox notice in "Mailboxes"; a new section "Two-factor sign-in" in "Getting started" or the profile chapter, with a screenshot of the menu; What's new; the website feature list.
- Items 1, 2 and 4: self-hosting README only (label `no-docs`, `no-website`).

## Not included
- Mandatory two-factor sign-in for staff (decision 551).
- Binding the mailbox sign-in to the browser (decision 549).
- A separate origin for user files.
- A persistent counter of rate limits across restarts or several instances.

## Deviations
- Item 2: gosu is skipped by path, not listed by advisory – the image scan in `ci.yml` uses `--skip-files /usr/local/bin/gosu` with its reason, and `.trivyignore` points to it; advisory IDs in `.trivyignore` would change with every Go release and also hide the same advisories in other Go binaries (supercronic). Requirement 223, gap L65.
