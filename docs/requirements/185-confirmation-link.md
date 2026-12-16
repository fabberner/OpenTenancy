# Feature: Confirmation by link

- **Phase:** 37 – Confirm and report, item 1
- **Status:** Done (2026-12-07), approved 2026-12-07 (decisions 531–535)

## Goal
Protocols, key receipts and consents still go out on paper and come back signed – or not. Afterwards a document is sent for confirmation by link (email) or in the portal; the recipient reads it, types the name, ticks and optionally signs; the confirmed PDF with a proof page is filed.

## Users and roles
- Sending for confirmation: who may create the document (handover protocol: `MASTER_DATA_WRITE`; letters/consents: `LETTER_WRITE`; SEPA mandate: `ACCOUNTING_WRITE`).
- Recipients: contacts (tenants, owners) – by link without account, or in the portal.

## Flow (main scenario)
1. **Send (decisions 531, 535):** "Send for confirmation" on a completed handover protocol, a key handover receipt, the current house rules (to the tenants of a lease), a rent increase demand (consent, § 558b BGB), a SEPA mandate form of requirement 181 and on any PDF document of a lease or contact ("free document"). Recipients: the contacts of the lease (preselected tenants) with email; portal users additionally see it in the portal. Optional message.
2. **Recipient page (decision 532):** `/confirm/{token}` (or Portal › Confirmations): the document (PDF viewer), the text "I confirm …" per kind (e.g. "I agree to the rent increase to … from …"), name field, checkbox, optional signature with the finger, "Confirm" or "Decline" with reason. For a SEPA mandate the page also asks account holder and IBAN.
3. **Proof (decision 533):** the confirmed PDF = the document + an appended proof page (kind, document title, SHA-256 of the original, recipient, typed name, time (Europe/Berlin), shortened IP address (/24, /48), device (browser/OS), signature image if given, link id); filed with the lease or contact (category CONFIRMATION); the original stays unchanged. The consequences: consent to a rent increase records the consent on the increase (requirement 010); an online SEPA mandate becomes an active mandate with signature date = confirmation date.
4. **Follow-up (decision 534):** status per recipient (SENT, OPENED, CONFIRMED, DECLINED, EXPIRED, WITHDRAWN); reminder email after 7 days; expiry after 14 days; staff can withdraw or resend (new link).

## Edge cases and error cases
- A lease is not offered for confirmation; the help explains the written form (§ 550 BGB) and recommends a paper or qualified signature.
- Several tenants: each confirms separately; a consent to a rent increase counts when all tenants consented.
- A changed document after sending invalidates the open links (hash differs).

## Data
- `confirmation_request` (kind, document_id, lease/contact, subject reference, message, created_by), `confirmation_recipient` (request, contact, token hash, encrypted token, status, opened_at, confirmed_at, typed name, ip prefix, user agent, decline reason, signature, result_document_id, reminded_at).
- Module `communication`.

## API
- Staff: `POST /confirmations`, `GET /confirmations?leaseId|contactId`, `POST /confirmations/{id}/withdraw`, `POST /confirmation-recipients/{id}/resend`.
- Public: `GET /public/confirmations/{token}`, `GET …/document`, `POST …/confirm`, `POST …/decline`; portal `/portal/confirmations`.

## Acceptance criteria
- [x] Confirming creates the PDF with proof page and correct SHA-256; declining records the reason (integration tests).
- [x] Consent to a rent increase and an online SEPA mandate take effect (integration tests).
- [x] Reminder after 7 days and expiry after 14 days (job test with fixed day).
- [x] E2E: send a handover protocol, confirm by link, see the confirmed PDF.

## User documentation
- **Help:** new chapter "Confirmation by link" (`confirmations.md`, de/en; kinds, proof page, legal background: text form § 126b BGB, written form § 550 BGB, not legal advice); "Handover", "Keys", "Rent increase", "Direct debit", "Tenant portal".
- **What's new**; website feature text.

## Deviations from the plan
- **Where to send:** the card "Confirmations by link" on the tab "Documents" of a lease (all kinds) and of a contact (key receipt, document) opens one dialog; shortcuts with everything preset: the icon next to a completed handover protocol, next to a declared comparative rent increase and in the menu of a pending SEPA mandate. A key receipt is chosen as PDF of the lease or contact (there is no separate button in the key register).
- **SEPA mandate:** the pending mandate of requirement 181 is the subject; sending stores its form as lease document (category CONTRACT) and sends it to exactly one recipient. Confirming sets holder, IBAN (BIC kept only for the same account), the signature date and the confirmed PDF as the mandate document; the mandate becomes active.
- **Rent increase:** only declared comparative rent increases (index increases need no consent); the consent is recorded with the date of the last confirmation when every recipient of the request confirmed.
- **House rules:** the PDF of the current house rules version of the lease's property (a property document) is allowed besides documents of the lease.
- **Portal:** `GET /portal/confirmations` lists the open confirmations of the user's contact with the path of their link; the portal opens the same public page (one confirmation flow). The confirmed PDF is shared with the portal.
- **Proof:** the proof page is rendered with the PDF renderer and appended with PDFBox; the device is shown as browser / operating system read from the user agent (stored up to 400 characters). The link id on the page is "C-<recipient id>".
- **Changed document:** the SHA-256 of the document is stored when sending; a different hash closes the open links ("The document was changed after it was sent"); resending checks it, too.
- **Reminder and expiry:** a daily job (7:15) reminds recipients who got the link by email once after 7 days and marks open links expired after 14 days; the public page treats links older than 14 days as expired even before the job ran.
- **No staff notification** of answers in this item; the status is shown in the card.
- **Rate limits:** 600 reads per 10 minutes and 60 answers per hour per address, as for contractor links.
- **DTO names:** `ConfirmationLinkResponse`/`ConfirmationLinkRecipientResponse`/`ConfirmationLinkRequest` (`ConfirmationResponse` already exists).

## Not included
Qualified electronic signatures through a provider, confirming leases.
