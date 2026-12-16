# Feature: Full text of documents

- **Phase:** 30 – Document full text, text recognition and export to Paperless-ngx, item 2
- **Status:** Done (2026-12-05, phase 30), approved 2026-12-05 (decisions 440–445)

## Goal
Documents are found by what is written in them: "Wasserschaden Keller" finds the contractor's report, "HS-2026-117" the invoice, even when title and file name say nothing. The text is extracted once when the document is stored and kept next to the original.

## Users and roles
- **Staff:** every role that sees documents; hits follow the existing document permissions (contact documents only with `PERSONAL_DATA_READ`, decision 71).
- **Portal users:** search the text of the documents shared with them (decision 443).
- **Administrators:** see the progress of the processing of existing documents in the organization settings.

## Flow (main scenario)
1. **Storing:** every upload path (`DocumentService.upload`: uploads, generated letters and statements, email attachments, Paperless filings, request attachments) creates a `document_text` row with status `PENDING`, except gallery pictures (`PICTURE`, decision 440) and types that are not read (HEIC, DOCX, XLSX, EML → `SKIPPED`).
2. **Processing (background job, every minute, one document at a time per run, ShedLock):**
   - PDF: read the text layer with PDFBox (at most 100 pages). Enough text (≥ 20 letters per page on average) → `DONE`, source `TEXT_LAYER`.
   - PDF without enough text, JPEG, PNG, WebP → `OCR_PENDING` (requirement 168); without text recognition → `DONE` with what the text layer had (possibly empty), source `TEXT_LAYER`.
   - Unreadable file (broken, encrypted) → `FAILED` with a problem code.
3. **Search:** the documents group of the global search (`GET /api/v1/search`) matches title, file name and description as before **or** the full text (`websearch_to_tsquery('german', …)` on a `tsvector` of the unaccented text). Hits by name come first, then text hits by rank (`ts_rank`). A text hit carries a passage (`ts_headline`, about 160 characters, the words marked); the panel shows it as second line with the words highlighted. The result page `/search` shows the same.
4. **Portal:** `GET /api/v1/portal/search` finds shared documents by text in the same way, limited to the portal user's scope.
5. **At the document:** the document's edit dialog and the document sections show a status chip while it is processed ("Reading text …") and a collapsed panel "Recognized text" (read-only, scrollable, "Copy"); for skipped types nothing.
6. **Existing documents:** a changeset creates `PENDING` rows for all existing documents (except pictures and skipped types); the job processes them like new ones. Settings › Organization shows "Full text: 1,234 of 1,500 documents read" while some are open (administrators).

## Edge cases and error cases
- **Huge text:** stored up to 1,000,000 characters (≈ 300 pages), the rest cut off.
- **Document deleted:** the text row goes with it (foreign key cascade); export (requirement 151) includes the text in the JSON part; import recreates `PENDING` rows.
- **Search words in German and English:** the index uses the `german` configuration (stems: "Mieter" finds "Mietern"); exact numbers and codes ("HS-2026-117") are found through the `simple` configuration in addition, so stemming never hides an invoice number.
- **Personal data:** the text is personal data like the file; never logged; the toString of records holding it is redacted; problem responses never contain it.
- **Performance:** search stays under 300 ms with 20,000 documents with text (performance test with generated text, reported in the PR); passages are computed only for the hits shown.
- **Processing error loop:** at most 3 attempts per document, then `FAILED`; "Try again" (requirement 168) resets.

## Data
- `document_text` (tenant-scoped, RLS, audit fields): `document_id` (PK, FK cascade), `status` (PENDING, OCR_PENDING, OCR_RUNNING, DONE, FAILED, SKIPPED), `source` (TEXT_LAYER, OCR), `content` (text), `pages`, `attempts`, `problem`, `processed_at`, generated column `search` (`tsvector`: `german` + `simple` of `pm_unaccent(content)`), GIN index; index on `status`.
- No change to `document`.

## Acceptance criteria
- [x] PDF with text layer: text stored, source TEXT_LAYER (integration test with a generated PDF).
- [x] Picture and DOCX: no text row or `SKIPPED` (integration test).
- [x] Global search finds a document by a word only in its text, with passage; a user without `PERSONAL_DATA_READ` does not find a contact document by its text (integration test).
- [x] Portal search finds a shared document by its text and not an unshared one (integration test with two tenants).
- [x] Tenant isolation of `document_text` (RLS coverage test).
- [x] Existing documents get `PENDING` rows and are processed (integration test of the changeset/job).
- [x] Search with 20,000 text documents under 300 ms (performance test).
- [x] "Recognized text" panel and passage highlighting (Vitest); E2E: upload a PDF, search a word from its text.

## User documentation
- **Help:** "Search" (documents by their text, passage), "Documents" (recognized text, what is read), "Organization settings" (progress), portal "Search".
- **Screenshots:** search panel with a text hit; document with "Recognized text".
- **What's new:** "Search in the text of documents".
- **Website:** feature list entry, screenshot of the search.

## Not included
Office files and emails (roadmap "Later"); search inside one PDF in the viewer; editing the recognized text.

## Implementation plan
1. **Changeset** `0130-document-text.xml` (table, RLS, audit trigger, generated column, indexes, rows for existing documents).
2. **Backend:** package `org.opentenancy.documents.text` (in module `documents`): `DocumentTextRepository`, `TextLayerReader` (PDFBox `PDFTextStripper`, page limit), `DocumentTextJob` (all tenants with open rows, `TenantContext.callWithTenant`), `DocumentTextService` (status, text, retry); `DocumentService.upload` inserts the row; `DocumentResponse` gets `textStatus`; `GET /documents/{id}/text`.
3. **Search:** `SearchRepository.documents` and the portal search extended (ADR-046 amended by ADR-051); `Hit` gets `passage`.
4. **Frontend:** search panel and result page show the passage (`core/search/highlight.ts`); document dialog panel; organization settings progress.
5. **Tests** as above.

## Implementation notes
- **Job:** `DocumentTextJob` every minute (cron `app.document-text.cron`), per organization batches of 25 documents, at most 45 seconds per run; before each batch it creates the rows missing (documents of an import or stored outside the document service), so the export does **not** carry the text: imported documents are read again (instead of the JSON part planned).
- **Search configurations:** `pm_german` (unaccent + German stems) and `pm_simple` (unaccent, whole words); hyphens and slashes separate words in the index and in the search text, so "HS-2026-117" is found (PostgreSQL would read "-117" as a number). All words must occur; the last one may be the start of a word (search while typing). Passages come from `ts_headline` with the marks ⟦ ⟧, rendered as text nodes (`pmPassage`), never as HTML.
- **Permissions:** the documents group of the global search now also hides contact documents from users without `PERSONAL_DATA_READ` – by name as well as by text (before, file names of contact documents were found by everyone).
- **The document list** ("All documents") searches the text as well.
- **"Recognized text"** is part of the edit dialog (pencil); the document sections show "Reading text …" / "Text not recognized" in the row.
- **Generated PDFs:** PDF/A output of OpenTenancy's templates has embedded fonts and therefore a text layer; HTML without a font family produces no text (only relevant for tests).
- **Performance:** 20,000 documents with text: 174 ms (`DocumentTextIntegrationTest.searchesTheTextOfManyDocumentsQuickly`).
- Found on the way: `RecentRecords.list()` wrote a signal inside the search panel's `computed` (console error NG0600); it now only reads.
