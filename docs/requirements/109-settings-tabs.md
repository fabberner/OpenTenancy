# Feature: Settings grouped as tabs

- **Phase:** 19 – Design and usability, item 2
- **Status:** Implemented (2026-12-01); done

## Goal
- **Today:** the page "Settings" has the organization's name and letter settings at the top and below it a row of links: users, backup, audit log, DATEV, letter layout, document templates, process templates, selection lists, cost types. Every link leaves the page.
- **Afterwards:** the settings are one page with tabs; each group has a tab with an icon, and the address of each tab can be bookmarked.

## Users and roles
- **Unchanged:** the same permissions as today decide which tabs are shown. A tab with no visible content is hidden; for example "Users & access" is shown only with `canAdministerUsers`.

## Flow
1. **"Settings"** in the navigation opens the first tab the user may see.
2. **Tabs (Q-S1):**

   | Tab | Icon | Content |
   |---|---|---|
   | Organization | `domain` | name, letters (reply-to address, …) |
   | Users & access | `group` | users and roles; portal settings that are organization-wide |
   | Templates | `description` | letter layout, document templates, process templates |
   | Lists | `list` | selection lists, cost types |
   | Operation | `dns` | backup status, audit log |
3. **A tab with several pages** shows them as a second row of tabs or as a list on the left on wide screens; the concept page of item 1 decides.
4. **Addresses:**
   - The tabs are child routes: `/settings/organization`, `/settings/users`, `/settings/templates/…`, `/settings/lists/…`, `/settings/operation/…`.
   - The old addresses (`/settings/cost-types`, `/settings/audit-log`, …) redirect to them, so links in help, emails and bookmarks keep working.
5. **DATEV:** the export already lives under Accounting (`/accounting/datev`); its link leaves the settings.

## Edge cases and error cases
- **Unsaved changes:**
  - Changes in the organization form are not lost silently when switching tabs. The existing "unsaved changes" guard applies, if the form has one; otherwise one is added.
  - Templates and letter layout keep their own save buttons.
- **Narrow screens:** the tab bar scrolls horizontally (Material default); the second level becomes a select field.
- **Desktop app (local):** backup and email have their own windows in the desktop app (requirement 100). The tab "Operation" shows only what the server installation offers today.

## Data
None.

## Acceptance criteria
- [ ] Settings open as tabs; no row of links at the bottom.
- [ ] Each tab has an icon and its own address; reload keeps the tab.
- [ ] Old addresses redirect.
- [ ] Each role sees exactly the tabs whose content it may see (unit test per role, E2E for ADMIN and CLERK).
- [ ] Help links to the settings (`<pm-help-link>`, links in chapters) point to the right tab.

## User documentation
- **Help:** "Organization settings" and the chapters that describe a way to a settings page ("Settings › Cost types" becomes "Settings › Lists › Cost types"), both languages, with screenshots.
- **What's new:** "Settings in tabs".

## Not included
- New settings.
- Personal settings (theme and language live in the user menu, item 4).

## Open questions
Q-S1, see `phase-19.md`.

## Implementation plan
- **Routing:** `settings` gets a shell component `SettingsPage` with `mat-tab-nav-bar` and `<router-outlet>`. The existing pages become child routes unchanged; `organization-settings-page` loses its link section; redirects are added for the old paths.
- **Visibility:** each tab's visibility comes from `CurrentUserService`.
- **Tests:** unit tests for the visible tabs per role and for the redirects; E2E: `organization-settings.spec.ts` and the specs that navigate to settings pages adapted.

## Implementation notes (2026-12-01)
- **Addresses kept (deviation):** the pages keep their addresses (`/settings/users`, `/settings/templates`, `/settings/cost-types`, …) under a shell route `settings` with `SettingsShell`; the tab bar and the second row (for Templates, Lists and Operation) follow the address. No redirects are needed, and links in help, emails and bookmarks keep working. The planned new paths (`/settings/lists/…`) would only have renamed them.
- **Tabs per role:** a tab without a visible page is hidden (Users & access: `USER_ADMIN`; Operation: backup `INSTALLATION_STATUS_READ` or audit log `AUDIT_READ`); unit tests per role.
- **DATEV** moved to the payments page (Accounting) for `DATEV_EXPORT`; it was reachable from the statement runs as well.
- The back links of the pages to the settings are gone (the tab bar replaces them).
- **Help:** "Organization settings" describes the tabs; the ways to the pages in nine chapters (both languages) name the tab.
