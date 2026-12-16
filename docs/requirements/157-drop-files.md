# Feature: Drop files onto the application

- **Phase:** 26, item 4
- **Status:** Done (2026-12-04, phase 26)

## Goal
Files are simply dragged onto the browser window: documents get filed with a short dialog, import files go to the import.

## Users and roles
Users with `DOCUMENT_WRITE` (documents) or the import permissions.

## Flow (main scenario)
1. **Drop zone:** dragging files over any staff page shows an overlay "Drop to file"; dropping opens the dialog.
2. **Dialog (decision 412):** per file: category, property, unit, lease or contact, title (from the file name); pre-filled from the page (property page → that property; lease → lease, unit and property; contact → contact). Several files share the choices, each can differ.
3. **Invoice:** category "Invoice" shows "Also create a bill" with amount, date, cost type, supplier; the bill gets the document attached.
4. **Import files:** `.xlsx`/`.csv` that match an import template (header row) offer "Import as property / contacts" and open the import with the file; otherwise they are filed as documents.
5. Upload with progress; errors per file.

## Edge cases and error cases
- **Too large or forbidden type:** the existing upload limits and checks apply, message per file.
- **Dialog open / no permission:** no overlay.
- **Phones:** no drag & drop; the upload button stays.

## Data
None new.

## Acceptance criteria
- [ ] Dropping a PDF on a property page files it under that property (E2E with a synthetic drop event).
- [ ] An invoice with "create bill" creates the bill with the document (E2E).
- [ ] A property template xlsx opens the property import (E2E).

## User documentation
- **Help:** "Documents" (drop files), "Bills" (from a dropped invoice), "Importing data".
- **What's new:** "Drop files onto the application".

## Not included
- Reading amounts or dates from PDFs.

## Implementation plan
1. Global drop directive in the shell, page context service (current property/unit/lease/contact).
2. Drop dialog using the existing upload and bill APIs.
3. Import file detection by header row.

## Implementation notes
- `core/drop/FileDrop` listens on the document of the staff shell (not while a dialog is open, only with `MASTER_DATA_WRITE`), shows the overlay and opens `DropFilesDialog`; the page context comes from the address (`/properties/:id`, `/units/:id`, `/leases/:id`, `/contacts/:id`).
- The dialog hands the files to the existing dialogs: document upload (now accepting initial files), bill (property and file preset), property workbook and property import (file preset).
- **Deviations:** tables are recognised by their extension (`.xlsx`, `.csv`), not by their header row; the contact import is not offered from a drop (it keeps its own dialog). Several files share one target; their category etc. is chosen in the upload dialog as before.
- Found on the way: the bill choices asked for 500 properties, more than the page limit of 100.
