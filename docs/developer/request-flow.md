# Request flow

How one request travels from the browser to the database and back (ADR-002, ADR-003, ADR-016, ADR-017, ADR-019).

## Staff request

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant SPA as Angular app
    participant KC as Keycloak (OIDC)
    participant API as Spring Security<br/>(resource server)
    participant Conv as UserAuthenticationConverter
    participant TF as TenantContextFilter
    participant C as Controller<br/>(@PreAuthorize)
    participant S as Service / Repository (jOOQ)
    participant DS as TenantAwareDataSource
    participant DB as PostgreSQL

    User->>SPA: opens the app
    SPA->>KC: authorization code flow with PKCE (client ot-frontend)
    KC-->>SPA: access token (audience ot-api)
    SPA->>API: GET /api/v1/properties<br/>Authorization: Bearer <token>
    API->>API: validate signature, issuer, audience, expiry
    API->>Conv: convert(jwt)
    Conv->>DB: app_user by subject (organization, status)<br/>and its active roles
    Conv-->>API: TenantAuthentication(tenantId, userId,<br/>authorities = permissions of the roles)
    API->>TF: filter chain
    TF->>TF: TenantContext.callAsUser(tenantId, userId, rest)
    TF->>C: request in the bound context
    C->>C: @PreAuthorize(Permissions.…) checks the permission
    C->>S: call
    S->>DS: getConnection()
    DS->>DB: set_config('app.tenant_id', …),<br/>set_config('app.user_id', …)
    S->>DB: SELECT … FROM property
    DB->>DB: RLS policy tenant_isolation:<br/>tenant_id = current_tenant_id()
    DB-->>S: rows of this organization only
    S-->>C: result
    C-->>SPA: 200 JSON
```

Notes:

- **Identity vs. authorization:** Keycloak only proves who the user is. Organization and roles are read from
  `app_user` and `user_role` on every request, so a deactivation takes effect immediately. Unknown or deactivated users
  get no permissions and the API answers 403.
- **Permissions, not roles:** the authorities are the permissions of the roles (`RolePermissions`); controllers check
  them with `@PreAuthorize(Permissions.X)`.
- **Tenant binding:** `TenantContext` uses Java scoped values. `TenantAwareDataSource` writes the tenant and user into
  the session settings on every connection checkout, so a pooled connection never carries another request's tenant.
- **Row-level security:** every tenant table has `ENABLE` and `FORCE ROW LEVEL SECURITY` with the policy
  `tenant_isolation`; the application role cannot bypass it. A missing `WHERE` cannot leak data of another organization.

## Writing and auditing

```mermaid
sequenceDiagram
    autonumber
    participant S as Repository
    participant DB as PostgreSQL
    participant AF as trigger set_audit_fields
    participant AL as trigger audit_log_row

    S->>DB: UPDATE cost_type SET name = … WHERE id = … AND version = 3
    DB->>AF: BEFORE UPDATE
    AF->>AF: updated_at = now(), updated_by = current_app_user_id(),<br/>version = version + 1
    DB->>AL: AFTER UPDATE
    AL->>DB: INSERT INTO audit_entry (table, record, user,<br/>changed columns, masked per audit_column_rule)
    DB-->>S: 1 row updated (0 rows: version changed → 409)
```

Repositories never set `created_*`, `updated_*` or `version`. Sensitive columns (IBAN, ID numbers) are masked in the
audit log by `audit_column_rule`.

## Portal request

Tenants and owners have portal accounts, separate from staff users (ADR-019).

```mermaid
sequenceDiagram
    autonumber
    actor Tenant
    participant SPA as Angular app (portal)
    participant KC as Keycloak
    participant API as Spring Security
    participant Conv as UserAuthenticationConverter
    participant PL as PortalLogins
    participant TF as TenantContextFilter
    participant PC as Portal controller
    participant PS as PortalScope
    participant DB as PostgreSQL

    Tenant->>SPA: logs in (same realm)
    SPA->>API: GET /api/v1/portal/me (Bearer token)
    API->>Conv: convert(jwt)
    Conv->>Conv: no staff user with this subject
    Conv->>PL: portal account by subject
    PL-->>Conv: TenantAuthentication(tenantId, portalAccountId)
    API->>TF: filter chain
    TF->>TF: TenantContext.callAsPortalAccount(tenantId, accountId, rest)
    TF->>PC: request
    PC->>PS: scope of the account: the leases where the contact is a tenant,<br/>the ownerships of the contact
    PS->>DB: queries (row-level security still applies)
    PC->>PC: requireLease / requireCommunity …<br/>anything outside the scope → 404
    PC-->>SPA: 200 JSON
```

`PortalIsolationIntegrationTest` lists every portal endpoint and checks that another organization's or another
tenant's data answers 404.
