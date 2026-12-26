# Correspondence

Letters are written from templates with placeholders that the application fills in – for one tenant or contact, or as serial letter to all tenants of a property. Each letter is stored as PDF; it can be printed or sent by email.

## Who may do it {#permissions}

- **Administrators**, **property managers**, **clerks** and **accountants** write letters and send emails. A letter with an access code for the portal needs the right to invite to the portal (administrators, property managers, clerks); others do not see the code or the letter as PDF.
- Templates are changed by **administrators** and **property managers**.
- The sender name and the reply-to address are set by administrators in the [organization settings](organization-settings.md#settings).

<!-- decision 52, decision 71 -->

## Writing a letter {#write}

1. On the page of a lease or contact click **Write letter**.
2. Choose the **Template**. Subject and text are filled in and can be changed for this letter. The **Preview** shows the result; placeholders without value are listed ("Without value (empty in the letter)").
3. **Create PDF** for a letter by post, or **Send by email**.

![Write letter](letters-write.png)

For a lease all current tenants are recipients. If a tenant has no email address, the application says so before sending; send that letter by post.

Letters to tenants and contacts with a portal account appear in their portal under **Documents** › **Letters** as soon as they are written. Switch this off in the organization settings with **Show letters in the portal**; see [Organization settings](organization-settings.md#settings).

## Serial letters {#serial}

On a property page **Letter to all tenants** writes one letter to all or selected current leases: one PDF for printing, or one email per lease where every tenant has an email address – the others by post.

Each letter is written in the correspondence language of its tenants; the confirmation says how many, for example "14 letters written: 12 in German, 2 in English". For a property outside Germany the dialog warns when the text refers to German law (§), as the single letter does – see [Jurisdiction](jurisdictions.md#framework). <!-- requirement 217 -->

The same news for all residents – a water shut-off, for example – is better sent as a [circular](circulars.md): through the portal, by email, by letter and as a stairwell notice in one step, with one text for everybody.

<!-- decision 64 -->

## Sent letters and emails {#sent}

**Communication** › **Correspondence** in the menu (formerly **Letters**) has five tabs:

- **Letters:** all letters with date, recipient, subject and how they were sent; search by subject or recipient, filter by **Sent by** (post or email) and **Status** of the email (**Queued**, **Sent**, **Failed**), sort by date. <!-- requirement 221 --> **Open PDF** shows the letter.
- **Emails:** the emails kept in the correspondence – taken over from the [inbox](email.md#take-over) or read from a `.eml` file in a note – with date, sender, subject, the stored files and what they concern. Search by subject, sender or recipient, filter by **Direction** (**Received** or **Sent**); a click on the subject opens the email with its text and files. <!-- requirement 159 -->
- **Email outbox:** all emails – also statements, dunning letters, protocols and owner statements – with their status **Queued**, **Sent** or **Failed**. Search by subject or recipient, filter by status and **Kind**; a click on an email opens it with recipients, text and attachments. A failed email shows the reason; **Send again** retries it.
- **Circulars:** the circulars to the tenants of a property with their read status, see [Circulars](circulars.md#sent). <!-- requirement 178 -->
- **Templates:** the templates (see below); search them by name and filter by language and category.

The tabs **Letters** and **Emails** also filter by **Property**, **Contact** and **Period**:

- **Property:** letters and emails of its leases, its tickets and its rent increases, and those recorded at the property itself.
- **Contact:** search the contact in the filter; it shows what is addressed to the contact or linked to it, and also what concerns the leases in which it is a tenant.
- **Period:** the date of the letter, or the date of the email.

The filters of the letters stay in the address of the page, so a bookmark or a link keeps them.

<!-- requirement 134; requirement 218, decision 619 -->

![Emails](letters-emails.png)

Emails contain only the salutation and a short text; the document is attached as PDF. There is no tracking of opened emails.

<!-- decisions 61, 62, 63 -->

### If an email is not delivered {#undelivered}

If the mail server does not accept an email, the application keeps trying for about a day. If the address is invalid or the mail server refuses it, the application gives up at once. The email is then **Failed**, and you get a [notification](notifications.md#occasions):

1. Open **Email outbox** and filter by the status **Failed**. The reason is below the status.
2. If the address is wrong, correct it at the contact and send the letter anew. **Send again** uses the old address.
3. If the mail server could not be reached, click **Send again**.

If no emails can be sent at all, administrators also see this on the overview under [Technical problems](installation-and-operation.md#operating-problems).

The application only knows what the mail server reports at once. If a delivery failure notice arrives later, it is in your inbox.

<!-- requirement 209, decisions 590, 591 -->

## Send by email from a mailbox {#send-email}

Letters and documents can go out from your own or a shared [mailbox](email.md#connect):

1. Choose **Send by email** (envelope with arrow) in the row of a letter under **Correspondence** › **Letters**, or of a document in the documents of a property, lease or contact.
2. **From mailbox** is your own mailbox if you have one, otherwise a shared one. The tenants of the lease or the contact are offered as recipients – a click adds them to **To**; you can type further addresses, separated by commas.
3. Check **Subject** and **Text**; the letter or document is attached (all attachments together at most 20 MB).
4. **Send** sends the email through the mailbox's server and puts a copy into its folder for sent emails ("Sent" is created if there is none).

![Sending a letter by email](letters-send.png)

The email is kept in the correspondence as a sent email at the lease, contact or property of the document – under **Correspondence** › **Emails** and in the [timeline](communication.md#timeline). If sending fails, nothing is kept and the reason is shown. Without a connected mailbox, the window explains how to connect one; the email server of the installation is used for notifications only.

<!-- requirement 160, decision 418 -->

## Templates {#templates}

The application ships templates for general letters to tenants and contacts, the appointment notice, the contractor order, the landlord confirmation for the registration office (§ 19 BMG), rent increase letters for index and comparative rent, the move-in confirmation and the letter **Access to the online portal** with an access code (see [Portals](portals-staff.md#invite)).

- **New template:** name, **Category** (tenants, contact, contractor order, rent increase, general, circular), subject and text. Circular templates are used for [circulars](circulars.md) and only know the placeholders of the property, the organization and the circular.
- Text: a blank line starts a new paragraph, `**text**` is bold, placeholders are written in double curly braces. Click a placeholder of the category to insert it. The editor suggests the placeholders when you type `{{` and marks mistakes while you type – see [The template editor](templates.md#editor).
- Shipped templates can be changed and **Reset** to their original text, but not deleted – deactivate them instead (**Offered for new letters**).
- Letterhead, address window and footer come from the [Letter layout](templates.md#layout) of your organization.

![Template](letters-template.png)

<!-- decisions 59, 60; ADR-015 -->

## Placeholders {#placeholders}

Each category offers its own placeholders; a template with a placeholder its category does not offer cannot be saved.

A line of the form `Label: {{placeholder}}` – for example `**Cost limit:** {{ticket.costLimit}}` – is left out when its placeholders have no value. Every other line stays; a placeholder without value is then empty in the letter and listed in the preview.

**For every template**

| Placeholder                | Meaning                                                                        |
| -------------------------- | ------------------------------------------------------------------------------ |
| `{{organization.name}}`    | Name of the organization (sender)                                              |
| `{{date.today}}`           | Today's date                                                                   |
| `{{recipient.name}}`       | Name(s) of the recipient                                                       |
| `{{recipient.salutation}}` | Salutation line, e.g. “Sehr geehrte Frau Schulz,” or “Guten Tag Kim Beispiel,” |
| `{{recipient.address}}`    | Address block of the recipient                                                 |

**Tenants and rent increases**

| Placeholder            | Meaning                       |
| ---------------------- | ----------------------------- |
| `{{lease.reference}}`  | Lease number (M-000001)       |
| `{{lease.startDate}}`  | Start of the lease            |
| `{{lease.endDate}}`    | End of the lease              |
| `{{lease.moveInDate}}` | Move-in date (else the start) |
| `{{lease.baseRent}}`   | Current base rent             |
| `{{tenant.names}}`     | Names of the current tenants  |
| `{{property.name}}`    | Name of the property          |
| `{{property.address}}` | Address of the property       |
| `{{unit.names}}`       | Units of the lease            |

**Contacts and contractor orders**

| Placeholder              | Meaning                        |
| ------------------------ | ------------------------------ |
| `{{contact.name}}`       | Name of the contact            |
| `{{contact.salutation}}` | Salutation line of the contact |
| `{{contact.address}}`    | Address of the contact         |

**Contractor orders**

| Placeholder              | Meaning                      |
| ------------------------ | ---------------------------- |
| `{{ticket.reference}}`   | Ticket number (T-000001)     |
| `{{ticket.title}}`       | Title of the damage report   |
| `{{ticket.description}}` | Description of the damage    |
| `{{ticket.place}}`       | Building, unit and component |
| `{{ticket.costLimit}}`   | Cost limit                   |
| `{{ticket.reportedAt}}`  | Date of the report           |

**Rent increases**

| Placeholder                    | Meaning                        |
| ------------------------------ | ------------------------------ |
| `{{increase.currentRent}}`     | Current base rent              |
| `{{increase.newRent}}`         | New base rent                  |
| `{{increase.difference}}`      | Increase in euros              |
| `{{increase.effectiveDate}}`   | Effective date                 |
| `{{increase.consentDeadline}}` | Consent deadline               |
| `{{increase.justification}}`   | Justification                  |
| `{{increase.indexOldMonth}}`   | Month of the old index         |
| `{{increase.indexOldValue}}`   | Old index value                |
| `{{increase.indexNewMonth}}`   | Month of the new index         |
| `{{increase.indexNewValue}}`   | New index value                |
| `{{increase.indexChange}}`     | Change of the index in percent |

**Deposit settlement**

| Placeholder                   | Meaning                                                               |
| ----------------------------- | --------------------------------------------------------------------- |
| `{{deposit.balance}}`         | Deposit including interest                                            |
| `{{deposit.deductions}}`      | The deductions, one per line                                          |
| `{{deposit.retention}}`       | Amount kept for the pending utility statement                         |
| `{{deposit.retentionReason}}` | Reason of the retention, in brackets                                  |
| `{{deposit.retentionNote}}`   | Sentence that the retention will be settled later (empty without one) |
| `{{deposit.payout}}`          | Amount paid out                                                       |
| `{{deposit.iban}}`            | Account of the payout                                                 |
| `{{deposit.legal}}`           | " (§ 551 BGB)" for properties in Germany                              |
| `{{deposit.backPayment}}`     | Back payment offset from the retention                                |

**Tenants, contacts and rent increases**

| Placeholder             | Meaning                                                                        |
| ----------------------- | ------------------------------------------------------------------------------ |
| `{{portal.accessCode}}` | Access code for the portal (created when the letter is written, valid 90 days) |
| `{{portal.url}}`        | Address where the access code is entered (registration in the portal)          |

**Circulars** (only `{{organization.name}}` and `{{date.today}}` of the common ones)

| Placeholder            | Meaning                                    |
| ---------------------- | ------------------------------------------ |
| `{{property.name}}`    | Name of the property                       |
| `{{property.address}}` | Address of the property                    |
| `{{circular.date}}`    | Date entered in the circular               |
| `{{circular.from}}`    | Start time, e.g. 08:00                     |
| `{{circular.to}}`      | End time, e.g. 12:00                       |
| `{{circular.place}}`   | Place, e.g. the meeting point for readings |

## Good to know {#good-to-know}

- Letters are written in the correspondence language of the recipient; **German** and **English** at the top of the dialog switch the language, and English letters can carry the German version. See [Languages](templates.md#languages).
- Terminations and other declarations that need the written form are not offered by email.
- Rent increase letters take their figures from the prepared increase.

<!-- requirement 019, decision 33 -->

## Related chapters {#related}

- [Tours of the pages](getting-started.md#page-tours) – in the help under **Tours of the pages**: this page in a few steps
- [Communication: notes and timeline](communication.md)
- [Templates](templates.md)
- [Sending documents to the portal](documents.md#dispatch)
- [Rent adjustments](rent-adjustments.md)
- [Tickets](tickets.md#order)
- [Circulars](circulars.md)
