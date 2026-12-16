# Feature: Form letters and email dispatch

- **Phase:** 4 – Operations and communication, item 3
- **Status:** Done

## Goal
Recurring letters are written from templates in seconds and sent by post (PDF) or email; statements, dunning letters and rent increase declarations can be emailed too. Every letter sent is archived.

## Users and roles
`ADMIN`, `MANAGER` and `ACCOUNTANT` write and send letters; `ADMIN` and `MANAGER` edit templates; `ADMIN` sets sender name and reply-to; `READONLY` reads (Q2).

## Flow (main scenario)
1. "Letters" (navigation "Operations") has two tabs: sent letters (with recipient, subject, channel, status) and templates.
2. Templates (Q9, Q10): name, category, subject and body with placeholders; a placeholder list explains the available fields; the preview renders the letter for a chosen lease or contact. Shipped templates can be changed and reset.
3. Writing a letter: on a lease or contact page "Write letter" → choose template → the text is filled in and can be edited for this letter → "PDF" or "Send by email" (recipients from the contacts' email addresses, editable; Q12).
4. Serial letter (Q14): from a property page "Letter to all tenants" → template, selection of leases, channel → one PDF for printing or one email per lease.
5. Email from other features: statement (requirement 016), dunning notice (009), rent increase (010), handover protocol (020), contractor order (018) – "Send by email" next to the existing PDF actions; the respective workflow (e.g. "record sending") uses the email time as sending date.
6. Sent emails show their delivery status (QUEUED, SENT, FAILED with reason); failed emails can be retried.

## Data
**LetterTemplate:** `code` (shipped templates), `name`, `category` (TENANT, CONTACT, CONTRACTOR, RENT_INCREASE, GENERAL), `subject`, `body`, `active`.
**Letter:** `templateId`, recipient reference (`leaseId` or `contactId`), `subject`, `body` (rendered text), `channel` (POST, EMAIL), `documentId` (PDF), `createdAt`, `createdBy`.
**OutgoingEmail:** `letterId` or source reference (statement, dunning notice …), `recipients`, `subject`, `text`, attachments (document IDs), `status` (QUEUED, SENT, FAILED), `attempts`, `lastError` (without personal data), `sentAt`.
**Organization:** `senderName`, `replyToEmail`.

## Rules
- Placeholders are whitelisted per category (lease, tenants, property, unit, organization, date; for rent increases the increase); unknown placeholders are rejected when saving the template; missing values render as empty text with a warning in the preview.
- The body is plain text with paragraphs (line breaks), bold via `**text**` as the only formatting; it is escaped and placed into the fixed letter layout (ADR-015).
- Emails: plain text + simple HTML version, PDF attachment; sending through the outbox (ADR-014), at most 3 attempts with backoff, afterwards FAILED.
- Leases: all current tenants as recipients; recipients without email address are reported before sending; no email to contacts without address – the PDF remains.
- Written-form declarations (terminations) are not offered by email (Q12).
- Rent increase letters (index, comparative rent) use the data of the increase (old and new rent, index values, justification, effective date) as placeholders (decision 33).

## Implementation plan
- **Backend (new module `communication`):** changesets `letter_template` (seeded per organization like cost types), `letter`, `outgoing_email`, organization fields; `TemplateRenderer` (pure: placeholder parsing, validation, escaping), `LetterService` (PDF via `PdfRenderer`, layout `letter.html`), `EmailOutbox` + `EmailJob` (Spring Mail, ShedLock), public `EmailDispatch` API used by accounting/tenancy/tickets.
- **Infra:** Mailpit in Docker Compose (SMTP :1025, UI :8025), SMTP settings via environment variables (ADR-014); CI uses Mailpit too.
- **API:** `/letter-templates` (CRUD, reset, preview), `/letters` (paged, write, serial), `/letters/{id}/pdf`, `/emails/{id}/retry`; email actions `/statements/{id}/email`, `/dunning-notices/{id}/email`, `/rent-increases/{id}/email`, `/rent-increases/{id}/letter`.
- **Frontend:** letters page (sent, templates), template editor with placeholder list and preview, "write letter" dialog on lease and contact pages, serial letter dialog on property page, email buttons in statements, dunning and rent increases, sender settings in the organization settings.
- **Tests:** `TemplateRendererTest` (placeholders, escaping, unknown placeholder, bold), outbox retry and failure, integration with Mailpit-compatible GreenMail in tests, rent increase letter content, isolation, roles; Vitest; E2E: write a letter from a template and send it by email (Mailpit API checks the mail in the stack run).
- **Demo data:** sender settings, the shipped templates, one sent letter.

## Acceptance criteria
- [x] Templates with placeholders can be edited and previewed; letters are written as PDF and archived with the lease or contact.
- [x] Letters, statements, dunning letters and rent increases can be emailed with PDF attachment; delivery status and retry are visible.
- [x] Serial letters to the tenants of a property work as PDF and as email.

## Implementation notes
- **Module `communication`:** `TemplateRenderer` (pure: placeholders `{{object.field}}` from the whitelist in `Placeholders`, paragraphs by blank lines, `**bold**`; values are inserted as text and never parsed), `LetterFacts` (German salutation line, names, dates, amounts), `LetterDataRepository` (reads tenants, contacts, tickets and rent increases from the other modules' tables), `LetterService` (preview, write, serial letters), layout `templates/pdf/letter.html`.
- **Templates:** the eight shipped templates (decision 60) live in `ShippedTemplates` and are created per organization when the templates are first listed; "reset" restores that text; shipped templates keep their category and cannot be deleted (deactivate instead).
- **Recipients:** leases go to all current tenants at the address of their building (else the property); contacts at their current address; a contractor order goes to the ticket's contractor; rent increase letters go to the tenants of the increase's lease. The salutation names every tenant with a gender ("Sehr geehrte Frau Schulz, sehr geehrter Herr Schulz,"), otherwise "Sehr geehrte Damen und Herren,".
- **Archiving:** every letter is a PDF document (category LETTER) of the lease, the contact or – for contractor orders – the ticket; contractor letters appear in the ticket history (`LETTER`, via `TicketLetterWritten`).
- **Email (ADR-014):** `outgoing_email` outbox, `EmailJob` (ShedLock, `app.mail.dispatch-delay`, default one minute, five seconds in the Compose stack), at most three attempts (backoff 1 and 5 minutes), then FAILED with the class of the error only; failed emails can be queued again. Reading the email, sending and recording the result are separate transactions. Sender: `SMTP_FROM` with the organization's sender name and reply-to (organization settings). The mail health indicator is off, so an unreachable SMTP server does not make the application unhealthy.
- **Other features:** `EmailDispatch.toLease` emails a document with salutation and closing: `POST /statements/{id}/email` (a draft is sent first with today as sending date), `POST /dunning-notices/{id}/email` (approved notices). Rent increase letters are written through `/letters` with `rentIncreaseId` and the template of the kind (instead of `/rent-increases/{id}/letter`); contractor orders through `/letters` with `ticketId`. Handover protocols follow with requirement 020.
- **Recipients without address** are named in the preview and after sending; if nobody has one, email is refused (`NO_EMAIL_ADDRESS`). Serial letters by email send letters of leases without any address by post and offer them as one PDF for printing. Recipient addresses are taken from the contacts; they are not edited per letter.
- **Preview:** in the "write letter" dialog, for the chosen lease, contact, ticket or rent increase; the template editor itself lists and inserts the placeholders of the category but has no preview.
- **Infrastructure:** Mailpit in Docker Compose (SMTP :1025, UI :8025); GreenMail in the backend tests; the E2E test checks the email through the Mailpit API.

## Not included
Own SMTP accounts per organization, incoming email, read receipts and tracking, rich text editor, letterhead upload (follows), electronic signatures.

## Open questions
Q2, Q9–Q14 – see `phase-4.md`.
