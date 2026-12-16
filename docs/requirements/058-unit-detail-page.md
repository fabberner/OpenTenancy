# Feature: Unit detail page

- **Phase:** 10 – Portal self-service and processes, item 1 (added 2026-11-27)
- **Status:** Done (2026-11-27)

## Goal
Staff open one page per unit (flat, commercial unit, parking space …) and see everything about it in one place. Today, units only appear as a row in the property's unit table. Their leases, meters, pictures, tickets and documents are spread over the property tabs, and a vacant unit has no page at all. The unit page shows the unit's whole history across tenant changes, including vacancy. Owners get a reduced unit page in the owner portal.

## Users and roles
- **All staff roles** read the unit page. Sensitive contact fields follow `PERSONAL_DATA_READ` (decision 71), the history tab follows `AUDIT_READ` (ADMIN, MANAGER, decision 136), and other roles see "created / last changed by …".
- Editing stays where it is today: unit master data with `MASTER_DATA_WRITE` (the existing unit dialog), meters, components, pictures and documents with their existing permissions.
- **Owners** (portal) see the units they own (Q2).

## Flow (main scenario)
1. On the property page, the unit name in the unit table becomes a link to `/units/:id`. The edit button keeps opening the dialog.
2. Further links lead to the unit page:
   - the lease page, from its units;
   - the task, ticket, meter and document lists, from the unit column;
   - the dashboard vacancy list;
   - the global search, if a unit matches.
3. **Header:** "Property › Building › Unit" with links, unit type and name, cover picture, status chip ("Let", "Vacant since 01.03.2027", "Let from 01.05.2027"), warnings (subsidy confirmation pending, no current owner) and actions (edit, start process from item 5, upload picture).
4. **Tab "Overview":**
   - master data (type, floor, area, heated area, rooms, bathrooms, balconies, fittings, year of renovation, description);
   - subsidy binding with status (requirement 048);
   - allocation values per key (co-ownership share, custom keys) with validity;
   - current owners with share (own owners of the unit, otherwise those of the whole property, marked "via property");
   - current lease: reference, tenants (names, links to the contacts), start, end, total rent, base rent per m² and deposit;
   - for WEG units: the current unit account with balance (link).
5. **Tab "Leases":** all leases of the unit, newest first: reference, tenants, period, status, rent at the end or now, plus the vacancy periods between them ("vacant 01.01.2027 – 28.02.2027, 59 days"). A lease covering several units (flat plus garage) is listed on each of them, with a hint.
6. **Tab "Meters and components":** the existing meter section and component section, filtered to the unit (readings, replacement, maintenance as today). Building meters are listed read-only below ("Meters of the building").
7. **Tab "Pictures":** the gallery of the unit (requirement 049), including handover and ticket photos.
8. **Tab "Tickets and tasks":** tickets of the unit (open first) and tasks of the unit and its leases.
9. **Tab "Documents":** documents of the unit (`propertyId` + `unitId`), plus documents of its leases, grouped by lease.
10. **Tab "Processes":** running and finished processes of the unit and its leases (filled by item 5; until then the tab is hidden).
11. **Tab "History":** the audit entries of the unit, its allocation values and its pictures (`AUDIT_READ`).
12. **Owner portal:** the ownership page lists each owned unit as a link to `/portal/units/:id`. That page shows:
   - master data, cover picture and pictures shared with owners;
   - the owner's share;
   - "Let" or "Vacant since …", without tenant names;
   - tickets of the unit with status only;
   - documents shared with owners.

## Edge cases and error cases
- **Unit of an archived property:** the page is read-only, as the property is.
- **Unit without building assignment:** this cannot happen; every unit belongs to a building.
- **Several future leases or a draft lease:** drafts are shown with status "Draft" in the leases tab, but they do not count for the status chip.
- **Lease with several units:** rent and rent per m² are shown for the whole lease, with the hint "Lease covers W3 and Garage 2"; the rent per m² uses the area of all its residential and commercial units.
- **No owner recorded:** a warning "No owner recorded for this unit", as in the owner statement check.
- **Unknown or foreign unit ID** (another organization): 404 by RLS.
- **Owner portal:**
  - a former owner sees the unit until the portal account is deactivated, with the data up to the end of the ownership (as for documents, requirement 032);
  - a unit of another owner answers 404.

## Data
No new tables. New read endpoints and list filters:
- `GET /units/{id}/overview`: unit, property and building names, status, current owners, current lease summary, vacancy, unit account.
- `GET /units/{id}/occupancy-history`: leases and vacancy periods.
- Filter `unitId` on `/tickets`, `/tasks`, `/documents`, `/meters` and `/components`, where it is missing today.
- Portal: `GET /portal/units/{id}`.

## Implementation plan
- **Backend:**
  - `property.UnitOverviewService` assembles the overview through the existing query interfaces: `tenancy.VacancyQuery` and a new `tenancy.UnitLeaseQuery` (leases of a unit with tenants and rent), `property.OwnershipRepository` (current owners), `condominium` unit account query, allocation values;
  - `UnitController` gets the two endpoints with `operationId` and `@Tag`;
  - the list endpoints get the `unitId` filter (typed parameter, ADR-025);
  - portal: `PortalOwnerController.unit`, scoped by `PortalScope.ownedUnits`, and listed in `PortalIsolationIntegrationTest.COVERED`.
- **Pure logic:** `OccupancyTimeline` (pure) builds the timeline of leases and vacancy periods of a unit from lease periods (start, end, move-out), with unit tests for:
  - gaps;
  - a future lease;
  - an open-ended lease;
  - a lease ending on the day before the next one starts (no gap);
  - an unlet unit with no lease at all ("vacant since the unit was created", i.e. no date).
- **Frontend:**
  - `pages/units/unit-detail-page` with `mat-tab-group` and `?tab=` in the URL (decision 132), reusing `meter-section`, `component-section`, the picture gallery, `task-section`, the document list and the history section with a `unitId` input;
  - links from the property unit table, the lease page, the lists and the dashboard;
  - portal page `portal-unit-page`;
  - Transloco keys in `en.json` and `de.json`.
- **Tests:**
  - backend integration tests for the overview (let, vacant, future lease, WEG unit, unit with its own owner, archived property);
  - RLS and portal isolation tests;
  - Vitest for the page and the timeline display;
  - E2E: open a unit from the property page, switch tabs, follow the link to the lease, open the owner portal unit page as `owner.a`.

## Implementation notes
- **Backend:**
  - `GET /units/{unitId}` (`UnitPageController`) returns the unit with its property;
  - `GET /units/{unitId}/occupancy` (`LeaseController`) returns the leases with the vacancy periods (pure `OccupancyTimeline`), the state today and the current lease;
  - filters `unitId` on `/tasks` (the unit and the leases covering it) and on `/properties/{id}/documents`;
  - change info for units;
  - portal `GET /portal/units/{unitId}` and `GET /portal/properties/{propertyId}/units`, through `tenancy.UnitOccupancyQuery`, `tickets.PortalTickets.ofUnit` and `property.PortalOwnershipQuery.unit`.
- **Overview without its own endpoint:** the page combines the existing endpoints (property, ownerships, allocation values, community and unit accounts, current lease). So no `UnitOverviewService` was needed.
- **Never-let units:** a unit without any activated lease shows "No lease" instead of "Vacant", because WEG units used by their owners are not vacant. The owner portal says "Not let through the management".
- **Meters and components:** the sections of the property page, filtered in the browser to the unit and its building. Building meters are listed with the unit's meters and can be edited as on the property page, not read-only below them.
- **Documents:** the unit's documents, then one section per lease of the unit.
- **Deviations:**
  - the tab "Processes" follows with requirement 062;
  - the owner portal unit page has no picture gallery and no document list, and points to "Documents" instead;
  - the ticket and document lists keep their links to tickets and documents; units are linked from the property's unit table, the lease page, the dashboard vacancy list and unit tasks;
  - there is no global search in the application, so no link from it.
- **Finding:** two response records named `PortalUnitResponse` (tenant portal and owner portal) were silently merged into one OpenAPI schema. The new records were renamed (`OwnerUnitPageResponse` …).

## Acceptance criteria
- [x] Given a unit with a former and a current lease and a vacancy between them, when the unit page is opened, then the leases tab shows both leases and the vacancy with its days.
- [x] Given a vacant unit, when the page is opened, then the status chip shows "Vacant since …", with the day after the last lease ended.
- [x] Given a unit with its own owner, when the overview is shown, then that owner is listed; otherwise the owners of the property, marked "via property".
- [x] Given a READONLY user, when the unit page is opened, then the history tab is not shown and the "last changed" line is.
- [x] Given `owner.a`, when they open their unit in the portal, then they see no tenant name and cannot open another owner's unit (404).
- [x] Every place that lists units links to the unit page.

## User documentation
- Chapter `units`: new section "Unit page" `{#unit-page}` with every tab, the status chip and the vacancy timeline, plus screenshots `units-unit-page` and `units-unit-leases`; the chapter `properties` links to it.
- Chapter `portal-owner`: section "Your units" `{#units}` with screenshot `portal-owner-unit` (mobile).
- Links from the chapters `leases` and `meters`.
- Main page help link `<pm-help-link chapter="units" anchor="unit-page" />`.
- "What's new": "Every unit has its own page".

## Not included
- Editing everything inline on the unit page: the existing dialogs are reused.
- Unit comparisons and statistics (rent per m² of the property).
- A unit page in the tenant portal: the tenant's lease page already shows the unit.

## Open questions
Q1–Q2 – see `phase-10.md`.
