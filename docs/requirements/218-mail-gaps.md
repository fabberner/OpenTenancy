# Feature: Mailboxes, correspondence and Paperless-ngx as planned

- **Phase:** 42 – Planned, not built
- **Status:** Approved (2026-12-15); done
- **Gaps:** L24, L25, L47 (requirement 159), L26 (requirements 160, 162), L27, L46 (requirement 158), L48 (requirement 165)

## Goal
- **Today:**
  - the correspondence lists cannot be narrowed to a property, a contact or a period;
  - an email from an unknown sender cannot become a contact while it is taken over, and several emails have to be taken over one by one;
  - an email taken over twice is only mentioned;
  - the inbox can reply but not forward, and cannot move an email to a folder;
  - the emails of the application always leave through the installation's mail server;
  - the bill dialog does not say why invoice number or amount stayed empty, and a bill filed from Paperless-ngx has no way back to it.
- **Afterwards:** these work as requirements 158, 159, 160 and 165 planned them, and replying and forwarding are covered by an E2E test.

## Users and roles
No new permissions:
- **Correspondence lists:** all staff, as today.
- **Take over, reply and forward:** `LETTER_WRITE` and `PERSONAL_DATA_READ` (ADMIN, MANAGER, CLERK), as the current take-over and reply. "Create contact" additionally needs `MASTER_DATA_WRITE`.
- **Move to a folder:** everybody who may read the mailbox (own mailbox; shared mailboxes with `PERSONAL_DATA_READ`).
- **Sender of the application's emails:** administrators (`ORGANIZATION_ADMIN`, who also manage the shared mailboxes).
- **Bills from Paperless-ngx:** `DOCUMENT_INBOX` and `ACCOUNTING_WRITE`; "Open in Paperless" for everybody who sees the bill, while a connection exists.

### L24 – Filters of the correspondence
- **Original plan:** "filters kind (letter, email), direction (incoming, outgoing), property, contact, period" (requirement 159, line 13).
- **Today:**
  - The page `pages/letters/letters-page.ts` separates the kinds by tabs (letters, circulars, emails, email outbox, templates).
  - The letters tab filters by channel (`letters-page.html:22`), the emails tab by direction (`:170`); both search.
  - `GET /letters` (`LetterController.java:213`) accepts `leaseId`, `contactId`, `ticketId`, `rentIncreaseId` and `channel`, but no property or period.
  - `GET /correspondence/emails` (`listCorrespondenceEmails`, `NoteController.java:339`) accepts `propertyId`, which the page does not use.
- **Already done:** kind (the tabs) and direction (emails tab).
- **Change:**
  - **API:**
    - `listLetters` gets `propertyId`, `from` and `to` (dates in Europe/Berlin, compared with the date the letter was written).
    - `listCorrespondenceEmails` gets `contactId`, `from` and `to` (compared with `occurred_at`).
    - Parameters as `@RequestParam(required = false)`, the same names as on `listDunningNotices`.
  - **Matching:**
    - **Property:** a letter belongs to the property of its lease, its ticket or its rent increase. Letters to a contact only (no lease, no ticket) belong to no property and are not shown with a property filter. Emails keep today's rule: notes linked to the property, its units or its leases.
    - **Contact (Q218.1):** letters to the contact, and letters to leases in which the contact is a tenant. Emails linked to the contact, or to a lease in which the contact is a tenant.
  - **Repositories:** `LetterRepository.Filter` and the query get `propertyId`, `from` and `to`. `NoteRepository.emails` gets `contactId`, `from` and `to`.
  - **Frontend:** in the toolbars of the letters tab and of the emails tab:
    - `ot-filter-chip` for the property, with options from `core/list/property-options.ts`;
    - a new `ot-contact-chip`;
    - `ot-period-chip` (filters `from`/`to`).
    - The letters tab keeps its filters in the URL (`allowed` gets the new keys); the emails tab keeps them in the list, as today.
  - **New `ot-contact-chip`** (`core/list/contact-chip.ts`, exported next to the other chips): a chip whose menu holds a search field with the suggestions of `core/contacts/contact-search.ts` (`contactSuggestions`). It stores the filter `contactId` and shows the chosen name. Restored from the URL, it loads the name with `getContact`. It follows the look of `ot-filter-chip` and is added to `/dev/building-blocks`.

### L25 – "Create contact" from an unknown sender
- **Original plan:** "Unknown sender: fields empty; 'Create contact' from the sender." (requirement 159, line 20).
- **Today:** `pages/communication/note-dialog.ts` proposes the contacts with the sender's address (`chooseEml`, line 571). Without a match, the user can only search (`contactSearch`, line 486).
- **Change:**
  - When the email's proposal has no contact and a sender address, the note dialog shows below the contact search: "No contact has the address anna@example.org." and the button **Create contact** (`note-create-contact`). The button needs `canEditMasterData`.
  - It opens `ContactFormDialog` (lazy import as in `bill-dialog.ts:454`) with `prefill`, which gets `firstName`, `lastName` and `kind` in `ContactFormData`:
    - kind person;
    - email = the sender's address;
    - a display name with a space becomes first name (all but the last word) and last name (the last word); a single word becomes the last name; without a name, both stay empty for the user.
  - The saved contact is added as link of the note, like a chosen proposal. Leases are not proposed, because a new contact has none.
  - Cancelling the contact form changes nothing.

### L47 – Taking over several emails, and emails taken over twice
- **Original plan:** "'Take over' on one or several emails opens a dialog …" (requirement 159, line 14); "Taken over twice: recognised by Message-ID; offered to open the existing entry." (line 19).
- **Today:**
  - `pages/mail/inbox-page.ts` has `takeOver(message)` for the open email only (line 549); the list has no selection.
  - The note dialog shows the hint `communication.dialog.alreadyTakenOver` ("This email is already in the correspondence. Saving keeps it a second time.", `note-dialog.ts:141`) but offers no way to open the entry.
- **Change, several emails (Q218.2):**
  - Each email row of the inbox list gets a checkbox (`inbox-select-<uid>`). With a selection, the toolbar shows **Take over (3)** (`inbox-take-over-selected`); it needs the take-over permission.
  - The note dialog opens once per selected email, one after the other, each filled from its own email and sender as today.
  - The dialog title reads "Take over email 2 of 3". Besides **Save** there are **Skip** (next email) and **Cancel** (stops the rest).
  - At the end a confirmation names the count: "2 emails taken over, 1 skipped" (`mail.inbox.takenOverCount`).
  - Each saved email is marked taken over in the mailbox as today.
  - A selection holds at most 20 emails (the count of one list page is 25).
  - The selection is cleared when the folder, the page or the mailbox changes.
- **Change, taken over twice (Q218.3):**
  - The hint becomes an `ot-notice` "This email is already in the correspondence." with the button **Open entry** (`note-eml-open-existing`).
  - The button opens the existing entry in `pages/letters/email-detail-dialog.ts` (by `getNote`, as `letters-page.ts:383` does) on top of the note dialog.
  - Saving a second time stays possible.
  - In a sequence of several emails, an email already taken over shows the same notice; **Skip** is the obvious next step.

### L26 – Forward from the inbox, E2E for reply and forward
- **Original plan:** "Replies: a received email can be answered from the inbox (reply/forward) with the same dialog." (requirement 160, line 16); "Reply to an inbox email (E2E)." (line 28). Requirement 162 (lines 134–135) noted that the E2E stack has no mail server.
- **Today:**
  - `inbox-page.ts:582` has `reply`; there is no forward.
  - `SendRequest` of `POST /mailboxes/{id}/send` (`MailboxController.java:260`) takes document IDs as attachments only.
  - Mailboxes are tested in the backend against GreenMail (`MailboxIntegrationTest`). The E2E only connects an unreachable server (`e2e/mailboxes.spec.ts`). The local stack has Mailpit, which has no IMAP.
- **Change, forward (Q218.4):**
  - **Forward** (`inbox-forward`) next to **Reply**, with the same permission. It opens `send-email-dialog.ts` with:
    - an empty recipient;
    - "Fwd: " before the subject (no second prefix if the subject starts with "Fwd:", "WG:" or "Fw:");
    - the text after a header block ("---------- Forwarded message ----------", From, Date, Subject, To, translated by `mail.send.forwardHeader`);
    - the attachments of the email, listed by name; each can be removed with its chip.
  - **API:** `SendRequest` gets `forward` (`{folder, uid, attachments: [index]}`).
    - `MailSendService.send` loads these attachments of the message from the same mailbox (`MailConnector`) and attaches them.
    - The existing limit of 20 MB for all attachments applies before sending.
    - A message that is gone gives 404 `MAIL_MESSAGE_GONE` (new problem code, i18n).
    - No `inReplyTo` is set.
  - The forwarded email is kept like a reply: at the contacts with a recipient's address, in Sent.
- **E2E (Q218.5):**
  - A GreenMail container (`greenmail/standalone`, Apache 2.0) joins the default local stack in `infra/docker-compose.yml`: IMAP 3143 and SMTP 3025 without TLS, accounts created on first login. It is only reachable from localhost and only in the development stack; the self-hosting package does not get it.
  - The application refuses mailboxes that point into its own network (requirement 188, decision 548). The E2E backend (`bootRun`, profile `dev`) already switches this check off (`app.outbound.check: ${APP_OUTBOUND_CHECK:false}` in `application-dev.yml`, "Paperless-ngx stand-in, GreenMail"), so `localhost:3143` works without a change.
  - New `e2e/inbox.spec.ts`:
    1. `clerk.a` connects the mailbox `clerk.a@opentenancy.test` at GreenMail;
    2. an email to that address is placed through the API of the application (`sendMailboxEmail` to the clerk's own address);
    3. the clerk opens it in the inbox and replies; the reply is in "Sent" and in the correspondence;
    4. the clerk forwards it to a second address with its attachment;
    5. the clerk moves it to a folder (L27);
    6. the clerk takes over two emails at once (L47).
  - `docs/developer/e2e-coverage.md` and the note in requirement 162 are updated.

### L27 – Moving an email to a folder
- **Original plan:** "marking read/unread and moving to a folder work on the server" (requirement 158, line 14).
- **Today:** `MailboxController` has `seen` (line 372) and `taken-over` (line 393), but no move. The inbox has no such action. The help says moving happens in other email programs (`email.md#good-to-know`).
- **Change:**
  - **API:** `POST /mailboxes/{id}/messages/{uid}/move?folder=<source>` with body `{target}` (`moveMailboxMessage`, `@Tag` of the controller), 204.
    - Access as for `seen`: the user's own mailbox, or a shared one with `PERSONAL_DATA_READ`.
    - The target must be one of `folders()` and differ from the source; otherwise 400 (field `target`).
  - **`MailConnector.move`:**
    - with the IMAP `MOVE` capability, `IMAPFolder.moveUIDMessages`;
    - without it, with `UIDPLUS`: copy, set `\Deleted` and `UID EXPUNGE` of that message only;
    - without either, it refuses with 409 `MAIL_MOVE_UNSUPPORTED`, because a plain `EXPUNGE` could remove other emails marked deleted by another program.
    - Flags and the "OpenTenancy" keyword move with the message.
  - **Inbox:**
    - **Move to …** (`inbox-move`) in the actions of an open email: a menu of the other folders (`INBOX` shown as "Inbox").
    - After moving, the email leaves the list, the reader is cleared, and a confirmation names the folder (`mail.inbox.moved`).
    - With a selection (L47), **Move (3)** moves the selected emails one by one and reports how many were moved.

### L46 – Emails of the application through the shared mailbox
- **Original plan:** "System emails (notifications, invitations) still go through `SMTP_*` unless the admin chooses the shared mailbox as sender." (requirement 158, line 21).
- **Today:**
  - All emails of the outbox go through `EmailSender` (`communication/EmailSender.java`) with the `JavaMailSender` of the installation (`SMTP_*`), from `app.mail.from` with the organization's sender name and reply-to.
  - There is no choice. `email-settings-section.ts` shows the installation's server and sends a test email.
- **Change:**
  - **Data:** changeset `NNNN-system-mailbox.xml`:
    - `mailbox.system_sender` (`boolean`, not null, default false);
    - a check `mailbox_system_sender_check` (`system_sender = false OR user_id IS NULL`, only shared mailboxes);
    - a partial unique index `mailbox_tenant_id_system_sender_key` on `tenant_id` where `system_sender` (one per organization).
    - Removing the mailbox removes the choice with it.
  - **API:**
    - `PUT /mailboxes/system-sender` with `{mailboxId}` (null: the installation's server) (`setSystemSenderMailbox`, `ORGANIZATION_ADMIN`). Only a shared mailbox of the organization; otherwise 400.
    - `MailboxResponse` gets `systemSender`.
    - `getEmailSettings` (`EmailSettingsResponse`) gets `systemMailbox` (`{id, address}` or empty).
  - **Sending (Q218.6):**
    - The module `communication` declares the interface `SystemMailRoute` (`Optional<MimeMessage> send(MessageBuilder)`); `mail` implements it (`MailboxSystemRoute`).
    - When the organization has a system sender, `EmailSender.send` builds the message as today. From becomes the mailbox address with the organization's sender name; reply-to stays the organization's reply-to address if one is set. The message is sent through the mailbox's SMTP (`MailConnector.send`, OAuth tokens included).
    - Without a system sender, nothing changes.
    - Emails of the kind `INSTALLATION` (backup problems) always use the installation's server, because they concern the installation, not one organization.
    - The test email of the section uses the same route, so administrators see whether the mailbox works.
  - **Failures (Q218.7):**
    - A failed attempt follows the existing retries and "not delivered" rules (decision 590, requirement 209); there is no fallback to the installation's server.
    - The problem `OperatingProblem.EMAIL` on the overview names the shared mailbox when it is the sender (parameter `mailbox`).
    - An authentication failure also sets the mailbox's `last_problem`, so the inbox and the settings show it as for reading.
  - **Copy in "Sent" (Q218.8):** none. The outbox of the application stays the record of these emails.
  - **Frontend:** `email-settings-section.ts` gets the select **Send emails of the application through**, with "Mail server of the installation" and the shared mailboxes. Changing it saves at once with a confirmation. The facts show the chosen sender. Visible to administrators, as the section.

### L48 – Paperless-ngx: hint for missing custom fields, "Open in Paperless" on bills
- **Original plan:** "Custom field missing or empty: the field stays empty, no error; the hint 'Set up the custom fields in Paperless to fill this automatically' links to the help." (requirement 165, line 27); "a bill filed from Paperless shows 'Open in Paperless'." (line 24).
- **Today:**
  - `PaperlessBillService.proposal` (`paperless/PaperlessBillService.java:96`) skips missing or empty custom fields silently. `bill-dialog.ts` only knows `amountNotTaken` (line 114).
  - The property's document list shows **Open in Paperless** for documents with a Paperless ID (`document-section.html:97`), but the bill list and the bill dialog do not.
- **Change, hint:**
  - `Proposal` and `PaperlessBillProposalResponse` get `missingFields`: a list of `INVOICE_NUMBER` and `AMOUNT` for each field that has no value on the document, either because Paperless-ngx has no custom field of the configured name (looked up in the already loaded `custom_fields`) or because it is empty on this document.
  - `bill-dialog.ts`: when `missingFields` is not empty and the e-invoice did not fill these fields, a hint (`ot-notice`, info) below invoice number and amount: "Set up the custom fields “Rechnungsnummer” and “Betrag” in Paperless-ngx to fill this automatically." (the configured names, `bills.paperless.missingFields`), with `<ot-help-link chapter="paperless" anchor="bills" />`.
  - No hint when both values came from Paperless.
- **Change, Open in Paperless:**
  - `BillResponse` (`accounting/BillController.java`) gets `paperlessDocumentId`, read through the bill's `document_id` from `document.paperless_document_id`, so `accounting` does not depend on `paperless`.
  - The bill dialog of an existing bill shows **Open in Paperless** next to its document.
  - The bill list's row menu shows the entry **Open in Paperless** (`bill-paperless-<id>`).
  - Both use `PaperlessStatus.documentLink` and appear only while a connection exists, as in the document list.

## Implementation plan
One branch `feature/mail-gaps`, one pull request, in this order:
1. **L48:** `missingFields` in `PaperlessBillService` and the response; `paperlessDocumentId` in `BillRepository`/`BillResponse`; the hint and the links in `bill-dialog.ts`/`.html` and `bills-page.ts`/`.html`; i18n.
2. **L24:** parameters and queries of `listLetters` and `listCorrespondenceEmails`; `core/list/contact-chip.ts` with spec and its entry in `/dev/building-blocks`; the chips in `letters-page.html`; i18n.
3. **L25:** `prefill` fields in `ContactFormData`; the notice and the button in `note-dialog.ts`; i18n.
4. **L47:** selection in `inbox-page.ts`; the sequence with `NoteDialogData.sequence` (`{index, count}`) and the result `skip`/`cancel` in `note-dialog.ts`; the existing-entry notice with `EmailDetailDialog`; i18n.
5. **L27:** `MailConnector.move`, `MailboxService.move`, `moveMailboxMessage`, `ProblemCodes.MAIL_MOVE_UNSUPPORTED`; the menu in `inbox-page.ts`; i18n.
6. **L26:** `forward` in `SendRequest`/`MailSendService`, `MAIL_MESSAGE_GONE`; `forward()` in `inbox-page.ts`, attachment chips in `send-email-dialog.ts`; i18n.
7. **L46:**
   - changeset `NNNN-system-mailbox.xml` (listed in `db.changelog-master.xml`);
   - `MailboxRepository` and `MailboxService`, `setSystemSenderMailbox`, `SystemMailRoute` and `MailboxSystemRoute`;
   - `EmailSender`, `EmailTest`, `EmailJob` (problem parameter), `EmailTestController`;
   - frontend `email-settings-section.ts`; i18n.
8. **E2E infrastructure:** GreenMail in `infra/docker-compose.yml`, the E2E backend setting, `e2e/inbox.spec.ts`, `docs/developer/e2e-coverage.md`.
9. `openapi.yaml` regenerated; help texts and screenshots; "What's new"; website.

## Tests
- **Backend integration:**
  - `LetterIntegrationTest`: property filter (a lease letter of the property is listed, a contact-only letter is not), contact filter (letters to the contact and to its lease), period limits (first and last day included).
  - `NoteIntegrationTest`: contact and period filters of `listCorrespondenceEmails`.
  - `MailboxIntegrationTest` (GreenMail):
    - moving to another folder (the message is gone from INBOX and in the target, the keyword kept);
    - an unknown target gives 400;
    - another user cannot move in an own mailbox of somebody else (403/404 as for reading);
    - forwarding sends the original attachments, refuses more than 20 MB, and keeps the email in Sent and in the correspondence;
    - a message that is gone gives `MAIL_MESSAGE_GONE`.
  - `MailConnectorTest` or the integration test: without `MOVE` and `UIDPLUS`, `MAIL_MOVE_UNSUPPORTED`. GreenMail supports `MOVE`; the fallback is tested with a mocked `IMAPFolder`.
  - New `SystemSenderIntegrationTest` (module `mail`, GreenMail with SMTP and IMAP as in `MailboxIntegrationTest`):
    - with a shared mailbox as system sender, a queued email goes out through the mailbox's SMTP at GreenMail with the mailbox address as From and the organization's reply-to;
    - an `INSTALLATION` email still goes through the installation server;
    - a refused login counts as a failed attempt with the mailbox in the problem, without fallback;
    - only a shared mailbox can be chosen, only one per organization (constraint), removing the mailbox resets the choice, and only administrators may set it.
  - `PaperlessBillIntegrationTest` (stand-in): a document without "Betrag" gives `missingFields: [AMOUNT]`; a stand-in without the custom field definition gives both; the hand example of requirement 165 (`HS-2026-117`, `EUR357.00`) gives none. `BillIntegrationTest`: a bill filed from Paperless has `paperlessDocumentId`, an uploaded one not.
  - `RowLevelSecurityCoverageTest` stays green (no new table).
- **Vitest:**
  - `contact-chip.spec.ts`;
  - `letters.spec.ts` (filters passed to the API);
  - note dialog spec (create contact prefill, the open-entry button, the sequence with skip and cancel);
  - `inbox-page.spec.ts` (selection, take over several, move menu, forward data);
  - `send-email-dialog.spec.ts` (forward attachments removable);
  - `email-settings-section` spec (select);
  - `bills.spec.ts` (hint, Open in Paperless only with connection).
- **E2E:**
  - `e2e/inbox.spec.ts` against GreenMail (see L26);
  - `e2e/paperless.spec.ts`: the stand-in invoice without amount shows the hint (requirement 165 asked for E2E of the bill dialog).

## Acceptance criteria
- [ ] Given the correspondence, when a property, a contact or a period is chosen, then the letters and the emails tab show only what belongs to it; the letters tab keeps the filters in the address.
- [ ] Given an email from an address no contact has, when it is taken over, then **Create contact** opens the contact form with name and email filled in, and the new contact is linked to the note.
- [ ] Given three selected emails, when **Take over (3)** is used, then each opens filled from its own sender, can be saved or skipped, and the inbox marks the saved ones as taken over.
- [ ] Given an email already in the correspondence, when it is taken over again, then the dialog offers **Open entry**, which shows the existing entry.
- [ ] Given an open email, when **Forward** is used, then the dialog has "Fwd:", the quoted header and the attachments; the sent email reaches the recipient with them and is kept in Sent and in the correspondence.
- [ ] Given an open email, when it is moved to another folder, then it is in that folder on the mail server.
- [ ] Given an administrator chooses a shared mailbox for the emails of the application, then notifications, invitations and document emails leave through it with its address as sender; backup emails do not; with "Mail server of the installation" everything is as before.
- [ ] Reply and forward are covered by an E2E test against a real IMAP/SMTP server.
- [ ] Given a Paperless invoice without the custom fields, when it is recorded as bill, then the dialog explains how to set them up with a link to the help.
- [ ] Given a bill filed from Paperless-ngx, then its dialog and its row in the bill list offer **Open in Paperless** while a connection exists.

## User documentation
- **`letters` (de/en):** `{#sent}`: the filters **Property**, **Contact** and **Period** of the letters and emails tabs; screenshot `letters-emails.png` renewed.
- **`email` (de/en):**
  - `{#inbox}`: **Move to …**; selecting emails;
  - `{#take-over}`: several emails one after the other, **Skip**, **Create contact**, **Open entry** (replaces "saving keeps it a second time" by the offer);
  - `{#reply}` becomes "Reply and forward" (anchor `{#reply}` kept);
  - `{#good-to-know}`: replace the sentence that moving happens in other programs; the email server sentence: the administrators may choose a shared mailbox for the emails of the application.
- **`communication` (de/en):** `{#eml}`: **Create contact**, **Open entry**.
- **`organization-settings` (de/en):** `{#settings}` or the email section: **Send emails of the application through**; `{#good-to-know}`: the sentence "Emails are sent through the mail server of your installation" gets the exception. Screenshot `organization-settings-page.png` only if it shows the email section (then renewed).
- **`paperless` (de/en):** `{#bills}`: the hint for missing custom fields; a recorded bill offers **Open in Paperless**. **`bills` (de/en):** one sentence at the bill from Paperless-ngx.
- **`installation-and-operation` (de/en):** where it explains the email server of the installation, one sentence on organizations that send through their shared mailbox.
- **Screenshots:** the inbox picture shows the empty inbox and does not change; `paperless-bill.png` shows the stand-in invoice with both fields and does not change.
- **"What's new"** (one entry): "Correspondence and mailboxes: filter by property, contact and period; take over several emails at once and create the sender as contact; forward and move emails in the inbox; send the emails of the application through a shared mailbox; open bills from Paperless-ngx there."
- **Website:** `website/src/features.ts` (both languages), the entry on mailboxes and correspondence; screenshots only if a changed page is shown there.

## Not included
- Automatic taking over by rules (requirement 159, not included there either).
- Serial emails to many recipients (requirement 160).
- Moving between mailboxes, creating or renaming folders.
- Personal mailboxes as sender of the application's emails.
- A copy of the application's emails in the mailbox's "Sent" folder (Q218.8).
- Filters for the circulars tab and the email outbox beyond today's.
- The edge case of requirement 165 that is still open (a bill saved while attaching the file failed is recorded again as a second bill).
- A screenshot of the inbox with emails (the help screenshots run without IMAP).

## Open questions
- **Q218.1 – Contact filter of the correspondence (L24):**
  - **(a)** Only letters and emails addressed or linked to the contact itself.
  - **(b)** Also letters and emails of the leases in which the contact is a tenant.
  - **Recommendation: (b).** Letters to tenants are written to the lease, and the user looks for "everything with Mrs Weber".
- **Q218.2 – Taking over several emails (L47):**
  - **(a)** The dialog once per email, one after the other, each filled from its own sender, with **Skip** and **Cancel**.
  - **(b)** One dialog for all selected emails with common contact, lease and property.
  - **Recommendation: (a).** It keeps the proposal from the sender, which is the point of the take-over; (b) would put emails of different senders at one contact.
- **Q218.3 – Taken over twice (L47):**
  - **(a)** Offer **Open entry** and keep saving a second time possible.
  - **(b)** Offer **Open entry** and refuse a second copy.
  - **Recommendation: (a).** An email may concern two matters, and today's behaviour stays.
- **Q218.4 – Attachments when forwarding (L26):**
  - **(a)** Forward with the original attachments, each removable.
  - **(b)** Forward the text only.
  - **Recommendation: (a).**
- **Q218.5 – Mail server for the E2E tests (L26):**
  - **(a)** A GreenMail container in the local development stack (`infra/docker-compose.yml`), used by the E2E and by developers.
  - **(b)** Playwright replaces the mailbox API with fixed answers (no real mail server; tests the page only).
  - **(c)** No E2E; the integration tests against GreenMail stay the only coverage (as requirement 162 decided).
  - **Recommendation: (a).** It is small, Apache 2.0, and also makes the inbox testable by hand.
- **Q218.6 – Which emails go through the chosen shared mailbox (L46):**
  - **(a)** All emails of the organization's outbox: notifications, invitations, portal emails and emails with documents (statements, dunning letters, protocols).
  - **(b)** Only notifications and invitations, as the plan names them.
  - In both cases, backup emails of the installation stay on the installation's server.
  - **Recommendation: (a).** Tenants and owners then see one sender, and replies reach the shared mailbox.
- **Q218.7 – The shared mailbox cannot send (L46):**
  - **(a)** No fallback: the emails stay queued, are retried and reported as not delivered as today, and the overview names the mailbox.
  - **(b)** Fall back to the installation's server.
  - **Recommendation: (a).** A silent change of the sender would surprise recipients and could break SPF/DKIM of the organization's domain.
- **Q218.8 – Copy in "Sent" (L46):**
  - **(a)** No copy; the outbox of the application is the record.
  - **(b)** Every email of the application is also put into the "Sent" folder of the mailbox.
  - **Recommendation: (a).** Statements and notifications would fill the folder, and every copy is one more IMAP connection.

## Decisions (2026-12-15)
All open questions answered as recommended: Q218.1 → decision 619, Q218.2 → decision 620, Q218.3 → decision 621, Q218.4 → decision 622, Q218.5 → decision 623, Q218.6 → decision 624, Q218.7 → decision 625, Q218.8 → decision 626.

## Implementation notes
- **Changeset:** `0170-system-mailbox.xml` (0171 unused).
- **Button wording:** the take-over dialog names the button **New contact** ("Neuer Kontakt"), not "Create contact", following the wording rule of decision 568 ("Create …" only for generated files) and the existing **New service provider** of the bill dialog.
- **Open entry** opens the existing note in the note dialog on top (`getNote`); `EmailDetailDialog` shows emails of the outbox, not notes.
- **Paperless hint:** `PaperlessBillProposalResponse` also carries `missingFieldNames` (the configured names, in the order of `missingFields`), so the hint names the fields as configured in the connection.
- **Letters filters in the address:** the letters list keeps `propertyId`, `contactId`, `from` and `to` in the URL; its `allowed` whitelist names only `channel`, because IDs and dates cannot be listed – they pass the generic filter value pattern of `PagedList` and are checked by the API.
- **Contact chip:** `ot-contact-chip` (`core/list/contact-chip.ts`, shown on `/dev/building-blocks`) is imported where it is used and not part of `LIST_TOOLBAR`, because it depends on the contact search, which would make the imports circular.
- **Contact filter:** "tenant" means a lease party with the role `TENANT`.
- **Operating problem:** the problem `EMAIL` names the sending shared mailbox through its `recordId` (the mailbox ID); the overview loads the mailboxes to show the address and links to the settings.
- **Tests placed differently:** `SystemSenderIntegrationTest` lives in the package `communication` (it drives the package-private `EmailJob`); the bill part of the Paperless tests (`paperlessDocumentId`) is in `PaperlessBillIntegrationTest`; the 20 MB limit for forwarded attachments is unit-tested through `MailSendService.requireSize` in `MailConnectorTest` instead of a 21 MB email at GreenMail.
- **E2E:** `e2e/inbox.spec.ts` places its emails through `sendMailboxEmail` with a contact as place, so the sender is a contact and the reply is kept in the correspondence; the folder to move to is "Sent", which the first reply creates (GreenMail starts with the inbox only). Against the Docker stack it uses the host `greenmail`, against `bootRun` `localhost`. The Paperless E2E removes the custom field "Betrag" from the stand-in's heating invoice (document 14) instead of adding a new sample document, so the inbox and its screenshots keep their documents.
- **Screenshots:** `letters-emails.png` is not renewed: it shows the **Email outbox**, which got no new filters, and a fresh screenshot run shows that outbox empty. No other picture changes: the choice of the sender appears only with a shared mailbox, which the demo data does not have, so `organization-settings-page.png` and `installation-and-operation-email.png` stay as they are; the inbox picture shows the empty inbox.
