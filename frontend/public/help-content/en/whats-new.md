# What's new

New features and noticeable changes of the application – the newest first. Bug fixes are not listed here.

<!-- requirement 202, decision 579: the state of development up to 12 December 2026 is summarised as the first version -->

## 16 December 2026 {#2026-12-16-site-inspections-offline}

- **Site inspections without network – also after the app was closed:** when the installation cannot be reached, **No connection to your installation** lists the **Site inspections on this device**; tap one to continue it. This works in the installed web app and in the apps for Android, iPhone and iPad – the apps for iPhone and iPad keep a copy of the site inspection page for this. See [Without network](site-inspection.md#offline).
- **Desktop app: help when the database does not start:** the message names the log file, **Show log file** shows it in its folder, and **Restore from backup …** brings back the data of a backup. A data folder on a network drive is refused at the setup. See [If the app does not start](desktop-local.md#start-failed).

<!-- requirement 223 -->

## 16 December 2026 {#2026-12-16-request-review}

- **Deciding requests on their page:** the review of a request shows the facts you need – the meter photo in full size with the earlier readings, co-residents and the number of persons, rent and earlier permissions for a sublease, the deadline of a landlord confirmation, a bank account already known. See [Reviewing a request](requests.md#review) and [Readings by tenants](meters.md#tenant-readings).
- **Unusual corrections are confirmed:** a corrected meter reading is checked as you type, and an unusual one is confirmed before it is stored. See [Readings by tenants](meters.md#tenant-readings).
- **Subletting surcharge:** a surcharge note is printed in the permission letter, and **Add subletting surcharge** opens the rent change with the surcharge. See [Sublease permissions](leases.md#sublease).

<!-- requirement 220 -->

## 16 December 2026 {#2026-12-16-rent-steps-and-setup}

- **Rent steps in the lease window:** for a stepped rent, enter the steps with date and new base rent when creating the lease or with **Edit**; they are charged from their date, and a step entered too early is marked at its row. A later prepayment adjustment carries over to steps entered in advance. See [Stepped rent](rent-adjustments.md#stepped) and [Creating a lease](leases.md#create).
- **A clearer setup:** the overview card shows how far the setup is, for example "Setup: 2 of 4 steps done", and **Hide** finishes it. In the templates step each standard template can be switched off, and the email step connects a shared mailbox. See [The steps](setup.md#steps) and [Continue later](setup.md#later).
- **The workbook check names existing contacts:** before the import it lists the existing contacts the workbook will use, with sheet and row. See [Importing a whole property](importing-data.md#workbook).

<!-- requirement 222 -->

## 16 December 2026 {#2026-12-16-lists-and-filters}

- **More filters in lists:** the audit log filters by **User** and finds a record by its ID; tickets – list and board –, processes and the inspection plan filter by who is responsible, with **Me** first; sent letters filter by the **Status** of their email; contacts and service contracts by **Trade**, service contracts also by **Service provider**; the inspection plan by **Kind**. The filters stay in the address, so a reload keeps them. See [The audit log](audit-log.md#list), [The ticket list](tickets.md#list), [Sent letters and emails](letters.md#sent), [The processes overview](processes.md#overview), [The contact list](contacts.md#list), [The list of contracts](service-contracts.md#list) and [The plan](inspection-plan.md#plan).
- **Explanations at a glance:** point at a status – or tap it – to see what it means; a shortened text shows in full; a greyed-out button says why it cannot be used yet. See [Status and notices](getting-started.md#status) and [Lists](getting-started.md#lists).
- **Faces and notes in lists:** the audit log and tickets show the profile picture of the user; the pin icon in the lists of properties and contacts shows the note pinned last to users who may read notes. See [Notes on the overview](communication.md#notes-card).

<!-- requirement 221 -->

## 16 December 2026 {#2026-12-16-documents-and-pictures}

- **Documents and pictures:** a document that belongs to a bill shows **Belongs to bill …** in its menu and opens that bill, and a document of a ticket no longer offers **New ticket**. See [Tickets and bills from documents](documents.md#actions).
- **Photos of the ticket in a picture group:** a group linked to a ticket shows the ticket's photos under **From the ticket**. See [Picture groups](properties.md#picture-groups).
- **A question about a document goes straight to a request:** in the portal, **Send a request** under a document from the management starts an **Other request** that names it. See [Sending documents to the portal](documents.md#dispatch).

<!-- requirement 219 -->

## 15 December 2026 {#2026-12-15-visits-and-keys}

- **Appointments from where you work:** **Plan appointment** on a lease, unit, property, inspection or draft handover protocol fills in title, place and participants; **Offer appointments** also works on an open tenant request and a draft handover protocol. See [Creating an appointment](calendar.md#create) and [Offering appointments](calendar.md#offer).
- **Overlaps and missing invitations:** the appointment dialog hints when a participant already has an appointment at that time, and marks contacts who could not be invited for lack of an email address. See [Creating an appointment](calendar.md#create).
- **Deleting cancels appointments:** deleting a property, unit, lease, inspection or draft handover protocol cancels its upcoming appointments and tells the participants; the confirmation says how many. See [Good to know](calendar.md#good-to-know).
- **Keys at move-out:** the lease page warns of keys still issued to a lease that ends, and "Termination and move-out" has the step "Take back all keys of the register", which ticks itself off with the last key. See [Ending a lease](leases.md#end) and [Keys – good to know](keys.md#good-to-know).
- **Key register with places and counts:** each lock gets a building or unit as place, **Add keys** adds several keys at once, and every key type counts its keys in stock, issued and lost. See [Setting up the register](keys.md#register).

<!-- requirement 216 -->

## 15 December 2026 {#2026-12-15-templates-and-bulk-runs}

- **Layout preview with a real letter:** the letter layout shows an approved dunning letter or a utility statement in the layout you are changing, besides the sample letter. See [Letter layout](templates.md#layout).
- **Letters per language:** bulk runs, serial letters and the approval of several dunning notices say how many letters went out in German and in English. See [Running a bulk run](bulk-runs.md#run).
- **German law outside Germany:** statement letter runs, serial letters and circulars warn when their letters refer to German law for properties in Austria, Switzerland or another country. See [Jurisdiction](jurisdictions.md#framework).
- **A broken template stops early:** bulk runs stop before the first letter and dunning approvals before the fee when a template needs fixing, and the message names the template. Template previews stop after 10 seconds. See [Document templates](templates.md#documents).

<!-- requirement 217 -->

## 15 December 2026 {#2026-12-15-statements-and-taxes}

- **Owner statement names what is missing:** the notes list every unassigned payment on the property's bank accounts and every unpaid bill, with a link to the payments or bills. See [Creating a statement](owner-statements.md#create).
- **Depreciation in the year of a sale:** the tax overview splits the depreciation by the months each owner held the property; a buyer is told that their own purchase is not calculated. See [Sale during the year](tax-overview.md#sale).
- **Missing readings and fuel stocks stop the utility statement:** a reading more than 7 days away from a move-out, the period's start or end or a meter replacement, and a missing fuel stock of oil or pellets, are errors in step 2 until they are recorded or accepted with a note. See [Step 2: Completeness](utility-statements.md#step-2).

<!-- requirement 213 -->

## 15 December 2026 {#2026-12-15-payments-loans-reports}

- **Open items with filters and totals:** filter the open items by property, dunning level and age, sort them by the missing amount or the age, and see the total per property below the list. See [Open items](dunning.md#open-items).
- **Testing a CSV mapping:** in the bank account dialog, **Test with a file** shows the first rows of a CSV file as they would be imported and names the columns that are not found – nothing is imported. See [Bank accounts](payments.md#bank-accounts).
- **Splitting a payment:** one transfer for several leases or unit accounts – for example flat and garage – is split into parts, and each part pays its lease. See [Splitting a payment](payments.md#split).
- **Loan warning:** an annuity loan shows what is still owed when the fixed interest ends, and says so if the instalment no longer covers the interest. See [The repayment plan](loans.md#plan).
- **Comparison with earlier years:** the reports compare the monthly charts with one, two or three years earlier, as dashed lines. See [Filter and period](reports.md#filter).

<!-- requirement 214 -->

## 15 December 2026 {#2026-12-15-owners-and-weg}

- **Reminder when next year's budget is missing:** if the active budget of an owners' association does not continue, the responsible user gets a task in December; it closes itself when the next budget is activated. See [Activating the budget](weg-house-money.md#activate).
- **One owner of a unit as recipient of letters:** co-owners can name one of them; dunning of house money, individual statements and meeting invitations then go to this owner only. Dunning letters of unit accounts go to the owner's postal address instead of the property's. See [Good to know](ownership.md#good-to-know).
- **Balance and next meeting on the start page of the owner portal:** owners see the balance of each house money account and the next invited owners' meeting with its invitation. See [Portal access for tenants and owners](portals-staff.md).

<!-- requirement 215 -->

## 15 December 2026 {#2026-12-15-mail-and-correspondence}

- **Correspondence filters:** the letters and emails of the correspondence filter by **Property**, **Contact** and **Period**. See [Sent letters and emails](letters.md#sent).
- **Several emails at once:** select emails in the inbox and take them over one after the other, with **Skip**; a sender without contact becomes one with **New contact**, and an email taken over before offers **Open entry**. See [Take an email into the correspondence](email.md#take-over).
- **Forward and move:** **Forward** sends an email of the inbox on with its attachments; **Move to …** puts it into another folder of the mail server. See [Reply and forward](email.md#reply) and [Read emails](email.md#inbox).
- **Emails of the application through a shared mailbox:** administrators choose under **Settings** › **Organization** › **Email** whether notifications, invitations and documents go out through the installation's server or a shared mailbox. See [Email](organization-settings.md#email).
- **Bills from Paperless-ngx:** the bill dialog names the custom fields to set up when a value is missing, and a recorded bill offers **Open in Paperless**. See [Record invoices as bills](paperless.md#bills).

<!-- requirement 218 -->

## 14 December 2026 {#2026-12-14-your-street}

- **A street while the desktop app starts:** instead of a list of technical steps you see a street that fits the time of day – with a sunrise, somebody moving in or lights going on. The login page of the desktop app shows the same street by day or night. See [Starting and quitting](desktop-local.md#start-and-quit).

<!-- requirement 212 -->

## 14 December 2026 {#2026-12-14-working-connections}

- **Notices when something stops or expires:** administrators see on the overview when stored passwords can no longer be read, or when Paperless-ngx or the text recognition does not answer. You also get a notification when an online confirmation expires without an answer, and when owner reports or consumption information have to be sent by post. See [Technical problems](installation-and-operation.md#operating-problems) and [Notifications](notifications.md#occasions).

<!-- requirement 211 -->

## 14 December 2026 {#2026-12-14-what-an-export-misses}

- **Exports and imports say what is missing:** the list names documents without their file and rows an import could not take over. If an export or import fails, you get a notification, even if you have already left the page. See [Export and import data](organization-settings.md#data).

<!-- requirement 210 -->

## 14 December 2026 {#2026-12-14-undelivered-emails}

- **Undelivered emails are noticed:** the application tries to send for about a day and then tells you. A utility statement whose email did not arrive shows it, and its deadline stays open until the email is sent or you record **Sent by post**. See [If an email is not delivered](letters.md#undelivered) and [Deadlines](utility-statements.md#deadlines).

<!-- requirement 209 -->

## 14 December 2026 {#2026-12-14-missed-jobs}

- **Nightly jobs are made up for:** rents, dunning proposals, tasks, reminders of deadlines and monthly reports are also created if the application was off at night – right at the next start. If a job keeps failing, administrators see on the overview what does not work. See [Nightly jobs and technical problems](installation-and-operation.md#operating-problems).

<!-- requirement 208 -->

## 14 December 2026 {#2026-12-14-backup-warnings}

- **Warning about a failed backup (desktop app):** if the backup on quit did not work, the app says so at the next start with the date and the reason, and offers to back up right away. See [Backup warnings](desktop-local.md#backup-warnings).

<!-- requirement 207 -->

## 13 December 2026 {#2026-12-13-automatic-export}

- **Automatic export into a folder:** administrators have all data written as a ZIP file into a folder every day, week or month, for example into a cloud storage – encrypted with a password and without documents if they like. If an export fails, they get a notification. See [Automatic export into a folder](organization-settings.md#automatic-export).

<!-- requirement 206 -->

## 12 December 2026 – Initial release (2026.12.0-alpha.13) {#2026-12-12-initial-release}

With this version OpenTenancy starts its test phase. It sums up what the application does today; every chapter of the help describes the features step by step. OpenTenancy is free software under the GNU Affero General Public License 3.0 (AGPL-3.0); **Your menu** › **About** links to the source of the running version.

**Properties and master data**

- Properties, buildings and units (apartments, commercial units, parking spaces) with areas, fittings, pictures and documents – as a list or as picture tiles.
- Owners with shares and change of owner; tenants, owners and contractors with import and export (CSV, Excel).
- Import a whole property from one Excel workbook; export all data as ZIP and take it into another installation.
- Subsidized housing with entitlement check, house rules per property with versions.
- Global search and full-text search in the content of all documents, with text recognition for scans and photos.

**Leases and payments**

- Leases with term, rent, prepayment and deposit; the contract as a document from templates.
- Automatic monthly charges, bank statements (CSV, CAMT.053) with automatic matching, SEPA direct debit with mandates and returned debits.
- Open items, reminders with approval, rent increases (stepped, index, comparative rent) with deadline checks and deposit management.
- Tenant notices with the end of the lease suggested, re-letting with exposé, listing page, viewings and self-disclosure.

**Utility and heating statements**

- Guided in six steps, with completeness and plausibility checks before calculating.
- Allocation by area, persons, consumption, units or mixed keys; heating costs under the HeizkostenV from own meter readings or the metering service.
- E-invoices (XRechnung, ZUGFeRD) read in; monthly consumption information under § 6a HeizkostenV.
- A clear letter with the calculation per position and § 35a EStG, sending and monitoring of the 12-month deadline.

**Condominium (WEG) administration**

- Budget and house money per unit, annual statement and asset report.
- Owners' meetings with invitation, minutes and register of resolutions.

**Operations and organisation**

- Tasks and follow-ups from deadlines, Kanban boards, process templates for recurring work.
- Tickets with contractor orders and a contractor link without account; service providers with contracts and a reminder before the notice deadline.
- Inspection plan for the duty to maintain safety, site inspections on smartphone or tablet, key register, handover protocols.
- Calendar with invitations and a calendar subscription; confirmation by link, signed on the smartphone.
- Dashboard with key figures, notifications with a bell and by email.

**Letters, emails and documents**

- Template editor with placeholders, letterhead and logo; correspondence language per contact.
- Serial letters and circulars; mailboxes (IMAP/SMTP, Microsoft 365, Google) with an inbox and sending.
- One communication timeline per tenant, lease and property; a letter becomes a ticket or a bill in one click.
- Optionally connected to Paperless-ngx: document inbox, bills from Paperless, documents sent back to Paperless.

**Reports and finances**

- Reports with charts and export, loans with repayment plan, tax overview with depreciation.
- Owner statements, DATEV export and a monthly owner report.

**Portals and apps**

- Tenant portal: documents and statements, damage reports, meter readings with a photo, requests and appointments.
- Owner portal: figures, documents and the development of their units.
- Apps for Android, iPhone and iPad, and the staff area on the smartphone with lists as cards and photos straight from the camera.

**Installation, security and privacy**

- Installation package for a NAS or server with setup, continuous encrypted backups, a monthly restore test and updates with a way back.
- Desktop app for Windows, macOS and Linux – as a window for your installation or entirely on one computer without a server; on the Mac also with Homebrew.
- Roles and permissions, change history and audit log, two-factor sign-in and automatic logout.
- Tenant isolation in the database, logs without personal data, no external fonts.
- Setup assistant, help and interface in English and German, tours, light and dark mode and six colour schemes.
