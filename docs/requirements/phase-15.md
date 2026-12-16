# Phase 15 – Website, quality and usability (phase run)

- **Status:** Approved (2026-11-29). The questions of the feature list were answered in the chat on the same day; the answers are below and recorded as decisions 257–272 in `domain-model.md`.
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** the seven items of Phase 15. Phases 16 and 17 and the two investigations are on the roadmap with their decisions; their requirements are written when the phase is prepared.
- **Done in part:** the publication under the AGPL-3.0-only (requirements 101 and 201).

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `085-website.md` – product website (de/en) in `website/`, local for now: features with generated screenshots, installation, download (placeholder until the open source publication), support, donations (placeholder), imprint and privacy policy; kept current by a check on "What's new" | – | ADR-038 |
| 2 | `086-login-without-flash.md` – no application shell before the login; a Keycloak login theme in the look of the application | – | – |
| 3 | `087-user-language.md` – UI language per user, stored in the backend; portal users use the correspondence language of their contact; passed to Keycloak | 2 (theme messages) | – |
| 4 | `088-report-design.md` – new design of the four report tabs in the style of the dashboard; **one stop for the approval of the design draft** | – | – |
| 5 | `089-security-analysis.md` – security review (OWASP Top 10, tenant isolation, permissions, portal, uploads, templates, self-hosting), dependency, image and secret scans in CI; critical and high findings fixed | – | ADR-039 |
| 6 | `090-e2e-extension.md` – gap analysis of the E2E tests, missing flows, portal on phone size, WebKit and Firefox for the core flows, accessibility checks (axe) | 2, 3, 4 | – |
| 7 | `091-release-pipeline-check.md` – local check of the release workflow (actionlint, `act`, multi-arch build, smoke test); first real run with the first release when GitHub Actions works again | – | – |

Each item has its own branch and pull request.

**GitHub Actions:** it stays blocked until early December 2026. Items 1–6 are verified locally as in Phase 14:
- backend build and tests;
- frontend lint, format, unit tests and build, the license checks;
- the affected E2E tests and the help screenshots;
- for item 1 also the website build and its link check.

New CI jobs (scans of item 5, browsers of item 6, website build of item 1) are merged after a local run; their first run on GitHub follows when Actions works again.

## Cross-cutting decisions
- **Open source:**
  - The software is licensed under the **AGPL-3.0**; the repository is published after a longer test phase. Until then the repository and the images stay private (decision 249).
  - Contributions come with a CLA (decision 305).
  - On publication: add a link to the source code in the application and the portals (AGPL § 13), make the images and the website download public.
- **License check now AGPL-compatible:** the backend and frontend license checks reject licenses that cannot be combined with AGPL-3.0, so nothing incompatible gets in before the switch (part of item 5).
- **Model:**
  - free to use;
  - support and change requests on time and material, by email to `opentenancy@outlook.de`;
  - donations possible, channel decided later.
- **Website kept current:** it becomes a rule like the help.
  - A pull request that adds a "What's new" entry also updates the website, or gets the label `no-website`.
  - CLAUDE.md and `.github/workflows/docs.yml` get the rule.
- **Help and "What's new":** every item with a visible change updates the help (de/en) and adds a "What's new" entry (items 2, 3, 4). Item 1 changes no page of the application; it has the label `no-docs`, apart from a link to the website in the help chapter "Installation and operation".

## Answers (become decisions)
| # | Topic | Answer |
|---|---|---|
| 257 | Plan | Phases 15–17 as on the roadmap; listings and cost rent as investigations first |
| 258 | Open source | AGPL-3.0; published after a longer test phase; contributions with a CLA (decision 305); the license checks are AGPL-compatible |
| 259 | Website | Static site in `website/` (de/en), local for now, hosting named later; imprint: name and postal address of the maintainer (see the imprint page of the website), `opentenancy@outlook.de`; free to use, support on time and material, donations later; download as placeholder until the publication; kept current by rule and check |
| 260 | Login | No shell before the login (fix); Keycloak login theme in the look of the application, without external fonts |
| 261 | Language | Stored per user; new users get the organization language; for portal users the correspondence language of the contact is the portal language (one setting); Keycloak gets the language |
| 262 | Reports | All four tabs in the style of the dashboard; design draft for approval before the implementation |
| 263 | Security | Critical and high findings fixed in the phase; the rest as a report in `docs/security/` and roadmap items |
| 264 | Scans | Dependency, image and secret scans permanently in CI; critical findings fail the build |
| 265 | E2E | Gap analysis and missing flows, portal on phone size, WebKit and Firefox for the core flows, axe checks; no pixel comparisons |
| 266 | Release pipeline | Local check now; the real run with the first (private alpha) release |
| 267 | Document dispatch (Phase 16) | Individual contacts, or all tenants or owners of a property, each sees only their own; email notice without attachment; read confirmation; tags from a selection list; no reply (portal requests); withdrawable, stays in the list as "withdrawn" |
| 268 | Contact notes (Phase 16) | Calls, emails and conversations at property, unit, tenant, owner and lease; emails entered or uploaded as `.eml`, no IMAP for now; one timeline per object with letters, emails and dispatches; staff with `PERSONAL_DATA_READ`, never in the portals; deletion with the contact |
| 269 | Kanban (Phase 16) | Tasks with the columns open, in progress, waiting, done (last 30 days), drag and drop, filters; a second board for tickets with their status |
| 270 | Picture groups (Phase 16) | Group with title, date or period and description at property and unit; one group per picture; optional before/during/after; optional link to ticket and bills; shown to owners in the portal by switch |
| 271 | Property import (Phase 16) | One CSV/Excel file, one row per unit (properties, buildings, units); existing records are skipped and shown in the preview; a template to download |
| 272 | Desktop app (Phase 17) | First a client for an installation (Electron), then a fully local app (bundled PostgreSQL, documents on the file system, local login); replaces the "no desktop app" of ADR-031; alpha builds unsigned; at the publication Windows signing by the SignPath Foundation and macOS with an Apple Developer ID, Homebrew cask in an own tap; Linux AppImage and `.deb` |

The investigations keep their open points: listings (Kleinanzeigen has no open interface; OpenImmo export, exposé and copy-ready ad text first, ImmoScout24 API later; is there a commercial account?) and cost rent (selectable calculation basis: II. BV/NMV 1970/WoBindG, rent from the funding decision, further state rules when a source exists; a real example for the hand-calculated tests).
