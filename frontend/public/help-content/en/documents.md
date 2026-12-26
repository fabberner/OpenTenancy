# Documents

Contracts, invoices, plans, photos, letters – every document is stored with the record it belongs to: a property or unit, a lease, a contact or a ticket. **Documents** in the menu lists all documents of your organization in one place.

## Who may do it {#permissions}

- **Administrators**, **property managers** and **clerks** upload, change and delete documents.
- Everybody sees the documents of properties, units, leases and tickets. Files of correspondence notes and letters with an access code are shown only to roles that may see personal data, wherever they are filed.
- Documents of contacts (for example ID card copies) are visible to administrators, property managers and clerks only.

<!-- decisions 10, 16, 71; requirement 005 -->

## Uploading documents {#upload}

1. Open the record, for example the property, and scroll to the section **Documents**.
2. Click **Upload** and drop the files into the dialog or choose them.
3. Choose the **Category** (invoice, photo, plan, contract, letter, statement, protocol, certificate, energy certificate, insurance policy, housing entitlement certificate (WBS) – only for contacts –, other) and, for documents with an end date, **Valid until**, and – for property documents – whether the document belongs to the whole property or to one unit.
4. Optionally enter a **Description** and a date until which the document must be kept (**Retain until**). Click **Upload**.

![Uploading documents](documents-upload.png)

Allowed are PDF, JPEG, PNG, WebP, HEIC, DOCX and XLSX up to 20 MB per file. The application checks the content of the file: a file whose content does not match its extension is rejected. Documents of the category "Photo" must be JPEG, PNG or WebP pictures: they are stored as pictures with a thumbnail and without metadata and appear in the [Pictures](properties.md#pictures) of the property.

<!-- requirement 049 -->

## Dragging files in {#drop}

Simply drag one or more files from the Explorer or Finder onto the application. While you drag, an area says **Drop to file**. Then a window asks where the files belong:

![Dropping files](documents-drop.png)

- **File with:** on the page of a property, unit, lease or contact that record is chosen already; otherwise choose the property and, if needed, the unit.
- **File as document** opens the usual upload window with the files; there you choose category, description and retention.
- **Record as bill** (for one file and a property) opens the window for a new bill with the file as receipt; see [Bills](bills.md).
- For **tables** (Excel or CSV) the window also offers the import: as a [whole property](importing-data.md#workbook) or as properties and units.

Phones have no dragging; upload files with the buttons there. In open windows their own drop area applies.

<!-- requirement 157, decision 412 -->

## From Paperless-ngx {#paperless}

If your organization connected Paperless-ngx, documents tagged there for OpenTenancy appear in the **Document inbox** (the tab **Inbox** of **Documents**) and are filed with a property, unit, contact or lease from there. They show **Open in Paperless** in the list. See [The document inbox](paperless.md#inbox). The other way round, documents are sent to Paperless-ngx with **Send to Paperless-ngx**; see [Send documents to Paperless-ngx](paperless.md#export).

<!-- requirement 164 -->

## Opening and editing {#open}

- Click the file name: PDFs and images open in a new browser tab, other files are downloaded.
- The pencil (**Edit**) changes category, description, validity and retention; the bin (**Delete**) removes the document after a confirmation.
- The section can be filtered by category and sorted by name or date.

![Documents of a property](documents-section.png)

## All documents {#list}

**Documents** in the menu shows all documents of your organization, newest first. With a Paperless-ngx connection the page has two tabs: **All documents** and **Inbox** (see [The document inbox](paperless.md#inbox)).

![Document list](documents-list.png)

- Search by file name or description; filter by category, property and **Uploaded** (period). The property filter also finds the documents of the property's units, leases and tickets.
- **Belongs to** leads to the record of the document. Upload new documents there.

## Full-text search {#full-text}

OpenTenancy reads the text of every document you store, so the [search](search.md#steps) and the list **All documents** also find a document by what is written in it – "water damage cellar" finds the contractor's report even if the file is called `Scan_0042.pdf`.

![The recognized text of a document](documents-text.png)

- **What is read:** PDFs with text (letters and statements of OpenTenancy, digital invoices, documents from Paperless-ngx) right away; scans and photos of letters (PDF without text, JPEG, PNG, WebP) through text recognition, if your installation has it. Pictures of the gallery, HEIC photos, Word, Excel and emails are not read.
- **How long it takes:** the text of a PDF is searchable about a minute after uploading; text recognition takes a few seconds per page. The document shows **Reading text …** or **Recognizing text …** meanwhile.
- **Seeing the text:** the pencil (**Edit**) of a document shows **Recognized text**; open it to read the text or copy it with **Copy**.
- **If it fails:** the document shows **Text not recognized**. Open it with the pencil and choose **Try again** under **Recognized text**. The document itself can be used as usual.
- **Progress:** administrators see under **Settings** › **Organization** › **Full-text search** how many documents are read, for example right after an update.

<!-- requirement 167, decisions 440–445 -->

## Tickets and bills from documents {#actions}

A letter is often work: a defect report, a contractor's quote, an invoice received by email. The menu **More actions** (three dots) in the row of a document makes a record of it:

![The actions of a document](documents-actions.png)

- **New ticket** opens a new ticket with the description (or file name) as title, the property and unit of the document, the reporter (the contact of the document, or the tenant of its lease) and the start of its text as description. Choose the priority, check and save. The document stays where it is and is listed with the ticket as well. A document that belongs to a ticket already says so.
- **Record as bill** opens a new bill with the document as its document – no copy is stored. For a document of a contact, the contact is suggested as vendor. A document marked **E-invoice** (XRechnung or ZUGFeRD) prefills the bill from the invoice, see [E-invoices](bills.md#e-invoices).
- **Record termination** records a tenant's notice of termination: end of the lease, process and lease file. See [Recording a termination from the letter](leases.md#termination).
- **Send to Paperless-ngx**, see [Send documents to Paperless-ngx](paperless.md#export).

A document of a ticket offers no **New ticket**. A document that already belongs to a bill shows **Belongs to bill …** instead of **Record as bill** and opens that bill; if the bill is voided, **Record as bill** is offered again.

<!-- requirement 170, decision 627 -->

Who sees what: **New ticket** for administrators, property managers and clerks; **Record as bill** for administrators, property managers and accountants. The same actions are in the list **All documents** and, for documents of the Paperless-ngx inbox, in the inbox.

<!-- requirement 170, decisions 453–454 -->

## Validity and reminders {#validity}

Every document can have a **Valid until** date; the lists show it below the category, in red once it has passed.

- **Energy certificates** and **insurance policies** of a property, unit or lease: a task "… expires – renew it" is due 60 days before the end of validity and appears 30 days earlier among the tasks of the property's responsible colleague.
- **Protocols** collects handover protocols and minutes of owners' meetings – also those created before this category existed.

<!-- decisions 137, 138 -->

## Housing entitlement certificate (WBS) {#wbs}

A WBS (_Wohnberechtigungsschein_) is uploaded on the **contact** of the tenant, category **Housing entitlement certificate (WBS)**. The badge symbol in its row opens **WBS details**: issuing authority, issued on, valid until, household size, permitted rooms and/or living area, and the type or income limit (for example "WBS 140"). The validity of the details is also the validity of the document. A WBS needs no renewal task – it only has to be valid when the lease is concluded.

The details reveal personal circumstances: only **administrators**, **property managers** and **clerks** see and change them, the audit log masks household size, size and type, and they never appear in the portal.

Legal background: subsidized apartments may only be let to holders of a valid WBS (§ 4 WoBindG and the housing laws of the federal states); energy certificates are valid for ten years (§ 80 GEG). This help is not legal advice.

<!-- decision 139 -->

## Retention {#retention}

Some documents must be kept for a certain time, for example invoices for tax purposes. Enter the end of the retention in **Retain until**:

- Until that date the document cannot be deleted.
- The date can be extended, but not shortened.

<!-- requirement 005 -->

## Sharing with the portal {#portal}

Documents can be shared with tenants and owners in their portal. Documents the application creates for a tenant (letters, statements, protocols) are shared automatically when they are sent; uploaded documents only when you share them. Details follow in the chapter about the portals.

A PDF of a lease or contact can also be sent for confirmation; the confirmed copy with its proof page is filed in the category **Confirmation** – see [Confirmation by link](confirmations.md).

<!-- decision 92 -->

## Sending documents to the portal {#dispatch}

A **dispatch** sends one or more documents with a short note to chosen tenants or owners. Each recipient finds it in the portal under **Documents** › **From your management**, and you see who has opened it.

**Who may do it:** administrators, property managers and clerks send and withdraw dispatches. Everybody sees the list; the names of the recipients and their read times are visible only to users who may see personal data.

**Step by step:**

1. Tick the documents in the document list of a property, unit, lease or contact and click **Send to portal** – or click **New dispatch** under **Communication** › **Dispatches**.
2. Choose the recipients; you can combine:
   - **All current tenants of the property**, optionally **Only the tenants of these units**,
   - **All current owners of the property**,
   - **The tenants of this lease** (when you start from a lease),
   - single tenants or owners with **Add a tenant or owner**.

   The dialog lists the recipients and marks those without portal access or without an email address.

3. Add further files with **Upload files** if needed. They are stored with the lease, the property or the single recipient and are visible in the portal only through this dispatch.
4. Enter the **Subject**, optionally a **Short note**, and choose **Tags**.
5. Click **Send**.

![The dialog "Send documents to the portal"](documents-dispatch.png)

**Communication** › **Dispatches** in the menu lists all dispatches with date, subject, tags and how many recipients have read them. Filter by property, tag, status, period or **Not read by everyone**.

![The list of dispatches](documents-dispatches.png)

A click on a dispatch shows its documents and, per recipient, the email notice and the time of the first opening. **Withdraw** removes the dispatch from the portal at once; it stays in the list as **Withdrawn**.

![A dispatch with the read time per recipient](documents-dispatch-details.png)

Questions about a dispatch come as requests: under an opened dispatch the portal offers **Send a request**, which starts an **Other request** naming the subject and date of the dispatch. See [Requests](requests.md#review).

<!-- requirement 092, decisions 267, 273-276, 629 -->

## Sending documents by email {#email}

**Send by email** in the row of a document sends it as attachment from a connected mailbox and keeps the email in the correspondence. See [Send by email from a mailbox](letters.md#send-email).

<!-- requirement 160 -->

## Good to know {#good-to-know}

- **Recipients are fixed when sending:** "all tenants" means the tenants of the leases running on that day. A tenant who moves in later does not see the dispatch; recipients without portal access see it as soon as they register.
- **Each recipient sees only their own dispatch** and never who else received it. A document sent to one tenant stays invisible to the other tenants of the house, even if it belongs to the property.
- **The email notice names nothing:** it only says that there is something new in the portal – no subject, no note, no attachment. Recipients who switched off document notices in their profile get no email.
- **No reply in the dispatch:** tenants and owners who have questions send a request in the portal.

<!-- decisions 274, 276, 95 -->

- A property, unit or contact with documents cannot be deleted; delete the documents first. This keeps documents that must be retained from disappearing with their record.
- File names often contain names of persons; the application never writes them into log files.
- The files are stored in the document storage of your installation, not in the database.

<!-- requirement 005, ADR-004 -->

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

_This is not legal advice._ "Read" means that the recipient opened the dispatch or one of its documents in the portal. It is no proof that a declaration has reached the recipient in the legal sense (§ 130 BGB). For terminations, rent increases and other declarations whose receipt you may have to prove, use a letter with proof of delivery.

<!-- decision 273 -->

## Related chapters {#related}

- [Confirmation by link](confirmations.md)
- [Properties and buildings](properties.md)
- [Contacts](contacts.md)
- [Letters and emails](letters.md)
