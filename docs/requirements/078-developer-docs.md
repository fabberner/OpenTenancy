# Feature: Developer documentation

- **Phase:** 13 – Statements, users and developer documentation, item 5
- **Status:** Approved (2026-11-28); done

## Goal
A developer new to the project understands the architecture, the modules, the data model and the API from `docs/developer/` within a day, and can call the API from their editor. The diagrams of the database are generated from the real schema, so they are never out of date (decision 247).

## Users and roles
- **Readers:** developers and integrators, the maintainer, and later the operators of a SaaS installation.
- **Changes:** with the code, in pull requests.

## Content
`docs/developer/` (English, Markdown with Mermaid):
1. **`README.md` – start here:**
   - the stack (ADR-001);
   - running everything locally;
   - the repository layout;
   - where to find what: requirements, decisions, help.
2. **`architecture.md`:**
   - modules and their dependencies (Mermaid `flowchart`, the module rules of `domain-model.md`);
   - shared infrastructure;
   - the conventions of CLAUDE.md explained with code examples: repositories with jOOQ, version checks, problem codes, permissions, Transloco, help.
3. **`request-flow.md`:** one request from the browser to the database, as a sequence diagram:
   - OIDC login with Keycloak;
   - token to the backend;
   - `UserAuthenticationConverter`;
   - tenant binding and RLS (`app.tenant_id`);
   - permission check;
   - the audit trigger.

   The same for a portal request (ADR-019).
4. **`database/` – generated:**
   - one file per module (`property.md`, `tenancy.md`, `accounting.md` …) with a Mermaid `erDiagram` of its tables (columns with types, primary and foreign keys);
   - links to other modules' tables;
   - a table list with the changeset that created each table.
5. **`flows.md` – sequence diagrams:**
   - charge generation;
   - bank import and matching;
   - utility statement run (calculate, check, finalize, send);
   - bulk runs (ADR-018);
   - email outbox (ADR-014);
   - document generation from templates (ADR-027);
   - process steps (ADR-030).
6. **`api.md`:**
   - the OpenAPI specification and Swagger UI (`/swagger-ui.html` locally);
   - authentication for API calls;
   - paging, sorting, filters (ADR-013);
   - problem details and codes;
   - version conflicts;
   - permissions per endpoint;
   - the generated frontend client.
7. **`http/` – `.http` files** (IntelliJ HTTP Client and VS Code REST Client format), one per module:
   - examples for the main endpoints (list, read, create, update, delete);
   - an `auth.http` that fetches a token from the dev realm;
   - environment files `http-client.env.json` for local (`:8080`) and the Docker stack (`:8000`).

## Rules
- **Generated diagrams:**
  - A test `DatabaseDiagramTest`, in the same style as `OpenApiSpecificationTest`, migrates a Testcontainers database, reads `information_schema` and writes `docs/developer/database/*.md`.
  - Tables are assigned to modules by a mapping in the test, and an unmapped table fails the test.
  - CI checks that the checked-in files are up to date, the same check as for `openapi.yaml`.
- **Token for `.http` files:** a new Keycloak client `pm-dev-cli` only in the dev realm (`infra/keycloak`), with direct access grants and the demo users. It never appears in the self-hosting realm (requirement 081), and a test checks that.
- **Examples use demo data IDs** from the dev seed, and a smoke test runs the GET requests of all `.http` files against `bootTestRun`, to detect broken examples.
- **No Postman collection:** the OpenAPI file can be imported into Postman, and `api.md` explains how.

## Edge cases and error cases
- **Tables of `shared`** (shedlock, audit, outbox): their own file `infrastructure.md`.
- **Very large modules** (accounting with about 30 tables): split into two diagrams by topic (statements, payments) through the mapping.

## Data
Only the dev realm client `pm-dev-cli`.

## Implementation plan
- **Backend tests:**
  - `DatabaseDiagramTest` with the module mapping;
  - a smoke test for the `.http` GET examples (parses the files and calls the endpoints with a token);
  - a realm test (no `pm-dev-cli` outside the dev realm, once the self-hosting realm exists).
- **Docs:** the files above. Links from the root `README.md` and CLAUDE.md ("Developer docs: `docs/developer/`").
- **CI:** the generated docs are part of the existing "OpenAPI and changelog checks" job.

## Acceptance criteria
- [ ] Given a new changeset with a table, when the test runs, then the diagram of its module contains the table, and an unmapped table fails with its name.
- [ ] Given the checked-in docs are outdated, then the check fails.
- [ ] Given IntelliJ or VS Code, when `auth.http` and a request of `property.http` are run against the local backend, then they return data.
- [ ] `request-flow.md` shows the login, tenant and RLS path as a sequence diagram.

## User documentation
None in the application help (label `no-docs`); the content is developer documentation.

## Not included
- Postman, generated class diagrams of Java code, published documentation websites.

## Implementation notes
- **Docs:** `docs/developer/` with `README.md` (start here, stack, running locally, layout), `architecture.md` (module graph from the Java imports, shared infrastructure, conventions with code), `request-flow.md` (staff request, writing and auditing, portal request as sequence diagrams), `flows.md` (charges, bank import, statement run, bulk runs, email outbox, documents, processes), `api.md`, `database/` (generated) and `http/`.
- **Generated diagrams:** `DatabaseDiagramTest` (integration test, package `shared`) reads `pg_class`, `information_schema.columns` and `pg_constraint` of the migrated database and writes one file per module plus an index; each file lists the changeset that created its tables (parsed from the changelogs). The mapping of tables to diagrams is in the test; an unmapped or no longer existing table fails with its name. Accounting is split into "charges, payments, bills" and "statements". `tenant_id`, the audit fields and their references to `organization` and `app_user` are left out of the diagrams.
- **CI:** the job "OpenAPI and changelog checks" runs `DatabaseDiagramTest` and fails if `docs/developer/database` changed.
- **HTTP examples:** `docs/developer/http/*.http` with `http-client.env.json` (environments `local` :8080 and `docker` :8000); `auth.http` gets a token of the dev realm client `pm-dev-cli` (public, direct access grants only). IntelliJ stores the token for all files; VS Code users copy it into their environment (explained in the file).
- **Tests:** `HttpExamplesTest` (every GET example matches a path of `openapi.yaml` and answers 200 or 404 for an administrator of a new organization), `DevRealmClientTest` (the client exists in the dev realm only). Checked by hand: `auth.http` and `GET /api/v1/properties/3` against the Docker stack.
- **Deviations:**
  - The smoke test runs inside the integration tests (MockMvc, test tokens, empty organization) instead of against `bootTestRun`; demo IDs therefore answer 404 there, which the test accepts, while unknown paths fail through the OpenAPI check.
  - The realm test checks every JSON file under `infra/` except the dev realm; the self-hosting realm of requirement 081 will be covered automatically.
  - After the realm change the local Keycloak container must be recreated (`docker compose -f infra/docker-compose.yml up -d --force-recreate keycloak`), noted in `docs/developer/README.md`.
