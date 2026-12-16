# Feature: Full export and import of an organization

- **Phase:** 26, item 2
- **Status:** Done (2026-12-03, phase 26)

## Goal
All data of a management can leave as one ZIP – readable in Excel and complete for another OpenTenancy installation – and can be imported there into an empty organization.

## Users and roles
Administrators only (decision 409).

## Flow (main scenario)
1. **Export (decision 408):** settings › data › "Export all data" starts a background job; when it is done the admin gets a notification and downloads `opentenancy-export-<org>-<date>.zip` (kept 24 hours):
   - `csv/<area>.csv` – one file per area (properties, buildings, units, contacts, ownerships, leases, rent items, meters and readings, bank accounts, bookings, bills, tickets, tasks, letters, notes …), semicolon-separated UTF-8 with BOM, German/English headers by the admin's language;
   - `documents/<property>/<category>/<file>` – all document files;
   - `data.json` – the complete data with stable ids and a format version; `README.txt` describes the content.
2. **Import:** in an organization without data (the setup assistant offers it) the admin uploads the ZIP; a preview lists the counts per area; "Import" runs as a background job in one transaction per area with id mapping; users and portal accounts are not imported (they are invited again), the audit history is not imported.
3. **ADR-048:** the format (JSON per table with a version, ids remapped, files by hash).

## Edge cases and error cases
- **Organization not empty:** import refused.
- **Newer format version than the installation knows:** refused with the version named.
- **Large data:** streamed (no ZIP in memory); documents copied from storage to storage.

## Data
`data_export` (id, status, file key, created_by, expires_at).

## Acceptance criteria
- [ ] Export of the demo organization and import into an empty one gives the same counts and the same document files (integration test).
- [ ] CSV opens in Excel (BOM, separator) – unit test on the writer.
- [ ] Only admins (permission test).

## User documentation
- **Help:** new section in "Organization settings" (export, import, what is not included); "Installation and operation" (difference to the backup).
- **What's new:** "Export and import all data".

## Not included
- Import of a non-empty organization (merging); users, passwords, audit history.

## Implementation plan
1. ADR-048, export writer per table (jOOQ generic over the tenant tables), CSV + JSON, documents.
2. Job, storage, download, notification.
3. Import reader with id mapping in dependency order; tests.
4. UI in settings and in the setup assistant.

## Implementation notes
- **ADR-048:** generic over the jOOQ metadata (130 tables of the demo organization), module `transfer`; table `data_transfer` (changeset 0124); job `TransferRunner` every 10 seconds as the starting user.
- **ZIP:** `manifest.json`, `csv/<table>.csv` (BOM, semicolon, column names), `data/<table>.json`, `documents/<property>/<category>/<id>-<file>`, `thumbnails/`, `README.txt` (de/en). Users and portal logins are in the CSV but not imported.
- **Import:** `POST /transfers/imports` takes the ZIP as request body (`application/zip`, nginx allows 2 GB on this path only, streamed), so the 20 MB limit of the document uploads stays. Foreign keys are mapped through the old ids; cycles (a property and its title picture) are broken at the less central table and set afterwards; default rows (cost types) are matched by their unique keys. Checked with the demo organization A: all tables arrive, except the logins and one document whose file was missing in the storage.
- **Deviations:** CSV headers are the column names (not translated) – the same in both languages and stable for tools; no notification when the export is ready – the list refreshes itself while a transfer runs. The import counts all tables of the manifest at once (no preview per area).
- **Fix on the way:** since #263 the organization settings hid the email section (the router binds missing inputs as undefined); only `false` hides it now.
