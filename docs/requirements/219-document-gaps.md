# Feature: Documents, pictures, confirmations and portal – what was planned but not built

- **Phase:** 42 – Planned, not built
- **Status:** Approved (2026-12-15); done
- **Gaps:** L10 (requirement 170, lines 15 and 29), L11 (requirement 095, line 49), L45 (requirement 095, line 42), L12 (requirement 185, line 20), L57 (requirement 092, line 67)

## Goal
- **Today:** the document menu offers actions that make no sense for the document (a new ticket from a ticket's own document, a second bill from a bill's document); picture groups of an archived property can still be changed through the API; a picture group linked to a ticket only links to it; a lease contract can be sent for confirmation by link although it needs the written form; the portal tells tenants and owners to send a request about a document but gives them no way to it.
- **Afterwards:** every one of these behaves as requirements 092, 095, 170 and 185 planned it.

## Users and roles
No change of permissions:
- "New ticket": `MASTER_DATA_WRITE` (ADMIN, MANAGER, CLERK); "Record as bill" and "Belongs to bill …": `ACCOUNTING_WRITE` (ADMIN, MANAGER, ACCOUNTANT) – requirement 170.
- Picture groups: view all staff, change `MASTER_DATA_WRITE` – requirement 095.
- Confirmation by link: as requirement 185 (free documents `LETTER_WRITE`).
- Portal: tenants and owners with a portal account – requirement 092.

## Already done
Nothing. All five gaps were checked in the code on 2026-12-15 and still exist.

### L10 – Documents of tickets and bills: only the action that does not apply yet
**Original plan (requirement 170):**
- line 15: "Documents of tickets and bills do not offer the action that already applies to them."
- line 29: "Document already the document of a bill: 'Record as bill' shows 'Belongs to bill …' with a link instead."

**Today:**
- `frontend/src/app/pages/documents/document-section.html:301-309` shows "New ticket" for every document whenever `canEdit()`, also in the documents section of a ticket (`owner.kind === 'ticket'`) and for documents whose target is a ticket.
- `document-section.html:319-328` and `documents-page.html:257-265` show "Record as bill" for every document except pictures, also when a bill already uses the document; `DocumentActions.recordBill` (`document-actions.service.ts:70`) opens a new bill without a look at existing bills.
- `DocumentApi.DocumentResponse` has `ticketId`, but nothing about a bill; `bill.document_id` and `bill.e_invoice_document_id` (accounting) are the only link.
- There is no address that opens one bill: `/accounting/bills` has no parameter for a bill, and the bill "detail" is the `BillDialog`.

**Change:**
1. **Ticket documents:** "New ticket" is not offered for a document whose target is a ticket (`document.ticketId` set) – in the ticket's documents section and in "All documents". A document only *linked* to a ticket (`ticket_document`) keeps "New ticket", because "a letter can concern two tickets" (requirement 170, line 28) and the dialog already says "Already linked to T-…".
2. **Bill documents:** `DocumentResponse` gets `bill` (optional): `id`, `invoiceNumber`, `invoiceDate` of the bill whose `document_id` or `e_invoice_document_id` is the document. Only bills with status `RECORDED` count: a voided bill was wrong, so its document may be recorded again. With several recorded bills (possible today through the API), the newest by invoice date, then id.
3. **Menu:** for a document with `bill`, the menu item "Record as bill" is replaced by "Belongs to bill 4711 of 12/03/2026" (without number: "Belongs to the bill of 12/03/2026"), a link to `/accounting/bills?bill=<id>`. Same permission as "Record as bill" (users who see the bills page also see bills; the item stays with `canEditAccounting()` as before, so the menu does not change for others).
4. **Bills page:** `BillsPage` reads the query parameter `bill` once, loads the bill with `getBill` and opens it in the `BillDialog` as "Edit" (`edit(bill)`, `bills-page.ts:218`) does (other users: see Edge cases); after closing, the parameter is removed (`replaceUrl`). An unknown or deleted bill shows `common.errors.loadFailed` through `Notify` and removes the parameter. `PagedList` keeps unknown parameters, so the list itself is not disturbed.
5. **Backend unchanged otherwise:** `POST /bills` with a `documentId` that another recorded bill already uses is still accepted (see Q219.1).

**Edge cases:**
- **Document of a ticket that is also a bill's document** (an invoice filed with the ticket): no "New ticket", but "Belongs to bill …".
- **E-invoice:** both the XML original and its readable view belong to the bill; both show the link.
- **Bill voided later:** the next list load offers "Record as bill" again.
- **Users without `ACCOUNTING_WRITE` following a shared link** `/accounting/bills?bill=…`: the bills page opens the bill dialog only for `canEditAccounting()`; for others the parameter is removed and the list shows as usual, so nothing is offered they cannot do.

### L11 – Picture groups of an archived property are read-only in the API
**Original plan (requirement 095, line 49):** "Archive: groups of an archived property are read-only like the property."

**Today:** the frontend hides all changes (`canEdit` of the gallery is false for archived properties), but `documents/PictureGroupService.java` (`create` line 70, `update` 80, `delete` 98, `assign` 106, `release` 122) checks only that the property exists. `DocumentService.requireChangeableProperty` (line 431) has the check for documents and answers 409 `PROPERTY_ARCHIVED`.

**Change:** `PictureGroupService` refuses create, update, delete, assign and release with `ConflictException(ProblemCodes.PROPERTY_ARCHIVED, "The property is archived. Restore it before changing it.")` when the group's property (for `release`: the picture's property) is archived. `PictureGroupRepository.propertyExists` becomes `propertyArchived(long) → Optional<Boolean>` (empty = 404), like `DocumentRepository.propertyArchived`. Reading stays possible.

### L45 – A group linked to a ticket shows the ticket's photos
**Original plan (requirement 095, line 42):** "The ticket link of a group shows the ticket's photos in the group section as 'From the ticket' (read-only)."

**Today:** `frontend/src/app/pages/documents/picture-groups.ts:147-153` shows only a link `T-000012 · title`. `PictureGroupResponse` (`PictureGroupController.java:115`) has no ticket photos.

**Change:**
1. **Backend:** `PictureGroupResponse` gets `ticketPictures` (list of `GroupPictureResponse`, phase always empty): the pictures (`category = PICTURE`) whose target is the linked ticket, oldest first. Filled in `listPictureGroups` and in the group returned by create and update; empty in the lists of tickets and bills (as `pictures`). New `PictureGroupRepository.ticketPictures(long ticketId)`.
2. **Frontend:** below the group's own pictures a small heading "From the ticket" with the thumbnails (same grid, no phase badge, no menu, no checkbox in "Add pictures", not part of "Compare", not counted in the number of pictures). A click opens the picture viewer of the gallery when the picture is in it (`openById`); on a unit page whose gallery does not contain it (ticket of another unit or of the whole property) the tile links to the ticket instead.
3. **Owner portal:** unchanged – it shows "only the group, not further pictures" (requirement 095, Rules).

**Edge cases:** ticket without photos – no heading; ticket deleted – the link is gone already (`ON DELETE SET NULL`), so are the photos; a ticket photo deleted on the ticket disappears from the group.

### L12 – A lease contract is not offered for confirmation by link
**Original plan (requirement 185, line 20):** "A lease is not offered for confirmation; the help explains the written form (§ 550 BGB) and recommends a paper or qualified signature." Repeated under "Not included": "confirming leases".

**Today:**
- `frontend/src/app/pages/confirmations/confirmation-dialog.ts:271` offers every PDF of the lease or contact.
- `communication/ConfirmationService.java:395-410` checks PDF and owner of the document, nothing else.
- The help already says "Leases are not offered for confirmation" (`confirmations.md#good-to-know`), which is not true today.

**How a lease contract is recognised** (there is no own document category):
- documents referenced by a stored lease contract: `lease_contract.document_id` (generated contract, stored with category `CONTRACT` by `LeaseContractService.create`) and `lease_contract.signed_document_id` (the signed scan, any category);
- every document **of a lease** with category `CONTRACT` (uploaded contracts and addenda; the SEPA mandate forms the SEPA flow stores there are sent through their own kind and never as a chosen document).

Contact documents with category `CONTRACT` (for example a contractor's agreement) stay allowed. See Q219.2.

**Change:**
1. **Backend:** `ConfirmationService.target` refuses a chosen document that is a lease contract by the rule above, for every kind that takes a document (all but `SEPA_MANDATE`): `FieldValidationException("documentId", "LeaseContract")`. `resend` (line 210) gets the same check for requests of these kinds sent before the change; a `SEPA_MANDATE` request, whose form is a `CONTRACT` document of the lease, is never checked. `ConfirmationRepository` gets `leaseContractDocument(long documentId)` (jOOQ read of `lease_contract` and `document`).
2. **Frontend:** the document list of the dialog leaves out lease documents with category `CONTRACT`; below the field a hint "Lease contracts are not offered: they need the written form (§ 550 BGB)." when at least one was left out. The server code `LeaseContract` maps to `validation.leaseContract` in `core/forms/validation-messages.ts` (for a signed scan of another category, which only the server recognises).
3. **Help:** `confirmations.md#good-to-know` keeps its sentence; it becomes true.

### L57 – "Questions? Send a request" with a link in the portal
**Original plan (requirement 092, line 67):** "No reply: the portal shows 'Questions? Send a request' with a link to portal requests (requirement 059), no reply in the dispatch."

**Today:** `frontend/src/app/pages/portal/portal-documents-page.ts:140` shows the text `portal.dispatches.questions` ("Questions about it? Send a request to your management.") without a link.

**Change:**
1. The hint in each opened dispatch becomes "Questions about it?" followed by a link "Send a request" to `/portal/requests/new?type=OTHER&about=<dispatch id>` (test id `portal-dispatch-request-<id>`).
2. `PortalRequestNewPage` reads the query parameters once: `type` preselects the type if it is one the user may send; `about` (a dispatch id, looked up among the newest 100 dispatches of `listPortalDispatches`) prefills the text of an "Other request" with "Regarding “<subject>” of <date>: " – editable. An unknown id is ignored. See Q219.3.
3. Same for owners (the page is shared); tenants and owners both have the request type "Other request".

## Implementation plan
One branch `feature/document-gaps`, one PR.
1. **Backend – documents (L10):**
   - `DocumentRepository.select()` gets a correlated subquery for the newest `RECORDED` bill with `BILL.DOCUMENT_ID = DOCUMENT.ID or BILL.E_INVOICE_DOCUMENT_ID = DOCUMENT.ID` (id, invoice number, invoice date); `Document` gets `DocumentBill bill` (nullable record in `documents`).
   - `DocumentApi.DocumentResponse` gets `DocumentBillResponse bill` (`@Schema(description = "The recorded bill this document belongs to (requirement 170)")`); `toString` stays redacted.
2. **Backend – picture groups (L11, L45):** `PictureGroupRepository.propertyArchived`, `ticketPictures`; `PictureGroupService.requireChangeable(propertyId)` in `create`, `update`, `delete`, `assign`, `release`; `GroupDetails` gets `ticketPictures`; `PictureGroupResponse.ticketPictures`.
3. **Backend – confirmations (L12):** `ConfirmationRepository.leaseContractDocument`; check in `ConfirmationService.target` and in `resend` (not for `SEPA_MANDATE`).
4. **OpenAPI:** regenerate `backend/openapi.yaml` (`OpenApiSpecificationTest`); no new operations.
5. **Frontend – documents (L10):** `document-section.html` and `documents-page.html`: "New ticket" only without `document.ticketId`; "Record as bill" only without `document.bill`, otherwise the link item (`documents.actions.belongsToBill`, `documents.actions.belongsToBillUndated` – with and without number); `hasActions` unchanged. `bills-page.ts`: query parameter `bill`.
6. **Frontend – picture groups (L45):** `picture-groups.ts` section "From the ticket" (`pictureGroups.fromTicket`), test ids `picture-group-ticket-pictures-<groupId>`, `group-ticket-picture-<documentId>`.
7. **Frontend – confirmations (L12):** `confirmation-dialog.ts` filter and hint (`confirmations.dialog.leaseContractHint`); `validation-messages.ts`: `LeaseContract: 'validation.leaseContract'`.
8. **Frontend – portal (L57):** `portal-documents-page.ts` link (`portal.dispatches.questionsLink`, the text `portal.dispatches.questions` becomes "Questions about it?"); `portal-request-new-page.ts` query parameters (`portal.requests.regarding`).
9. **i18n en + de** for all keys above.
10. **Help and screenshots** (see User documentation).

## Tests
- **Backend:**
  - `DocumentIntegrationTest`: a property document used by a recorded bill returns `bill` with id, number and date; after voiding the bill `bill` is empty; an e-invoice original and its view both return the bill.
  - `portal/PictureGroupIntegrationTest`: after archiving the property, create, update, delete, assign and release answer 409 `PROPERTY_ARCHIVED`, listing still works; after restoring, changes work again. A group linked to a ticket with two photos lists them in `ticketPictures` (oldest first), not in `pictures`, and `pictureCount` stays the number of own pictures; the ticket's documents that are not pictures are not listed.
  - `portal/ConfirmationLinkIntegrationTest`: sending a lease document with category `CONTRACT` → 400 `documentId`/`LeaseContract`; the generated contract of `LeaseContractService` and a signed scan with category `OTHER` named as `signed_document_id` → refused; a contact document with category `CONTRACT` → accepted; a handover protocol → accepted as before; resending a SEPA mandate request still works.
- **Vitest:**
  - `document-section.spec.ts`: no "New ticket" in a ticket's section and for a document with `ticketId`; "Belongs to bill 4711 of …" with the link instead of "Record as bill" for a document with `bill`; "Record as bill" without `bill`.
  - `documents-page.spec.ts`: the same two rules in "All documents".
  - `bills.spec.ts` (bills page): `?bill=5` loads bill 5 and opens the dialog, then removes the parameter; an unknown bill shows the load error.
  - `picture-groups.spec.ts`: "From the ticket" with the ticket pictures, no menu on them, not offered in "Add pictures", not in the comparison; a click on a picture not in the gallery links to the ticket.
  - `confirmations.spec.ts`: a lease document with category `CONTRACT` is not offered and the hint shows; the server code `LeaseContract` shows its message.
  - Portal: new `portal-documents-page.spec.ts` shows the link with `type=OTHER&about=<id>`; `portal-request-new-page.spec.ts` preselects "Other request" and prefills the text from `about`, ignores an unknown id and a type the user may not send.
- **E2E:** `e2e/document-actions.spec.ts` (requirement 170 had one): record a bill from a property document, then the menu of that document shows "Belongs to bill …" and the link opens the bill. `e2e/dispatches.spec.ts`: `tenant.a` opens a dispatch and follows "Send a request" to the new request page with "Other request" chosen.

## Acceptance criteria
- [ ] Given a document of a ticket, then its menu offers no "New ticket"; a document only linked to a ticket still does.
- [ ] Given a document used by a recorded bill, then its menu shows "Belongs to bill … " linking to the bill instead of "Record as bill"; after voiding that bill "Record as bill" is back.
- [ ] `/accounting/bills?bill=<id>` opens that bill for users who may edit bills.
- [ ] Given an archived property, every change of its picture groups through the API answers 409 `PROPERTY_ARCHIVED`.
- [ ] Given a picture group linked to a ticket with photos, then the group shows them under "From the ticket", read-only.
- [ ] Given a lease contract document, then the confirmation dialog does not offer it and the API refuses it.
- [ ] Given an opened dispatch in the portal, then "Send a request" opens a new "Other request" that names the dispatch.

## User documentation
- **Help (de + en):**
  - `documents.md#actions`: "A document of a ticket offers no **New ticket**. A document that already belongs to a bill shows **Belongs to bill …** instead of **Record as bill** and opens that bill."
  - `properties.md#picture-groups`: a step or sentence "A group linked to a ticket also shows the ticket's photos under **From the ticket**; they stay with the ticket and cannot be added to the group." (`units.md` refers to the same section).
  - `confirmations.md#send`: in step 2 "Lease contracts are not offered, see [Legal background](confirmations.md#legal)"; `#good-to-know` unchanged.
  - `portal-tenant.md#dispatches` and `portal-owner.md#documents`: "Questions about a document? **Send a request** under the dispatch opens a request that names it."
  - Hidden source comments `<!-- requirement 170 -->`, `<!-- requirement 095 -->`, `<!-- requirement 185 -->`, `<!-- requirement 092 -->`.
- **Screenshots:** `properties-picture-groups` (only if the help-screenshot group gets a ticket link with photos – the spec `help-screenshots/picture-groups.spec.ts` links the group to a demo ticket and uploads one photo to it); `portal-tenant-dispatches` (mobile, shows the link). `documents-actions` stays (the shown document is not a bill's document).
- **What's new:** one entry, e.g. "**Documents and pictures:** a document of a bill leads to its bill, picture groups show the photos of their ticket, and in the portal a question about a document goes straight to a request." (L11 and L12 are corrections and are not listed.)
- **Website:** label `no-website` – no new feature for the feature list, and no website screenshot shows these pages.

## Not included
- Refusing a second bill for the same document in the API (Q219.1).
- Ticket photos in the owner portal.
- A document category "Lease contract"; qualified electronic signatures (requirement 185, "Not included").
- A reply inside the dispatch (requirement 092: "no reply in the dispatch").

## Open questions
- **Q219.1 – One invoice, two bills?** An invoice can cover two cost types (for example caretaker and garden), which today means two bills with the same document. The original plan replaces "Record as bill" by the link, so a second bill from the same document would need a new upload.
  - A: as planned – the link replaces "Record as bill"; the API still accepts the same document for a second bill.
  - B: show the link and keep "Record as bill", whose dialog then says "Already the document of bill …".
  - **Recommendation: A.** It prevents the same invoice from being counted twice in a utility statement, which is the more frequent and more expensive mistake; splitting stays possible from the bills page.
- **Q219.2 – What counts as a lease contract?**
  - A: documents of a lease with category `CONTRACT`, plus the generated and signed contracts recorded in the lease contract wizard (any category).
  - B: only the documents recorded by the lease contract wizard.
  - **Recommendation: A.** Uploaded contracts and addenda are filed as `CONTRACT` and need the written form just as much; other confirmations (protocols, key receipts, house rules) are never filed as `CONTRACT` of a lease.
- **Q219.3 – What does "Send a request" prefill?**
  - A: the type "Other request" and the text "Regarding “<subject>” of <date>: ", editable.
  - B: only the link to the new request page, nothing chosen.
  - **Recommendation: A.** The management sees at once which dispatch the question is about; the tenant can still change everything.

## Decisions (2026-12-15)
All open questions answered as recommended: Q219.1 → decision 627, Q219.2 → decision 628, Q219.3 → decision 629.

## Implementation notes
Deviations and details decided during implementation (2026-12-16):
- **Branch:** `feature/phase42-documents` instead of `feature/document-gaps` (name of the phase run).
- **Screenshot `properties-picture-groups`:** the demo data have no ticket of "Ahornweg 5", and tickets cannot be deleted. `help-screenshots/picture-groups.spec.ts` therefore creates the ticket "Water stain in the staircase" for the whole property (owners see only tickets of their units), uploads one photo to it and links the group; at the end it deletes the photo and closes the ticket as done, so it stays out of the open tickets.
- **Confirmation dialog:** the document field had no error line, so the server code `LeaseContract` (and the existing `Pdf`, `NotOfRecord`) were not visible; the field now shows the server's message below it.
- **Hint "Lease contracts are not offered":** it also shows when the only `CONTRACT` document left out of a lease is a SEPA mandate form (stored as `CONTRACT` of the lease, decision 628); such forms are sent through their own kind anyway.
- **Backend test of the wizard contracts:** `ConfirmationLinkIntegrationTest` records the lease contract row directly (generated contract and signed scan with category `OTHER`) instead of generating the PDF through `LeaseContractService`; the check reads only `lease_contract.document_id` and `signed_document_id`.
- **"What's new":** dated 16 December 2026 (`#2026-12-16-documents-and-pictures`), the day the entry was written.
- **"What's new" link of the portal item:** "What's new" may only link chapters of the staff help, so the item links `documents.md#dispatch`, which gets one sentence on requests about a dispatch (de + en).
