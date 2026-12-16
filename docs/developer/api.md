# API

The REST API lives under `/api/v1` (ADR-013). It serves the Angular application and can be used by integrations.

## Specification and Swagger UI

- The OpenAPI 3 specification is generated from the controllers by `OpenApiSpecificationTest` into
  [`backend/openapi.yaml`](../../backend/openapi.yaml) and checked in; CI fails if it is out of date.
- Locally, in the profile `dev` (`./gradlew bootRun`), the backend serves it at
  <http://localhost:8080/v3/api-docs.yaml> and the Swagger UI at <http://localhost:8080/swagger-ui.html>; installations,
  the desktop app and the Docker stack do not serve it.
- Every operation has an explicit `operationId` and a `@Tag`; the `operationId` becomes the name of the generated
  frontend function.
- **Postman:** import `backend/openapi.yaml` ("Import" › file); there is no separate collection (decision 247).

## Authentication

Every request needs an OIDC access token of the realm `opentenancy` with the audience `ot-api`:

```http
GET /api/v1/properties
Authorization: Bearer eyJhbGciOi…
```

- The browser gets it through the authorization code flow with PKCE (client `ot-frontend`).
- For the [HTTP examples](http/) the dev realm has the client `ot-dev-cli` with direct access grants (password of the
  demo users); it never exists outside the dev realm (`DevRealmClientTest`).
- Organization and permissions come from the database, not from the token ([request flow](request-flow.md)).

```bash
curl -s -d grant_type=password -d client_id=ot-dev-cli -d username=admin.a -d password=password \
  http://localhost:8180/realms/opentenancy/protocol/openid-connect/token | jq -r .access_token
```

## Lists: paging, sorting, search

List endpoints take `PageQuery` and return `PageResponse`:

| Parameter | Meaning |
| --- | --- |
| `page` | 0-based page, default 0 |
| `size` | 1–100, default 20 |
| `sort` | `field` or `field,desc`; the allowed fields are listed per endpoint (`SortOptions`), others give 400 `INVALID_SORT` |
| `q` | search text (for example name, reference) |
| further | filters of the endpoint, e.g. `propertyId`, `status`, `year` |

```json
{ "items": [ … ], "page": 0, "size": 20, "totalItems": 57 }
```

Exports (`…/export?format=xlsx|csv`) take the same filters.

## Errors: problem details

Errors are [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) problem details with a machine-readable `code` from
`ProblemCodes`:

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "code": "VALIDATION_FAILED",
  "errors": [{ "field": "name", "code": "NotBlank" }]
}
```

- **400 `VALIDATION_FAILED`:** `errors` lists the fields with the Bean Validation constraint or a domain code (e.g.
  `MixedPartSum`); the frontend maps them to texts in `validation-messages.ts`.
- **409:** a domain conflict, e.g. `PROPERTY_ARCHIVED`, `STATEMENT_RUN_FINAL`, or `CONCURRENT_MODIFICATION` (below).
- **403:** the user lacks the permission; **404:** not found or not visible (other organization, portal scope).
- Error responses never contain personal data.

## Version conflicts

Every record has a `version`. Updates and deletes send the version that was read (`"version": 3` in the body, or
`?version=3` on DELETE). If someone else changed the record meanwhile, the answer is 409 `CONCURRENT_MODIFICATION`;
read the record again and repeat the change.

## Permissions

Changing endpoints require a permission, checked with `@PreAuthorize(Permissions.X)`; reading is open to every role
except where noted (personal details need `PERSONAL_DATA_READ`, finances `FINANCE_READ`). The roles and their
permissions are the matrix in `organization.RolePermissions` (ADR-016); the help chapter "Users and roles" shows it as
a table. In `openapi.yaml` the permission is visible in the controller code, not in the specification.

## The frontend client

`npm run generate:api` (run by start, build and tests) generates `frontend/src/app/api` from `backend/openapi.yaml`
with ng-openapi-gen (ADR-012); the folder is not checked in. Calls look like:

```ts
const page = await this.api.invoke(listProperties, { page: 0, size: 20, sort: 'name' });
await this.api.invoke(updateCostType, { id, body: { ...request, version } });
```

After a change of a controller: run the backend integration test `OpenApiSpecificationTest` (or `./gradlew build`),
commit `backend/openapi.yaml`, then `npm run generate:api`.

## Portal API

`/api/v1/portal/**` serves tenants and owners with portal accounts (ADR-019). The scope is the account's leases and
ownerships; everything else answers 404 (`PortalIsolationIntegrationTest`). The HTTP examples use staff users only.
