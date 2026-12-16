# Feature: Product website

- **Phase:** 15 – Website, quality and usability, item 1
- **Status:** Done (2026-11-29)

## Goal
- **Present the product:** private landlords and property management companies see what the PropertyManager does, how it is installed and how it is supported.
- **Download later:** after the test phase they can download it there for free (open source, AGPL-3.0, decision 258).
- **Up to date:** the website stays current with every new feature (decision 259).

## Users and roles
- **Visitors:** no login, no cookies, no tracking.
- **Maintainer:** builds and previews the site locally; publishes it later on a host named then.

## Flow (main scenario)
1. `cd website && npm run dev` shows the site on `http://localhost:4321`; `npm run build` writes static files to `website/dist`.
2. **Pages (German and English, language switch, German default for `/`):**
   - **Home:** what it is for, the main benefits, screenshots, "free to use";
   - **Features:** one section per area, from master data to self-hosting, with screenshots:
     - master data;
     - leases and payments;
     - utility and heating statements;
     - WEG;
     - operations, tasks and processes;
     - portals;
     - reports and finances;
     - templates and letters;
     - self-hosting and backups;
   - **Installation:** requirements, the self-hosting package (NAS, own server), link to the handbook;
   - **Download:** placeholder "available after the test phase" with the planned channels (installation package, later desktop apps);
   - **Support:** free use; support and change requests on time and material via `opentenancy@outlook.de`; donations "coming soon";
   - **What's new:** generated from `frontend/public/help-content/{de,en}/whats-new.md`, so it never differs from the application;
   - **Imprint (§ 5 DDG):** name and postal address of the maintainer (see the imprint page of the website), `opentenancy@outlook.de`;
   - **Privacy policy:** no cookies, no tracking, no external requests; the hosting provider is added when the host is known.
3. **Screenshots:**
   - `npm run website:screenshots` in `frontend/` (Playwright, same mechanism as the help screenshots) writes light and dark screenshots with demo data to `website/src/assets/screenshots/{de,en}/`.
   - The website shows the one matching the visitor's appearance.

## Edge cases and error cases
- **Link check:** the build fails on a broken internal link or a missing screenshot.
- **No personal data in the screenshots:** only the demo data of the dev profile.
- **Accessibility:** works without JavaScript, readable on phones, keyboard usable.

## Data
None in the application. Content as Markdown/Astro files in `website/src/`.

## Technical design (ADR-038)
- **Generator:** [Astro](https://astro.build) (MIT), static output without client JavaScript, i18n routing (`/de/…`, `/en/…`).
- **Own package:**
  - `website/package.json` with its own lock file and the same Node version (`.nvmrc`);
  - the license check (`npm run licenses:check`) and notices like the frontend.
- **Look:** the colours of the application (Material 3 tokens), Roboto from `@fontsource/roboto` (self-hosted), light and dark mode.
- **Kept current:**
  - CLAUDE.md gets the rule: a pull request with a new "What's new" entry updates `website/` or gets the label `no-website`.
  - `.github/workflows/docs.yml` gets a second job that checks this.
- **CI:** a job "Website · build" (build, link check, license check). Its first run on GitHub follows when Actions works again.

## Acceptance criteria
- [ ] `npm run build` in `website/` builds all pages in both languages without warnings; the link check passes.
- [ ] Every feature area has a description and at least one screenshot in both languages, light and dark.
- [ ] "What's new" on the website equals the help chapter of the same commit.
- [ ] The site makes no external request (checked in the build: no `http(s)://` assets outside the site).
- [ ] The imprint contains name, address and email; the privacy policy states no cookies and no tracking.
- [ ] The docs check fails for a pull request that adds a "What's new" entry without a website change and without the label `no-website`.

## User documentation
- The help chapter "Installation and operation" gets a sentence on the website (link once it is published).
- No "What's new" entry, because the application does not change; label `no-docs` otherwise.

## Not included
- Hosting, domain and publication (named by the maintainer later).
- Public download, donation channel: placeholders until the publication.
- Contact form (needs a server), newsletter, analytics.
