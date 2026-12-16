# Feature: Paperless-ngx connection

- **Phase:** 28 – Paperless-ngx: document inbox, item 1
- **Status:** Done (2026-12-04, phase 28), approved 2026-12-04 (decisions 420–423, 431)

## Goal
An organization that runs Paperless-ngx connects it once; OpenTenancy can then read the documents marked for it. Organizations without Paperless see nothing of it.

## Users and roles
- Administrators (`ORGANIZATION_ADMIN`) connect, change, check and remove the connection.
- Everybody else only sees whether a connection exists (through `GET /me`), which decides whether the inbox (requirement 164) is shown.

## Flow (main scenario)
1. Settings › Organization › new section "Paperless-ngx" (only for administrators): text "Optional: connect your Paperless-ngx …", button "Connect".
2. Dialog: address (e.g. `https://paperless.example.org`), API token (from Paperless › profile › "API Auth Token"), inbox tag (default `opentenancy`), filed tag (default `opentenancy-übernommen`), ignored tag (default `opentenancy-ignoriert`); custom field names for phase 29 (default "Rechnungsnummer", "Betrag").
3. "Check connection" calls Paperless with the token: the response must carry `X-Api-Version` ≥ 9 (Paperless-ngx 3.x); the result shows the Paperless version and how many documents carry the inbox tag; missing tags are named ("Tag `opentenancy-übernommen` will be created on the first filing").
4. Saving stores the connection; the token is encrypted (decision 422). The section shows address, version, last check and last fetch, with "Change", "Check" and "Remove".
5. Removing deletes the connection (the remembered assignments of requirement 164 stay, the Paperless IDs of filed documents stay as history).

## Edge cases and error cases
- **No `APP_SECRET_KEY`:** saving is refused as for mailboxes (`PAPERLESS_NO_KEY`).
- **Wrong token (401/403):** `PAPERLESS_AUTHENTICATION`; **not reachable / TLS error / timeout (10 s):** `PAPERLESS_CONNECTION`; **not Paperless or API < 9:** `PAPERLESS_VERSION`. Messages name the class of error, never the response body.
- **Address:** only `http` and `https`; redirects are not followed; the path may contain a prefix (`/paperless`). Trailing slashes are removed.
- **Token changed later:** the dialog shows the token field empty ("unchanged unless entered").
- **Paperless down later:** the inbox shows "Paperless not reachable" with the time of the last successful fetch; the rest of the application is unaffected.

## Data
`paperless_connection` (tenant-scoped, one row per organization): `base_url`, `token_secret` (encrypted), `inbox_tag`, `filed_tag`, `ignored_tag`, `invoice_number_field`, `amount_field`, `api_version`, `server_version`, `last_check_at`, `last_check_error`, `last_fetch_at`, `last_notified_document_id`, audit fields.

## Acceptance criteria
- [ ] Given an administrator, when they connect a Paperless stand-in with a valid token, then the check shows version and number of inbox documents and the connection is saved (integration test, E2E).
- [ ] The token never appears in an API response or the log (test).
- [ ] Wrong token, unreachable host, old API version give the three problem codes (integration test with WireMock).
- [ ] Without a connection, `GET /me` reports `paperless: false` and no Paperless element appears in the UI (unit test, E2E for organization B).
- [ ] MANAGER cannot change the connection (403, test).

## User documentation
- **Help:** new chapter "Paperless-ngx" (`paperless.md`, de/en): what it is for, who may do what, connect step by step (token in Paperless, tags, custom fields), good to know (optional, security, version); "Organization settings" links to it.
- **Screenshots:** settings section and connection dialog.
- **What's new:** "Connect Paperless-ngx" (together with requirement 164 if released in one PR, otherwise its own entry).
- **Website:** feature list entry "Paperless-ngx" (both languages).

## Not included
- A connection per user; several Paperless installations per organization.
- Writing documents to Paperless (option C, not planned), search in Paperless (option F, investigation).
- Webhooks from Paperless (decision 425).

## Implementation plan
1. **ADR-050** (Paperless-ngx connection: REST client, optional per organization, stand-in for tests).
2. **Changeset** `0127-paperless-connection.xml` with RLS and audit fields.
3. **Backend module `paperless`:** `PaperlessClient` (Spring `RestClient`, `Accept: application/json; version=10`, `Authorization: Token …`, 10 s timeouts, no redirects), `PaperlessConnectionService` (encrypt with `SecretBox`, check, save, remove), `PaperlessConnectionController` (`/api/v1/paperless/connection`, `/check`), problem codes; `GET /me` gets `paperless` (connected or not).
4. **Stand-in:** `infra/paperless-stand-in/` – a dependency-free Node server implementing the endpoints used (`/api/documents/`, `/download/`, `/thumb/`, `/api/documents/bulk_edit/`, `/api/tags/`, `/api/correspondents/`, `/api/document_types/`, `/api/custom_fields/`, `/api/ui_settings/`), with sample PDFs, a reset endpoint for tests and `X-Api-Version: 10`; a Compose service `paperless-stand-in` (port 8010); the optional profile `paperless` starts a real Paperless-ngx 3.x for manual tests.
5. **Demo data:** organization A is connected to the stand-in (address from `app.demo.paperless-url`, default `http://localhost:8010`, in the Docker stack `http://paperless-stand-in:8010`); organization B is not.
6. **Frontend:** settings section and dialog, `CurrentUserService.paperless`.
7. **Tests:** integration tests against a stand-in (check, errors, version), RLS coverage, permission tests, Vitest for the dialog, E2E: admin checks the demo connection; organization B sees no Paperless.

## Implementation notes
- Whether a connection exists comes from `GET /api/v1/paperless/status` (every staff user), not from `GET /me`: the organization module does not depend on the Paperless module. The frontend keeps it in `PaperlessStatus`.
- "Not connected" is 409 `PAPERLESS_NOT_CONNECTED` (like the other states that contradict the request), not 404.
- Backend tests use `FakePaperless` (JDK `HttpServer`, test sources) instead of WireMock, as the OAuth tests of the mailboxes do; the Node stand-in serves development, demo data, E2E and screenshots.
- The demo connection is the dev changeset `0128-dev-seed-paperless.xml`; its address is the Liquibase parameter `paperlessDemoUrl` (`PAPERLESS_DEMO_URL`, default `http://localhost:8010`, the Docker stack sets the service name; `validCheckSum ANY`, since both may share a database). The token is encrypted with the development key.
- The state of the job of requirement 164 (last fetch, last notified document) does not live in `paperless_connection`: every update raises the version, and the administrator's open form would become outdated every five minutes.
- The settings section is hidden in the setup assistant (as the mailboxes).
