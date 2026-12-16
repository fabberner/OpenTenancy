# Feature: Interface guideline and automatic checks

- **Phase:** 41 – Portal, phone and interface guideline, item 3
- **Status:** Approved 2026-12-09 (decision 571; review proposal F2); done

## Goal
The rules of phases 39 and 40 stay true for new pages: they are written down, visible on one page and checked automatically.

## Users and roles
Developers; indirectly all users.

## Flow (main scenario)
1. **Guideline:** `docs/developer/ui-guidelines.md` – page structure, building blocks with when to use them, measures, wording rule, phone rules; linked from CLAUDE.md ("Frontend" section).
2. **Building-blocks page:** `/dev/building-blocks`, only in dev builds (planned since requirement 133): page header with "More", segments, list toolbar, view switch, status tones, notices, empty state, info card, row actions, dialog sizes – in light and dark mode.
3. **E2E walk** (`e2e/interface-walk.spec.ts`, tag `@core`): visits every page reachable by links (one per route pattern) as admin, tenant and owner at 1,440 and 390 px and fails on: no page header, more than one filled button in it, two tab rows, sideways scrolling of the page, a table not on the card surface.

## Edge cases and error cases
- **Pages that need data to appear** (e.g. a meeting): the walk reports routes it could not reach; the list is kept in the test.

## Data
None.

## Acceptance criteria
- [x] The walk runs green on the demo data (locally; in `ci-local.sh` with the Chromium E2E job).
- [x] CLAUDE.md links the guideline.

## User documentation
None (developer documentation only); label `no-docs`, `no-website`.

## Not included
- Visual regression tests with reference images.

## Open questions
None.

## Implementation plan
- The crawler of the review of December 2026 as a Playwright test; route list from `app.routes.ts` for the report of unreached routes.

## Implementation notes (2026-12-09)
- **Guideline:** `docs/developer/ui-guidelines.md` – page structure, building blocks with their rules, measures, wording, phones and the checks; linked from CLAUDE.md (Conventions).
- **Building-blocks page:** `pages/dev/building-blocks-page.ts` at `/dev/building-blocks`.
  - The route is behind `ngDevMode`, which the production build sets to `false`, so the page is not in the production bundle (checked).
  - `isDevMode()` would have kept it.
  - It shows page header with "More", segments, segment tabs, list toolbar with filter chip and view switch, a table with phone cards and row actions, the card list of the portal, the five status tones, the four notices, the empty state, an info card, the three dialog sizes and the messages.
  - Light and dark mode switch on the page.
- **E2E walk** `e2e/interface-walk.spec.ts` (`@core`), one test with a step per user:
  - It follows `<a>` links as admin, tenant and owner, one page per route pattern from `app.routes.ts`.
  - It checks each page at 1,440 and 390 px; the run takes about 2 minutes.
  - It reports routes no link reaches; the 18 known ones are listed with their reasons: redirects, entry points outside links, and detail pages opened by row clicks.
- **Found and fixed by the walk:**
  - a link to the missing route `/accounting/payments` on the property page (bank accounts);
  - second tab rows on the template and letter layout pages (now segment tabs);
  - plain tables without the card surface (portal community, house money account, consumption, metering units, loans, loan plan, service contract amounts and bills), now `pm-table`;
  - the audit log entries, now on the card surface.
- **CI:** the walk runs with the Chromium E2E shards of `ci.yml` and therefore in `scripts/ci-local.sh`, and as `@core` in the browser job.
