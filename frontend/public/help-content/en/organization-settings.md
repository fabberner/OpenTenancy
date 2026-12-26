# Organization settings

The settings of your organization apply to all colleagues: its name, the start of the accounting and the sender of letters and emails. From here you also reach the users, the audit log, the DATEV export, the cost types and the selection lists of the contact form.

## Who may do it {#permissions}

Only **administrators** change the organization settings; everybody else sees them read-only with the hint "Only administrators can change these settings".

<!-- decision 52, requirement 022 -->

## Changing the settings {#settings}

Open **Settings** in the menu.

![Organization settings](organization-settings-page.png)

- **Name:** the name of your organization. It appears in the application and – unless you enter a sender name – on letters and emails.
- **Accounting start:** the first month for which the application charges rent (see [Accounting start](organization-settings.md#accounting-start)).
- **Letters and emails:** the **Sender name** shown on letters and as email sender, and the **Reply-to address** that receives the answers to your emails.
- **Language of letters:** German or English – for contacts without their own correspondence language and for invitations of colleagues (see [Languages](templates.md#languages)).
- **Show charts in the owner portal:** owners of let units see the page [Development](portals-staff.md#good-to-know) with the income, expenses, vacancy and costs of their units. On by default.
- **Show letters in the portal:** letters to tenants and contacts with a portal account appear in their portal when written. Switched off, new letters stay internal; letters already shown stay visible. On by default. <!-- requirement 136 -->
- **Appearance:** the colour scheme of the application for the whole organization (see [Colour scheme](organization-settings.md#appearance)).
- **Automatic logout after:** the minutes without activity after which staff and portal users are logged out, 5 to 480; 30 by default (see [Logging in and out](getting-started.md#login)).
- Save with **Save**.

The settings are grouped in tabs; each tab has its own address, and you see only the tabs your role may use:

- **Organization:** the form above.
- **Users & access:** users, roles and invitations (administrators, see [Users and roles](users-and-roles.md#list)).
- **Templates:** the **Letter layout** (letterhead, logo and footer of all letters, see [Letter layout](templates.md#layout)), the **Document templates** (see [Document templates](templates.md#documents)) the **Process templates** (see [Processes](processes.md#templates)) and the **Checklists** of site inspections (see [Site inspection](site-inspection.md#checklists)).
- **Lists:** the **Selection lists** and the **Cost types for utility statements**.
- **Operation:** the **Backup** status (administrators) and the **Audit log**.

The **DATEV export** is found under **Accounting**.

## Notifications {#notifications}

**Default notifications** opens the choice per occasion – email right away, daily summary or off – for every user who has not chosen otherwise. See [Notifications](notifications.md#defaults).

## Email {#email}

The section **Email** shows the sender address and the mail server the application sends its emails through – notifications, invitations, reminders and documents sent from the outbox. **Send test email** tries it (see [Installation and operation](installation-and-operation.md#email)).

If your organization has a [shared mailbox](email.md#connect), administrators can choose it under **Send emails of the application through**. The choice is saved at once:

- **Mail server of the installation:** as before, through the server set by the operator.
- **A shared mailbox:** the emails go out through the mailbox's own server, with its address as sender and your sender name; the reply-to address stays the one set above. The test email takes the same way, so you see at once whether the mailbox works.

If the mailbox refuses the emails, they are tried again as usual and finally marked as not delivered; they do not fall back to the installation's server. The overview names the mailbox among the [technical problems](installation-and-operation.md#operating-problems). Removing the mailbox switches back to the installation's server.

<!-- requirement 218, decisions 624 and 625 -->

## Paperless-ngx {#paperless}

If your management runs Paperless-ngx, administrators connect it in the section **Paperless-ngx**. The connection is optional. See [Paperless-ngx](paperless.md#connect).

<!-- requirement 163, decision 420 -->

## Full-text search {#full-text}

The section **Full-text search** shows how many documents of your organization are searchable by their text and whether your installation recognizes text in scans and photos. See [Full-text search](documents.md#full-text).

<!-- requirement 167 -->

## Export and import data {#data}

Under **Export and import data** administrators take all data of the organization with them – for example for an archive, for a tax adviser or to move to another OpenTenancy installation.

![Export and import data](organization-settings-data.png)

1. **Export all data** queues the export; after a few seconds to minutes it is in the list with **Download**.
2. The ZIP file contains a **CSV file** per area (semicolon separated, opens in Excel), **all documents** in folders by property and category, and the data for an import. A file **README.txt** explains the structure.
3. The export can be downloaded for **24 hours** and is then deleted.

**Import an export** appears while the organization has no properties and contacts yet – for example right after setting up a new installation. Choose the ZIP file of an export and confirm; the import runs in the background, and the list shows how many records were taken over. Users and portal logins are not taken over: invite your colleagues and the tenants and owners again afterwards.

The import checks every file by its content, as an upload does. A file that is no PDF, picture, Word or Excel file (or an e-invoice or email of the matching category) is taken over **only as download**: it is never shown in the application, and the list names how many such files there were.

**If something is missing,** the list names it below the export or import:

- **Documents without their file:** the file is missing in the storage of your installation, for example after an incomplete restore. The file **missing-documents.csv** in the export names the documents. Upload the files again or delete the entries. Until an export finds every file, the overview shows the problem too.
- **Rows not imported:** the list names the areas with the names of the CSV files. Compare the data there and add it by hand.

If an export or import fails, you get a [notification](notifications.md#occasions). After a failed import the organization is still empty. If the application ends in the meantime, the work starts from the beginning at the next start, but only once.

After an import, published listings are drafts: publish them again to get a new link. Applicants are taken over without their uploaded files.

<!-- requirement 155, decisions 408, 409, ADR-048; requirement 188, decision 545; requirement 210, decisions 593–595 -->

## Automatic export into a folder {#automatic-export}

OpenTenancy can write the same export into a folder regularly by itself, for example into a cloud storage. **Administrators** set it up under **Export and import data**.

![The settings of the automatic export](organization-settings-automatic-export.png)

1. **Set the folder:** on a server, whoever runs it does this with `./setup.sh export-folder` (manual of the installation, chapter "Automatic export into a folder"). In the desktop app choose it in the menu **OpenTenancy** › **Folder for the export …**; the app restarts for it.
2. Click **Set up the automatic export** and choose under **How often**: every day, every week on Sunday or every month on the 1st, always at 5:00.
3. **Exports kept** sets how many files stay in the folder. The application deletes older ones; it never touches other files in the folder.
4. Switch off **Include the documents** if the files should stay small. The export then has all data but no document files; an import then leaves out the entries of the documents too.
5. Set a **Password of the export** if the folder leaves your machine, and click **Save**. The application writes the first export right away; the list shows whether it worked.

**Export into the folder now** writes another export in between.

- **Opening protected files:** Windows Explorer cannot open them; use for example **7-Zip** (Windows) or **Keka** (Mac). Inside is the export as another ZIP file, so the names of the documents are protected too. When you **import** one, the application asks for the password.
- **Password lost:** without the password nobody can open the files, not even us. A new password applies to new files only.
- **If it does not work** – for example because the drive is not connected or is full – all administrators get a [notification](notifications.md#occasions), and the application tries again every day at 5:00. Until it works, the problem is on the [overview](installation-and-operation.md#operating-problems). If the computer was off at the set time, it makes up for the export after the next start.
- **Not a backup:** logins, the audit log and connections such as mailboxes are not included. Keep the backup of your installation.
- **Data protection:** the export contains personal data. If the folder is at a cloud provider, the provider processes data on your behalf; you usually need a data processing agreement for this (Art. 28 GDPR). Deleted data stays in older exports until they are deleted. This is not legal advice.

<!-- requirement 206, decisions 583–586, ADR-063 -->

## Colour scheme {#appearance}

Under **Appearance** administrators choose the colours of the application for the whole organization: **Blue** (the default), **Green**, **Teal**, **Violet**, **Burgundy** or **Graphite**. Each scheme sets the colour of buttons, links, selected tabs and highlights; the three small fields next to the name show the main colour, its light variant and its variant for dark mode.

![Colour schemes](organization-settings-appearance.png)

- The scheme applies after **Save** – for you at once, for colleagues and for the tenant and owner portal the next time they open the application.
- Light and dark mode stay the choice of each user (in the user menu); every scheme has both. Users who ask their system for more contrast get the high-contrast variant of the scheme.
- Every scheme is checked against the contrast rules of accessibility (WCAG 2.2 AA) in light and dark mode.
- Letters, PDFs and the colours of charts, income and expenses do not change with the scheme.

<!-- requirement 126, decisions 354, 365, 367 -->

## Selection lists {#selection-lists}

**Selection lists** decides what the contact form offers. **Administrators** and **property managers** change the lists; everybody else sees them.

- **Salutations:** tick the salutations the form offers – **Mr**, **Ms**, **Diverse**, **No salutation**. At least one stays ticked.
- **Titles:** the academic titles of the field **Title**, for example "Dr." or "Prof. Dr.". Add a title with **Add**, change the order with the arrows, remove it with the bin.
- **Picture types:** the types offered when pictures are added (requirement 049). The built-in types such as "Exterior" are translated; your own types are shown as entered.
- **Trades of service providers:** the trades of the field **Trade** of service providers, for example "Elektro" or "Schlüsseldienst"; added, sorted and removed like the titles.
- **Dispatch tags:** the tags offered when documents are sent to the portal, for example "Information" or "Wartung"; shown as entered. See [Sending documents to the portal](documents.md#dispatch).
- **Frequent countries:** the countries shown first in the fields **Country** (addresses) and **Nationality**; all other countries follow alphabetically.

Every change of a list is saved at once – a new title can be chosen in the contact form right away. The last entry of a list cannot be removed.

<!-- requirement 131 -->

![Selection lists](organization-settings-selection-lists.png)

Values already saved stay as they are: a contact whose title is no longer in the list keeps it, and the form still offers it for this contact.

<!-- decision 130 -->

## Accounting start {#accounting-start}

When you start working with the application, your leases usually already exist. To avoid charging years of rent that was paid long ago, set the accounting start to the first month you want to manage in the application:

- Rent is charged from this month on; earlier months of existing leases are not charged.
- Leave the field empty to charge every lease from its start.
- Open amounts from the time before (for example arrears) can be recorded as single charges on the lease.
- A utility statement for a period before the accounting start counts the prepayments agreed in the lease for the months without charges.

<!-- decision 34 -->

## Good to know {#good-to-know}

- Your **bank accounts** are recorded under **Accounting** › **Income** › **Payments** › **Bank accounts**, not here, because they belong to the payments.
- The **dunning levels**, fees and deadlines are set under **Accounting** › **Income** › **Open items and dunning**, tab **Settings**, not here, because they belong to dunning; see [Dunning settings](dunning.md#settings).
- Emails are sent through the mail server of your installation – or through the shared mailbox chosen under [Email](organization-settings.md#email); the organization chooses the sender name and the reply-to address. Emails about the backup of the installation always use the installation's server. Emails never contain personal data beyond the salutation, documents are attached as PDF.
- Data of different organizations are strictly separated: colleagues of another organization never see your data, even on the same installation.

<!-- decisions 61, 62; ADR-002, ADR-014 -->

## Related chapters {#related}

- [Tours of the pages](getting-started.md#page-tours) – in the help under **Tours of the pages**: this page in a few steps
- [Installation and operation](installation-and-operation.md) – backup status and updates of your own installation
- [Getting started](getting-started.md#first-steps) – the first steps of a new organization
- [Properties](properties.md)
- [Open items and dunning](dunning.md#settings) – dunning levels, fees and deadlines
