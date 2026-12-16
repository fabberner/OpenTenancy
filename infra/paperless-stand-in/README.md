# Paperless-ngx stand-in

A small stand-in for [Paperless-ngx](https://docs.paperless-ngx.com/) 3.x (requirement 163, ADR-050) for development,
demo data, end-to-end tests and help screenshots. It implements only the REST endpoints OpenTenancy uses, keeps
everything in memory and serves five sample documents that match the demo data of organization A (an invoice of
"Hausmeisterservice Schmidt GmbH" for Wohnanlage Lindenhof, a tenant letter, a property tax notice, an invoice with a
correspondent name that differs from the vendor contact, and an invoice in USD).

- Started by `infra/docker-compose.yml` as service `paperless-stand-in` on port 8010.
- API token: `demo-paperless-token` (the demo connection of organization A uses it).
- Uploads (`post_document`, requirement 169) are consumed at once; the task (`/api/tasks/`) is SUCCESS, or FAILURE
  for a file the stand-in has already (duplicate). `PATCH /api/documents/{id}/` sets custom fields.
- `POST /__reset` restores the sample documents and tags (the end-to-end tests call it before the Paperless suites).
- Run without Docker: `node infra/paperless-stand-in/server.mjs`.

For manual tests against a real Paperless-ngx start the Compose profile `paperless`
(`docker compose -f infra/docker-compose.yml --profile paperless up -d`, web UI on http://localhost:8011, user
`admin` / `admin`), create an API token under "My Profile" and connect it in the organization settings.
