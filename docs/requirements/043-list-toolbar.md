# Feature: Search, filters and sorting in all lists

- **Phase:** 8 – Usability and quality, item 2
- **Status:** Done

## Goal
Every list can be searched, filtered and sorted in the same way. Today sorting exists in eight lists (partly only on one column), eleven tables cannot be sorted, filters exist in a few lists as different selects and toggles, and the search fields look like foreign bodies (a full outlined form field with label above the table). Afterwards one filter bar sits above every list: a compact search field, filter chips and "reset filters"; all columns that make sense can be sorted; the state is in the URL.

## Users and roles
All staff users; no new permissions (lists show what the user may read today).

## Flow (main scenario)
1. Above the table: a compact search field (magnifier icon, placeholder "Search contacts", clear button, height of a chip row) and the filter chips of the list, e.g. "Status", "Property", "Period".
2. Clicking a chip opens a small menu (single or multiple choice, property autocomplete, period with date pickers and quick choices "this month", "last month", "this year", "last year"); an active chip shows its value ("Status: open, overdue") and has a remove icon.
3. "Reset filters" appears when a filter is active.
4. Column headers can be clicked to sort ascending, descending, back to the default order.
5. Search, filters, sort and page are in the URL (`?q=…&status=OPEN&sort=dueDate,desc&page=2`); reload, browser back and a shared link show the same list.

## Lists and their filters (Q1)
| List | Search | Filters | Sortable columns |
|---|---|---|---|
| Properties | name, address | type (rental, WEG), archived | name, city, units |
| Contacts | name, company, email, phone | type (requirement 045), person/company, archived | name, city, email |
| Leases | tenant, reference, unit | status, property | reference, tenant, property, start, end, rent |
| Rent adjustments | lease, tenant | type, status, property | lease, effective date, new rent, status |
| Payments | purpose, payer, IBAN | status (matched, open, ignored), bank account, period | booking date, amount, payer |
| Bills | vendor, invoice number | property, cost type, status, period | invoice date, amount, vendor |
| Dunning | tenant, lease | level, status, property | date, level, amount |
| Utility statements | name | property, period year, status | period, property, status, deadline |
| Owner statements | owner | property, year, status | period, owner, status |
| Tickets | title, reporter | status, property, assignee, urgent | created, status, title |
| Tasks | title | status, type, assignee, due period | due date, title, type |
| Letters | subject, recipient | template category, status, period | date, subject, recipient |
| Documents | file name, description | category, owner type, period | file name, category, size, date |
| Bulk runs | – | type, status | started, type, status |
| Audit log | object ID | period, user, object type, action | time |
| Users | name, email | role, status | name, email, last login |

Tables inside detail pages (e.g. rent terms, parties) are short and keep their fixed order.

## Edge cases and error cases
- Unknown or invalid values in the URL (e.g. `status=FOO`, `sort=password`) are ignored and removed from the URL, never sent as SQL (backend: whitelist via `SortOptions` and enum parameters, 400 otherwise).
- A filter that makes the page number too large jumps to page 1.
- Changing a filter resets to page 1.
- Narrow screens: the chips wrap into further lines; the search field takes the full width.

## Data
None (query parameters only).

## Implementation plan
- **ADR-025 – List filters:** one toolbar component and typed filter parameters per endpoint; state in the query string; no generic filter expression language.
- **Frontend:**
  - `core/list/list-toolbar.ts`: standalone `pm-list-toolbar` with `search` input, content projection of `pm-filter-chip` children (`single`, `multi`, `property`, `period` variants) and "reset filters".
  - `PagedList` gets `filter(name)` signals and `syncWithUrl(route)` – reads the initial state from `ActivatedRoute.queryParamMap`, writes changes with `router.navigate([], { queryParams, replaceUrl: true })`.
  - Migrate all lists of the table above; remove the old filter selects/toggles; `matSort` on the listed columns.
  - Styles: compact search field (`subscriptSizing="dynamic"`, density -4, no floating label, placeholder instead), chips row with `mat-chip-set`.
- **Backend:** per list endpoint the missing filter parameters (`@RequestParam` enums, `propertyId`, `from`/`to` as ISO dates) and sort keys in `SortOptions`; repository conditions in jOOQ; indexes for new filter columns where needed (e.g. `task(status, due_date)`); `openapi.yaml` regenerated.
- **Tests:** backend integration tests per list for each filter and sort key (including rejection of unknown keys); Vitest for the toolbar, chips and URL sync; E2E: filter leases by status and property, sort payments by amount, reload keeps the state, browser back restores the previous filter.
- **Pull requests:** if too large, (a) toolbar, `PagedList` URL sync, contacts, leases, payments; (b) the remaining lists.

## Implementation notes
- **Part 1 (this pull request):** toolbar, chips and `PagedList` URL synchronization (ADR-025); contacts (kind; sort name, email, city), properties (type rental/WEG, only mine, archived as toggle chips; sort name, city, units), leases (several statuses, property; sort adds end date), payments – tab "All payments" (status, direction, bank account, booking period; sort adds sender), bills (property, cost type, year, status with the preset "Recorded"), documents (category, property, upload period).
- **Part 2:** dunning – tab "Notices sent" (search tenant/reference, level, property, notice date; sort date, level, amount), utility statement runs (search property, property, year, status; sort property, period, deadline), tickets (status with preset "open", priority, property; sort number, priority, reported), tasks (assignee scope, due, type; "done" tab in the URL; sort due date, title), letters (search, channel; sort date; the email tab has its filter without URL), bulk runs (kind), audit log (period, object, action). Users, rent adjustments and owner statements are loaded completely and searched, filtered and sorted in the browser (`core/list/local-page.ts`) with the same toolbar and URL state; bulk runs of rent increases without selection use the leases shown.
- Two lists on one page (payments open/all, letters/emails, dunning drafts/notices): only the main list keeps its state in the URL.
- Bills keep the year filter instead of a free period (as before; the year fits the statement work). The rent column of leases is not sortable (the current rent is computed per lease).
- Sortable number columns align title and arrow to the right; the default order of a list is shown by its sort arrow.

## Acceptance criteria
- [x] Every list of the table has the filter bar with the listed filters and sortable columns.
- [x] Search fields look the same everywhere (compact, icon, clear button) and fit into the bar.
- [x] Filters, search, sorting and page survive reload, browser back and a copied link.
- [x] Invalid URL values are ignored; invalid sort keys are rejected by the API.

## User documentation
Getting started: new section "Searching, filtering and sorting" `{#lists}` with screenshot; the list sections of all chapters mention their filters (one line each); "What's new" entry; screenshots of the lists regenerated (both languages).

## Not included
Saved filter presets, column selection, export of lists (except contacts, 045), full-text search across all lists.

## Open questions
Q1, Q2 – see `phase-8.md`.
