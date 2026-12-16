# Feature: Status, notices, empty sections and tables

- **Phase:** 39 – Fixes and foundations of the interface, item 3
- **Status:** Approved 2026-12-09 (decisions 557–560; review proposals C2, C3, C4, C11); done

## Goal
Status values, notices and empty sections look the same on every page, and every table sits on the same surface.

## Users and roles
All staff, tenants and owners.

## Flow (main scenario)
1. **Status (decision 557):** `pm-status` with `tone` (neutral, info, success, warning, error), optional icon, text. One file `core/status/status-tones.ts` maps each status value to a tone (lease, ticket, request, process, deadline, inspection, listing, deposit, user, template …). Used in every status column and header; plain-text status (re-letting, deposits, users) and the outlined grey chips ("No lease", "Commitment expired") move to it. Roles of users stay labels, not status.
2. **Notices (decision 558):** `pm-notice` with `tone` (info, warning, error, success), icon by tone, text and optional link or action. The 29 local `.warning` and 48 `.error` styles of components move to it; validation errors at fields stay `mat-error`. A hint that blocks nothing (e.g. "No owner recorded for this unit") is info, not red.
3. **Empty sections (decision 559):** every section and card without content uses `pm-empty-state` (icon, one sentence, optional button); tables keep their no-data row in the same look (`pm-empty-row`). The inbox and the portal lists use it too. The page navigation of lists appears only with more than one page.
4. **Tables (decision 560):** every `mat-table` gets the shared card surface (deposits, tax overview and the other exceptions).

## Edge cases and error cases
- **A status the map does not know:** neutral tone (and a unit test lists the status enums of the API so new values are noticed).

## Data
None.

## Acceptance criteria
- [ ] Unit test: every status enum of the API has a tone.
- [ ] Source test: no translation key ending in `.empty`, `.none` or `.no…` is shown outside `pm-empty-state`/`pm-empty-row` (list of justified exceptions in the test).
- [ ] Source test: no local `.warning`/`.error` class in components (also stylelint).
- [ ] E2E (axe): contrast of all tones in light and dark mode.

## User documentation
- **Help:** "Getting started › How pages are built": status, notices, empty sections; screenshots of all changed pages.
- **What's new:** "One look for status, notices and empty sections".

## Not included
- KPI tiles (postponed).

## Open questions
None.

## Implementation plan
- `core/status/status.ts` + `status-tones.ts`, `core/layout/notice.ts`, `core/layout/empty-row.ts`; tones as `--pm-tone-*` tokens on top of the Material palette (light, dark, high contrast).
- Move module by module; the portal pages too.

## Implementation notes (2026-12-09)
- **Status:**
  - `core/status/status.ts` (`pm-status` with `value` and optional `domain`, or a given `tone`, optional icon) and `core/status/status-tones.ts`: one map by value, with overrides for contractor orders, direct debits, dunning, applicants, meetings, keys, imports and confirmations.
  - The tones success and warning are `--pm-tone-*` tokens (at least 7:1 in both modes); info, neutral and error use the containers of the theme.
  - Moved: leases, tickets, requests, processes, transfers, units, ownerships, listings, deposits, users, deadlines, letters and the email outbox, bulk runs, document templates, process templates, contractor orders, confirmations, SEPA mandates, sales, handover protocols, portal tickets and requests.
  - The shared files `lease-`, `request-` and `process-status.scss` are gone; `ticket-status.scss` keeps the priorities.
  - Not moved:
    - the rows of the import dialogs (row highlighting);
    - the dots of the rent matrix (legend);
    - the public contractor page.
- **Notices:** `core/layout/notice.ts` (`pm-notice`, tones info, warning, error, success). 132 paragraphs moved, a leading icon taken over as `icon`, dead local rules removed. Kept: the state banners of the offline site inspection and the progress of the Paperless export.
- **Empty sections:** 69 paragraphs moved to `pm-empty-state`. Table rows without entries (`td.mat-cell.empty`, 57 tables) get its look globally (icon, muted text). Inline "none" texts inside sentences or table cells stay text.
- **Tables:** `table.pm-table` gives plain tables the surface and lines of `mat-table`; used by deposits and the tax overview. Tables inside report cards and dialogs keep their own look.
- **Colours:** the dashboard and the backup status take the tone tokens; their exceptions in the rules test are gone.
- **Rules test:** notices only with `pm-notice` and empty sections only with `pm-empty-state` (`core/interface-rules.spec.ts`); every API status value has a tone (`status.spec.ts`).
