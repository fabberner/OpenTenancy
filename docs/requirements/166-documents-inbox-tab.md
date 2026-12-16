# Feature: Paperless inbox as a tab of "Documents"

- **Phase:** 30 – Document full text, text recognition and export to Paperless-ngx, item 1
- **Status:** Done (2026-12-05, phase 30), approved 2026-12-05 (decisions 438, 439)

## Goal
The Paperless inbox is part of "Documents" instead of a menu entry of its own: everything about documents is in one place, and the navigation does not grow with an optional integration.

## Users and roles
As requirement 164: the tab "Inbox" for users with `DOCUMENT_INBOX` (ADMIN, MANAGER, CLERK, ACCOUNTANT) when the organization has a Paperless connection. Everybody else sees "Documents" as before, without tabs.

## Flow (main scenario)
1. The menu entry "Paperless" disappears. The entry "Documents" shows the number of waiting inbox documents as badge (only with connection and permission).
2. The page "Documents" (`/documents`) has two tabs: "All documents" (the existing list) and "Inbox" with the count. The tab is part of the URL (`/documents?tab=inbox`), so links and the back button work.
3. The inbox tab shows the existing inbox (requirement 164) unchanged except the search: it uses the list toolbar (`pm-list-toolbar`) of the other lists, so field, icon, size and placement are the same.
4. `/document-inbox` (old bookmarks, notification links, emails) redirects to `/documents?tab=inbox`; the notification kind `DOCUMENT_INBOX_NEW` links to the new path.

## Edge cases and error cases
- **Connection removed while the tab is open:** the tab disappears on the next status refresh, the page falls back to "All documents".
- **User without "All documents" access:** every role that has `DOCUMENT_INBOX` also sees the document list; READONLY has no inbox and sees no tabs.
- **Phone:** the tabs scroll horizontally like other tab pages.

## Data
None.

## Acceptance criteria
- [x] No "Paperless" navigation entry; the "Documents" entry carries the badge (Vitest, E2E).
- [x] Tabs only with connection and `DOCUMENT_INBOX` (Vitest for connected / not connected / READONLY).
- [x] `/document-inbox` redirects to `/documents?tab=inbox` (Vitest router test, E2E).
- [x] The inbox search is a `pm-list-toolbar` (Vitest).
- [x] The existing E2E `paperless.spec.ts` runs against the new location.

## User documentation
- **Help:** "Paperless-ngx" and "Documents" (tab "Inbox"), "Notifications" link target; screenshots of the inbox renewed.
- **What's new:** "Paperless inbox now in Documents".
- **Website:** screenshot of the inbox.

## Not included
Changes to the inbox itself.

## Implementation plan
1. **Frontend:** `documents-page` gets `mat-tab-nav-bar` with query parameter `tab`; the inbox page component becomes the content of the tab (kept as component, imported lazily); navigation entry removed from `app.ts`, badge moved to `documents`; route `document-inbox` → `redirectTo`.
2. **Backend:** `NotificationKind.DOCUMENT_INBOX_NEW` path `/documents?tab=inbox`; email texts unchanged.
3. **Tests, help, screenshots** as above.

## Implementation notes
- The inbox component (`pm-document-inbox`) is loaded with `@defer` inside the tab, so "Documents" does not load the inbox code without a connection.
- `pm-list-toolbar` takes a `SearchableList` (search text, active filters, search, reset) instead of a `PagedList`; the inbox passes a small adapter with a 300 ms pause before it asks Paperless.
- The inbox tab has its own help link and "Fetch now" in the toolbar row; the page title is "Documents".
- `/document-inbox` redirects with a route function; the notification and its email link go to `/documents?tab=inbox`.
- The website has no screenshot of the inbox and its feature text still fits; the PR carries `no-website`.
