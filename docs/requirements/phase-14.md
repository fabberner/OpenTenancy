# Phase 14 – Self-hosting package (phase run)

- **Status:** Approved (2026-11-29). The domain questions were discussed one by one on 2026-11-29; the answers are below and recorded as decisions 249–255 in `domain-model.md`. Where an answer differs from the recommendation, the requirements 080, 081 and 084 were adapted.
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase")
- **Basis:** investigation [operation](../investigations/operation.md) and ADR-031 (self-hosting first, continuous backups).
- **Scope:** the five items of Phase 14 in the roadmap. Requirements 080–084 hold one implementation plan each. The answers to the domain questions are recorded as decisions in `domain-model.md` (numbers assigned at approval).
- **Superseded in part:** private images: the images are public since 2026-12-12 (requirements 101 and 201).

## Items and order
| # | Requirement | Roadmap item | Depends on | New ADRs |
|---|---|---|---|---|
| 1 | `080-published-images.md` – versioned multi-arch images (`linux/amd64`, `linux/arm64`) of backend, frontend, database and installer, built by a release workflow and pushed to the GitHub Container Registry; the version is shown in the application | 1 | – | ADR-036 |
| 2 | `081-self-hosting-installation.md` – `infra/self-hosting/` with Compose file, Caddy (automatic TLS), `.env` template, Keycloak in production mode with its own database and a realm without demo users; `setup.sh` checks the machine, generates the secrets and creates the first organization and administrator | 2 | 1 | – |
| 3 | `082-continuous-backups.md` – PostgreSQL with pgBackRest (WAL archiving, weekly full and daily differential backups, encrypted repository outside the machine), a continuous document copy with delayed deletions, `restore.sh` to any point in time, a monthly automatic restore test and a CI job setup → backup → restore | 3 | 2 | – |
| 4 | `083-backup-status.md` – Settings › Backup for administrators (last backup, WAL archive, restore test, disk space), warnings as a task and by email | 4 | 3 | ADR-037 |
| 5 | `084-updates-and-operations.md` – `update.sh` (restore point, new version, health check), rollback by point-in-time restore, the operations handbook (de/en) and the help chapter "Installation and operation"; tested on a Linux server and on a Synology NAS | 5 | 1–4 | – |

Each item has its own branch and pull request.

**GitHub Actions and local verification:** item 1 needs GitHub Actions for publishing, but not for building. So the phase can start before Actions works again:
- the multi-arch build is checked locally with `docker buildx`, for both architectures;
- items 2–5 work with locally built images (`PM_IMAGE_REGISTRY=local`), so they do not need published images;
- the release workflow (item 1) and the CI restore job (item 3) are merged after local checks; their first real run follows when Actions works again (expected early December 2026);
- the first published release `1.0.0` is created only on your approval (Q3), after a green full CI run on `main`.

Everything else is verified locally as in Phases 10 and 11: backend build, frontend lint, format, unit tests and build, license check, the affected E2E tests, help screenshots. For this phase there is also the installation test of the package (section "Test machines").

## Cross-cutting design
- **One package for everyone (ADR-031):** the same Compose stack for a rented server, an own Linux server and a NAS. Development keeps `infra/docker-compose.yml` unchanged; `infra/self-hosting/` is the customer installation.
- **Images (ADR-036):**

  | Image | Content |
  |---|---|
  | `propertymanager-backend` | as today |
  | `propertymanager-frontend` | as today |
  | `propertymanager-postgres` | `postgres:18` + pgBackRest + rclone, also runs the backup jobs |
  | `propertymanager-installer` | the files of `infra/self-hosting/` |

  The installer image hands the package to the customer (`docker run --rm -v "$PWD:/out" …/propertymanager-installer:1.0.0`), so one channel – the registry – distributes everything and the repository can stay private (Q1). Keycloak, Caddy and SeaweedFS stay official images in fixed versions.
- **Versions:** semantic versions (`1.0.0`), from a Git tag `v1.0.0`; image tags `1.0.0` and `1.0`, no `latest`. Installations name the exact version in `.env` (Q2).
- **One hostname:**
  - Caddy serves the application on one name (`https://verwaltung.example.de`), with Keycloak under `/auth`. So there is one certificate and one DNS entry, which also fits DynDNS on a NAS (Q4).
  - The Keycloak administration console is reachable only from the local network (Q6).
- **Secrets:** `setup.sh` generates all passwords and keys into `.env` (mode `600`). The `*_dev_only` values never appear in the package. A check refuses to start when a value is still a placeholder.
- **Installation operator (ADR-037):**
  - Backups, updates and disk space belong to the installation, not to an organization.
  - In a self-hosted installation (`APP_INSTALLATION_MODE=self-hosted`) the administrators of the organization see the backup status and get its warnings (Q15). In the later SaaS mode only the operator does.
  - The status is read from a file written by the backup jobs and from PostgreSQL itself; no tenant table is needed except one installation table for sent warnings (RLS exception).
- **No calls home:** the package and the application make no requests to us or to GitHub, apart from pulling images on update (GDPR, decision on fonts/CDN). There is no update check in the application (Q17).
- **Personal data:** backups contain all personal data and are encrypted (AES-256). Deleted data disappears from the backups after the retention period (Q11). The deletion concept in `docs/` gets a section "backups". The status and the logs of the backup jobs contain no personal data, only counts, sizes and times.
- **Help:**
  - new chapter `installation-and-operation` (de/en) for administrators: requirements, what the backup protects, the backup status page and its warnings, updates, the version, and the link to the operations handbook;
  - `organization-settings` gets a link to it;
  - "What's new" gets an entry per item with visible change (items 1, 4, 5).

  The operations handbook for installation and restore (`infra/self-hosting/README.md`, German and English) lives outside the application, because it is needed while the application does not run.

## Domain questions
Please answer or confirm the recommendations. They are recorded as decisions in `domain-model.md` (numbers assigned at approval).

### Distribution and versions (items 1, 2)
- **Q1 – Access to the images:**
  - **Recommended: public images in GHCR.** Anyone can pull them without a login, while the source repository stays private during the test phase (`LICENSE` and notices in every image).
  - Alternatively private images with access per customer. GHCR has no customer tokens: every customer would need a GitHub account added to the package, or a token that we create and that has to be renewed.
- **Q2 – Version scheme:** semantic versions from `1.0.0`; image tags `1.0.0` and `1.0`, no `latest` (recommended).
  - A **minor version** (`1.1.0`) brings features and may migrate the database.
  - A **patch version** (`1.0.1`) brings fixes only.
  - Alternatively calendar versions (`2026.12`).
- **Q3 – Who releases:** a release is created only when you ask for it ("Release 1.0.0"). I then set the tag and the workflow publishes; "What's new" names the version (recommended). Builds of `main` are not published.

### Installation (item 2)
- **Q4 – Hostname:** one hostname with Keycloak under `/auth` (recommended), or a second name `auth.example.de`?
- **Q5 – Registration in Keycloak:**
  - Today colleagues and portal users register themselves after an invitation, and unknown logins get "no access" (403).
  - **Recommended:** keep self-registration, but require email verification, keep brute-force protection and enable password reset by email. An account without an invitation sees nothing.
  - Alternatively registration only through the invitation link. This needs a Keycloak extension and is not planned.
- **Q6 – Keycloak administration console:** reachable only from the local network and through an SSH tunnel, blocked for the internet by Caddy (recommended). Administrators manage users in the application (requirement 022) and do not need the console.
- **Q7 – First organization and administrator:**
  - `setup.sh` asks for the organization name and the administrator's email.
  - The backend creates both on its first start and sends the invitation. The invitation link is also shown once in the terminal, in case email does not work yet (recommended).
  - Afterwards the email is removed from `.env`.
- **Q8 – Organizations per installation:** one organization per self-hosted installation (recommended). A property management company with two companies runs two installations, or uses one organization. Several organizations stay possible technically (RLS) for the later SaaS, without a user interface to create them.
- **Q9 – TLS:** two modes in `.env` (recommended):
  - **`caddy`** (default): ports 80 and 443 with an automatic Let's Encrypt certificate, for a server with a public name;
  - **`external`**: plain HTTP on a free port, behind an existing reverse proxy, e.g. the one of Synology DSM, which already uses 80 and 443.

  A local-only installation without a certificate is possible with `external` mode, without the portal.
- **Q10 – Machine check:** `setup.sh` refuses less than 4 GB RAM and warns below 8 GB. It also refuses when Docker Compose is missing, the ports are taken, the hostname does not resolve (`caddy` mode) or the disk has less than 10 GB free (recommended).

### Backups (item 3)
- **Q11 – Targets and retention:**
  - **Targets:** S3 storage, SFTP or a mounted share of another device (recommended). A target on the data disk is refused.
  - **Retention:** 4 full backups, about four weeks of points in time; configurable.
  - **Deleted documents:** they stay in the backup as long, then they are removed. In the help and the deletion concept this means: "deleted data disappears from the backups after at most five weeks".
- **Q12 – Installation without a backup target:** allowed only with the explicit setting `BACKUP_TARGET=none` (e.g. for a trial). The application then shows a permanent red warning to administrators (recommended). The alternative is to refuse the setup without a target.
- **Q13 – Times (recommended):**
  - full backup every Sunday at 02:00, differential backup daily at 02:00, WAL continuously (at least every 60 s);
  - document copy every 5 minutes;
  - restore test on the first Sunday of the month at 04:00.

  All times are in the local time of the installation (`TZ`, default Europe/Berlin) and configurable.
- **Q14 – Backup key:**
  - The repository key has to stay on the server, because the server encrypts the WAL continuously.
  - `setup.sh` shows the key once and asks for its last 6 characters as confirmation that it was stored elsewhere, e.g. in a password manager. The handbook says: without this key, no restore after losing the server (recommended).

### Status and warnings (item 4)
- **Q15 – Who sees the backup status:** in a self-hosted installation, all active administrators of the organization (recommended); in the later SaaS mode, the operator only. Other roles see nothing about backups.
- **Q16 – Warnings:**
  - **When:** the WAL archive is older than 15 minutes; there was no full backup for 8 days; the restore test failed or is older than 35 days; the disk is more than 85 % full; there is no backup target.
  - **Task:** one task "Backup problem" for administrators, which disappears when the problem is solved.
  - **Email:** to all active administrators when a problem starts, a reminder every 24 hours while it lasts, and one email when it is solved (recommended).

### Updates and operation (item 5)
- **Q17 – Update notice:**
  - No automatic check for new versions: the application would have to contact GitHub, and we make no external requests.
  - Administrators see the installed version in the help and in Settings › Backup. New versions are announced with their "What's new" (recommended).
- **Q18 – Rollback:**
  - Only by a point-in-time restore to the restore point that `update.sh` sets before the update, together with the old image version. Data entered after the update is lost.
  - Starting an older image on a migrated database is refused by Liquibase and not supported (recommended).
- **Q19 – Test machines:**
  - I test on a Linux virtual machine on your Mac (Docker Desktop, `arm64` native and `amd64` emulated) and with the CI job.
  - The roadmap also asks for a test on a Linux server and on a Synology NAS. Do you have a rented server or a NAS for that? Otherwise these two tests become a checklist in the handbook that you or the first customer works through, and the item is ticked without them.
- **Q20 – Handbook language and place:** German and English, in `infra/self-hosting/` (shipped in the installer image). The help chapter in the application covers what administrators do there (recommended).

## Answers (2026-11-29)
| Question | Answer |
|---|---|
| Q1 | **Private images for now** (GHCR, access only with a token). Installations log in with `docker login ghcr.io` using a read-only token in `.env`; public images may follow later. |
| Q2 | **Calendar versions**, marked alpha for now: `2026.12.0-alpha.1` (year.month.fix, then `-alpha.N`); image tags `2026.12.0-alpha.1` and `2026.12-alpha`, no `latest`. |
| Q3 | As recommended: a release only on request. |
| Q4–Q11 | As recommended. |
| Q12 | As recommended: `BACKUP_TARGET=none` allowed with a permanent warning. |
| Q13–Q16 | As recommended. |
| Q17 | **Update check later**, once the images are public (then without a token); Phase 14 shows the installed version only. |
| Q18 | As recommended. |
| Q19 | **Synology NAS (x86_64) available; Claude tests it over SSH** from this machine (access set up by the owner, credentials stay local); a rented Linux server is not available, so that test is done in a Linux VM and listed in the checklist. |
| Q20 | As recommended. |

## Not in this phase
- SaaS operation, organization sign-up, billing (roadmap "Later").
- Object lock / write-protected backups for GoBD (ADR-004).
- A desktop app (ADR-031).
- High availability, several servers, Kubernetes.
- Automatic updates without an administrator.
