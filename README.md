# OpenTenancy

[![CI](https://github.com/fabberner/OpenTenancy/actions/workflows/ci.yml/badge.svg)](https://github.com/fabberner/OpenTenancy/actions/workflows/ci.yml)
[![License: AGPL-3.0](https://img.shields.io/badge/license-AGPL--3.0-blue.svg)](LICENSE)

OpenTenancy is free and open-source property management software for private landlords and professional property
management companies: properties, tenants, leases, payments, utility statements, condominium (WEG) administration,
documents and maintenance in one place – in German and English, with portals for tenants and owners.

Website and downloads: <https://opentenancy.org>

> **A hobby project.** OpenTenancy is developed in spare time. Questions, bug reports and requests are answered as
> time allows – without fixed response times, guaranteed maintenance or warranty. See [Support](#support).

![The dashboard of OpenTenancy](docs/images/readme/dashboard.png)

## Features

- **Properties and master data:** properties, buildings and units, owners with shares, contacts, pictures and
  documents; import and export (CSV, Excel, ZIP).
- **Leases and payments:** leases with rent history and deposits, bank imports and SEPA, dunning.
- **Utility and heating statements** by German tenancy law, with readings of metering companies.
- **Condominium (WEG) administration:** house money, budget, annual statement, meetings and resolutions.
- **Tasks, tickets and processes:** damage reports, contractor orders, site inspections, handovers.
- **Portals for tenants and owners**, also as apps for Android and iOS.
- **Reports and finances:** vacancy, rents, costs, income and expenses, DATEV export.
- **Letters, emails and templates**, including mailboxes and Paperless-ngx.
- **Your own server:** self-hosting with continuous backups, a desktop app for one computer, privacy by design.

The in-app help (German and English) describes every function; "What's new" lists the changes per version.

| | |
|---|---|
| ![A lease with rent, deposit and documents](docs/images/readme/lease.png) | ![A utility statement](docs/images/readme/statement.png) |
| Lease with rent, deposit and documents | Utility statement |
| ![The budget and house money of an owners' association](docs/images/readme/community.png) | ![The tenant portal](docs/images/readme/portal-tenant.png) |
| Condominium (WEG): budget and house money | Tenant portal |

## Installing

- **Desktop app** for Windows, macOS and Linux, for one computer without a server: [downloads](https://opentenancy.org).
- **Self-hosting** on your own server or NAS with Docker: [infra/self-hosting/README.md](infra/self-hosting/README.md)
  (German: [README.de.md](infra/self-hosting/README.de.md)).
- **Apps** for phones and tablets connect to a self-hosted installation: [mobile/](mobile/).

The rest of this file is for developers.

## Tech stack
| Area | Technology |
|---|---|
| Backend | Java 25, Spring Boot 4, jOOQ, Liquibase, Gradle (Kotlin DSL) |
| Frontend | Angular 22 (standalone, zoneless), TypeScript strict, Angular Material, Transloco |
| Database | PostgreSQL 19 with row-level security |
| Auth | Keycloak (OIDC); the desktop app has its own login |
| Files | S3-compatible storage (SeaweedFS locally, ADR-004) |
| Email | SMTP; Mailpit catches all emails locally (ADR-014) |
| Desktop, apps | Electron, Capacitor |
| CI | GitHub Actions |

Details and reasons: `docs/decisions.md`. The plan and the state of each feature: `docs/roadmap.md`.

## Prerequisites
- Docker (Docker Desktop or compatible)
- JDK 21 or newer to run Gradle; Java 25 is provisioned by the Gradle toolchain
- Node.js 26 (LTS) and npm

## Quick start
Development (backend and frontend with hot reload, http://localhost:4200):
```bash
docker compose -f infra/docker-compose.yml up -d
cd backend && ./gradlew bootRun
cd frontend && npm install && npm start
```

Complete stack as Docker images (http://localhost:8000):
```bash
(cd backend && ./gradlew bootJar)
docker compose -f infra/docker-compose.yml --profile app up -d --build --wait
```

Log in with a demo user, e.g. `admin.a` / `password` (see [Demo users](#demo-users)).

## Local services
All passwords below are for local development only. The services listen on `127.0.0.1`; to reach them from another
device in your network (for example a phone), start the stack with `OT_DEV_BIND=0.0.0.0`.

| Service | URL | Login |
|---|---|---|
| Application (Docker stack) | http://localhost:8000 | demo users |
| Frontend dev server (`npm start`) | http://localhost:4200 | demo users |
| Backend API (`bootRun`) | http://localhost:8080/api/v1 | bearer token |
| Keycloak (login, admin console) | http://localhost:8180 | admin console: `admin` / `admin_dev_only`; realm `opentenancy` |
| Mailpit (caught emails) | http://localhost:8025 | – |
| SeaweedFS (S3 document storage) | http://localhost:8333 | – |
| PostgreSQL | `localhost:5432`, database `opentenancy` | `ot` / `ot_dev_only` |

## Demo users
The Keycloak dev realm (`infra/keycloak/realm-opentenancy.json`) contains these users; the password is `password` for all. The demo data (backend profile `dev`) belongs to organization A.

| User | Organization | Role | Use |
|---|---|---|---|
| `admin.a` | A | Administrator | everything, including settings, users, audit log |
| `manager.a` | A | Property manager | all business functions including approvals |
| `clerk.a` | A | Clerk | prepares, approves nothing |
| `accountant.a` | A | Accountant | payments, bills, dunning, statements, DATEV |
| `reader.a` | A | Read only | reads, without sensitive personal data |
| `admin.b` | B | Administrator | second organization, shows the tenant separation |
| `tenant.a` | A | Tenant portal | tenant Jonas Schulz |
| `owner.a` | A | Owner portal | owner Olivia Ahorn, WEG Ahornweg 5 |
| `stranger` | – | – | no organization, gets "no access" (403) |

### Roles
| Role | Typical use | May do |
|---|---|---|
| **Administrator** (`ADMIN`) | owner of the account, IT | everything, plus organization settings, users and roles, audit log |
| **Property manager** (`MANAGER`) | responsible manager | all business functions including approvals (dunning, statements, rent increases), selection lists, contact import/export, audit log |
| **Clerk** (`CLERK`) | assistant, trainee | records and prepares everything, approves nothing |
| **Accountant** (`ACCOUNTANT`) | bookkeeping | payments, bills, dunning, statements, DATEV export |
| **Read only** (`READONLY`) | auditors, owners' advisors | reads everything except sensitive personal data |
| **Tenant** (portal) | tenant | own lease, rent account, documents, damage reports, profile |
| **Owner** (portal) | owner, WEG member | own properties and units, owner statements, documents and repairs; in a WEG also house money, budget, annual statement, meetings and resolutions |

A user can have several staff roles; the permissions add up (matrix in `RolePermissions`). Sensitive personal data (e.g. date of birth, ID card) is visible to administrators, property managers and clerks only. Details: in-app help, chapter "Users and roles".

## Continuous integration
`.github/workflows/ci.yml` runs on every push to `main`, on pull requests and every Monday morning, in jobs per step and test kind (ADR-026):

```
Backend · compile ──┬─ Backend · unit tests
                    ├─ Backend · integration tests (Testcontainers)
                    └─ Backend · OpenAPI and changelog checks
Frontend · lint, unit tests and build
Licenses · check
Docker · images ──→ E2E · shard 1/3 │ 2/3 │ 3/3 ──→ E2E · access log check
                └─→ E2E · browsers (Firefox, WebKit, phones; weekly and main only)
Test report (after all test jobs, also when they fail)
CI · result (the one required check) ──→ CI · weekly report (weekly run only)
```

Pull requests run only the jobs of the areas they change (`.github/scripts/changed-areas.sh`, requirement 106). To
save minutes (requirement 129) they run E2E in Chromium only; Firefox, WebKit and the phone profiles, SonarQube and –
unless `mobile/ios/` changed – the iOS build (macOS, ten times the minutes) run weekly and after each merge to
`main`. Docker layers (`type=gha`) and the Playwright browsers are cached. A red weekly run opens or updates the
issue "Weekly CI failed"; the next green weekly run closes it.

The check **Test report** shows the totals per test kind and every failed test with its message (also as a comment on
pull requests); HTML reports and Playwright traces of failed jobs are uploaded as artifacts. Locally the same tests run
with `./gradlew test` (unit), `./gradlew integrationTest` (integration; `./gradlew build` runs both),
`npm run test:report` (Vitest with JUnit XML in `frontend/reports/`) and `npm run e2e:stack -- --shard=1/3`.

`.github/workflows/docs.yml` checks that pull requests with user-visible changes update the help (otherwise label `no-docs`).

Actions are pinned to commit SHAs (version in a comment).

## Repository layout
```
backend/    Spring Boot application (packages by domain module)
frontend/   Angular application, in-app help and end-to-end tests
desktop/    Desktop app (Electron)
mobile/     Apps for Android and iOS (Capacitor)
infra/      Docker Compose, images and the self-hosting package
packaging/  Package definitions (Homebrew)
docs/       Vision, roadmap, domain model, ADRs, requirements, developer documentation
.github/    Workflows (GitHub Actions), issue and pull request templates
```

## Documentation
| File | Content |
|---|---|
| `CONTRIBUTING.md` | How to contribute: issues, pull requests, the contributor license agreement |
| `AGENTS.md` | Conventions and commands; also the instructions for AI coding assistants (`CLAUDE.md` imports it) |
| `frontend/public/help-content/` | User documentation (in-app help, German and English) |
| `docs/vision.md` | Target groups, problems, scope, open questions |
| `docs/roadmap.md` | Phases and feature order |
| `docs/domain-model.md` | Domain entities and relationships |
| `docs/glossary.md` | German property management terms, their English names and their names in the code |
| `docs/requirements/` | One document per feature with acceptance criteria |
| `docs/decisions.md` | Architecture decisions (ADRs) |
| `docs/developer/` | Developer documentation: architecture, request flow, generated database diagrams, API guide, `.http` examples |

## License

OpenTenancy is free software: Copyright © 2026 Fabian Berner, licensed under the GNU Affero General Public License,
version 3 (AGPL-3.0-only, see [LICENSE](LICENSE)). If you run a modified version for others over a network, you must
offer them its source code (section 13). The third-party components
and their licenses are listed in [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md) and on the page **Licenses** of the
help. `./gradlew checkLicenses` (part of `check`) and `npm run licenses:check` fail for forbidden or unknown licenses
(allowed licenses and exceptions: [backend/config/licenses/README.md](backend/config/licenses/README.md)). After a
dependency change, regenerate the notices: `(cd backend && ./gradlew generateLicenseReport) && (cd frontend && npm run
licenses:notices)`.

## Contributing

Contributions are welcome – read [CONTRIBUTING.md](CONTRIBUTING.md) first. In short:
- one branch per feature (`feature/<short-name>`), small commits, a pull request against `main`;
- each feature is a vertical slice: migration, API, UI, tests, and the help in both languages;
- code language is English; conventions and commands are in [AGENTS.md](AGENTS.md);
- the first pull request asks you to sign the contributor license agreement ([CLA.md](CLA.md)).

Much of OpenTenancy was written with the help of an AI coding assistant (Claude Code); every change is reviewed and
tested like any other.

Please follow the [code of conduct](CODE_OF_CONDUCT.md). Report security issues privately as described in
[SECURITY.md](SECURITY.md), not in public issues.

## Support

OpenTenancy is a hobby project and comes without warranty (see sections 15 and 16 of the [license](LICENSE)).

- **Help:** the in-app help describes every function in German and English.
- **Questions and bugs:** open an issue on GitHub; they are answered as time allows.
- **Individual help or custom changes** (installation, data migration, new features): ask by email at
  opentenancy@outlook.de – possible on request as far as time permits.
