# Import formats

Three imports read CSV or Excel files; all go through `shared/importing/ImportTable` (UTF-8 or Windows-1252, `;` or `,`, at most 5,000 rows, nothing stored or logged).

| Import | Endpoint | Code | Columns |
| --- | --- | --- | --- |
| Contacts (requirement 045) | `POST /contacts/import` | `contacts/ContactImportService`, `ImportField` | mapped by the user; titles proposed from the English and German names |
| Properties, buildings, units (requirement 096) | `POST /properties/import` | `property/PropertyImportService`, `PropertyImportField` | mapped by the user |
| Property workbook (requirement 156) | `POST /properties/import/workbook` (and `/check`, `/template`) | `workbook/WorkbookService`, `WorkbookSheet` | fixed titles, English or German |

## The property workbook

An Excel file (`.xlsx`). The first sheet is the units sheet of the property import, read with the proposed mapping of its titles. The other sheets are found by their English or German name, their columns by title (case, spaces, dots, dashes and brackets ignored):

| Sheet | Required columns | Code per row |
| --- | --- | --- |
| Owners / Eigentümer | Property, Last name or Company | `ContactWorkbook.findOrCreate`, `PropertyWorkbook.ownership` |
| Tenants / Mieter | Last name or Company | `ContactWorkbook.findOrCreate` |
| Leases / Mietverträge | Property, Units, Tenants, Start, Base rent | `LeaseWorkbook.create` (residential, standard rent, activated) |
| Meters / Zähler | Property, Meter number, Type | `PropertyWorkbook.meter` (with the last reading) |
| Bank accounts / Bankkonten | Property, IBAN | `BankAccountWorkbook.serve` |

All columns with values and examples: `WorkbookSheet` and the help chapter "Importing data" (`frontend/public/help-content/*/importing-data.md`), generated into the sheet "Instructions" of the template.

- **Validation:** each facade builds the request record of its module's REST API and checks it with Bean Validation (`shared/importing/Validated`) before calling the service – the same rules as the forms.
- **Transaction:** one transaction for the workbook, each row in a savepoint; a row that fails is reported (sheet, Excel row, column, code) and left out. `/check` runs the same import and rolls it back.
- **Reuse:** properties and units by name (property import), contacts by email, then by "last name, first name", then by company; bank accounts by IBAN (the existing account then also serves the property).
- **Values:** dates `2026-01-01`, `01.01.2026`, `1/1/2026` or Excel serial numbers; amounts `1234.56`, `1.234,56`, `1,234.56`; shares `1/2`.

The full export and import of an organization (requirement 155, ADR-048) is a different format: see `transfer/` and ADR-048.
