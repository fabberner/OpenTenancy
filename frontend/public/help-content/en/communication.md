# Communication

Record calls, emails and conversations as **notes** at a property, unit, contact or lease. The tab **Communication** of these pages shows one timeline with the notes, the letters, the emails and the documents sent to the portal.

## Who may do it {#permissions}

- **Administrators**, **property managers** and **clerks** see the communication and record, change and delete notes.
- **Accountants** and **read-only users** see neither the tab nor the notes: notes are about persons.
- Tenants and owners never see notes in their portal.

<!-- decision 268 -->

## Recording a note {#note}

1. Open the tab **Communication** of a contact, lease, unit or property and click **New note**.
2. Choose the **Kind** – **Call**, **Email**, **Conversation** or **Other** – and for calls and emails the direction **incoming** or **outgoing**.
3. Check **Date** and **Time** (now by default), enter the **Subject** and, if you like, the **Text**.
4. Under **Concerns** the object of the page is already chosen. Below, the dialog offers related objects, for example the lease and the property of a tenant – click one to add it. **Add a contact** and **Add a property** add further objects.
5. If something has to be done afterwards, tick **New follow-up task** and enter the title and the due date; the task appears under **Tasks**.
6. Click **Save**.

![The dialog "New note"](communication-note.png)

A click on the subject of a note opens it for changing; the bin deletes it.

<!-- requirement 093, decision 279 -->

## Taking over an email {#eml}

Save the email from your email program as `.eml` file (in most programs: drag it to the desktop, or "Save as"). Then drag the file onto the field at the top of **New note**, or click **Choose email file**.

- Subject, date, sender, recipients and text are filled in; the kind becomes **Email**, incoming.
- Contacts with the sender's email address are offered under **Concerns**. If no contact has it, the dialog says so and offers **New contact**: the contact form opens with the sender's name and address, and the new contact is chosen for the note.
- If the email is already in the correspondence, the dialog says so and offers **Open entry**, which shows the existing note.
- When you save, the `.eml` file and its attachments are stored as documents of the category **Correspondence** with the first object of the note.
- Attachments of types that cannot be stored (for example programs) are left out; the dialog names them.

<!-- decision 278; requirement 218, decision 621 -->

## The timeline {#timeline}

The tab **Communication** lists the newest first, grouped by month:

- **Notes** with kind, direction and author – also emails taken over from the [inbox](email.md#take-over),
- **Letters** with their channel; a click opens the PDF,
- **Emails** of the application (for example statements or reminders) with their delivery status,
- **Dispatches** to the portal with how many recipients have read them; a click opens the dispatch.

The chips above the list filter by type, the search field finds subject and text. A property also shows the communication of its units and leases, a unit that of its leases and a contact that of its leases – **Only this object** shows only what is recorded directly.

![The timeline of a contact](communication-timeline.png)

<!-- requirement 093 -->

## Notes on the overview {#notes-card}

The overview of a property, unit, contact and lease shows the card **Notes**: pinned notes first, then the three newest others. **Add note** records one for the object; **All notes** leads to the communication tab.

**Pin** (pin icon) keeps an important note at the top of the card – for example where the spare key is. A note is pinned per object: a note of a property and a unit can be pinned at the property only. At most five notes are pinned per object; unpin one to pin another. The timeline offers **Pin** and **Unpin** too, for the notes of the object itself. In the lists of properties and contacts a pin icon shows that a record has pinned notes – with the first pinned note (the one pinned last: subject and start of the text, plus "(+ n more)") for users who may read notes, otherwise only their number. <!-- requirement 221, decision 636 -->

![Notes card on the overview](communication-notes-card.png)

<!-- requirement 125, decision 357 -->

## Good to know {#good-to-know}

- **One note, several objects:** a call of a tenant about the heating of the house can concern the tenant, the lease and the property at the same time; it is stored once and appears at all of them.
- **Deleting a contact:** its notes are deleted with it. Notes that also concern a property, unit or lease are kept there without the link to the contact – unless you choose **Delete notes too** when deleting. Their text can still name the person.
- **No mailbox connection:** the application does not read your mailbox; take over emails as `.eml` file.
- **Changes are logged:** the change history records who changed a note and when, without its texts.

<!-- decisions 268, 277 -->

## Legal background {#legal}

_This is not legal advice._ Notes about persons are personal data (Art. 4 GDPR). Record only what you need for the management (data minimisation, Art. 5 GDPR), and delete notes that are no longer needed. Tenants have a right of access to the data stored about them (Art. 15 GDPR), which includes notes.

## Related chapters {#related}

- [Letters and emails](letters.md)
- [Sending documents to the portal](documents.md#dispatch)
- [Contacts](contacts.md)
- [Tasks](tasks.md)
