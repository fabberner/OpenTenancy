# Feature: Import of properties, buildings and units

- **Phase:** 16 – Communication and data, item 5
- **Status:** Done (2026-11-30)

## Goal
- **Today:** a new organization types every property, building and unit by hand. Contacts can already be imported (requirement 045).
- **Afterwards (decision 271):** properties, buildings and units are imported from **one CSV or Excel file**, one row per unit, with column mapping, preview, error list and a template to download.

## Users and roles
- **Import:** `MASTER_DATA_WRITE` (ADMIN, MANAGER); a new permission `PROPERTY_IMPORT` is not needed because the import creates nothing a manager cannot create by hand (Q-I2).
- **Template download:** everyone who can import.

## Flow (main scenario)
1. **"Import"** on the property list opens the same stepper as the contact import: upload › mapping › preview › result.
2. **Template:**
   - "Download template" gives an Excel file (and a CSV) with the column titles in the user's language, an example row per unit type, and a second sheet "Help" with the allowed values;
   - files from the template are mapped automatically.
3. **Mapping:** the columns of the file with a proposal by header names (German and English); the user corrects it.
4. **Check (preview):**
   - rows grouped by property, then building;
   - per row: new, existing (skipped), invalid (reason per field);
   - a summary: n new properties, m new buildings, k new units, s skipped, i invalid.
5. **Import:** "Import" creates all new records in **one transaction**; the result shows the numbers and offers the invalid rows as CSV with an error column (built in the browser, as for contacts).
6. The new properties appear in the list; the audit log records the import with the numbers.

## Columns (Q-I1)
| Level | Column | Rules |
|---|---|---|
| Property | name | required |
| | street, house number, postcode, city, country | required except country (default DE); same validation as the form |
| | description | optional |
| Building | building name | optional; empty means the first building of the property, named like the property (as when a property is created by hand) |
| | building street, house number, postcode, city | optional; empty means the address of the property |
| | year of construction, listed building, residential area, commercial area, floors | optional |
| Unit | unit name | required |
| | type | required: apartment, commercial, parking space, garage, cellar, other (German or English text, or the code) |
| | floor, area, heated area, rooms, bathrooms, balconies, floors of the unit, garden, kitchen room, built-in kitchen, year of last renovation, subsidized housing, binding until, description | optional; same validation as the unit form (e.g. area required for apartments, rooms in half steps) |

## Rules
- **Matching existing records (decision 271: existing ones are skipped):**
  - property: same name (case-insensitive, trimmed) **or** same street, house number and postcode;
  - building: same name within the property;
  - unit: same name within the building.
- **Skipped means not changed:** an existing property or building is not updated. New buildings and units **are added** to an existing property (Q-I3), so a second file can complete an organization.
- **Rows of one property must agree:** differing addresses for the same property name in two rows make the later rows invalid ("differs from row n").
- **Duplicate unit names** within one building of the file: the second row is invalid.
- **Formats and limits:** as the contact import: CSV (UTF-8 with or without BOM, Windows-1252; `;` or `,`), Excel `.xlsx`; 5,000 rows, 10 MB; numbers with comma or point as decimal separator; "ja/nein", "yes/no", "x", "1/0" for yes/no fields; Excel numbers without decimals for postcodes.
- **Not imported:** leases, owners, meters, WEG communities and shares. A WEG property is imported as a property and gets its community by hand afterwards.
- **The file is not stored;** no contents in logs or error responses (only row numbers and field names).

## Edge cases and error cases
- **Empty file, only headers or unreadable:** clear message, nothing imported.
- **Mapping without the required columns:** "Check" is disabled with a hint which ones are missing.
- **Two users import the same file at the same time:** the import checks for existing records again inside the transaction; the second finds them and skips them (unique constraint on unit names per building protects the rest).
- **Archived property with the same name:** counts as existing (skipped), with a hint "archived".

## Data
- No new tables; the import uses the existing services of `property` (`PropertyService`, `BuildingRepository`, `UnitService` validation).
- **Audit:** one entry "properties imported" with the numbers (table `property_import` like `contact_export`, or the existing audit events; decided in the implementation, without names).

## Implementation plan
- **Backend (`property`, classes `PropertyImportService`, `PropertyImportField`, `PropertyImportController`):**
  - reuse the file reading of the contact import (`ContactTable` moved to `shared.importing` as `ImportTable`; CSV via Apache Commons CSV, Excel via fastexcel-reader);
  - `POST /api/v1/properties/import/columns`, `POST /api/v1/properties/import/check`, `POST /api/v1/properties/import` (file with every step, mapping), `GET /api/v1/properties/import/template?format=xlsx|csv&language=`;
  - validation through the Bean Validation of `PropertyRequest`, `BuildingRequest`, `UnitRequest` and `UnitValidation`;
  - template with fastexcel (writer).
- **Frontend:** import dialog of the contacts generalized to `pm-import-stepper` (both imports use it), preview grouped by property; button on the property list; Transloco keys de/en.
- **Tests:**
  - parsing and mapping by German and English headers, template round trip (download, fill, import);
  - matching: existing property by name and by address, new building and unit in an existing property, conflicting address rows, duplicate unit names;
  - validation errors per field (apartment without area, rooms 2.3, postcode 123), Windows-1252 CSV, Excel, 5,001 rows refused, one transaction (an error in the import rolls back all), permissions, isolation;
  - contact import still green after the shared reader;
  - Vitest for the stepper; E2E: import a CSV with two properties, one existing property and one invalid row.

## Acceptance criteria
- [ ] Given the template filled with 2 properties, 3 buildings and 10 units, when it is imported, then all are created with the given data.
- [ ] Rows of an existing property are shown as "existing"; its new units are added, the property itself is not changed.
- [ ] Invalid rows are listed with the field and reason and can be downloaded with an error column.
- [ ] A file with German column titles from another program is mapped automatically when the titles are common ("Objekt", "Straße", "PLZ", "Ort", "Wohnung", "Wohnfläche" …).
- [ ] Nothing is created if the import fails in the middle.

## User documentation
- "Properties" help: section "Import" `{#import}` with the column table, the template and screenshots; "Getting started": import as the quick way to begin.
- "What's new" entry; website feature list and screenshots.

## Not included
Updating existing records by import; import of leases, owners, meters, WEG shares; export of properties (the reports exist); other formats (OpenImmo, GAEB).

## Open questions
Q-I1 to Q-I3, see `phase-16.md` (answered as recommended, decisions 282–284).

## Implementation notes (2026-11-30)
- **Backend** in `property`: `PropertyImportField`, `PropertyImportService`, `PropertyImportController`. The table reader of the contact import moved to `shared.importing.ImportTable` and is used by both imports; it can now also write a second Excel sheet ("Help" of the template).
- **Validation:** the rows are checked with the Bean Validation of the property, building and unit requests, including the class rules (area for apartments and commercial units, binding date of subsidized housing). Errors name the column (`PropertyImportField`) and the rule, and "row" for rows that differ from or repeat an earlier one.
- **First building:** a new property gets its first building with it. That building takes the name and data of the first building row of the file, so no empty building named like the property is left behind.
- **Existing property without a building column:** its only building is used; with several buildings the building column is required for that row.
- **Archived properties:** they count as existing, but their new units are refused (the property is read-only). The help says to restore it first.
- **Audit (deviation, same purpose):** no separate import event; every created property, building and unit is recorded by the audit trigger of the tables.
- **Frontend (deviation):** `PropertyImportDialog` follows the steps of the contact import dialog instead of a shared `pm-import-stepper`; the two dialogs differ in the duplicate choice and in the grouped mapping, so sharing would have meant a dialog full of options.
- **Limits** as for the contact import: 5,000 rows, 10 MB, UTF-8 or Windows-1252, `;` or `,`, `.xlsx`.
