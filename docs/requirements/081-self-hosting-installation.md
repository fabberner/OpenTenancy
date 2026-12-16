# Feature: Self-hosting installation

- **Phase:** 14 – Self-hosting package, item 2
- **Status:** Implemented (2026-11-29), approved with the answers of `phase-14.md`; done
- **Superseded in part:** the login for private images: the images are public since the publication on 2026-12-12 (requirements 101 and 201).

## Goal
An administrator with basic Linux or NAS knowledge installs the application in about 15 minutes, with TLS, real secrets, Keycloak in production mode and their own organization. Afterwards they log in as the first administrator, with no demo data and no demo users.

## Users and roles
- **Installer** (the customer's administrator or their IT service provider): runs `setup.sh` on the machine; needs root or the `docker` group.
- **First administrator:** receives the invitation and becomes ADMIN of the new organization. Everything after that works as today (inviting colleagues, requirement 022).

## Flow (main scenario)
1. Log in to the registry with the read-only token (`echo $TOKEN | docker login ghcr.io -u <user> --password-stdin`, private images, decision 249) and get the package with `docker run --rm -v "$PWD:/out" ghcr.io/fabberner/propertymanager-installer:2026.12.0-alpha.1`. This writes `compose.yml`, `.env.example`, `setup.sh`, `update.sh`, `backup/`, `keycloak/`, `caddy/` and the handbook.
2. Run `./setup.sh`.
3. **Machine check (Q10):** Docker and Compose v2, CPU architecture, RAM (refuse below 4 GB, warn below 8 GB), free disk (at least 10 GB), ports, hostname resolution in `caddy` mode.
4. **Questions:**
   - hostname, TLS mode `caddy`/`external` (Q9), and in `external` mode the port;
   - SMTP host, port, user, password, sender;
   - organization name and the first administrator's email (Q7);
   - backup target (item 3; with Q12 also `none`);
   - time zone (default Europe/Berlin).
5. **Secrets:** generates all passwords and keys and writes `.env` (mode `600`):
   - PostgreSQL superuser, application role `pm_app`, migration role, Keycloak database user;
   - Keycloak administrator, S3 keys of SeaweedFS, backup key (item 3).
6. **Start:** `docker compose up -d --wait`.
   - PostgreSQL creates the databases `propertymanagement` and `keycloak` and the roles.
   - Keycloak imports the production realm.
   - The backend migrates with Liquibase context `main` only, creates the organization and the invitation, and sends it by email.
7. **Done:** the script shows the address, the invitation link (once, Q7), the backup key with its confirmation (item 3) and the next steps.
8. The administrator opens the link, registers in Keycloak with email verification, accepts the invitation and sees the empty application with the first-login tour.

## Rules
- **Compose stack** (`infra/self-hosting/compose.yml`):
  - **`caddy`:** `caddy:2.x`, ports 80/443 or one HTTP port in `external` mode. Routes `/auth/*` to Keycloak and the rest to the frontend, which proxies `/api` as today. In `caddy` mode HTTPS has HSTS. `/auth/admin` is reachable only from private networks (Q6).
  - **`frontend`, `backend`:** published images in the version `PM_VERSION` from `.env`.
  - **`db`:** `propertymanager-postgres`, see item 3.
  - **`keycloak`:** `quay.io/keycloak/keycloak` in a fixed version:
    - `start --optimized` with `KC_DB=postgres` on the database `keycloak`;
    - `KC_HOSTNAME=https://<host>/auth`, `KC_HTTP_RELATIVE_PATH=/auth`, `KC_PROXY_HEADERS=xforwarded`;
    - health enabled, no `start-dev`.
  - **`storage`:** SeaweedFS as today, with generated keys and without exposed ports.
  - **Ports and network:** only Caddy publishes a port, everything else talks on the internal network. Every service has a restart policy `unless-stopped`, health checks and memory limits: backend 1.5 GB, Keycloak 1 GB, PostgreSQL 1 GB.
- **Production realm** (`infra/self-hosting/keycloak/realm.json`): no users. Keycloak replaces `${…}` placeholders from the environment on import.
  - **Clients:** only the client `pm-frontend`, with redirect URIs and web origins `https://<host>/*`.
  - **Login and accounts:** registration on with email verification, password reset on, brute-force protection, password policy (length 12, not the username), SMTP from `.env` (Q5).
  - **Languages:** login theme language German and English.
- **Database roles:** the init script of the postgres image creates `app_rw`, `pm_app` (password from `.env`, `NOSUPERUSER NOBYPASSRLS`), the migration owner and the Keycloak user. It is the same as `infra/postgres/init` but without fixed passwords.
- **Backend configuration in production:**
  - `MIGRATION_CONTEXTS=main` (before requirement 097: `LIQUIBASE_CONTEXTS`) and `APP_INSTALLATION_MODE=self-hosted`;
  - `APP_PUBLIC_URL=https://<host>` and `OIDC_ISSUER_URI=https://<host>/auth/realms/property-management`; the JWKs are fetched internally from Keycloak;
  - no demo flags (`GENERATE_ON_START` off).
- **First organization (Q7, Q8):** a new `InstallationBootstrap` runs at startup.
  - It reads `APP_SETUP_ORGANIZATION_NAME`, `APP_SETUP_ADMIN_EMAIL` and `APP_SETUP_ADMIN_LANGUAGE`.
  - Only if there is no organization yet, it creates the organization (with the cost types of today's trigger) and an invitation with role ADMIN, and sends it.
  - It writes the invitation link to `/run/pm-setup/first-admin-link` in a volume only `setup.sh` reads; `setup.sh` shows it and deletes it. The link never appears in a log.
  - When an organization already exists, it does nothing, so a restart creates nothing twice.
  - `setup.sh` removes the two variables from `.env` once the invitation was accepted, or on the next `update.sh`.
- **Placeholders:** the backend and `setup.sh` refuse values containing `change-me` or `dev_only`, so a forgotten secret is noticed at start.
- **Idempotent setup:**
  - when `.env` exists, `setup.sh` offers only "check and start";
  - it never regenerates secrets of an existing installation;
  - `setup.sh --reset` exists only before the first start.

## Edge cases and error cases
- **Port 80/443 taken** (NAS with DSM): the check says so and proposes `external` mode with a free port (Q9).
- **Hostname does not resolve to this machine** (`caddy` mode): warning with the found IP. Let's Encrypt would fail, so the script asks before going on.
- **SMTP does not work:** setup goes on, because the invitation link is shown in the terminal. The handbook explains how to test SMTP later. Keycloak's email verification needs working SMTP; until then the administrator can verify manually through the console (local network only).
- **ARM machine with too little RAM** (e.g. 2 GB Raspberry Pi): refused (Q10).
- **The invitation expires** (7 days) before the administrator registers: `setup.sh invite <email>` creates a new invitation, only while the organization has no active administrator.
- **Two organizations wanted:** not by setup (Q8); the handbook says why.

## Data
- No new table.
- The bootstrap uses the existing organization and invitation tables; the trigger `seed_cost_types` creates the cost types as for any organization.
- New configuration properties `app.installation.mode` (`development` | `self-hosted`) and `app.setup.*`.

## Implementation plan
- **Package** `infra/self-hosting/`: `compose.yml`, `.env.example` (every variable explained), `caddy/Caddyfile` (both modes), `keycloak/realm.json`, `setup.sh` (POSIX shell, works with the BusyBox shell on DSM, `shellcheck`-clean), shared functions in `lib.sh`.
- **Postgres image init:** `infra/images/postgres/initdb/` with roles and the Keycloak database, from environment variables.
- **Backend:**
  - `InstallationBootstrap` in `organization` (application runner, `TenantContext.callWithTenant` for the new tenant), using the existing `OrganizationRepository` and `InvitationService`;
  - `InstallationProperties` with the placeholder check;
  - frontend `config.json` gets the Keycloak URL from `OIDC_AUTHORITY` (already today).
- **Tests:**
  - integration tests: the bootstrap creates the organization and invitation once, does nothing when an organization exists, refuses placeholder secrets, and never logs the link;
  - `shellcheck` for all scripts in CI;
  - an install test script `infra/self-hosting/test/install-test.sh`: setup non-interactively with answers from a file, `external` mode, local images, Mailpit as SMTP. Then a Playwright check: open the link, register, accept, land on the dashboard as ADMIN. It runs locally now and as a CI job when Actions works again.
- **Docs:** handbook chapters "Requirements" and "Installation" in `infra/self-hosting/README.md` (en) and `README.de.md` (item 5 completes them).

## Acceptance criteria
- [ ] Given a fresh Linux machine with Docker and 8 GB RAM, when `setup.sh` runs with valid answers, then the stack is healthy, the application answers on `https://<host>`, and an invitation email reaches the administrator.
- [x] Given the invitation, when the administrator registers and accepts, then they are ADMIN of the new organization and the organization has no demo data and the default cost types.
- [x] Given the running stack, then only Caddy publishes ports, `/auth/admin` from a public address gives 403, and `.env` has mode `600` and no `dev_only` value.
- [x] Given a restart of the backend, then no second organization or invitation is created.
- [x] Given less than 4 GB RAM, when `setup.sh` runs, then it refuses with the reason.
- [x] Given `external` mode on port 8080, then the application works behind another reverse proxy that terminates TLS, with correct redirect URIs.
- [ ] Given an unknown person registers in Keycloak without an invitation, then they get the "no access" page as today.

## User documentation
- **Handbook** (`infra/self-hosting/README.md`/`README.de.md`): requirements, getting the package, setup step by step, both TLS modes, NAS notes (Container Manager, DSM reverse proxy), first login.
- **Help** `installation-and-operation`: created in item 5. Until then this item has no visible change in the application: the pull request gets the label `no-docs`, with the handbook in the pull request.

## Not included
- A graphical installer or a Synology package (SPK).
- Several organizations per installation through a user interface (Q8).
- Single sign-on with the customer's own identity provider (possible later via Keycloak identity brokering).
- Moving an existing development installation into the package (there are no customer installations yet).

## Implementation notes
- **Backend:** `organization.InstallationBootstrap` (application runner, only with `app.installation.mode=self-hosted`):
  - refuses to start while a database, migration, storage or SMTP secret contains `change-me` or `dev_only`;
  - creates the organization through the database function `bootstrap_organization` (changeset `0100`, `SECURITY DEFINER`, because the application role cannot insert an organization under row-level security). The function locks the table and creates one only while there is none.
  - `organization_awaiting_admin()` names the only organization while it has neither an active administrator nor an open invitation for one. This is how `setup.sh invite` and an expired first invitation lead to a new invitation on the next start, and why a restart sends nothing twice.
  - The link goes to `/run/pm-setup/first-admin-link` (mode 600, volume `setup-link`), never to the log; `setup.sh` reads and deletes it.
  - New setting `SMTP_SSL` for port 465.
- **Package** `infra/self-hosting/`:
  - `compose.yml` with Caddy, frontend, backend, Keycloak 26.8.2 (`start --import-realm`, database `keycloak`, path `/auth`), the postgres image and SeaweedFS. Restart policy, health checks, memory limits and log rotation are set for every service.
  - Ports come from `ports-caddy.yml` or `ports-external.yml`, chosen through `COMPOSE_FILE` in `.env`.
  - `caddy/Caddyfile` with one site file per TLS mode. `/auth/admin` and `/auth/realms/master` return 403 for clients outside private networks; Caddy trusts `X-Forwarded-For` from private networks.
  - `keycloak/realm.json` without users or developer client, with email verification, password reset, brute-force protection, password policy (12 characters, not the username or email) and SMTP from `.env`.
  - `setup.sh` and `lib.sh` in POSIX sh: they pass shellcheck and also run with BusyBox. `.env.example` documents every setting, and the handbook is `README.md` / `README.de.md`.
- **Postgres image:** `initdb/01-roles.sh` creates `app_rw`, `pm_app`, `keycloak` and the database `keycloak`. The passwords come in as psql variables.
- **Tests:**
  - `InstallationBootstrapTest`: placeholders, link file, no link or email in the log, nothing in development mode or on restart.
  - `InstallationBootstrapIntegrationTest`: a new database migrated with context `main`; one organization with cost types and without demo data; waiting for an administrator and the expired invitation.
  - `test/lib-test.sh`: machine check with a stub `docker`, secrets and placeholders. It runs in CI with shellcheck and `docker compose config` (job "Self-hosting · shellcheck").
  - `test/install-test.sh` with `frontend/self-hosting-test/first-admin.spec.ts`. It passed locally on 2026-11-29 (Docker Desktop, arm64) in mode `caddy` on `https://localhost`: setup without questions, only Caddy and the test Mailpit publish ports, `.env` 600, 403 for `/auth/admin` from a public address, HSTS, no second organization or invitation after a restart, then registration with password policy, email verification, acceptance and an empty organization with cost types. Mode `external` (port 18080) passed with `MODE=external`, without the browser part.
  - The release workflow uses the install test as its smoke test.
- **Deviations:**
  - Keycloak runs `start` instead of `start --optimized`: the stock image has no build for PostgreSQL, so the first start builds it (about 30 seconds longer). A custom Keycloak image is not worth it for now.
  - The migration user is the database owner `pm` (superuser of the container, as in development) instead of a separate migration owner. The `SECURITY DEFINER` functions rely on it.
  - The backup questions and the backup key follow with item 3 (082). The variables of the first organization are removed from `.env` by `update.sh` (item 5); until then they do no harm, because the bootstrap does nothing once an administrator exists.
  - Registration with email verification asks for the password after the verification, not in the registration form (Keycloak behaviour).
  - Still open for item 5: the test on a fresh Linux machine and on the Synology NAS (first acceptance criterion). The "no access" page for people without an invitation is unchanged and was not tested again in the self-hosted stack.
