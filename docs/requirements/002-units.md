# Feature: Manage units

- **Phase:** 1 – Master data, step 3
- **Status:** Done

## Goal
A user can record the units (Mietobjekte) of a property: apartments, commercial units, parking spaces, garages, cellars. Units are what leases, owners, meters and utility statements refer to later.

## Users and roles
`ADMIN` and `MANAGER` may create, change and delete; `ACCOUNTANT` and `READONLY` have read access only (decision 16). Units of archived properties are read-only.

## Flow (main scenario)
1. On the property detail page the user sees a "Units" section: name, type, building (only with more than one building), floor, area, rooms; sorted by building and name (the free-text floor is not sortable).
2. The user adds a unit: type, name, building (preselected if there is only one), floor, area and the other fields.
3. The user edits a unit in a dialog, moves it to another building of the same property if needed, or deletes it.
4. The property list shows the number of units per property.

## Fields
**Unit:** `type` (APARTMENT, COMMERCIAL, PARKING_SPACE, GARAGE, CELLAR, OTHER; required), `name` (required, max 100, e.g. "WE 01" or "1. OG links"), `buildingId` (required, a building of the same property), `floor` (free text, max 50, e.g. "EG", "1. OG", "DG", "Hochparterre"), `areaSqm` (two decimal places), `numberOfRooms` (in half steps, e.g. 2.5), `numberOfBathrooms`, `numberOfBalconies`, `numberOfFloors` (maisonette), `hasGarden`, `hasKitchenRoom`, `hasBuiltInKitchen` (yes/no), `yearOfLastRenovation`, `subsidizedHousing` (yes/no), `subsidyBindingUntil` (date), `description` (max 2000).

## Rules
- `areaSqm` is required and greater than 0 for APARTMENT and COMMERCIAL, optional for the other types.
- Rooms, bathrooms, balconies, floors of the unit, garden, kitchen and renovation year apply to APARTMENT and COMMERCIAL; for parking spaces, garages, cellars and other units the form only shows name, building, floor, area and description, and the API ignores the other fields.
- Subsidized housing applies to APARTMENT only; the API ignores it for other types.
- `numberOfRooms` from 0.5 to 99.5 in half steps; bathrooms and balconies 0 to 20; floors of the unit 1 to 10.
- `subsidyBindingUntil` is required if `subsidizedHousing` is set and must be empty otherwise.
- The unit name is unique within its building.
- `yearOfLastRenovation` between 1800 and the current year.
- A unit can be moved to another building of the same property, not to another property.

## Effects on requirement 001
- A building with units cannot be deleted (409).
- A property with units cannot be deleted, only archived (409, as already specified).

## Acceptance criteria
- [x] Units of another organization or another property return 404.
- [x] Type-dependent required fields and limits are validated in the UI and in the API.
- [x] Duplicate names within a building are rejected with a field error.
- [x] Deleting a building or property with units is rejected with a clear message.
- [x] The property list shows the unit count.
- [x] Read-only roles and archived properties show no edit actions; the API rejects changes.
- [x] Demo data: units for the demo properties, including a subsidized apartment, parking spaces and a commercial unit.

## Not included
Rental status (rented/vacant, Phase 2), leases, owners per unit (step 5), meters and components, a separate list of all units across properties, the task when the subsidy binding expires (comes with tasks/reminders).
