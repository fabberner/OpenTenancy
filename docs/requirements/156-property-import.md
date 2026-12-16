# Feature: Import a property from a workbook

- **Phase:** 26, item 3
- **Status:** Done (2026-12-04, phase 26)

## Goal
The data of a property is prepared in an empty Excel workbook (or CSV files) – master data, owners, tenants, leases, meters, bank accounts – and imported in one go with a preview and an error list.

## Users and roles
`PROPERTY_IMPORT` (ADMIN, MANAGER, CLERK as the existing property import).

## Flow (main scenario)
1. **Templates (decision 410):** "Import property" offers `opentenancy-property-template.xlsx` with one sheet per area and a CSV ZIP with the same files:
   - *Property*, *Buildings*, *Units* (as today's import, requirement 096);
   - *Owners* (contact data, unit, share, from), *Tenants* (contact data), *Leases* (unit, tenants, start, rent, advance payments per cost group, deposit, notice);
   - *Meters* (unit or building, kind, number, last reading with date), *Bank accounts* (IBAN, name, purpose).
   Each sheet has a header row, an example row marked as such, and a sheet "Instructions" with the field description; drop-down lists for kinds.
2. **Import:** upload → check all sheets together (references by unit number and contact name/email) → preview with counts and an error list per sheet and row → "Import" creates everything in one transaction.
3. **Interface description (decision 411):** help chapter "Importing data" lists every sheet and field (type, required, format, example); `docs/developer/import-format.md` the same for developers.

## Edge cases and error cases
- **Existing contact** (same email or same name + address): reused, shown in the preview.
- **Unknown unit in a lease:** error with sheet and row.
- **Amounts and dates:** German and ISO formats accepted; never floating point.

## Data
None new (existing tables).

## Acceptance criteria
- [ ] The filled example workbook imports a property with 2 buildings, 6 units, 2 owners, 4 tenants, 4 leases, 5 meters, 1 bank account (integration test).
- [ ] Errors name sheet, row and field (unit tests).
- [ ] The empty template downloads and opens (E2E).

## User documentation
- **Help:** new chapter "Importing data" with the field description; "Properties" links it.
- **What's new:** "Import a whole property".

## Not included
- Opening balances and rent arrears; bookings.

## Implementation plan
1. Workbook template generation (Apache POI, already used by the import), sheets and validation lists.
2. Reader per sheet, cross-sheet resolution, preview DTO, import service.
3. UI: extend the import dialog with the new sheets; docs.

## Implementation notes
- **Module `workbook`** orchestrates the sheets; public facades in the modules (`PropertyWorkbook`, `ContactWorkbook`, `LeaseWorkbook`, `BankAccountWorkbook`) build the request records of their REST APIs and validate them (`shared/importing/Validated`), so the rules of the forms apply. The units sheet goes through the property import with the proposed mapping of its titles.
- **Check = dry run:** `/check` runs the import and rolls it back; each row runs in a savepoint and failing rows are reported with sheet, Excel row, column and code and left out of the import.
- **Format:** Excel only (no CSV ZIP); the template is downloadable in English and German, its example rows form a complete property (the E2E test imports the template as it is).
- **Deviations:** no drop-down validation lists in the template (the sheet "Instructions" names the allowed values); leases are residential with standard rent and a cash deposit – other kinds are edited afterwards.
- **Docs:** help chapter "Importing data" (de/en) with every column; `docs/developer/import-format.md`.
