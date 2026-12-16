# Feature: Properties as a grid of picture tiles

- **Phase:** 22 – One interface and global search, item 7
- **Status:** Approved (2026-12-02, phase 22); done

## Goal
Besides the table, the property list can be shown as a grid of framed tiles with a large picture and the key facts, so properties are recognized at a glance.

## Users and roles
All staff who see properties.

## Flow (main scenario)
1. A toggle "List / Grid" in the list toolbar (icons with tooltips); the browser remembers the choice (local storage, per user).
2. **Tile (framed card, decision 375):** cover picture (16:10, `object-fit: cover`; without picture a drawn placeholder in the scheme colour with the initials), name, address, "2 buildings · 7 units", occupancy "6 of 7 let" with a small bar, open tickets (if any) as a chip; archived properties with a badge.
3. Search, filters, sorting and paging work the same in both views; a click on the tile opens the property.

## Edge cases and error cases
- **Many properties:** paging as in the table (20 per page by default, 24 in the grid so rows are full).
- **Phones:** one tile per row; the toggle stays.

## Data
The list endpoint gains `occupiedUnits` and `openTickets` per property (computed in the query).

## Acceptance criteria
- [ ] Toggle switches views and is remembered after reload (E2E).
- [ ] Tiles show picture or placeholder, name, address, counts, occupancy and open tickets (unit test of the tile, integration test of the counts).
- [ ] Keyboard: tiles are links, focus visible; axe green.

## User documentation
- **Help:** "Properties › List" – the grid view, screenshot `properties-grid.png`.
- **What's new:** "Properties as picture tiles".
- **Website:** feature list and screenshot.

## Not included
- Grid views for other lists.

## Open questions
None.

## Implementation plan
- Backend: `PropertyQuery` list adds the two counts; OpenAPI.
- Frontend: `property-tile.ts`, view toggle in `pm-list-toolbar` (reusable input `views`), local storage key `pm.properties.view`.

## Implementation notes (2026-12-03)
- **Backend:** `listProperties` returns `occupiedUnits` (units of activated leases running today) and `openTickets` (not done or cancelled), computed in the query (`LeaseIntegrationTest` checks the counts).
- **Frontend:** `property-tile.ts` (16:10 picture or initials, name, address, buildings and units with singular and plural, occupancy bar, open tickets, archived badge; the whole tile is the link); a `mat-button-toggle-group` in the list toolbar; the view in `localStorage` (`pm.properties.view`, ignored when blocked). Deviation: the page size stays the user's choice (no automatic 24 in the grid).
- **Also fixed:** a list no longer writes its state into the address while another navigation runs – a click on a row right after typing a search was undone by it (several E2E tests had worked around it); links with a class of their own (buttons, tabs, tiles) keep their style instead of the record link style.
- **Website:** feature point and screenshot `properties-grid`; all website screenshots regenerated (they show the pages of items 3–6 now).

## Change (2026-12-07, decision 540)
- **Tiles by default:** without a remembered choice the property list shows the picture tiles – on computers and phones (user request); a chosen list stays remembered. E2E tests open properties from their tile.
