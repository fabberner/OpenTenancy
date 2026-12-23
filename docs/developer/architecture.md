# Architecture

The application is a modular monolith: one Spring Boot application, one Angular application, one PostgreSQL
database. Modules are Java packages under `org.opentenancy`, organized by domain, not by technical layer.

## Modules

Arrows mean "uses classes of" (Java imports, as of Phase 13). `shared` (used by every module) and `jurisdiction` (legal
rules per country, used by most) are left out for readability.

```mermaid
flowchart LR
  organization --> communication & templates
  contacts --> organization & documents
  property --> organization & documents
  documents --> organization
  communication --> documents & templates
  tenancy --> property & contacts & documents & communication & templates & organization
  accounting --> tenancy & property & documents & communication & templates
  condominium --> accounting & property & documents & communication & templates
  finance
  reports --> accounting & finance & organization
  tickets --> accounting & tenancy & property & documents & communication & finance & organization
  processes --> tenancy & tickets & communication & organization
  sales --> property & condominium & processes & communication & organization
  dashboard --> accounting & tenancy & tickets & organization
  portal --> tenancy & accounting & condominium & property & contacts & documents & tickets & reports & communication
  audit
```

| Module | Content |
| --- | --- |
| `organization` | organizations, users, roles and permissions (`RolePermissions`), invitations, settings |
| `contacts` | persons and companies, addresses, bank accounts, import and export |
| `property` | properties, buildings, units, ownerships, components, meters and readings |
| `tenancy` | leases, rent terms and increases, occupants, permissions, contracts, handover protocols, subsidies |
| `accounting` | charges, payments and bank import, bills, dunning, deposits, cost types, utility and owner statements, DATEV |
| `finance` | loans, depreciation, the tax overview |
| `condominium` | WEG: communities, budgets, reserves, statements, meetings, resolutions |
| `documents` | the document archive (S3) |
| `templates` | document templates, letter layout and images (ADR-027) |
| `communication` | letters, letter templates, the email outbox |
| `tickets` | damage reports, requests, tasks |
| `processes` | process templates and running processes (ADR-030) |
| `sales` | sales of units |
| `reports`, `dashboard` | reports, exports and the overview |
| `search` | the global search over the tables of several modules (read-only, ADR-046) |
| `portal` | the tenant and owner portal (ADR-019) |
| `audit` | the audit log (ADR-017) |
| `jurisdiction` | legal rules per country (ADR-033) |
| `shared` | infrastructure without domain logic: tenant context, security, API conventions, bulk runs, PDF, templates, validation |

Rules:

- A module exposes what other modules need as **public** classes (often a `…Query` or a service); everything else is
  package-private. Example: `tenancy.PrepaymentAdjustment` is public because `accounting` applies new prepayments.
- Modules talk through method calls or Spring events (`ApplicationEventPublisher`), e.g. `LeaseChanged` regenerates
  charges, `ProcessSignal` advances processes.
- `shared` contains no domain logic; new cross-cutting code goes there only if no module owns it.

## Shared infrastructure

| Area | Classes | ADR |
| --- | --- | --- |
| Tenant context | `shared.tenant.TenantContext`, `TenantContextFilter`, `TenantAwareDataSource` | ADR-002 |
| Security | `shared.security.SecurityConfig`, `Permissions`, `Permission`; `organization.UserAuthenticationConverter` | ADR-003, ADR-016 |
| API conventions | `shared.api.PageQuery`, `PageResponse`, `SortOptions`, `ProblemCodes`, `ConcurrentModificationException` | ADR-013 |
| Jobs | Spring `@Scheduled` with ShedLock, each job binds the tenant with `TenantContext.callWithTenant`; nightly jobs implement `NightlyJob` and are run, made up for and retried by `NightlyJobs` | ADR-007, ADR-064 |
| Bulk runs | `shared.bulk.BulkRunService`, `BulkRunner`, `BulkAction` | ADR-018 |
| Documents | `shared.pdf.PdfRenderer` (OpenHTMLtoPDF), `shared.template.SafeTemplateEngine`, `TemplateChecker` | ADR-027 |
| Audit | database triggers `set_audit_fields` and `audit_log_row` | ADR-013, ADR-017 |

## Conventions with examples

### Database changes

Only through Liquibase changesets in `backend/src/main/resources/db/changelog/changes/NNNN-<topic>.xml`, one changeset
per file, listed in `db.changelog-master.xml` (`ChangelogCompletenessTest`). Liquibase runs as the owner role
`ot_owner` (no superuser, `BYPASSRLS`; ADR-061), created with the schema by `infra/postgres/owner-role.sql`; work that
needs a superuser belongs into the init scripts, not into a changeset. A local database volume from before
requirement 188 is switched once with
`docker compose -f infra/docker-compose.yml exec -T db psql -U ot -d opentenancy -v owner_password=ot_owner_dev_only -f /ot/owner-role.sql`
(after `up -d`, which mounts the script) or recreated with `down -v`. A tenant table gets `tenant_id` with the
default `current_tenant_id()`, row-level security with the policy `tenant_isolation`
(`RowLevelSecurityCoverageTest`) and the audit fields with their trigger:

```sql
CREATE TABLE statement_position (
    id          bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tenant_id   bigint       NOT NULL DEFAULT current_tenant_id() REFERENCES organization (id),
    name_de     varchar(200) NOT NULL,
    created_at  timestamptz  NOT NULL,
    created_by  bigint       REFERENCES app_user (id),
    updated_at  timestamptz  NOT NULL,
    updated_by  bigint       REFERENCES app_user (id),
    version     integer      NOT NULL DEFAULT 0
);
CREATE TRIGGER audit_fields BEFORE INSERT OR UPDATE ON statement_position
    FOR EACH ROW EXECUTE FUNCTION set_audit_fields();
CREATE TRIGGER audit_log AFTER INSERT OR UPDATE OR DELETE ON statement_position
    FOR EACH ROW EXECUTE FUNCTION audit_log_row();
ALTER TABLE statement_position ENABLE ROW LEVEL SECURITY;
ALTER TABLE statement_position FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation ON statement_position
    USING (tenant_id = current_tenant_id()) WITH CHECK (tenant_id = current_tenant_id());
```

The [database diagrams](database/README.md) are generated from the migrated schema.

### Repositories with jOOQ

Repositories use the generated classes (`org.opentenancy.jooq.Tables`), never set the audit fields and check the
version on updates:

```java
boolean update(long id, int expectedVersion, String name) {
    return dsl.update(COST_TYPE)
            .set(COST_TYPE.NAME, name)
            .where(COST_TYPE.ID.eq(id), COST_TYPE.VERSION.eq(expectedVersion))
            .execute() == 1;
}
```

The service turns `false` into `ConcurrentModificationException`, which the API answers with 409. No `WHERE tenant_id`
is needed: row-level security filters every query.

### Controllers, permissions and problem codes

```java
@PutMapping("/cost-types/{id}")
@PreAuthorize(Permissions.MASTER_DATA_WRITE)               // permissions, never roles (ADR-016)
@Operation(operationId = "updateCostType", summary = "…")   // operationId names the generated client function
CostTypeResponse update(@PathVariable long id, @Valid @RequestBody CostTypeRequest request) { … }
```

Validation errors are problem details with field errors; domain conflicts throw
`new ConflictException(ProblemCodes.PROPERTY_ARCHIVED, "…")`. Records that hold personal data override `toString()`
(redacted); no personal data in logs or error responses.

### Frontend

- Pages and dialogs are standalone components with `ChangeDetectionStrategy.OnPush`, signals and `resource()`.
- The API is called through the generated functions: `this.api.invoke(updateCostType, { id, body })`.
- Lists use `PagedList`, forms `SaveFeedback` and `validationMessage`; actions are shown by the permission flags of
  `CurrentUserService` (e.g. `canEditMasterData()`).
- Every text is a Transloco key in `public/i18n/de.json` and `en.json`; no external fonts or CDNs.

### Help and "What's new"

Every user-visible change updates `frontend/public/help-content/{de,en}/<chapter>.md`, its screenshots
(`npm run help:screenshots`) in the same pull request (ADR-022), "What's new" only with a release (decision 579); main pages link their chapter with
`<ot-help-link chapter="…" anchor="…" />`.
