# Feature: Contact types, import and export

- **Phase:** 8 – Usability and quality, item 4
- **Status:** Done

## Goal
The contact list mixes tenants, owners, craftsmen and other contacts; it can only be searched by name. Afterwards the list can be filtered by contact type, service providers can be marked with their trade, and contacts can be imported from and exported to CSV/Excel – e.g. when switching from another program or Excel, or to hand an address list to a service.

## Users and roles
- Filter: all staff users.
- Import: `CONTACT_IMPORT` (ADMIN, MANAGER, CLERK).
- Export: `CONTACT_EXPORT` (ADMIN, MANAGER); sensitive fields additionally need `PERSONAL_DATA_READ` (Q6).

## Flow (main scenario)
**Filter**
1. The filter bar of the contact list (requirement 043) gets the chip "Type" with multiple choice: tenant, former tenant, owner, service provider, portal user; and "Person/company".
2. The list shows the types as small chips in a new column "Type".

**Service provider**
3. The contact form gets "Service provider" (checkbox) and "Trade" (selection list `TRADE`, defaults: plumbing/heating, electrical, roofing, painting, locksmith, gardening, cleaning, caretaker, chimney sweep, metering service, other; editable in Settings › Selection lists).

**Import**
4. "Import" on the contact list → upload CSV or Excel → the dialog shows the columns of the file with a proposed mapping (by header names, German and English) → the user corrects the mapping → "Check".
5. The preview shows per row: valid / invalid (reason per field) / possible duplicate (with the existing contact). The user decides for duplicates: skip (default) or import anyway.
6. "Import n contacts" creates the valid rows in one transaction; the result shows created, skipped and invalid rows; invalid rows can be downloaded as CSV with an error column.

**Export**
7. "Export" exports the current filtered list as CSV or Excel; option "Include sensitive data" (only with `PERSONAL_DATA_READ`).

## Rules
- **Types (Q4):** tenant = party of a lease with status future or active; former tenant = party of ended leases only; owner = current ownership of a property or WEG unit; service provider = flag set, or vendor of a bill, or contractor of a ticket; portal user = active portal account.
- **Import fields (Q5):** kind (person/company, derived from company name if missing), salutation, title, first name, last name, company name, email, phone landline, phone mobile, street, house number, postcode, city, country, date of birth, nationality, description, service provider, trade. Same validation as the form (decision 129: phone numbers normalized, email, names, house number, birth date); salutations and countries also accepted as text ("Herr", "Frau", "Deutschland").
- **Duplicates:** same email (case-insensitive); or same first name, last name and date of birth; or same company name.
- **Limits:** 5,000 rows, 10 MB; encoding UTF-8 (BOM accepted) or Windows-1252 for CSV; separators `;` and `,` detected.
- **Export (Q6):** columns as the import (so an export can be imported elsewhere), plus number, types, created/changed date; no bank accounts; file name `contacts-YYYY-MM-DD.csv/.xlsx`; audit event "contacts exported" with number of contacts and whether sensitive data was included.
- **Personal data:** the uploaded file is processed in memory and not stored; no contents in logs or error responses (only row numbers and field names).

## Edge cases and error cases
- File with only a header or unreadable: clear message, nothing imported.
- Mapping without last name and company name column: "Check" is disabled with hint.
- Two rows of the file are duplicates of each other: the second is marked.
- Concurrent import by two users: each checks duplicates at import time again.

## Data
**Contact:** `serviceProvider` (boolean), `trade` (varchar(50), selection list `TRADE`).
**Organization setting:** remembered import mapping (JSON) per organization.

## Implementation plan
- **Database:** changeset adding `contact.service_provider`, `contact.trade`; selection list `TRADE` (enum value in `SelectionList` with defaults); `contact_import_mapping` in the organization settings (JSON column).
- **Backend (`contacts`):** `ContactTypeQuery` (EXISTS conditions on `lease_party`/`lease`, `ownership`, `bill`, `ticket`, `portal_account`, read-only across modules like the dashboard queries); list filter `types`; `ContactImportService` (parse with Apache Commons CSV and Apache POI for .xlsx, mapping, validation through the same Bean Validation as `ContactRequest`, duplicate check, `POST /contacts/import/check` returning the preview and `POST /contacts/import` with the confirmed rows); `ContactExportService` (`GET /contacts/export?format=csv|xlsx&…filters`, streaming); permissions `CONTACT_IMPORT`, `CONTACT_EXPORT`; audit event.
- **Frontend:** type chips in the list, "Type" column, form fields; import dialog (stepper: upload, mapping, preview, result) and export menu; i18n.
- **Tests:** type filter per type with demo data; import: mapping by German/English headers, validation errors, phone normalization, duplicates (all three rules), Windows-1252 file, Excel file, 5,001 rows rejected, permission; export: columns, sensitive data only with permission and option, audit event, CSV injection protection (cells starting with `=`, `+`, `-`, `@` are prefixed with `'`); Vitest for dialog steps; E2E: import a CSV with one duplicate and one invalid row, filter "service provider", export.

## Implementation notes
- **Types** (`ContactType`, `ContactTypeConditions`): EXISTS conditions on `lease_party`/`lease`, `ownership`, `bill`/`ticket` (vendor), `portal_account`; the list returns the types per row (column "Type") and filters by several types (`types`, any of them).
- **Service provider:** `contact.service_provider`, `contact.trade` (only with the flag, check constraint); selection list `TRADE` with German defaults, editable like the titles.
- **Import** (`ContactTable`, `ImportField`, `ContactImportService`, `POST /contacts/import/columns|check`, `POST /contacts/import`): the file is sent with each step and never stored; CSV via Apache Commons CSV (delimiter detected, UTF-8 with or without BOM, otherwise Windows-1252), Excel via fastexcel-reader (Apache 2.0); numbers without decimals (postal codes, Excel date serial numbers). Validation with the Bean Validation of `ContactRequest` and `Address`; salutation, country and yes/no also as German or English text.
- **Export** (`ContactExportService`, `GET /contacts/export`): same columns as the import (German or English titles), CSV with ";" and BOM (cells starting with = + - @ get an apostrophe, the import removes it), Excel with text cells; table `contact_export` records each export for the audit log.
- The fastexcel reader brings the Aalto StAX parser; the CAMT parser now uses the JDK parser explicitly (`XMLInputFactory.newDefaultFactory()`), which it relied on before.
- **Deviation:** the column mapping is not remembered per organization (the automatic assignment by column titles covers files from the export and common German/English titles); the "invalid rows" download is built in the browser from the original values of the check.

## Acceptance criteria
- [x] The contact list can be filtered by tenant, former tenant, owner, service provider, portal user, person/company.
- [x] Service providers can be marked with a trade from an editable list.
- [x] A CSV or Excel file is imported with mapping, preview, duplicate check and error list; invalid rows are not imported.
- [x] The filtered list is exported as CSV or Excel; sensitive data only with permission and explicit choice; every export is in the audit log.

## User documentation
Contacts chapter: sections "Filtering by type" `{#types}`, "Service providers" `{#service-providers}`, "Importing contacts" `{#import}`, "Exporting contacts" `{#export}` with screenshots; organization settings: selection list "Trades"; roles table: import/export; legal background (GDPR: purpose of export, Art. 5); "What's new" entry.

## Not included
Import of leases, properties or bank accounts; vCard; synchronisation with address books; export of other lists.

## Open questions
Q4–Q6 – see `phase-8.md`.
