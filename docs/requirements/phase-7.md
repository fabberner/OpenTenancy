# Phase 7 – User documentation (phase run)

- **Status:** Done (2026-11-20); answers recorded as decisions 117–126 in `domain-model.md`, findings as decisions 127–128
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase")
- **Scope requested on 2026-11-20:** a user documentation in German and English with screenshots, shown inside the application with ngx-markdown under a new last menu item "Help". It describes all features so that someone new to the software finds their way, including the special cases and the domain decisions taken in Phases 1–6. From then on, every feature updates the documentation in the same pull request.

## Items and order
| # | Requirement | Covers (requirements) | New ADRs |
|---|---|---|---|
| 1 | `033-help-center.md` – help area in the frontend (ngx-markdown, menu item, chapter navigation, language, search, context help), screenshot generation, consistency checks, maintenance rule; chapters "Getting started", "Glossary" and "What's new" (release notes) | – | ADR-022 |
| 2 | `034-docs-master-data.md` – properties, buildings, units, components, contacts, ownership, documents, organization settings | 001–005, 022 (settings) | – |
| 3 | `035-docs-leases.md` – leases, rent terms, deposit, charges, rent adjustments, handover protocols | 006, 007, 010, 020 | – |
| 4 | `036-docs-payments-and-dunning.md` – bank accounts, bank statement import, matching, outgoing payments, dunning | 008, 009 | – |
| 5 | `037-docs-utility-statements.md` – cost types, allocation keys, bills, meters, external cost shares, utility statements, deadlines and corrections, heating costs, CO₂ split | 011–016, 028 | – |
| 6 | `038-docs-operations.md` – dashboard, tasks, tickets, contractor orders, letters, templates, email, serial letters | 017–019, 021 | – |
| 7 | `039-docs-professional-management.md` – users, roles and permissions, owner statements and reports, management fee, DATEV export, audit log, bulk runs | 022–026 | – |
| 8 | `040-docs-weg.md` – WEG community, co-ownership shares, budget, house money, special levies, annual statement, asset report, meetings, resolutions, advisory board | 029–031 | – |
| 9 | `041-docs-portals.md` – staff side of the portals (invitations, access codes, sharing, deactivation) and the help inside the tenant and owner portal | 027, 032 | – |

Each item is one branch and one pull request, merged when CI is green. Item 1 builds the help area and its tooling; items 2–9 add the chapters in German and English with their screenshots and context help links.

## Cross-cutting design
- **Where the texts live (ADR-022):** Markdown files in `frontend/public/help/<language>/<chapter>.md` and screenshots in `frontend/public/help/images/<language>/`. They are static files, loaded only when a chapter is opened, not part of the JavaScript bundle. The list of chapters (id, group, icon, audience staff or portal) is a TypeScript constant; chapter titles are Transloco keys.
- **Rendering:** `ngx-markdown` 22 (supports Angular 22) with `marked` only; no Mermaid, KaTeX or Prism and no requests to CDNs (GDPR). Content is sanitized by Angular. A small `marked` extension gives headings fixed, language-independent anchors (`## Deposit {#deposit}` / `## Kaution {#deposit}`), so links and context help work in both languages. Relative links between chapters become router links; images are lazy-loaded and need alt text.
- **Help area:** new last menu item "Help" / "Hilfe" (icon `help`, below "Settings") opens `/help` with chapter list (grouped like the main menu), the chapter, and a table of contents of the current chapter on wide screens; on phones the chapter list is a select. All staff roles see all chapters; each chapter says which roles may do what. A print stylesheet hides the navigation.
- **Language:** the help follows the UI language; switching the language reloads the chapter at the same anchor. German texts use "Sie", like the UI. Labels of buttons, fields and menu items are quoted exactly as in `de.json` / `en.json`.
- **Chapter structure:** each chapter has the same parts: *What it is for* – *Who may do it* (roles) – *Step by step* (with screenshots) – *Good to know* (special cases, rules and decisions, written for users, e.g. "The deposit may exceed three monthly base rents; the program warns but saves") – *Legal background* where it applies (e.g. § 556 BGB, BetrKV, HeizkostenV, WEG, with the note that the help is not legal advice) – *Related chapters*. Each "Good to know" entry carries a hidden comment with its source (`<!-- decision 21, requirement 006 -->`) so it can be traced and updated; users never see decision numbers.
- **Screenshots:** generated, not taken by hand. A Playwright script (`npm run help:screenshots`, own Playwright project, not part of the E2E run in CI) logs in with the demo users, opens the pages, optionally marks the relevant element with a frame, and saves cropped PNGs at 1280 px width in both languages. It can be limited to one chapter (`-- --grep leases`). It uses only the demo data (fictitious persons and addresses), never real data. Because the demo data uses dates relative to today, screenshots are regenerated per changed chapter, not all at once. Expected size: about 80 screenshots per language, 50–150 KB each (≈ 15–20 MB in the repository over time).
- **Consistency checks (Vitest, run in CI):** every chapter of the list exists in German and English; both versions have the same anchors in the same order; every image and every link to a chapter or anchor exists; images of a language exist for that language. A missing translation or a broken link fails the build.
- **Context help:** a "?" button in the page header of each main page opens the matching chapter section (`/help/leases#deposit`) in the help area. The links are added with each chapter (items 2–9); the consistency check knows the linked anchors.
- **Search:** a search field in the help area searches the chapters of the current language (titles, headings, text) in the browser and lists the sections found; no backend.
- **What's new (Q9):** a chapter "What's new" / "Neuigkeiten" with release notes, newest first: one entry per phase for Phases 0–6 (written once from the roadmap and the merged pull requests), one for Phase 7, and from then on one entry per merged user-visible change, grouped by date, each linking to the chapter it changes. Staff only; portal users do not see staff release notes.
- **Portal help (Q1):** the portal shows only what is relevant to the person: tenants the tenant chapter, owners the owner chapter (WEG sections only for WEG owners, advisory board section only for board members), people with both roles both. Sections are marked in the Markdown (`<!-- audience: weg-owner -->` … `<!-- /audience -->`) and filtered before rendering.
- **Keeping it up to date (from Phase 7 on):** CLAUDE.md gets the rule "every user-visible change updates the help in both languages, including affected screenshots, and adds a "What's new" entry, in the same pull request"; the requirement template gets a section "User documentation" (which chapters and screenshots change); the phase report lists the updated chapters. A CI job reports pull requests that change `frontend/src/app/pages/**` or `frontend/public/i18n/**` without changing `frontend/public/help/**` (see Q8).
- **No backend or database changes.** No new permissions: the help is available to every logged-in user.
- **Findings while documenting:** if writing the documentation reveals a bug or an inconsistency (e.g. a label that does not match its function), it is listed in the phase report; small fixes go into their own pull request, larger ones become a question (see Q10).

## Glossary
Item 1 adds a glossary chapter with the German and English terms used in the UI and the law (e.g. Nebenkostenabrechnung – utility statement, Liegenschaft – property, Hausgeld – house money, Miteigentumsanteil (MEA) – co-ownership share, Wirtschaftsplan – budget). The English chapters keep the German legal term in parentheses at first use, because German law applies.

## Domain questions
Answered on 2026-11-20: Q1 refined (portals show only the chapters relevant to the person), Q9 changed ("What's new" page included, interactive tour moved to "Later"), all others as recommended; recorded as decisions 117–126 in `domain-model.md`.

- **Q1 – Help in the portals:** tenants and owners also get a short help inside the portal (own tab "Help" with chapters "Tenant portal" and "Owner portal": registration with invitation or access code, documents, damage reports, house money, profile and notifications), in both languages and mobile-friendly. The staff help is not visible in the portal.
  *Recommendation: yes* – portal users have no training and no contact person on site.
  **Answer:** yes, but the portal shows only the parts relevant to the person: a tenant sees the tenant chapter, an owner the owner chapter (WEG sections only for WEG owners, advisory board section only for board members), a person with both roles both.
- **Q2 – Context help:** a "?" button on each main page opens the matching help section.
  *Recommendation: yes.*
- **Q3 – Search:** a full-text search inside the help area (current language).
  *Recommendation: yes.*
- **Q4 – Screenshots:** in both languages, generated by script from the demo data, cropped to the relevant part of the page.
  *Recommendation: as proposed.* Alternative: screenshots in German only (half the size, but English readers see German screens).
- **Q5 – Legal references:** chapters name the legal basis (e.g. § 551 BGB deposit cap, § 556 (3) BGB statement deadline, § 2 BetrKV cost types, HeizkostenV, § 28 WEG) with a short explanation and the hint "This help is not legal advice."
  *Recommendation: yes.*
- **Q6 – Access:** the help is shown only after login, inside the application. The Markdown files themselves are static and technically reachable without login; they contain no data of the organization, only demo data.
  *Recommendation: as proposed.* Alternative: a public help page (e.g. for prospects), which would need its own layout without menu.
- **Q7 – Depth:** the help explains every function and every rule a user can run into, including the special cases and decisions of Phases 1–6, but no internal technical details (no tables, APIs, jobs, ADRs). Decision numbers stay hidden in comments.
  *Recommendation: as proposed.*
- **Q8 – Enforcing updates:** besides the CLAUDE.md rule and the template section, a CI job fails pull requests that change pages or UI texts without touching the help, unless the pull request has the label `no-docs` (for refactorings and fixes without visible change).
  *Recommendation: yes, blocking with the label as exception.* Alternative: only a warning in the pull request.
- **Q9 – Not included:** "What's new" page, video tutorials, interactive tours, PDF export of the whole manual (the browser can print single chapters), other languages than German and English, a public help site.
  *Recommendation: as proposed.*
  **Answer:** a "What's new" page with release notes is included (requirement 033); the interactive tour is noted under "Later" in the roadmap; the rest stays excluded.
- **Q10 – Findings:** bugs found while documenting are fixed in separate small pull requests during the phase run (one PR per finding, listed in the phase report); a finding that changes behaviour or needs a domain decision stops the run with a question.
  *Recommendation: as proposed.*
