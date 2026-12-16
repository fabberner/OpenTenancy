# Feature: Bills (operating cost receipts)

- **Phase:** 3 – Utility costs, item 2
- **Status:** Done

## Goal
The user records every incoming invoice of a property with cost type, amount, service period and the share that may be charged to tenants, so the statement can be calculated from it.

## Users and roles
`ADMIN`, `MANAGER` and `ACCOUNTANT` record, change and void bills; `READONLY` reads.

## Flow (main scenario)
1. "Bills" (under accounting) lists bills: invoice date, vendor, property, cost type, service period, gross amount, apportionable amount, paid; filters property, cost type, year, status.
2. The user records a bill: property (optionally building or unit as scope), vendor (contact), cost type, invoice number and date, service period, gross amount, apportionable amount (default: gross if the cost type is apportionable, else 0), labour cost for § 35a EStG, description; attaches the PDF.
3. The user links an imported outgoing payment to the bill (Q15); the bill shows "paid on".
4. A wrong bill is voided (it stays visible but does not count).

## Data
**Bill:** `propertyId`, `buildingId` or `unitId` (optional scope), `vendorContactId`, `costTypeId`, `invoiceNumber`, `invoiceDate`, `receivedDate`, `servicePeriodFrom`, `servicePeriodTo`, `grossAmount`, `apportionableAmount` (0 ≤ x ≤ gross), `householdServicesLaborCost` (0 ≤ x ≤ apportionable), `status` (RECORDED, VOID), `paidDate`, `paymentId`, `description`, `documentId`.

## Rules
- **Period allocation (Q4, service period principle):** the part of a bill inside a billing period = apportionable amount × days of the service period inside the billing period ÷ days of the service period; without service period the bill counts fully in the period containing the invoice date.
  Example: insurance 1,460.00 € for 1 July 2026 – 30 June 2027 (365 days); for 2027: 181 days → 1,460.00 × 181/365 = **724.00**.
- The same vendor and invoice number cannot be recorded twice (warning, not an error, since vendors differ in numbering).
- Bills of archived properties are read-only; bills used by a final statement cannot be changed (only voided before).

## Implementation plan
- **Backend (`accounting`):** changeset `bill`, `PeriodShare` (pure, with the example), repository, service, controller; link to `payment` (direction OUT) with suggestions by vendor IBAN and amount.
- **API:** `/bills` (paged, filters), `/bills/{id}` (CRUD, void), `/bills/{id}/payment` (link, unlink), `/bills/{id}/payment-suggestions`; documents with link type `BILL`.
- **Frontend:** bills page with list and dialog (vendor search like owners), document upload in the dialog, link to payment.
- **Tests:** `PeriodShareTest` (example above, leap years, period inside/outside), validation, void, isolation, roles; Vitest; E2E: accountant records a bill with PDF.
- **Demo data:** bills of the previous year for Lindenhof (property tax, water, waste, insurance across the year change, caretaker with labour share).

## Acceptance criteria
- [x] Bills with service period, apportionable amount and § 35a share can be recorded and voided.
- [x] The share of a bill in a period matches the hand-calculated example.
- [x] Outgoing payments can be linked to bills.

## Implementation notes
- **Documents:** the scanned bill is uploaded with `POST /bills/{id}/document` (permission `ACCOUNTING_WRITE`, since accountants may not upload property documents) and stored via `DocumentArchive.storeForProperty` as a document of the property (of the unit for unit bills), category `BILL`. No separate document link type was needed; `bill.document_id` references the document (set to null if it is deleted).
- **Payments:** linking sets the outgoing payment to `ALLOCATED` and the bill's paid date to the booking date; unlinking or voiding the bill sets it back to `OPEN` unless another bill uses it. Outgoing payments cannot be unallocated on the payments page. Without a linked payment the paid date can be entered by hand.
- **Duplicates:** `possibleDuplicate` marks bills when another valid bill of the same vendor has the same invoice number (case-insensitive); shown as warning icon in the list.
- **Year filter:** bills whose service period overlaps the year, or without service period whose invoice date lies in it. The list shows recorded bills by default.
- `PeriodShare` (pure) is ready for the statement (item 5); `PeriodShareTest` contains the insurance example (724.00) and a leap year case.
- Deviation: bills stay changeable after a final run, because corrections (requirement 016) calculate with the current bills; sent statements themselves are never changed.
- Demo data (changeset `0027`): four fictitious vendors, six bills of 2025 for Wohnanlage Lindenhof (incl. insurance across the year change and caretaker with labour cost) and an open outgoing payment to the caretaker.
- Page: "Bills" (`/accounting/bills`, linked from the payments page).

## Not included
Invoice scanning/OCR, VAT handling (decision 20), approval workflows, paying bills from the software.

## Open questions
Q4, Q15 – see `phase-3.md`.
