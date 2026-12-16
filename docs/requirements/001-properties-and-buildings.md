# Feature: Manage properties and buildings

- **Phase:** 1 – Master data, step 2
- **Status:** Done

## Goal
A user can create, edit, search and archive properties (Liegenschaften) with their buildings, as the basis for units, owners, leases and statements.

## Users and roles
`ADMIN` and `MANAGER` may create, change, archive and delete; `ACCOUNTANT` and `READONLY` have read access only (decision 16).

## Flow (main scenario)
1. The user opens "Properties" and sees a paginated list: name, address, number of buildings. The list is searchable (name, street, postal code, city) and sortable (name, city).
2. The user creates a property: name, address, optional description. A first building with the same address is created automatically (decision 12).
3. The detail page shows the master data and can be edited.
4. The user adds a second building. From then on the detail page shows a "Buildings" section with all buildings; with only one building, its fields (year of construction, areas, floors, listed building) appear as part of the property.
5. The user archives a property that is no longer managed; it disappears from the list (filter "show archived") and becomes read-only until it is restored.

## Fields
**Property:** `name` (required, max 200), address, `description` (max 2000), `archivedAt` (set by archiving).

**Address** (embedded, same structure as ContactAddress): `street` (required, max 200), `houseNumber` (required, max 20), `addressSupplement` (max 200), `zipCode` (required; 5 digits for `DE`, otherwise max 20), `city` (required, max 100), `countryCode` (ISO 3166-1 alpha-2, default `DE`) (decision 14).

**Building:** `name` (required, max 200, unique within the property; the automatically created building gets the property name), address (optional; empty means "same as property"), `yearOfConstruction` (1000 to current year + 5), `historicPreservation` (yes/no), `residentialAreaSqm` and `commercialAreaSqm` (≥ 0, two decimal places), `numberOfFloors` (1 to 200), `description` (max 2000).

## Edge cases and error cases
- A property without units can be deleted together with its buildings; with units it can only be archived (units follow in step 3).
- A building can be deleted only if it has no units and is not the last building of the property.
- A duplicate building name within a property is rejected (400 with field error).
- Archived properties and their buildings cannot be changed (409) until they are restored.
- Saving with an outdated version returns 409 and offers a reload (ADR-013).

## Acceptance criteria
- [x] A user sees only properties of their own organization; a property of another organization returns 404.
- [x] Required fields and limits are validated in the UI and in the API.
- [x] The list is paginated, searchable by name, street, postal code and city, and sortable by name and city.
- [x] Creating a property creates exactly one building with the property's name and address.
- [x] The buildings section appears only with more than one building.
- [x] `ACCOUNTANT` and `READONLY` see no create, edit, archive or delete actions; the API rejects them with 403.
- [x] Audit fields record who created and changed a property or building (ADR-013).
- [x] Demo data (Liquibase context `dev`): a few properties for organization A, one for organization B.

## Not included
Units (step 3, requirement 002), owners (step 5), documents and photos (step 6), map display, address validation against a postal database.
