# Feature: Send documents to Paperless-ngx

- **Phase:** 30 – Document full text, text recognition and export to Paperless-ngx, item 4
- **Status:** Done (2026-12-06, phase 30), approved 2026-12-05 (decisions 449–452)

## Goal
Managements that keep their archive in Paperless-ngx can send documents created or received in OpenTenancy (letters, statements, uploaded contracts, email attachments) there, so Paperless stays the complete archive. The way back (Paperless → OpenTenancy) exists since phase 28; this is the opposite direction.

## Users and roles
- **Send one or several documents:** ADMIN, MANAGER, CLERK (`MASTER_DATA_WRITE` and a Paperless connection).
- **Bulk export:** administrators (`ORGANIZATION_ADMIN`).
- Without connection nothing of this is visible (decision 420).

## Flow (main scenario)
1. **One or several:** "Documents" › "All documents" gets selection checkboxes; with a selection the toolbar offers "Send to Paperless". The menu of a single document (documents sections of property, unit, contact, lease, ticket) has "Send to Paperless".
2. **Confirmation dialog:** number of documents; skipped ones with the reason (came from Paperless, already sent, gallery picture); a warning when documents of personal-data categories are included ("3 documents contain personal data of tenants (lease, proof …). Paperless has its own permissions; check who can see them there.") – sending is still allowed (decision 452).
3. **Sending (background, one after another):** per document `POST /api/documents/post_document/` with the original file, `title` (description or file name), `created` (document date or upload date), tags (`opentenancy-export`, the filed tag of the connection, a tag with the property's name – created when missing), `correspondent` (the contact's name when a correspondent of that name exists, or one remembered from the inbox), `document_type` (the category name when it exists, or one remembered), and for documents of bills the custom fields invoice number and amount (`EUR123.45`) when fields with the configured names exist (decision 450).
4. Paperless answers with a task ID; OpenTenancy polls `/api/tasks/?task_id=` until the document ID is known (max. 10 minutes) and stores it as `paperless_document_id` of the document; the document then shows "Open in Paperless".
5. **Progress:** the dialog closes; the page shows "Sending 12 documents to Paperless …" with the count; at the end a snackbar "12 sent, 1 failed" with the failed ones listed in the dialog "Details".
6. **Bulk export (administrators):** Settings › Organization › Paperless-ngx › "Send documents to Paperless": filters property, category, period (upload date); preview "1,234 documents, of them 56 with personal data, 12 skipped"; confirming starts the same background sending; progress in the section.

## Edge cases and error cases
- **Paperless rejects the file** (duplicate content: Paperless refuses documents it already has): the task reports "duplicate"; OpenTenancy looks up the existing document by checksum (`/api/documents/?checksum__iexact=`) and stores its ID – counted as sent.
- **Connection lost during sending:** the remaining documents stay open ("not sent"); "Try again" in the details sends them again.
- **Document deleted in OpenTenancy while queued:** skipped.
- **Tags in Paperless:** `opentenancy-export` and the filed tag are created when missing; the filed tag keeps sent documents out of the inbox even if someone adds the inbox tag later (the inbox ignores documents that carry the filed tag).
- **Paperless ID already set** (filed from or sent to Paperless): not sent again (decision 451).
- **Rate:** one document at a time, so a small Paperless is not overloaded; a bulk export of thousands runs for hours and survives restarts (queue in the database).

## Data
- `paperless_export` (tenant-scoped, RLS, audit fields): `id`, `requested_by`, `requested_at`, `filter` (JSON, bulk only), `total`, `sent`, `failed`, `finished_at`.
- `paperless_export_item`: `export_id` (FK cascade), `document_id` (FK cascade), `status` (OPEN, SENDING, SENT, FAILED, SKIPPED), `task_id`, `problem`, attempts.
- `document.paperless_document_id` (exists, requirement 164).
- Audit log on both tables.

## Acceptance criteria
- [x] Send one document: the stand-in receives file, title, date, tags; the document stores the Paperless ID (integration test with `FakePaperless`, E2E with the stand-in).
- [x] Bill document: custom fields set when they exist, not when they are missing (integration test).
- [x] Document from Paperless and gallery pictures are skipped (integration test).
- [x] Personal-data warning in the dialog (Vitest).
- [x] Duplicate in Paperless → existing ID stored (integration test).
- [x] Bulk export only for administrators; filter and preview counts (integration test, Vitest).
- [x] Inbox ignores documents with the filed tag (integration test).
- [x] CLERK may send, READONLY and ACCOUNTANT may not (integration test of the permissions).

## User documentation
- **Help:** "Paperless-ngx" (new section "Send documents to Paperless", bulk export, what is sent, personal data note), "Documents" (selection, action).
- **Screenshots:** selection with "Send to Paperless", confirmation dialog with warning, bulk export section.
- **What's new:** "Send documents to Paperless-ngx".
- **Website:** feature list entry extended.

## Not included
Automatic sending of new documents (can follow later as a setting); deleting in Paperless when deleted in OpenTenancy; sending gallery pictures.

## Implementation plan
1. **Stand-in:** `post_document`, `tasks`, `checksum__iexact`, tag/custom field creation, so tests and demo work.
2. **Changeset** `0131-paperless-export.xml`.
3. **Backend:** `PaperlessClient.upload/task/byChecksum/createTag`; `PaperlessExportService` (create export, items, skipped reasons, personal-data count), `PaperlessExportJob` (every minute, one item per run per organization, task polling), `PaperlessExportController` (`POST /paperless/exports` with document IDs or filter, `GET /paperless/exports/{id}`, `POST /paperless/exports/preview`, `POST /paperless/exports/{id}/retry`); inbox list filters out the filed tag.
4. **Frontend:** selection in the documents list, action in the document menu, confirmation dialog, progress banner, bulk export section in the Paperless settings.
5. **Tests, help, screenshots** as above.

## Implementation notes
- **Inbox:** documents sent from OpenTenancy are left out of the inbox by the tag `opentenancy-export` (`tags__id__none`), not by the filed tag as planned: the filed tag would also hide filed documents that someone tags again by hand, which requirement 164 wants to show as "filed before".
- **Endpoints:** `POST /paperless/exports/preview`, `POST /paperless/exports` (`MASTER_DATA_WRITE`; contact documents only with `PERSONAL_DATA_READ`), `POST /paperless/bulk-exports/preview`, `POST /paperless/bulk-exports` (`ORGANIZATION_ADMIN`), `GET /paperless/exports/current` (running or finished in the last 10 minutes, for the banner), `GET /paperless/exports/{id}`, `POST /paperless/exports/{id}/retry`.
- **Job:** `PaperlessExportJob` every minute (cron `app.paperless.export-cron`), one document at a time, 50 seconds per run; after an upload it looks at the task every 1.5 seconds; a task still open after 10 minutes counts as failed; a document that failed waits for the next run; three failures → FAILED. Connection problems stop the run without counting.
- **Duplicates:** a FAILURE task naming a duplicate is resolved by the MD5 checksum of the original file (`checksum__iexact`); the existing Paperless document is linked.
- **Metadata:** title = description, otherwise the file name without extension; created = upload day (Europe/Berlin); correspondent = the remembered assignment of the contact, otherwise a correspondent with the contact's name (the vendor for bill documents); document type only from a remembered assignment (category names do not match Paperless names reliably); custom fields set with `PATCH` after consumption, as `EUR123.45`.
- **Tables:** `paperless_export`, `paperless_export_item` (changeset 0131) are job state: no audit log, not exported (TransferTables).
- **Stand-in:** `post_document` (consumed at once), `/api/tasks/`, `checksum__iexact`, `tags__id__none`, `PATCH` of custom fields.
