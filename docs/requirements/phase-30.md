# Phase 30 – Document full text, text recognition and export to Paperless-ngx (phase run)

- **Status:** Done (2026-12-06, #285–#288), approved 2026-12-05 (decisions 438–452); merges approved by the user at the end of the run.
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** Every document stored in OpenTenancy becomes searchable by its text: the text layer of PDFs is read directly, scans and photos of letters go through text recognition (OCR) in a separate, optional container. The global search and the portal search find documents by their text and show the passage. Documents can also be sent from OpenTenancy to Paperless-ngx, and the Paperless inbox moves from its own menu entry into "Documents". This replaces the investigation "Paperless-ngx full text in the global search" (option F): the search stays inside OpenTenancy, so its permissions apply.

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `166-documents-inbox-tab.md` – the Paperless inbox as a tab of "Documents", search field as in the other lists | phase 28 | – |
| 2 | `167-document-full-text.md` – text of stored documents (text layer), full-text index, search with passage (staff and portal), recognized text at the document, existing documents | – | ADR-051 |
| 3 | `168-document-ocr.md` – text recognition container, queue, status and retry, Compose, self-hosting, CI, measurement on the NAS | 2 | – (ADR-051) |
| 4 | `169-paperless-export.md` – send documents to Paperless-ngx, bulk export by administrators | 1, phase 28 | – |

- **Order:** the tab first (the export adds its actions to the same page), then full text before OCR (OCR fills the same table), the export last.

## Stop points
- None expected. The OCR timing on the NAS is measured and reported, not a stop point.

## Decisions taken on 2026-12-05
| # | Item | Decision |
|---|---|---|
| 438 | 1 | No menu entry "Paperless": "Documents" gets the tabs "All documents" and "Inbox"; the inbox tab only for users with `DOCUMENT_INBOX` when a connection exists; its count moves to the "Documents" menu entry; `/document-inbox` redirects. |
| 439 | 1 | The inbox search uses the list toolbar of the other lists (`pm-list-toolbar`). |
| 440 | 2 | All stored documents get their text, except gallery pictures (category PICTURE); at most 100 pages per document. |
| 441 | 2 | The text layer of PDFs is read first (PDFBox); only PDFs without text and images (JPEG, PNG, WebP) go to text recognition. HEIC, Word, Excel and emails are not read in this phase (Office files: roadmap "Later"). |
| 442 | 2 | The original file stays unchanged; only the text is stored additionally (table `document_text`, PostgreSQL full text, ADR-051). |
| 443 | 2 | The global search finds documents by their text and shows the passage; the same permissions as for documents apply. Portal users search the text of the documents shared with them. |
| 444 | 2 | The document shows "Recognized text" collapsed, read-only, with copy. |
| 445 | 2 | Existing documents are processed automatically after the update in the background, one at a time; administrators see the progress in the organization settings. |
| 446 | 3 | Text recognition runs in its own container (OCRmyPDF/Tesseract, German and English), switched on by default in the self-hosting package, `OCR_ENABLED=false` switches it off; without it only text layers are read. *Changed during implementation (requirement 168): the switch is `COMPOSE_PROFILES='ocr'` with `APP_OCR_URL`, not `OCR_ENABLED`.* |
| 447 | 3 | Processing runs in the background one document at a time; the document shows "Recognizing text …"; on failure the hint "Text not recognized" with "Try again", no notification. |
| 448 | 3 | The desktop app reads text layers only (no text recognition). |
| 449 | 4 | "Send to Paperless" for one or several documents (ADMIN, MANAGER, CLERK); a bulk export with filters (property, category, period) only for administrators. |
| 450 | 4 | Sent are the original file, title, date and the tags `opentenancy-export` and the filed tag, plus a tag with the property's name (created when missing); correspondent and document type only when they already exist in Paperless; for bill documents the custom fields invoice number and amount when they exist. |
| 451 | 4 | Documents that came from Paperless are not sent back; sent documents keep the Paperless ID and carry the filed tag, so they never show up in the inbox. Gallery pictures are not sent. |
| 452 | 4 | Documents of categories with personal data (lease, proof, credit check, housing entitlement, protocols, tenant correspondence) give a warning but can be sent. Paperless recognizes the text itself; OpenTenancy sends the original. |

## Open questions
All answered on 2026-12-05.
