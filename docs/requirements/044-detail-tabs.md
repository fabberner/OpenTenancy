# Feature: Detail pages in tabs

- **Phase:** 8 – Usability and quality, item 3
- **Status:** Done

## Goal
The lease page shows up to twelve sections one below the other (parties, rent, rent increases, meters, tasks, history, handovers, occupancy, account, documents …); the property and contact pages are similar. Users scroll a lot and lose the overview. Afterwards the pages are grouped in tabs; the header with name, status, key figures and warnings stays visible above the tabs.

## Users and roles
All staff users; tabs whose content the user may not see (e.g. history, requirement 046) are not shown.

## Flow (main scenario)
1. The lease page opens with the tab "Overview": status, unit(s), term, current rent, deposit, warnings, occupancy.
2. Tabs (Q3): **Overview**, **Parties**, **Rent and terms** (rent terms, rent increases), **Account** (charges, payments, balance), **Meters and handovers**, **Documents**, **Tasks**, **History**.
3. Property: **Overview** (data, buildings, units), **Owners and accounting**, **Costs and heating** (allocation, heating), **Meters and components**, **Tickets and tasks**, **Leases**, **Documents and pictures**, **History**; WEG properties additionally **Community**.
4. Contact: **Overview** (data, addresses, bank accounts), **Leases and ownerships**, **Portal**, **Tasks**, **Documents**, **History**.
5. The open tab is in the URL (`?tab=account`); links from other pages can open a tab directly (e.g. dunning → lease account).
6. Tabs show counters where helpful (e.g. "Tasks 3", "Documents 12").

## Edge cases and error cases
- Unknown `tab` value: the first tab opens.
- Phones: the tab bar scrolls horizontally (Material pagination arrows).
- Unsaved changes in a section form: switching the tab asks as leaving the page does today.
- Existing deep links to sections (anchors) keep working by mapping them to the tab.

## Data
None.

## Implementation plan
- `mat-tab-group` with `preserveContent` off and lazy content (`<ng-template matTabContent>`), so a section loads its data only when its tab is opened; selected index ↔ `?tab=` via router (replaceUrl).
- The existing section components move unchanged into the tabs; the header (title, status chips, warnings, actions) is extracted into each page's header area.
- Counters from existing responses (tasks, documents) or a small count endpoint per record where none exists.
- Help links (`pm-help-link`) of the sections stay in their tabs.
- **Tests:** Vitest per page (tabs present per permission, `?tab=` opens the tab); existing E2E tests adapted to click the tab before using a section (helper `openTab(page, 'account')`); E2E: deep link from dunning to the lease account tab.

## Implementation notes
- `core/tabs/tab-state.ts` (`TabState`): the visible tabs as a signal, the open tab from `?tab=` (first tab without parameter, replaceUrl), unknown names open the first tab. Tabs use `mat-tab` with lazy `matTabContent` and a `labelClass` (`lease-tab-account`, …) as stable selector.
- Lease: Overview (facts, deposit, persons), Tenants and guarantors, Rent (terms and increases), Account (not for drafts), Meters and handovers, Documents, Tasks, History. Property: Overview (data, buildings, units), Owners and accounting, Costs and heating, WEG (always, so a community can be created), Meters and components, Tickets and tasks, Leases, Documents, History. Contact: Overview (data, personal details, addresses, bank accounts), Leases and ownerships, Portal, Tasks, Documents, History.
- Links open the fitting tab: dunning and payments → lease account, the document list → documents of the record, "back to lease" from a handover protocol → meters and handovers.
- Deviation: no counters on the tabs (they would need extra requests per page); can be added later.

## Acceptance criteria
- [x] Lease, property and contact pages are grouped in the tabs listed; the header with warnings is always visible.
- [x] The tab is part of the URL; reload and links open the right tab.
- [x] Data of a tab is loaded only when it is opened.

## User documentation
Leases, properties and contacts chapters: screenshots and step texts ("open the tab **Account**"); getting started mentions tabs; "What's new" entry.

## Not included
Tabs on other detail pages (tickets, statements, communities) – later if needed; user-specific tab order.

## Open questions
Q3 – see `phase-8.md`.
