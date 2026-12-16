# Phase 16 – Communication and data (phase run)

- **Status:** Done (2026-11-30, all questions as recommended; decisions 273–284 in `domain-model.md`). PRs #172–#177.
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** the five items of Phase 16 (decisions 267–271).

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `092-document-dispatch.md` – documents sent to tenants or owners in the portals with note, tags, time stamp, email notice, read confirmation, withdrawal; list of dispatches | – | – |
| 2 | `093-contact-notes.md` – notes for calls, emails (also `.eml`) and conversations at property, unit, contact and lease; communication timeline per object | 1 (dispatches in the timeline) | – |
| 3 | `094-kanban-boards.md` – boards for tasks (new statuses in progress and waiting) and tickets | – (follow-up task of item 2 uses the task API) | – |
| 4 | `095-picture-groups.md` – picture groups with period, before/during/after, ticket and bills, owner portal | – | – |
| 5 | `096-property-import.md` – import of properties, buildings and units from CSV/Excel with template | – | – |

Each item has its own branch and pull request. No new ADR: the items use existing libraries (Jakarta Mail for `.eml`, Angular CDK drag and drop, Commons CSV and fastexcel) and patterns.

**GitHub Actions:** if it is still blocked, each item is verified locally as in Phase 15:
- backend build and tests;
- frontend lint, format, unit tests, build and the license checks;
- the affected E2E tests, the help screenshots and the website screenshots and build.

## Cross-cutting
- **Help, "What's new", website:** every item has a visible change, so it updates the help (de/en) with screenshots, adds a "What's new" entry and updates the website feature list and screenshots (decision 259).
- **Navigation:** the group "Communication" gets "Dispatches" next to "Letters" (item 1).
- **Personal data:** dispatch recipients, notes and `.eml` contents are personal data. Records redact `toString()`, no contents in logs or problem details, and names only with `PERSONAL_DATA_READ`.
- **Portal isolation:** the new portal endpoints (items 1 and 4) are added to `PortalScopeCoverageTest`.
- **Changesets:** `0103`–`0106` in item order.

## Open domain questions
All questions were answered as recommended on 2026-11-30 (decisions 273–284).

| # | Item | Question | Recommendation |
|---|---|---|---|
| Q-D1 | Dispatch | Is the read confirmation (first opening in the portal) enough, or must the recipient confirm actively ("I have read it")? | First opening is enough; the help says it is not legal proof of receipt. An active confirmation can follow later |
| Q-D2 | Dispatch | What happens with recipients without a portal account? | They are marked in the dialog; the dispatch waits for them and becomes visible when they register. No email with attachment, no automatic letter |
| Q-D3 | Dispatch | Default tags of the selection list `DISPATCH_TAG`? | Information, Abrechnung, Vertrag, Hausordnung, Einladung, Wartung, Sonstiges (editable) |
| Q-D4 | Dispatch | Do recipients see who else received a dispatch to "all tenants"? | No, each sees only their own; no recipient list in the portal |
| Q-N1 | Notes | A note at the tenant **and** the property: when the tenant is deleted, does it stay at the property? | It stays without the link; the deletion dialog shows the number of such notes and offers to delete them too |
| Q-N2 | Notes | Store the original `.eml` file? | Yes, as a document of the note (download of the original), deleted with the note |
| Q-N3 | Notes | Follow-up task directly from the note dialog? | Yes, optional (title, due date, assignee), linked to the note |
| Q-K1 | Kanban | Manual order of cards within a column? | No; the order of the list (due date, priority). Manual order can follow if it is missed |
| Q-P1 | Picture groups | Show groups in the tenant portal too? | No, only owners (decision 270); tenants keep seeing shared single pictures as documents |
| Q-I1 | Import | Are the columns of `096-property-import.md` enough, or are further fields needed (e.g. heating type, energy certificate)? | The columns as listed (all fields the forms have today); new fields only with a feature of their own |
| Q-I2 | Import | Who may import? | `MASTER_DATA_WRITE` (ADMIN, MANAGER), no own permission |
| Q-I3 | Import | Add new buildings and units to an **existing** property, or skip the whole property? | Add them; only the existing records themselves are skipped and never changed |
