# Paperless-ngx

[Paperless-ngx](https://docs.paperless-ngx.com/) is a free document management system that many managements already run for scanning and archiving: it reads documents from the scanner or from emails and recognises their text. OpenTenancy can be connected to it, so that documents you mark in Paperless-ngx end up with the right property, unit, contact or lease in OpenTenancy. The connection is optional – without it OpenTenancy works as before and shows nothing of Paperless-ngx.

## Who may do this? {#permissions}

- **Administrators** connect, check, change and remove the connection under **Settings** › **Organization** › **Paperless-ngx**.
- There is one connection per organization; all users of the organization work with it.
- **Administrators**, **property managers** and **clerks** send documents to Paperless-ngx; only **administrators** send all documents at once.

<!-- decisions 420, 421 -->

## Connect Paperless-ngx {#connect}

![The connection in the organization settings](paperless-settings.png)

1. In Paperless-ngx, open your profile and create an **API Auth Token**. Use a Paperless-ngx user that sees the documents meant for OpenTenancy – ideally a user of its own.
2. In OpenTenancy, open **Settings** › **Organization** and choose **Connect Paperless-ngx** in the section **Paperless-ngx**.
3. Enter the **Address of Paperless-ngx** as you open it in the browser, for example `https://paperless.example.org`, and the **API token**.
4. **Check** signs in and shows the version of Paperless-ngx and how many documents are waiting in the inbox. **Save** connects it.

![The window "Paperless-ngx connection" after checking](paperless-connect.png)

Under **Tags and custom fields** you can change the names OpenTenancy uses in Paperless-ngx:

- **Tag for the document inbox** (default `opentenancy`): documents with this tag appear in OpenTenancy's document inbox.
- **Tag after filing** (default `opentenancy-übernommen`) and **Tag after ignoring** (default `opentenancy-ignoriert`): OpenTenancy sets them when a document is filed or ignored and removes the inbox tag. Tags that do not exist yet are created on first use.
- **Custom field for the invoice number** (default "Rechnungsnummer") and **Custom field for the amount** (default "Betrag", a monetary field): used to fill in bills from invoices.

**Check connection** in the section checks the stored connection again; **Change** opens the window, where **Remove connection** disconnects Paperless-ngx.

<!-- decisions 422–424, 427 -->

## The document inbox {#inbox}

![The document inbox with preview and filing](paperless-inbox.png)

Documents you tag with the inbox tag in Paperless-ngx (default `opentenancy`) appear in the **Document inbox**: the tab **Inbox** of **Documents** in the navigation. OpenTenancy reads them directly from Paperless-ngx, newest first; the number next to **Documents** in the menu and on the tab shows how many are waiting. Search the inbox with the search field above the list, as in the other lists. **Fetch now** reads the list again; OpenTenancy also looks for new documents every five minutes.

- **Administrators**, **property managers**, **clerks** and **accountants** see the document inbox; users with **Read only** do not.
- Filing needs the permission to change master data (administrators, property managers, clerks). Accountants record invoices as bills (see [Record invoices as bills](paperless.md#bills)).

<!-- decisions 424, 425, 429 -->

## File a document {#file}

1. Choose a document in the list. The preview shows the file; **Open file** opens it in a new tab, **Open in Paperless** opens it in Paperless-ngx.
2. Under **File with** choose **Property or unit**, **Contact** or **Lease** and pick the record.
3. Check **Category** and **Description** (the title in Paperless-ngx) and choose **File**.

OpenTenancy copies the file – the archived version with recognised text, if Paperless-ngx made one – into its own storage. In Paperless-ngx the inbox tag is removed and the tag "filed" is set (default `opentenancy-übernommen`). The document is now in the documents of the record and shows **Open in Paperless** there.

**Ignore** takes a document out of the inbox without filing it; Paperless-ngx gets the tag "ignored" (default `opentenancy-ignoriert`).

<!-- decisions 426, 427 -->

## Suggestions {#suggestions}

OpenTenancy fills the form in where it can; such fields are marked **Suggested**:

- **Property:** a Paperless tag with the name of a property or its street and house number, for example "Wohnanlage Lindenhof".
- **Contact:** once you filed a document of a Paperless correspondent with a contact, the next documents of that correspondent suggest the same contact.
- **Category:** once you filed a document of a Paperless document type, the next documents of that type suggest the same category.

Every suggestion can be changed before filing.

<!-- decision 428 -->

## Create a ticket {#ticket}

A defect report or quote in the inbox becomes a ticket: choose the document and **New ticket**. The ticket opens with the title of the document, the suggested property and the suggested contact as reporter. After saving, the document is filed with the ticket and its tags are switched in Paperless-ngx. See [Tickets and bills from documents](documents.md#actions).

**Record termination** records a tenant's notice from the inbox: the document is filed with the lease, the end is entered and the process started. See [Recording a termination from the letter](leases.md#termination).

<!-- requirement 170, requirement 171 -->

## Record invoices as bills {#bills}

![The bill dialog prefilled from Paperless-ngx](paperless-bill.png)

Administrators, property managers and accountants record an invoice from the document inbox as a bill: choose the document and **Record as bill**. The window **Record bill** opens with the file attached and these values filled in:

- **Invoice number** and **Gross amount** from the custom fields of the document in Paperless-ngx (default names "Rechnungsnummer" and "Betrag"),
- **Invoice date** from the date of the document, **Received on** from the day it was added to Paperless-ngx,
- **Vendor**: the contact remembered for the Paperless correspondent, otherwise a contact with a similar name,
- **Property** and **Cost type** from the vendor's last bill; a Paperless tag with the name of a property wins. **Apportionable** follows the cost type as usual, and is 0 when the vendor's last bill passed nothing on.

Fields from Paperless-ngx say **From Paperless-ngx**, suggestions say **Suggested**. Check everything and choose **Save**: the bill is recorded with the file, the document leaves the inbox and gets the tag "filed" in Paperless-ngx, and the correspondent is remembered as this vendor. If a bill with the same invoice number from the same vendor exists, OpenTenancy says so – as in the bill list.

**Set up the custom fields in Paperless-ngx:**

1. In Paperless-ngx, open **Custom Fields** and create "Rechnungsnummer" (type text) and "Betrag" (type monetary). Other names are possible; enter them in the connection (see [Connect Paperless-ngx](paperless.md#connect)).
2. Fill them in on invoices – by hand, or with a workflow of Paperless-ngx.

If a field has no value on the document, or Paperless-ngx has no custom field of that name, the field stays empty and the window says which custom fields to set up, for example "Set up the custom field “Betrag” in Paperless-ngx to fill this automatically.", with a link to this section. Values of an e-invoice fill the field anyway.

A bill recorded from Paperless-ngx offers **Open in Paperless** in its window and in the menu of its row in the bill list, as long as the connection exists. <!-- requirement 218 -->

Amounts in another currency than euros are not taken over; the window names the amount from Paperless-ngx instead.

If the document is a ZUGFeRD invoice, its embedded e-invoice is read as well and its values win over the custom fields: lines, totals, vendor, property and cost type are proposed as described in [E-invoices](bills.md#e-invoices).

<!-- requirement 165, decisions 432–437, requirement 182 -->

## Send documents to Paperless-ngx {#export}

The other way round: documents stored in OpenTenancy – letters, statements, uploaded contracts, email attachments – can be sent to Paperless-ngx, so Paperless-ngx stays your complete archive.

![Sending selected documents to Paperless-ngx](paperless-export.png)

1. **One document:** in the documents of a property, unit, contact, lease or ticket, click **Send to Paperless-ngx** (paper plane) in its row.
2. **Several documents:** under **Documents** › **All documents**, tick the documents and click **Send to Paperless-ngx (n)**.
3. The window shows how many documents are sent and which are left out: documents that came from Paperless-ngx or were sent before, pictures of the gallery and attachments of requests. If documents with personal data of tenants are among them, it warns you – you can send them anyway.
4. **Send** starts the sending in the background, one document after another. The page shows the progress and at the end how many were sent; documents that failed are listed with **Try again**.

What Paperless-ngx receives: the original file, the description (otherwise the file name) as title, the upload date, the tags `opentenancy-export`, the tag for filed documents and a tag with the name of the property (created if missing), the correspondent if a correspondent with the contact's name exists or was assigned in the inbox, the document type if one was assigned in the inbox, and for documents of bills the invoice number and the amount in the custom fields. Paperless-ngx recognizes the text itself. Sent documents show **Open in Paperless** and never appear in the inbox.

**All documents at once (administrators):** under **Settings** › **Organization** › **Paperless-ngx**, **Send documents …** sends all documents matching property, category and upload period, for example once to complete the archive. A large export runs for hours and continues after a restart.

![Sending all documents of a property](paperless-bulk-export.png)

<!-- requirement 169, decisions 449–452 -->

## Notifications {#notifications}

When new documents arrive, users of the document inbox get a notification in the bell: "New documents in the document inbox". Like all notifications it can be sent by email or switched off in the profile (see [Notifications](notifications.md#emails)).

<!-- decision 430 -->

## Good to know {#good-to-know}

- OpenTenancy works with **Paperless-ngx 3.x**. An older version is refused when checking.
- The API token is stored encrypted and never shown again. When you change the connection, an empty token field keeps the stored token; for a new address enter it again. Only documents in the inbox can be opened and filed, other documents of Paperless-ngx are not reachable from OpenTenancy. If the operator did not set a secret key (`APP_SECRET_KEY`, see [Installation and operation](installation-and-operation.md#email)), Paperless-ngx cannot be connected.
- OpenTenancy reads documents and changes their tags; it adds documents only when you send them, and sets custom fields only on documents it sent.
- If Paperless-ngx cannot be reached, only the Paperless functions are affected; everything else keeps working. After an hour administrators see the problem on the [overview](installation-and-operation.md#operating-problems). <!-- requirement 211, decision 597 -->
- A document filed before shows **Filed before** in the list when its inbox tag is set again; filing it once more needs a confirmation. The same applies to a file that is stored in OpenTenancy already.
- If Paperless-ngx did not take the tag change, the document stays filed in OpenTenancy and shows **Filed, tags not yet updated in Paperless-ngx**; **Update tags again** tries once more.
- Removing the connection keeps all documents filed from Paperless-ngx in OpenTenancy.
- On an installation of the self-hosting package the address must not point into the network of the installation itself (for example `localhost` or the name of one of its containers); OpenTenancy refuses it with a message. Paperless-ngx in your local network or on the internet is fine. The operator can allow a host anyway, see [Installation and operation](installation-and-operation.md#good-to-know). <!-- requirement 188, decision 548 -->

<!-- ADR-050 -->

## Legal background {#legal}

_Not legal advice._ Documents from Paperless-ngx often contain personal data of tenants and owners. Paperless-ngx is a separate system of your management: deleting a document in OpenTenancy does not delete it in Paperless-ngx and vice versa. Describe both systems in your record of processing activities and your deletion concept.

## Related chapters {#related}

- [Documents](documents.md)
- [Organization settings](organization-settings.md)
- [Bills](bills.md)
