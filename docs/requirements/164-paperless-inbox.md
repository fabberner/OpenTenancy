# Feature: Document inbox from Paperless-ngx

- **Phase:** 28 – Paperless-ngx: document inbox, item 2
- **Status:** Done (2026-12-04, phase 28), approved 2026-12-04 (decisions 424–430)

## Goal
Documents scanned or received in Paperless and tagged for OpenTenancy appear in a document inbox; staff file each one with the right property, unit, contact or lease in a few clicks, without downloading and uploading files.

## Users and roles
- New permission `DOCUMENT_INBOX` (ADMIN, MANAGER, CLERK, ACCOUNTANT; decision 429): see the inbox, preview documents, ignore them.
- Filing as document needs `MASTER_DATA_WRITE` (as uploading); filing as bill needs `ACCOUNTING_WRITE` (requirement 165). ACCOUNTANT therefore sees the inbox but only "Record as bill".
- READONLY and portal users see nothing.
- Without a connection (requirement 163) the menu entry, the page and the notification do not exist for anybody (decision 420).

## Flow (main scenario)
1. **Menu:** "Document inbox" (below "Documents"/"Inbox" in the communication group) with the number of waiting documents as a badge; only with a connection and `DOCUMENT_INBOX`.
2. **List:** the documents of Paperless with the inbox tag (decision 424), newest first, paged: thumbnail, title, date, correspondent, document type, Paperless tags (except the inbox tag), number of pages; search by title (passed to Paperless as `title__icontains`). Read live from Paperless; "Fetch now" reloads; the time of the last fetch is shown.
3. **Preview:** a click opens the document (PDF in the viewer of the document module, streamed through the backend) next to the filing form; "Open in Paperless" opens the document in Paperless in a new tab.
4. **Filing (decision 428):** target property (optionally unit), contact or lease; category; description (default: the Paperless title); the form is prefilled with suggestions:
   - contact from the remembered assignment of the Paperless correspondent;
   - property from a Paperless tag whose name equals the property's name or one of its addresses (case-insensitive);
   - category from the remembered assignment of the Paperless document type; otherwise "Other".
   Every suggestion is marked "suggested" and can be changed.
5. **Save:** the backend downloads the archived version (decision 426; the original if there is none), stores it as document of the target (same type and size checks as an upload), keeps the Paperless ID with the document, removes the inbox tag and sets the filed tag in Paperless (decision 427), and remembers correspondent → contact and document type → category. The list moves on to the next document.
6. **Ignore:** removes the inbox tag and sets the ignored tag; the document disappears from the inbox.
7. **Link back:** documents filed from Paperless show "Open in Paperless" in their row (documents section) while a connection exists.
8. **Notification (decision 430):** a job every 5 minutes (decision 425) looks for documents with the inbox tag and an ID above the last notified one; if there are any, the users with `DOCUMENT_INBOX` get one bell notification "N new documents in the document inbox" (kind `DOCUMENT_INBOX_NEW`, default immediate in the bell, emails as for other kinds, can be switched off in the profile).

## Edge cases and error cases
- **Already filed** (same Paperless ID filed before, e.g. the tag was set again by hand): the list marks it "already filed on …" with a link to the document; filing again is possible after a confirmation.
- **Same file already stored** (same SHA-256 in this organization): warning "This file is already stored with …", filing possible anyway.
- **File type or size refused** (e.g. an email `.eml` or a 200 MB scan): message per document, it stays in the inbox; "Ignore" or fix it in Paperless.
- **Paperless down:** the page shows "Paperless not reachable since …"; filing fails with `PAPERLESS_CONNECTION` and nothing is stored. If storing succeeded but setting the tags failed, the document stays filed and the list shows "filed, tags not updated in Paperless" with "Try again".
- **Tag missing in Paperless:** the filed/ignored tag is created on first use; the inbox tag missing means an empty inbox with a hint.
- **Document deleted in Paperless meanwhile:** 404 → "no longer in Paperless", removed from the list.
- **Concurrent filing by two users:** the second gets "already filed" (unique Paperless ID per organization with outcome FILED).
- **Archived property** as target: refused as for uploads.
- **Phones:** list and filing work (cards instead of table); the preview opens the PDF in a new tab.

## Data
- `document.paperless_document_id` (nullable) – the source in Paperless.
- `paperless_filing` (tenant-scoped): `paperless_document_id` (unique per tenant), `outcome` (FILED, IGNORED), `document_id` (FK, `ON DELETE SET NULL`), `bill_id` (nullable, requirement 165), `tags_updated` (boolean), audit fields.
- `paperless_assignment` (tenant-scoped): `kind` (CORRESPONDENT, DOCUMENT_TYPE), `paperless_id`, `contact_id` (FK, cascade), `category`; unique per tenant, kind and Paperless ID.
- `paperless_inbox_state` (tenant-scoped, one row per organization): `last_fetch_at`, `last_notified_document_id` – kept apart from the connection so that the job does not raise its version (requirement 163, implementation notes).

## Acceptance criteria
- [ ] Given the demo connection with three inbox documents, when a clerk opens the document inbox, then the three documents with title, date and correspondent are listed (E2E).
- [ ] When the clerk files one with a property, then it appears in the property's documents with "Open in Paperless", and the stand-in shows the filed tag instead of the inbox tag (E2E, integration test with WireMock).
- [ ] A correspondent assigned to a contact once is suggested for the next document of that correspondent (integration test).
- [ ] "Ignore" sets the ignored tag (integration test).
- [ ] An accountant sees the inbox but not "File as document" (E2E or unit test); a reader does not see the menu entry (E2E).
- [ ] The job notifies once for new documents and not again for the same ones (integration test with a fixed clock).
- [ ] Organization B (no connection) has no menu entry and `GET /api/v1/paperless/documents` answers 409 `PAPERLESS_NOT_CONNECTED` (test).
- [ ] Two users filing the same document: the second gets 409 (test).

## User documentation
- **Help:** chapter "Paperless-ngx" gets the sections inbox, filing, suggestions, ignore, notification; "Documents" links to it ("From Paperless-ngx"); "Notifications" lists the new kind; "Roles and permissions" the new permission.
- **Screenshots:** document inbox with preview and filing form (desktop and phone).
- **What's new:** "Document inbox from Paperless-ngx".
- **Website:** feature list entry extended.

## Not included
- Filing one Paperless document to several targets; splitting or merging PDFs; editing Paperless metadata from OpenTenancy (beyond the three tags).
- Notes and custom fields other than those of phase 29 are not copied.
- Documents of the portal (sharing a filed document with tenants works afterwards as for every document).

## Implementation plan
1. **Changeset** `0129-paperless-inbox.xml`: `document.paperless_document_id`, `paperless_filing`, `paperless_assignment` (RLS, audit fields).
2. **Permission** `DOCUMENT_INBOX` in `Permission` and `RolePermissions` (matrix test), notification kind `DOCUMENT_INBOX_NEW`.
3. **Backend:** `PaperlessClient` gains list (tag filter `tags__id__all`, `ordering=-added`, paging), get, download (archived/original), thumbnail, bulk edit `modify_tags`, tag lookup/creation, correspondents, document types; `PaperlessInboxService` (list with suggestions and filing state, file, ignore, retry tags); `DocumentArchive.storeFromPaperless(...)`; `PaperlessInboxJob` (every 5 minutes, ShedLock, per organization with a connection, `TenantContext.callWithTenant`); controller `/api/v1/paperless/documents` (list, `/{id}/file`, `/{id}/thumbnail`, `/{id}/filing`, `/{id}/ignore`, `/{id}/retry-tags`); `GET /me` reports the inbox count only on demand (`/api/v1/paperless/documents/count`).
4. **Frontend:** page `pages/paperless/document-inbox-page` (list + preview + filing form), menu entry with badge, "Open in Paperless" in the documents section.
5. **Stand-in:** sample documents (an invoice of a vendor known in the demo data, a letter from a tenant, a notice of the town) with correspondents, document types and tags.
6. **Tests:** integration tests with `FakePaperless` (list, filing, tags, errors, already filed, concurrency), job test, permission tests, Vitest for the page, E2E with the stand-in (reset before the suite).

## Implementation notes
- **Menu:** the entry is called **Paperless** (the page title stays "Document inbox"): "Dokumenteneingang" with the badge did not fit the navigation. It appears only with a connection and `DOCUMENT_INBOX`; the badge counts the documents with the inbox tag.
- **List:** a document icon instead of the Paperless thumbnail (the endpoint `/{id}/thumbnail` exists for later); ordering by Paperless ID, newest first.
- **Layout:** filing form first, preview below; side by side from 1500 px. Phones show no preview, **Open file** opens the PDF in a new tab.
- **Contact assignment:** a correspondent is remembered when a document is filed with a contact (filing with a property or lease names no contact).
- **First fetch** of the job only remembers the newest document, so connecting Paperless with a full inbox does not notify about old documents.
- "Open in Paperless" is shown in the documents sections of property, unit, contact and lease; the page "All documents" does not show it yet.
- The stand-in writes a new mark into its PDFs on every reset, so repeated E2E runs are not taken as copies of the same file; on a database used before, the test confirms filing a document filed before.
- Notification texts use the Paperless count as `number`; preferences and the filter of the notifications page hide the occasion without a connection.
