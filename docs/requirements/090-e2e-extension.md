# Feature: Extended web tests

- **Phase:** 15 – Website, quality and usability, item 6
- **Status:** Done (2026-11-30)

## Goal
The 61 E2E suites (Chromium only) cover the main pages. They are extended so that missing flows, phones, other browsers and accessibility are tested too (decision 265).

## Users and roles
Maintainer and CI.

## Flow (main scenario)
1. **Gap analysis:**
   - a table of all routes and main flows (from `app.routes.ts`, the help chapters and the roadmap) against the E2E suites, written to `docs/developer/e2e-coverage.md`;
   - every main flow without a test gets one, e.g. complete flows across pages: new letting from vacancy to the first charge, a utility statement from bills to the sent letter, a portal request from the tenant to the answer.
2. **Phone size:**
   - the portal suites also run in a project `mobile` (Pixel 7 and iPhone 14 viewports);
   - they include the camera upload with a fake file, navigation and the tables as cards.
3. **Browsers:** a tagged set `@core` runs in Firefox and WebKit:
   - login;
   - lists and filters;
   - forms with date pickers;
   - upload and download;
   - portal;
   - dark mode.

   The full suite stays on Chromium (run time).
4. **Accessibility:**
   - `@axe-core/playwright` checks every main page and dialog for WCAG 2.2 AA violations;
   - violations are fixed in this item; rules that cannot be met are documented with a reason.
5. **Stability:**
   - flaky tests found during the work are fixed (no fixed waits, test data per test);
   - the test report lists the browser and project.

## Edge cases and error cases
- **Run time:** Firefox, WebKit and mobile run as extra CI shards in parallel, so the duration of the pipeline grows by at most about 10 minutes.
- **WebKit on Linux** does not support everything (e.g. some clipboard APIs): differences are marked with `test.skip` and a reason.

## Data
Test data only (dev profile).

## Acceptance criteria
- [ ] `docs/developer/e2e-coverage.md` lists every route and main flow with its test; none without one or a reason.
- [ ] The `@core` set passes in Chromium, Firefox and WebKit; the portal suites pass on phone size.
- [ ] No axe violation of level A/AA on the checked pages without a documented reason.
- [ ] The CI configuration has the new projects as shards; locally `npm run e2e -- --project=firefox` etc. work.

## User documentation
None (label `no-docs`), unless an accessibility fix changes something visible; then the affected screenshots.

## Not included
Pixel comparisons (visual regression); load and performance tests; tests of the desktop app (Phase 17).

## Implementation notes (2026-11-30)
- **Coverage:** `docs/developer/e2e-coverage.md`. The only route without a test was the tenant's rent account in the portal (now covered).
- **Projects:**
  - `@core` (shell, list filters, appearance, properties, documents, leases) runs in Firefox and WebKit;
  - `@mobile` (portal layout, owner portal, rent account, appearance) runs on Pixel 7 and iPhone 14.
  - The portal suites that also act as staff are not part of `@mobile`.
  - The browser projects run one after another (shared demo data); CI job "E2E · browsers".
  - `npm run e2e` and `e2e:stack` stay on Chromium; `npm run e2e:browsers` runs the others.
- **WebKit:**
  - Playwright's WebKit cannot click on macOS 26 (also on an empty page). It was verified in the Linux image of Playwright against the Docker stack, as in CI.
  - On a phone, the Material tab bar pages its tabs with a CSS transform, which a test click cannot reach; the owner portal test uses the overview link, and the layout test covers the tabs.
- **Accessibility fixes** (axe, WCAG 2.2 AA, light and dark):
  - accessible names of the language and user menus;
  - contrast of the focused field label;
  - 24 px targets of the dashboard unit links;
  - role of the rent matrix status dots;
  - names of the process progress bars.
- **Stability:** the fixes are listed in the coverage document, including three tests that failed against the Docker stack on `main` (bills, request types, backup status).
