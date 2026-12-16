# Feature: Document storage

- **Phase:** 1 – Master data, step 6 (implemented as item 0 of the Phase 2 run, Q1)
- **Status:** Done

## Goal
A user stores documents (contracts, invoices, photos, floor plans, letters) with the property, unit or contact they belong to and finds them there again. Later features (dunning letters, statements, rent increase justifications) store their generated files the same way.

## Users and roles
`ADMIN` and `MANAGER` upload, change and delete documents (decision 16). All roles see and download documents of properties and units. Documents of contacts can contain sensitive personal data (e.g. ID card copies); like the sensitive contact fields (decision 10) they are visible to `ADMIN` and `MANAGER` only. Documents of archived properties are read-only.

## Flow (main scenario)
1. The property detail page has a section "Documents": file name, category, scope (whole property or unit), size, upload date; sortable by date and name, filterable by category.
2. The user uploads one or more files (button or drag and drop), chooses category and scope and optionally a description and a retention date.
3. The user opens a PDF or image in a new browser tab, downloads other files, changes category, description and retention, or deletes a document.
4. The contact detail page has the same section for the contact's documents.

## Fields
**Document:** `fileName` (from the upload, max 255, path parts removed), `mimeType`, `sizeBytes`, `sha256`, `storageKey` (random, contains no name), `category` (BILL, PICTURE, PLAN, CONTRACT, LETTER, STATEMENT, OTHER; required), `description` (max 2000), `retentionUntil` (optional date).
**Owner of the document:** `propertyId` (optionally with `unitId`) or `contactId` – exactly one object per document (see implementation notes).

## Rules
- Allowed file types: PDF, JPEG, PNG, WebP, HEIC, DOCX, XLSX; the type is detected from the file content (magic bytes) and must match the file extension. Maximum 20 MB per file.
- A document with `retentionUntil` in the future cannot be deleted (409 `DOCUMENT_RETAINED`); the retention date can be extended, not shortened.
- Properties, units and contacts with documents cannot be deleted (409 `HAS_DOCUMENTS`), consistent with decision 11; the documents must be deleted first. This keeps documents subject to retention from disappearing with their object.
- Files are stored in S3-compatible storage under `<organization id>/<random id>`; the database row is written after the upload succeeded. Deleting removes the row and then the object; a failure to remove the object is logged with the storage key only.
- Downloads go through the backend (tenant isolation and role checks apply); PDFs and images are delivered inline, other types as attachment, always with `X-Content-Type-Options: nosniff` and a restrictive `Content-Security-Policy`.
- File names are personal data in many cases (e.g. "Mietvertrag Müller.pdf"): they are not logged.

## Implementation notes
- **Typed references instead of a generic DocumentLink:** every document belongs to exactly one object, so `document` has the nullable columns `property_id`, `unit_id`, `contact_id` with composite foreign keys (`ON DELETE RESTRICT`) and a check that exactly one owner is set. Compared with `entityType`/`entityId` this keeps referential integrity and the organization boundary in the database. Further objects (leases, dunning notices) get their own column.
- **Endpoints** are nested under their object: `/properties/{id}/documents` (with `includeUnits`, `category`, paging and sorting), `/contacts/{id}/documents` (ADMIN and MANAGER only), `/documents/{id}` for metadata, `/documents/{id}/content` for the file.
- **Downloads** are always sent as attachment with `nosniff` and a sandbox CSP. The frontend loads the file with the user's token and opens PDFs and images as a blob in a new tab; other files are saved.
- The upload size is limited in Spring (20 MB per file), nginx (21 MB per request) and the service; 413 responses carry the code `FILE_TOO_LARGE`.

## Implementation plan
- **ADR-004 (accepted):** AWS SDK for Java v2 S3 client with configurable endpoint and path-style access, so any S3-compatible storage works (AWS, hosting providers, a container on the NAS). Locally, in the Compose stack and in tests: SeaweedFS (`chrislusf/seaweedfs`, S3 gateway), replacing the MinIO image that is no longer available. Object lock for retention (GoBD) is a later step.
- **Backend (`documents`):** changeset `document` (tables `document`, `document_link`, RLS, audit fields), `DocumentStorage` (interface) with `S3DocumentStorage`, `DocumentService`, `FileTypeDetector`, `DocumentReferences` (query used by `property` and `contacts` before deleting). Bucket created on start if configured (`app.documents.create-bucket`, on in dev and tests).
- **API:** `GET /documents?entityType=&entityId=` (paged; for PROPERTY with `includeUnits=true`), `POST /documents` (multipart: file + metadata), `GET /documents/{id}/content`, `PUT /documents/{id}` (metadata), `DELETE /documents/{id}?version=`. Multipart limits 20 MB in Spring and nginx.
- **Frontend:** reusable `DocumentSection` component (inputs entity type, id, units, edit permission) on the property and contact pages, upload dialog with progress, metadata dialog; i18n en/de.
- **Infra:** Compose service `storage` (SeaweedFS, default profile, health check), backend environment for the S3 endpoint; the `minio` service and volume are removed. Testcontainers `GenericContainer` with the same image.
- **Tests:** file type detection (each type, mismatched extension, renamed executable), integration tests with SeaweedFS (upload, download, metadata, delete, retention, `HAS_DOCUMENTS`, isolation 404, reader 403, contact documents hidden from accountant), Vitest for section and dialog; E2E: manager uploads a PDF to a property, opens and deletes it; accountant sees property documents but not the contact documents section.
- **Demo data:** none in the database (files would be missing in the storage); E2E creates its own documents.

## Acceptance criteria
- [x] Documents can be uploaded to a property, a unit and a contact and are listed there.
- [x] Disallowed or mislabelled files and files over 20 MB are rejected with a clear message.
- [x] Documents of another organization cannot be listed or downloaded (404).
- [x] Contact documents are not visible to `ACCOUNTANT` and `READONLY`.
- [x] Retained documents cannot be deleted; objects with documents cannot be deleted.
- [x] Read-only roles and archived properties show no edit actions.

## Document list (added in Phase 7)
Found while writing the user documentation (requirement 034, decision 126): the menu entry "Documents" led to a placeholder. On 2026-11-20 it was decided to add a list of all documents:
- `GET /documents` (`listDocuments`): all documents of the organization with what they belong to (property and unit, lease reference, ticket title, contact name); search `q` in file name and description, filters `category` and `propertyId` (documents of the property, its units, leases and tickets), sortable like the other document lists. Contact documents only for users with `PERSONAL_DATA_READ` (ADMIN, MANAGER, CLERK), as everywhere (decisions 10, 71).
- Page `/documents`: search, category and property filter, newest first; the file name opens or downloads the file, "Belongs to" links to the record. Uploading stays on the records.

## Not included
Full-text search, OCR, versions of a document, virus scanning, object lock (GoBD), linking one document to several objects, folders, documents of leases (follow with item 1 as `LEASE` link type).
