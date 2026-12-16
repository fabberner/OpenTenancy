# Phase 28 – Paperless-ngx: document inbox (phase run)

- **Status:** Done (2026-12-05, #281, #282), approved 2026-12-04 (decisions 420–431).
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** An organization that already runs Paperless-ngx can connect it. Paperless takes care of scanning, mail consumption and text recognition; documents marked for OpenTenancy show up in a document inbox and are filed with a property, unit, contact or lease in a few clicks. The connection is optional: without it OpenTenancy works exactly as before and shows nothing of Paperless.

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `163-paperless-connection.md` – connection per organization, connection check, a Paperless stand-in for development and tests | phase 27 (secret encryption) | ADR-050 |
| 2 | `164-paperless-inbox.md` – document inbox: list, preview, file with suggestions, ignore, link back, notification | 1 | – |

- **Order:** the connection first; the inbox needs it.
- **Phase 29** (`phase-29.md`) follows directly: bills prefilled from Paperless.

## Stop points
- None expected. At the end, a test against a real Paperless-ngx 3.x is offered (the user's own installation, if they want; not blocking).

## Decisions taken on 2026-12-04
| # | Item | Decision |
|---|---|---|
| 420 | all | The Paperless connection is optional. Without it nothing of Paperless is visible (no menu entry, no settings beyond "Connect", no notification) and OpenTenancy works as before. |
| 421 | 1 | One connection per organization, not per user; only administrators set it up (`ORGANIZATION_ADMIN`): address and API token. |
| 422 | 1 | The API token is stored encrypted like mailbox passwords (ADR-049, `APP_SECRET_KEY`), never returned and never logged. |
| 423 | 1 | Supported is Paperless-ngx 3.x (REST API version 10, version 9 accepted); the connection check names the version found and refuses older ones. |
| 424 | 2 | Only documents with an inbox tag appear (configurable, default `opentenancy`). |
| 425 | 2 | OpenTenancy looks for new documents every 5 minutes and on "Fetch now"; no webhook in this phase. |
| 426 | 2 | Filing copies the archived PDF/A version with its text layer; without one the original. The document stays in Paperless. |
| 427 | 2 | After filing, the inbox tag is removed and the tag `opentenancy-übernommen` is set; OpenTenancy keeps the Paperless ID and shows "Open in Paperless". "Ignore" removes the inbox tag and sets `opentenancy-ignoriert`. The tag names are configurable. |
| 428 | 2 | A document is filed with exactly one property (optionally a unit), contact or lease, with category and description. Suggestions: Paperless correspondent → contact, Paperless tag with the name of a property → property, Paperless document type → category; correspondent and document type are learned from filings. |
| 429 | 2 | ADMIN, MANAGER, CLERK see the inbox and file documents; ACCOUNTANT sees it and files only bills (phase 29); READONLY does not see it. |
| 430 | 2 | New documents notify the users of the inbox in the bell, at most one notification per fetch; it can be switched off like the other notifications. |
| 431 | 1 | Tests and demo data use a small Paperless stand-in (container with sample documents); a real Paperless comes as an optional Compose profile `paperless` for manual tests. The self-hosting package does not ship Paperless. |

## Open questions
All answered on 2026-12-04.
