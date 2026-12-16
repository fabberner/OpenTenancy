# Feature: Receive e-invoices (XRechnung, ZUGFeRD)

- **Phase:** 35 – Money and bills, item 2
- **Status:** Done (2026-12-07), approved 2026-12-07 (decisions 516–521)

## Goal
Since 2025 businesses in Germany must be able to receive electronic invoices, and craftsmen and suppliers send them more and more. Afterwards OpenTenancy reads XRechnung and ZUGFeRD invoices and proposes the bill with vendor, amounts, period, ticket and cost type, so that recording a bill is mostly checking.

## Users and roles
- Recording bills from e-invoices: as bills (requirement 016, `ACCOUNTING_WRITE`).

## Flow (main scenario)
1. **Detection (decision 517):** a file uploaded under Accounting › Bills › "Read e-invoice", a mailbox attachment (requirement 139) or a Paperless document (requirement 163) is checked: XML in UBL or CII syntax, or a PDF/A-3 with embedded `factur-x.xml`/`zugferd-invoice.xml`. Detected e-invoices get the mark "E-invoice" in the document lists and in the document inbox.
2. **Reading (decision 516):** with the library Mustang: invoice number, dates, service period, seller (name, VAT ID, tax number, IBAN, address), buyer reference and order reference, delivery address, line items with net amounts, tax rates and the totals, payment terms.
3. **Proposal (decision 518):** vendor by VAT ID, IBAN, then name (else "Create service provider" with the read data prefilled); ticket by `T-…` in the buyer or order reference; property/building/unit by the delivery address or the ticket; cost type and allocation from the vendor's service contract (requirement 174) or the last bill of the vendor at the property; the bill dialog (requirement 016) opens prefilled; staff check and save.
4. **Storage (decision 519):** the received file stays the original document; for a pure XML a readable PDF view (seller, buyer, lines, totals, payment terms) is created with our renderer and filed beside it; the bill links both.
5. **Checks (decision 519):** missing mandatory fields (§ 14 UStG), sum of lines ≠ totals, tax amount ≠ rate × base, due date in the past – shown as warnings in the dialog, saving remains possible.
6. **Labour cost (decision 520):** taken only when lines are marked as labour (e.g. allowance/charge reason or item classification stated by the seller); otherwise as before by hand.

## Edge cases and error cases
- A PDF without embedded XML is an ordinary document; a broken XML gives the message "not a readable e-invoice" and keeps the file.
- Credit notes (type code 381) become negative bills.
- An e-invoice already recorded (same vendor and invoice number) is flagged as duplicate.

## Data
- `document.e_invoice` (boolean, set on detection), `bill.e_invoice_document_id` (the original when a PDF view was created).
- Module `accounting` (reading), `documents` (detection flag).

## API
- `POST /e-invoices/read` (file or document id → proposal), `GET /documents/{id}/e-invoice` (proposal for a stored document).

## Acceptance criteria
- [x] Official test invoices (XRechnung UBL, XRechnung CII, ZUGFeRD EN16931) are read with correct totals (tests with the files of the KoSIT test suite and Mustang samples, licenses checked).
- [x] Vendor, ticket and cost type are proposed as described (integration test).
- [x] Arithmetic and mandatory field warnings appear (unit tests).
- [x] E2E: upload an XRechnung, check the proposal, save the bill.

## User documentation
- **Help:** "Bills" (section e-invoices), "Document inbox"/"Mailboxes" (detection); legal background § 14 UStG, receipt obligation since 2025, not legal advice.
- **What's new**; website feature text.

## Deviations from the plan
- **Credit notes (type 381):** not recorded as negative bills – bills are positive throughout (statements, payments, DATEV). A credit note is read, named with a warning and its amount is not taken over; the user corrects the original bill instead. Self-billed invoices (type 389, "Gutschrift" in the sense of § 14 (2) UStG) are ordinary invoices.
- **Vendor by VAT ID:** contacts get a field `vat_id` (contact form for service providers, contact page). The VAT ID of a vendor without one is remembered with its first recorded e-invoice (`VendorVatIds`), unless another contact has it. "Create service provider" opens the contact form prefilled (company, service provider, VAT ID, email) and adds address (when a house number is given) and IBANs; only for `MASTER_DATA_WRITE`.
- **Storage:** the bill's `document_id` is the readable PDF view and `e_invoice_document_id` the received XML (as planned); a ZUGFeRD PDF stays the only document. XML files are accepted as documents only in the category BILL and are always downloaded, never previewed.
- **Detection:** new uploads and stored files (upload, bill attachment, Paperless filing) are marked when stored; documents stored before this change are not marked, but "Record as bill" works for them as before. Mailbox attachments are marked when the email is opened (PDF and XML up to 10 MB). In the Paperless-ngx inbox a ZUGFeRD PDF is read when "Record as bill" is chosen; the list of the Paperless inbox has no mark (it does not load the files).
- **Mandatory fields:** the delivery date is not required (§ 31 (4) UStDV allows a reference to the invoice date); checked are seller name, address and VAT ID or tax number, buyer name, invoice number and date, line names, VAT rate and amount.
- **Labour cost:** lines with the unit "hours" (HUR) or a clear name (Arbeitslohn, Monteurstunde, labour …) count, including VAT; taken over only when it fits the apportionable amount.
- **Security:** XML with a document type declaration is never read (no entity expansion); Mustang is used without its PDF/A, visualisation and validation parts (FOP, Batik, preflight excluded).
- **API:** `POST /e-invoices/read` and `GET /documents/{id}/e-invoice` need `ACCOUNTING_WRITE`; a file that is no e-invoice gives the field error `file`/`EInvoice`.

## Not included
Sending e-invoices (decision 521), validation against the full XRechnung schematron (a basic check only), Peppol network.
