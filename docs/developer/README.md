# Developer documentation

Start here if you are new to the project. After a day with these pages you should know the architecture, the
modules, the data model and the API, and be able to call the API from your editor (requirement 078, decision 247).

| Page | Content |
| --- | --- |
| [Architecture](architecture.md) | Modules and their dependencies, shared infrastructure, the conventions with code examples |
| [Request flow](request-flow.md) | One request from the browser to the database: login, token, tenant, row-level security, permissions, audit |
| [Flows](flows.md) | Sequence diagrams of charge generation, bank import, statement runs, bulk runs, email outbox, documents, processes |
| [API](api.md) | OpenAPI, authentication, paging and filters, problem details, version conflicts, permissions, the frontend client |
| [Database](database/README.md) | Generated entity-relationship diagrams per module |
| [HTTP examples](http/) | `.http` files for IntelliJ and VS Code with a token of the dev realm |
| [GitHub Actions](github-actions.md) | Workflows, their triggers and the job graphs of CI and release as diagrams |
| [CI locally](ci.md) | The GitHub Actions jobs on your machine with `act` (`scripts/ci-local.sh`) |

## The stack

ADR-001 in [decisions](../decisions.md):

- **Backend:** Java 25, Spring Boot 4, jOOQ (classes generated at build time, ADR-010), Liquibase (XML changelogs,
  ADR-021), PostgreSQL with row-level security (ADR-002).
- **Frontend:** Angular 22 (standalone, zoneless, signals), TypeScript strict, Angular Material, Transloco (ADR-011); the
  API client is generated from `backend/openapi.yaml` (ADR-012).
- **Identity:** Keycloak (OIDC); the backend is an OAuth2 resource server; organization and roles come from the
  database (ADR-003, ADR-016). Tenants and owners log in to the portal with their own accounts (ADR-019).
- **Storage and mail:** documents in S3 (SeaweedFS locally, ADR-004); emails through an outbox (Mailpit locally,
  ADR-014).
- **Tests:** JUnit 5 with Testcontainers (unit tests in `test`, tests with the application context in
  `integrationTest`, ADR-026), Vitest and Playwright.

## Running everything locally

```bash
# PostgreSQL, Keycloak (:8180), SeaweedFS (:8333), Mailpit (:8025), GreenMail (IMAP :3143, SMTP :3025)
docker compose -f infra/docker-compose.yml up -d

# Backend with demo data (profile dev) on :8080, or with its own test database
cd backend && ./gradlew bootRun          # or: ./gradlew bootTestRun
# Frontend on :4200, proxies /api to :8080
cd frontend && npm start

# Or everything as Docker images on :8000 (ADR-009)
(cd backend && ./gradlew bootJar) && docker compose -f infra/docker-compose.yml --profile app up -d --build --wait
```

Demo logins (password `password`): `admin.a`, `manager.a`, `clerk.a`, `accountant.a`, `reader.a` (organization A),
`admin.b` (organization B), `tenant.a` and `owner.a` (portal), `stranger` (no organization). Swagger UI runs at
<http://localhost:8080/swagger-ui.html>.

A new login (registration) has to confirm its email address; the email arrives in Mailpit (<http://localhost:8025>).

The Keycloak realm is imported when the container is created. After a change of
`infra/keycloak/realm-opentenancy.json` (for example the client `ot-dev-cli` of the HTTP examples), recreate
it: `docker compose -f infra/docker-compose.yml up -d --force-recreate keycloak`. The same applies when the login
page lacks the OpenTenancy look (the Keycloak log says "Failed to find LOGIN theme opentenancy"): Keycloak reads
its themes (`infra/self-hosting/keycloak-themes`) and imports the realm with its `loginTheme` only when the container
starts, so a container older than the theme keeps the Keycloak default until it is recreated.

**SonarQube (requirement 107):** `scripts/sonar-local.sh` starts SonarQube Community Build on
<http://localhost:9000>, builds with coverage (backend JaCoCo, `npm run test:coverage` in frontend and desktop), scans
the whole repository (`sonar-project.properties`) and writes the open findings to
[`sonar-baseline.md`](sonar-baseline.md). `SKIP_BUILD=1` scans what was built before, `--down` removes the server.
Reliability and security findings are fixed or accepted with a reason in `sonar-project.properties` (or `NOSONAR`
with a reason in the code); maintainability findings are fixed when the code is touched. After the publication,
SonarQube Cloud analyses every pull request in CI ("Quality · SonarQube").

## Backup status page in the development stack

Development installations have no backup, so the page "Backup" (`/settings/backup`, administrators) says "No backup in the
development environment". To see the page with a
healthy sample status (requirement 083, requirement 223), write the sample `infra/backup-status/sample.json` with its
times moved to now:

```bash
node infra/backup-status/write-sample.mjs          # writes frontend/e2e/runtime/backup-status.json
```

The backend of the Docker stack (`--profile app`) reads that file already. For `./gradlew bootRun` start with
`APP_BACKUP_STATUS_FILE=../frontend/e2e/runtime/backup-status.json` (and `APP_BACKUP_CRON=-`, so the monitor creates no
tasks). The status turns red after 30 minutes ("The backup service does not report"); run the script again. The E2E
tests overwrite the same file.

## Repository layout

```
backend/    Spring Boot application, packages by domain module (org.opentenancy.<module>)
  src/main/resources/db/changelog   Liquibase changesets (NNNN-<topic>.xml, listed in the master changelog)
  src/main/resources/templates      shipped document and email templates (Thymeleaf, ADR-027)
  openapi.yaml                      the generated API specification (checked in)
frontend/   Angular application
  src/app/pages/<area>              pages, dialogs and their specs
  src/app/api                       generated API client (not checked in)
  public/i18n                       translations (de, en)
  public/help-content               user help (Markdown, ADR-022)
  e2e, help-screenshots             Playwright tests and the help screenshot tool
desktop/    desktop app (Electron, ADR-040): main process in src, start page in static, tests in test and e2e
docs/       vision, roadmap, domain model, decisions (ADRs), requirements, investigations, this documentation
infra/      Docker Compose, Keycloak realm, deployment files
```

## Where to find what

- **What and why:** [vision](../vision.md), [roadmap](../roadmap.md), the requirements in
  [`docs/requirements/`](../requirements/) (one file per feature, with implementation notes at the end).
- **Domain rules and decisions:** [domain model](../domain-model.md) (numbered decisions), [ADRs](../decisions.md).
- **Conventions for contributors:** [`AGENTS.md`](../../AGENTS.md) and [architecture](architecture.md).
- **User help:** `frontend/public/help-content/{de,en}/` – every visible change updates it in the same pull request.
