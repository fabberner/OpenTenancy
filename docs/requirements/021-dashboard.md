# Feature: Dashboard with key figures

- **Phase:** 4 – Operations and communication, item 5
- **Status:** Done

## Goal
After logging in the user sees at a glance what needs attention: vacancy, open items, payments to check, tickets, tasks and upcoming deadlines – each with a link to the list behind it.

## Users and roles
All roles see the dashboard (Q19).

## Flow (main scenario)
1. The start page (`/`, replaces the current home page) shows tiles:
   - **Vacancy today:** vacant units and area (residential / commercial), vacancy rate by area, lost base rent per month (base rent of the last lease of each vacant unit);
   - **Open items:** overdue total, number of leases in arrears, dunning drafts;
   - **Payments to check:** open incoming payments;
   - **Tickets:** open tickets by status, urgent ones highlighted;
   - **Tasks:** my tasks today/overdue, unassigned tasks;
   - **Deadlines (next 60 days):** tasks with due date, statement deadlines, lease ends, consent deadlines of rent increases – one list sorted by date.
2. A property filter restricts all tiles to one property; the choice is remembered per user in the browser.
3. Each tile and list entry links to the filtered page (e.g. payments "open", tickets "urgent", the lease).

## Data
No new tables; the module `dashboard` reads through the query APIs of `property`, `tenancy`, `accounting`, `tickets`.

## Rules
- Vacant: unit of type APARTMENT or COMMERCIAL without a lease covering today (drafts do not count); parking spaces, garages, cellars are counted separately and not in the rate.
- Overdue: charges due before today with an open amount (same rule as the dunning list, requirement 009).
- Figures are calculated on request (no caching in Phase 4); the endpoint must answer within 500 ms for 500 units (test with generated data).

## Implementation plan
- **Backend (new module `dashboard`):** `DashboardService` composing figures from public query components (`VacancyQuery` in `tenancy`, `OpenItemsQuery` in `accounting`, `TicketQuery`/`TaskQuery` in `tickets`, deadlines from all of them); one endpoint.
- **API:** `/dashboard?propertyId=` (figures and deadline list).
- **Frontend:** dashboard page with tiles (Material cards, accessible numbers and labels), deadline list, property filter.
- **Tests:** vacancy rule (draft, future lease, ended lease, parking), lost rent, overdue sum, deadline merging and sorting, performance test with 500 units; Vitest; E2E: demo dashboard shows the figures and links.
- **Demo data:** none additional (uses the demo data of all phases).

## Acceptance criteria
- [x] The dashboard shows vacancy, open items, payments to check, tickets, tasks and deadlines of the organization, optionally per property.
- [x] Every figure links to the corresponding filtered list.
- [x] The figures match the lists (tested with the demo data).

## Implementation notes
- **Module `dashboard`** (`GET /dashboard?propertyId=`) composes the public queries `tenancy.VacancyQuery`, `accounting.OpenItemsQuery`, `tickets.OperationsQuery`, `accounting.StatementDeadlineQuery` and `tenancy.TenancyDeadlineQuery`; no tables of its own.
- **Vacancy:** units of properties that are not archived; vacant if no activated lease covers today. The rate is vacant area / area of apartments and commercial units. Lost base rent: base rent of the last term of the unit's last activated lease that started before today (units never let count with nothing).
- **Open items:** the same rule as the dunning list; the open charges of all leases are read in one query (`PaymentRepository.openCharges(Condition)`, the netting of corrections moved into a shared helper). Payments to check are the open incoming payments of the whole organization (they have no property before assignment), also with a property filter.
- **Deadlines (next 60 days):** open tasks due from today, statement deadlines not yet done, lease ends and consent deadlines; generated tasks of statement deadlines, lease ends and consent deadlines are not listed twice.
- **Performance:** `DashboardIntegrationTest` checks the response for 500 let apartments with twelve charges each below 500 ms.
- **Frontend:** the dashboard replaces the former home page; the property filter is remembered in the browser (`localStorage`, optional). Links carry filters: tickets (`?priority=URGENT`, `?status=…`, `?propertyId=`) and tasks (`?scope=MINE&due=OVERDUE`) read them as initial filter.

## Not included
Charts over time, configurable tiles, KPIs for owners (Phase 5), export.

## Open questions
Q18, Q19 – see `phase-4.md`.
