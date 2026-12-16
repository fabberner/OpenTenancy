# Feature: Menu in groups and areas

- **Phase:** 37 – Confirm and report (inserted before item 2 on request of the user)
- **Status:** Done (2026-12-07), approved 2026-12-07 (decision 541)

## Goal
The main menu had grown to 18 entries in one flat list. Related pages are combined into one entry and the entries are grouped under headings, so the menu stays short and the areas are easier to find.

## Decision 541
- **Groups:** Portfolio (Properties, Contacts, Leases), Operations (Issues, Tasks, Calendar, Maintenance), Communication and documents (Communication, Documents), Finance (Accounting, Reports); Settings and Help stay below the line. 11 entries instead of 18.
- **Combined entries** open their first page; their pages show a tab bar at the top (like accounting):
  - **Leases:** Leases, Re-letting
  - **Issues:** Tickets, Requests (the number of open requests moves to "Issues")
  - **Tasks:** Tasks, Processes
  - **Maintenance:** Inspection plan, Service contracts ("Contracts" renamed to "Service contracts")
  - **Communication:** Inbox, Correspondence, Dispatches
- Every page keeps its address; an entry is marked active on all its pages and their detail pages.
- Not combined: Reports (also letting and vacancy, not only accounting) and Documents (archive with the Paperless inbox).

## Implementation
- `core/navigation.ts`: `NAVIGATION_GROUPS`, `AREAS` and `belongsTo`; `core/layout/area-tabs.ts` (`pm-area-tabs`) on the eleven list pages; the shell renders group headings (`nav-group-<key>`) and entries with `nav-<key>`.
- Help: "Getting started" › "The menu" as a table by group; the chapters of the moved pages name the new path (e.g. **Issues** › **Tickets**); What's new.
- Tests: `navigation.spec.ts`, shell spec; screenshots of the help and the website regenerated.
