# Feature: Consistent navigation in tables and tabs

- **Phase:** 22 – One interface and global search, item 4
- **Status:** Approved (2026-12-02, phase 22); done

## Goal
Tables, tabs and areas behave the same everywhere: a click anywhere on a row opens it, related pages are tabs, every list can be searched.

## Users and roles
All staff and portal users.

## Flow (main scenario)
1. **Whole rows open the record** in all tables with a detail page (requests, leases, contacts, properties, payments with a detail, bills, letters, emails, tasks, processes, documents …). The first column keeps the real link for keyboard and "open in new tab"; buttons and checkboxes in a row keep their own action. Middle click and Ctrl/Cmd click open a new tab. (Tickets already do this, requirement 121.)
2. **Accounting as tabs:** payments, open items and dunning, bills, utility statements, owner statements, deposits, loans, tax overview and DATEV become one area with a tab bar (`mat-tab-nav-bar`, routed – the URLs stay); the links on the payments page go. On phones the bar scrolls.
3. **No double tab rows:** where a page has groups with sub-tabs (lease, property, unit, contact – requirement 123), the sub-level is shown as a segmented button row below the group title instead of a second tab bar; there is no sub-tab called "Overview" under the group "Overview".
4. **Ticket "Course":** the comment list on the ticket page is called "Course" (de "Verlauf"), newest first, with the comment field below the heading as a single line that grows when focused – distinct from the "History" panel of changes.
5. **Letters area:**
   - "Letters": the filter "Channel" becomes "Sent by" (post, email); 16 px between search field and tabs.
   - "Email outbox" (until now "Emails"): search field, filters (status, kind), and a click opens the email with recipient, subject, text, attachments and status; failed emails can be sent again (as today from the row).
   - "Templates": search field and filters for language and category.

## Edge cases and error cases
- **Text selection in a row:** selecting text does not open the record (a click only counts without a drag).
- **Rows without detail** (e.g. ledger lines): no pointer cursor, nothing happens.

## Data
None; the email outbox detail uses the existing email record (`GET /api/v1/emails/{id}` added if missing).

## Acceptance criteria
- [ ] A shared `pmRowLink` directive is used by every table with a detail page; a unit test finds no `mat-row` with a detail route without it.
- [ ] Accounting shows one tab bar on all its subpages; deep links still work (E2E).
- [ ] The lease page has one tab bar; the sub-level is a segmented row.
- [ ] Email outbox: search, filter, open an email (E2E).
- [ ] Templates: search and filter by language and category (E2E).

## User documentation
- **Help:** "Getting started › Lists" (whole rows), "Payments" and the other accounting chapters (tab bar, screenshots), "Letters" (sent by, email outbox, template filters), "Tickets" (course).
- **What's new:** "Open rows with one click, accounting as tabs, email outbox".

## Not included
- New accounting functions; free bookings.

## Open questions
None.

## Implementation plan
- `core/list/row-link.directive.ts` (click without drag, middle/Ctrl click, keyboard stays on the first-column link); apply to all tables.
- `pages/accounting/accounting-shell.ts` with routed tabs as parent route of the accounting routes.
- `core/tabs`: segmented sub-level for grouped tabs.
- Ticket detail template; letters page: filters, `email-detail-page.ts`, template filters (backend list filters `language`, `category` if missing).

## Implementation notes (2026-12-02)
- **Whole rows:** `core/list/row-link.directive.ts` (`pmRowLink`) follows the first link of the row; buttons, inputs and links keep their action, text selection does not open, Ctrl/Cmd/Shift and middle click open a new tab. Used on 15 tables whose first link is the record (requests, processes, ticket and request sections, lease summary, units of a property, ownerships, unit leases, statement deadlines, rent adjustments, dunning open items, community statements and accounts, bulk run items, handover protocols); lists that already opened rows keep their handler. Tables whose first link is another record (tasks, bills) are left out.
- **Accounting:** `pm-accounting-tabs` – a bar of links in the look of tabs at the top of all nine accounting pages (the addresses stay; the `to-…` test ids moved to the tabs). A Material tab nav bar was tried first; with nine tabs its paging hid the last tabs from clicks, so the bar wraps on wide screens and scrolls on phones.
- **One tab bar:** the tabs of a group are segments (`role="tab"`, check mark on the chosen one); the lease's sub-tab "Overview" is now "Contract".
- **Ticket course:** "Course" (de "Verlauf"), newest first; the comment field grows from one line.
- **Letters:** filter "Sent by"; tab "Email outbox" with search (subject, recipient – backend `q`), filters status and kind, a dialog with text and attachments (`GET /api/v1/emails/{id}`); templates searched and filtered by language and category in the browser.
- **Also fixed:** `pm-list-toolbar` was an inline element, so the space above a toolbar at the top of a tab had no effect (the reported "search field too close to the tabs").
