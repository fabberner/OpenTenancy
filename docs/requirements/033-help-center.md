# Feature: Help area and documentation tooling

- **Phase:** 7 – User documentation, item 1
- **Status:** Done

## Goal
Users open a help inside the application, in their UI language, find the chapter they need (menu, search or "?" on a page) and read illustrated step-by-step instructions. Developers can add and update chapters and screenshots with little effort, and CI catches missing translations and broken links.

## Users and roles
All logged-in staff users (every role) read the help. Portal users get their own help in the portal (requirement 041, Q1). Nobody edits the help in the application; it is maintained in the repository.

## Flow (main scenario)
1. The user clicks the new last menu item **Help** (below "Settings").
2. `/help` shows the chapter "Getting started"; the left column lists the chapters in groups (Getting started, Master data, Leases, Payments, Utility costs, Operations, Management, WEG, Portals, Glossary).
3. The user opens a chapter (`/help/<chapter>`); on wide screens the right column shows its table of contents; clicking a heading scrolls there and updates the URL (`/help/leases#deposit`).
4. The search field lists matching sections of all chapters of the current language; a click opens the section.
5. A "?" button in the header of a page opens the matching section (added per chapter in items 2–9).
6. Switching the UI language reloads the chapter at the same anchor.

## Chapter "Getting started" (content of this item)
- Logging in and out, the demo logins (development installation only), organization and roles in short.
- Layout: menu, toolbar, language, dashboard as start page, lists (paging, sorting, filters), forms (saving, validation messages, concurrent changes "changed by someone else in the meantime").
- Roles and what they may do (overview table ADMIN, MANAGER, CLERK, ACCOUNTANT, READONLY; details in chapter "Users and roles", item 7).
- Typical first steps of a new organization: settings and bank accounts → property with buildings and units → contacts → owners → lease → charges → payments.
- Glossary chapter (German ↔ English terms).

## Chapter "What's new" (content of this item, Q9)
- Release notes, newest first: one entry per phase for Phases 0–6 and for Phase 7, from then on one entry per merged user-visible change, grouped by date; each entry says what changed for the user and links to the chapter.
- Entries are Markdown sections in `whats-new.md` (both languages) with the date as anchor (`## 2026-11-20 – Help and user documentation {#2026-11-20}`); the consistency test checks the anchors and the order (newest first).
- Staff only (not shown in the portal).

## Edge cases and error cases
- Unknown chapter or anchor → "Chapter not found" with a link to the overview; unknown anchor opens the chapter at the top.
- Chapter file cannot be loaded (network) → error message with "Try again".
- Very narrow screens: chapter list as select, no table of contents column, images scale to the width, tables scroll horizontally.
- Printing a chapter: only the content is printed.

## Data
No backend or database changes. New files:
- `frontend/public/help/{de,en}/<chapter>.md`, `frontend/public/help/images/{de,en}/<chapter>-<name>.png`
- `frontend/src/app/help/help-chapters.ts` – chapter list (id, group, icon, audience `STAFF` / `PORTAL`)

## Implementation plan
- **Dependency:** `ngx-markdown` 22.x and `marked` (peer dependency, 17 or 18); no optional peers (Mermaid, KaTeX, Prism, emoji). `provideMarkdown({ loader: HttpClient, sanitize: SecurityContext.HTML })` in `app.config.ts`.
- **Help area (`frontend/src/app/help/`):** `HelpPage` (route `help` and `help/:chapter`, lazy loaded), chapter list, `<markdown [src]>` for the chapter, table of contents built from the rendered headings, search (`HelpSearchService` loads the chapters of the current language once, splits them into sections by heading and searches titles and text, case- and umlaut-insensitive), "not found" and error states, print stylesheet.
- **Markdown extensions (`help-markdown.ts`):** heading anchors `{#id}` (rendered as `id`, text without the suffix); relative links `other-chapter.md#anchor` → router links `/help/other-chapter#anchor`; images relative to `help/images/<language>/`, `loading="lazy"`; tables wrapped for horizontal scrolling; hidden comments stay hidden.
- **Navigation:** `SECONDARY_NAVIGATION` gets `{ path: 'help', icon: 'help' }` after `settings`; Transloco keys `nav.help`, `help.*` (chapter titles, groups, search, errors) in `en.json` and `de.json`.
- **Context help:** reusable `HelpLinkComponent` (`<app-help-link chapter="leases" anchor="deposit" />`, "?" icon button with tooltip "Help"), placed in the page headers in items 2–9.
- **Screenshot tooling:** Playwright project `help-screenshots` in `playwright.config.ts` (test dir `frontend/help-screenshots/`, not matched by `npm run e2e`), helper `shoot(page, chapter, name, { locator, highlight })` that switches the language, waits for the page to settle, optionally frames the element and stores `public/help/images/<language>/<chapter>-<name>.png`; script `npm run help:screenshots` (all) with `-- --grep <chapter>` for one chapter. Uses the login helpers of the E2E tests and the demo users.
- **Consistency test (`help-content.spec.ts`, Vitest, runs in `npm run test:ci`):** reads the files from disk and checks for every chapter of `help-chapters.ts`: file exists in `de` and `en`; same list of anchors in the same order; every image reference exists in the folder of the same language; every link to a chapter or anchor exists; every `HelpLinkComponent` usage in the templates points to an existing chapter and anchor (scan of `*.html`); no file in the help folder is unused.
- **CI check (Q8):** job step in `.github/workflows/ci.yml` on pull requests: if files under `frontend/src/app/pages/**` or `frontend/public/i18n/**` changed and none under `frontend/public/help/**`, fail with a hint, unless the pull request has the label `no-docs`.
- **Rules:** CLAUDE.md (conventions: help files, chapter structure, screenshots, "every user-visible change updates the help in both languages in the same PR"; commands: `npm run help:screenshots`), `docs/requirements/_template.md` gets the section "User documentation", `docs/roadmap.md` procedures mention the help, ADR-022 in `docs/decisions.md`.
- **Tests:** Vitest for the Markdown extensions (anchors, links, images), the search (umlauts, several hits per chapter, language switch), the help page (chapter loading, not found, error, language switch keeps the anchor), the consistency test itself with a broken example; E2E: menu item "Help" opens "Getting started", search finds a section, the language switch shows the German chapter.

## Acceptance criteria
- [x] The menu shows "Help" as the last item; it opens the chapter "Getting started" in the UI language.
- [x] Chapters, table of contents, anchors in the URL, search and print work in German and English.
- [x] `npm run help:screenshots -- --grep getting-started` regenerates the screenshots of that chapter in both languages.
- [x] CI fails when a chapter is missing in one language, anchors differ, or an image or link is broken.
- [x] CI fails when a pull request changes pages or UI texts without the help and without the label `no-docs`.
- [x] The help loads no resources from outside the application.
- [x] "What's new" lists Phases 0–7, newest first, with links to the chapters.

## Implementation notes
- **Paths:** the files live in `frontend/public/help-content/` instead of `public/help/`: a folder `help/` would collide with the route `/help` (nginx would answer a reload of `/help` with the directory). nginx serves `/help-content/` with `Cache-Control: no-cache`, since images keep their names when they change.
- **Rendering:** `provideMarkdown` sits in the lazily loaded `help.routes.ts`, so ngx-markdown and marked (≈ 80 kB) are not part of the start bundle; the optional packages of ngx-markdown are `externalDependencies` in `angular.json` (otherwise the dev server fails to resolve them). Angular's sanitizer removes `id` attributes, so `enhanceRenderedHelp` turns the `{#id}` suffix into ids after rendering; hidden comments are removed before rendering. Chapter links are handled by the router (host click listener), so the page is not reloaded.
- **Inputs from the route:** `helpArea` and `helpAudiences` are route data (component input binding); absent values mean staff help with all sections.
- **Search:** `HelpContentService` loads all chapters of the area once per language and searches sections (title hits first, all words required, case, accents and ß ignored, at most 20 hits).
- **Screenshots:** `playwright-help.config.ts` starts the backend with `bootTestRun` and profile `dev` (fresh PostgreSQL container with the demo data), so screenshots never show E2E leftovers; the browser locale makes the Keycloak login page appear in the language of the screenshot.
- **Consistency test** `help-content.spec.ts` reads the files with `node:fs` (`@types/node` for the specs only).
- **Docs check:** own workflow `.github/workflows/docs.yml` (triggered also by labelling, so adding `no-docs` re-runs only this check); the label `no-docs` exists in the repository.
- **Context help** in this item: the Overview links to "Getting started" › "The screen at a glance"; the chapters of items 2–9 add their buttons.
- **Bundle budget:** the initial bundle was already above the 900 kB warning before this item (1.00 MB); the help adds ≈ 25 kB to it (menu entry, routes).

## User documentation
Chapters "Getting started", "Glossary" and "What's new" (both languages) with screenshots of the login, the dashboard, the menu and a list with filters.

## Not included
Editing the help in the application, versions of the help, videos, interactive tours (noted under "Later"), other languages, a public help site (Q9).

## Open questions
Q1–Q10 – see `phase-7.md`.
