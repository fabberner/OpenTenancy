# Feature: Bills from Paperless-ngx

- **Phase:** 29 – Paperless-ngx: bills, item 1
- **Status:** Done (2026-12-05, phase 29), approved 2026-12-04 (decisions 432–437)

## Goal
An invoice in the document inbox becomes a bill with the values Paperless already knows; the accountant checks and saves, and the PDF is attached to the bill. Typing invoice number, date, amount and vendor is no longer necessary when Paperless is set up for it.

## Users and roles
Users with `DOCUMENT_INBOX` and `ACCOUNTING_WRITE` (ADMIN, MANAGER, ACCOUNTANT). CLERK sees the inbox but not "Record as bill".

## Flow (main scenario)
1. In the document inbox (requirement 164) every document has "Record as bill" next to "File".
2. The bill dialog opens with the document as attachment and prefilled (decision 432):
   - **invoice date** = the document's date in Paperless (`created`);
   - **invoice number** = custom field "Rechnungsnummer" (name from the connection);
   - **gross amount** = monetary custom field "Betrag" (`EUR1234.56` or `1234.56`; other currencies are not taken over and give a hint);
   - **vendor** = the contact assigned to the Paperless correspondent; without an assignment a contact whose name matches the correspondent's name (similarity, best match, marked "suggested", decision 433); otherwise empty;
   - **cost type, property, apportionable share** = those of the vendor's last bill (decision 434); the property may also come from a Paperless tag as in requirement 164 – the tag wins over the last bill;
   - **received date** = the date the document was added to Paperless.
   Each prefilled field is marked "from Paperless" or "suggested".
3. The user checks, completes and saves (decision 437). The existing duplicate hint warns when vendor and invoice number already exist (decision 435).
4. On save the bill is created, the Paperless file is stored as the bill's document (property document, category BILL, as uploaded bills), the filing is recorded with the bill, the tags are switched (decision 436), and correspondent → vendor is remembered.
5. The bill dialog can also be opened from the bill itself later: a bill filed from Paperless shows "Open in Paperless".

## Edge cases and error cases
- **Custom field missing or empty:** the field stays empty, no error; the hint "Set up the custom fields in Paperless to fill this automatically" links to the help.
- **Amount not parseable / other currency / negative:** left empty with the hint "Amount in Paperless: USD 120.00 – please enter it".
- **Bill saved, file storing fails:** the bill stays (like today when the upload after saving fails) and the dialog reports it; the document stays in the inbox, and "Record as bill" on it attaches the file to the existing bill instead of creating a new one ("This document belongs to bill …").
- **Saving a bill without the attachment** (user removes it): not possible from the inbox; the dialog always attaches.
- **Several open dialogs / two users:** as requirement 164 (409 already filed); the bill of the second user is not created because filing is checked first.

## Data
- `paperless_filing.bill_id` (requirement 164).
- No change to `bill`.

## Acceptance criteria
- [ ] Hand example: the stand-in invoice of "Hausmeisterservice Schmidt GmbH" with custom fields Rechnungsnummer `HS-2026-117`, Betrag `EUR357.00`, created `2026-11-28` prefills invoice number, amount 357.00 and date; after saving, the bill has the PDF, and the stand-in shows the filed tag (E2E, integration test).
- [ ] The vendor's last bill (cost type caretaker, demo property) prefills cost type and property (integration test).
- [ ] A correspondent without assignment and the name "Schmidt Hausmeisterservice" suggests the contact "Hausmeisterservice Schmidt GmbH" (unit test of the matching).
- [ ] `USD120.00` is not taken over (unit test); `1234.56` without currency is (unit test).
- [ ] A clerk does not see "Record as bill" (unit/E2E).
- [ ] Duplicate invoice number shows the existing warning (E2E or Vitest).

## User documentation
- **Help:** "Paperless-ngx" (section "Record invoices as bills", custom fields in Paperless step by step), "Bills" (from Paperless).
- **Screenshots:** prefilled bill dialog from the inbox.
- **What's new:** "Bills from Paperless-ngx".
- **Website:** feature list entry extended.

## Not included
- Reading amounts from the recognised text (decision 432); VAT, labour cost (§ 35a) and service period from Paperless (can be added later as further custom fields).
- Creating vendors from Paperless correspondents (decision 433).
- Writing the bill number or a link back to Paperless (decision 436).

## Implementation plan
1. **Backend:** `PaperlessInboxService.billProposal(id)` → `BillProposal` (values, their source, vendor suggestion, last bill values); custom field lookup by name (`/api/custom_fields/`); monetary parsing (`BigDecimal`, EUR only); contact name matching via the existing contact search (trigram similarity, ADR-046); endpoint `GET /api/v1/paperless/documents/{id}/bill-proposal` and `POST /api/v1/paperless/documents/{id}/bill-filing` with the bill ID (stores the file through the bills module's document API, records the filing, switches tags).
2. **Frontend:** "Record as bill" opens the existing bill dialog with the proposal and the file preset (the drop-files path of requirement 157 already presets files), marks the prefilled fields; after saving it calls the bill filing.
3. **Stand-in:** custom fields "Rechnungsnummer" (string) and "Betrag" (monetary) on the sample invoice; a second invoice with `USD` for the hint.
4. **Tests:** as in the acceptance criteria, hand example with the stand-in invoice.

## Implementation notes
- The bill dialog keeps uploading the file as for every bill (`POST /bills/{id}/document`); afterwards `POST /api/v1/paperless/documents/{id}/bill-filing` records the filing with bill and document, marks the document with the Paperless ID, remembers correspondent → vendor and document type → BILL, and switches the tags. The backend does not download the file a second time.
- `GET /api/v1/paperless/documents/{id}/bill-proposal` names the source of vendor (ASSIGNED, SIMILAR) and property (TAG, LAST_BILL); the dialog shows "From Paperless-ngx" or "Suggested" below the fields and the amount that was not taken over.
- **Vendor by similar name:** `pg_trgm` similarity of the contact name (unaccented, lower case) ≥ 0.3, best match.
- **Last bill:** the vendor's most recent recorded bill of a property that is not archived (so scenario or old properties do not lead). Its scope (building/unit) is taken only when the property is the same.
- **Apportionable:** the dialog follows the cost type as usual; only when the vendor's last bill passed nothing on (apportionable 0) it suggests 0 – a partly apportionable last bill (caretaker with repairs) does not.
- **Edge case not built:** if saving the bill works but attaching the file fails, the dialog reports it as before; the document stays in the inbox and recording it again creates a second bill (as for dropped files). The duplicate hint of the bill list shows such a case.
- Found on the way: `TenantPortalIntegrationTest` compared with the UTC date of the test JVM while the application counts in Europe/Berlin; it failed between midnight and 1 a.m. and now uses the Berlin date.
