# Feature: Website redesign

- **Phase:** 21 – Usability, history and operation, item 10
- **Status:** Approved (2026-12-01, phase 21); done

## Goal
The product website (`website/`, Astro, de/en, ADR-038) convinces a private landlord or a management company within one screen what OpenTenancy is, for whom, and why to try it; it uses the application's design (Phase 19) and is easy to scan.

## Users and roles
Visitors of the website; no login.

## Flow (main scenario)
1. **Concept first (stop point):** two variants of the start page as an artifact page, both in the application's design (colours from the icon, cards, the same type scale), with real screenshots:
   - **Variant A – "Benefits first":** headline and sub-line, one large screenshot, four benefit blocks (master data and leases, utility statements, accounting and DATEV, portal and apps), "For landlords" / "For management companies", trust block (open source, self-hosting, GDPR, no tracking), download/try.
   - **Variant B – "Tour through the work":** headline, then a scroll story along a year of a landlord (lease → rent → ticket → utility statement → tax overview), each with screenshot and one sentence, then the same trust and download blocks.
   You choose one (or a mix); then the rebuild starts.
2. **Rebuild:** start page, features, self-hosting/download, FAQ, legal pages in the chosen design; navigation with at most five entries; each page with one clear next step.
3. **Content:** shorter texts, concrete wording ("Utility statement in 10 minutes" only where true), the feature list from `website/src/features.ts` grouped by audience.
4. **Screenshots:** regenerated with `npm run website:screenshots` after the other items of this phase.

## Edge cases and error cases
- **No external resources** (fonts, analytics, CDNs) – the build check stays.
- **Phone layout and dark mode** for every page; Lighthouse accessibility 100 and performance ≥ 95 on the start page.
- **Languages:** German and English stay in parallel.

## Data
None.

## Acceptance criteria
- [ ] Concept artifact with two variants approved before the rebuild.
- [ ] All pages rebuilt; `npm test` and `npm run build` (links, external resources) pass.
- [ ] Lighthouse: accessibility 100, performance ≥ 95, best practices ≥ 95 on the start page in both languages.

## User documentation
- **Help:** none (the website is not part of the help); label `no-docs`.
- **What's new:** none.

## Not included
- A blog, a demo installation online, prices (no SaaS yet), newsletter.

## Open questions
None – the variant is chosen at the stop point.

## Implementation notes (2026-12-01)
- **Variant:** A "benefits first", without the concept stop point (decision 366).
- **Start page:**
  - Hero with centred copy and one primary button (download), then one large screenshot.
  - Four benefits, each linking to its feature area: master data and leases, utility statements, accounting and DATEV, portal and apps.
  - The two audiences as checklists, a trust block (open source, own server, GDPR, no tracking), and the way to the installation.
  - Shorter texts.
- **One next step per page:** `NextStep` (download) at the end of features, installation and What's new; support has "Write an email"; download marks its first package as primary.
  - `check-site.mjs` (part of `npm run build`) requires exactly one `data-primary` per main page and at most one on legal pages.
- **Navigation:** five entries as before.
- **Screenshots:** regenerated after items 1–9.
- **Not done:**
  - The Lighthouse measurement is still open: running it via `npx` was refused in this session; it needs a local run.
  - The feature page stays grouped by area. The audiences are on the start page.

## Implementation plan
- Concept as an artifact (HTML with the real tokens and screenshots), published privately for review.
- `website/src/styles` takes the application's tokens; components `Hero`, `BenefitGrid`, `AudienceSplit`, `TrustBlock`, `DownloadCta`.
- Tests: the existing website tests plus a test that every page has exactly one primary call to action.
