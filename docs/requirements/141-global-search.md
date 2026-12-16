# Feature: Global search

- **Phase:** 22 – One interface and global search, item 11
- **Status:** Implemented (2026-12-03, phase 22; design of 2026-12-02: https://claude.ai/artifact/EX4m8ABW3uy8PZw5FzxB7Z); done

## Goal
One search field in the header finds properties, units, contacts, leases, tickets, requests and documents from anywhere, opens them with the keyboard and offers matching actions.

## Users and roles
- **Staff:** all roles; results only for records the role may see (decision 376).
- **Portal users:** a small search over their own documents, requests and damage reports (decision 377).

## Flow (main scenario)
1. **Open:** search field in the header (desktop: centred, placeholder "Search … /"); the key `/` or a click opens the panel; the page behind is dimmed. Phones: a search icon in the header opens a full-screen search with a back arrow.
2. **Type:** from 2 characters, results after 200 ms pause, grouped by kind – Properties, Units, Contacts, Leases, Tickets, Requests, Documents – at most 5 per group, the hit highlighted, a second line with address or status.
3. **Filter chips:** All, Properties, Contacts, Leases, Tickets, Documents (and Units, Requests in "More").
4. **Keyboard:** ↑/↓ select, Enter opens, Ctrl/Cmd+Enter opens in a new tab, Esc closes; footer shows the keys and "Show all n results" (a result page with paging per kind).
5. **Actions:** below the results, actions for the best hit, e.g. "New ticket for Wohnanlage Lindenhof", "Write letter to Schulz, Jonas", "Record payment for M-000001" (only those the user may do).
6. **Recently opened:** with an empty field the panel lists the last 8 opened records; stored only in the browser (local storage, per user and installation) – no table on the server (decision 378).
7. **What is searched (decision 379):** properties (name, street, city, zip), units (name, property), contacts (name, company; email, phone and IBAN only with `PERSONAL_DATA_READ`), leases (number, tenant names, property), tickets (number, title), requests (number, kind, requester), documents (title and file name – not the text of the PDFs).

## Edge cases and error cases
- **No hits:** "Nothing found for 'xyz'" and the actions that still fit (e.g. "New contact 'xyz'").
- **Archived records:** found, marked "archived", listed after the active ones.
- **Umlauts and spelling:** case and accent insensitive (`unaccent`, `ILIKE`); "strasse" finds "Straße".
- **Many hits:** ranking by exact start of a word first, then contains; limit per group.

## Data
- Search runs against the existing tables with `pg_trgm` trigram indexes on the searched columns (changeset: extension `pg_trgm`, `unaccent`, an immutable `pm_unaccent` function, GIN indexes). RLS keeps the tenant isolation.
- No new tables. The browser keeps the recent list.

## Acceptance criteria
- [x] `GET /api/v1/search?q=&kinds=&limit=` returns grouped hits; integration tests for each kind, for tenant isolation and for the personal-data rule.
- [x] Response under 300 ms for 10,000 contacts and 2,000 properties (performance test with generated data, reported in the PR).
- [x] Keyboard flow and actions (E2E); phone full-screen search (E2E `@mobile`).
- [x] Portal search shows only the own records (integration test with two tenants).
- [x] axe green for the panel (dialog role, labelled results list, live region for the count).

## User documentation
- **Help:** new chapter "Search" (staff) with screenshots desktop and phone; portal chapters: "Search".
- **What's new:** "Global search".
- **Website:** feature list and a screenshot.

## Not included
- Full-text search in documents; saved searches; search in letters' text.

## Open questions
None.

## Implementation plan
- **Backend:** module `search` (package `org.opentenancy.search`) with one provider per kind in the owning modules (`SearchProvider` interface in `shared`), each a jOOQ query with permission check; `SearchController` merges and ranks. ADR-046 (search with PostgreSQL trigrams instead of a search engine).
- **Frontend:** `core/search/search-panel.ts` (CDK overlay), `search.service.ts`, `recent-records.ts` (records visits on detail pages through the page header of item 3), result page `/search`.
- **Portal:** `GET /api/v1/portal/search` with the same structure over the portal's own documents, requests and tickets.

## Implementation notes (2026-12-03)
- **Backend:** one read-only `SearchRepository` in the module `search` instead of one provider per module (ADR-046); requests are found by requester and property, not by a number (requests have none).
- **Performance:** 10,000 contacts and 2,000 properties: about 50 ms (`SearchIntegrationTest.answersQuicklyWithManyRecords`).
- **Panel:** a Material dialog (focus trap, `role="dialog"`, dimmed page) instead of a bare CDK overlay; all kinds as chips in one scrolling row instead of "More".
- **Actions:** "New ticket for …" (property) and "Write letter to …" (contact, lease). "Record payment" and "New contact 'xyz'" were left out: the payment dialog needs an account and a booking context the search does not have, and the contact form has no prefill. Both can follow with a deep link.
- **Recently opened:** the page header reports the record of a detail page with its title; stored per user in `localStorage` (`pm.search.recent.<userId>`).
