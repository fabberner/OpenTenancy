# Contacts

Contacts are all persons and companies you work with: tenants, owners, guarantors, contractors, utilities, the caretaker. Each person or company is recorded once and then used in every role – the same contact can be tenant of one apartment and owner of another.

## Who may do it {#permissions}

**Administrators**, **property managers** and **clerks** create, change and delete contacts and see their personal details. **Accountants** and **read-only** users see the contacts without the sensitive personal details.

**Import** is open to administrators, property managers and clerks; **Export** to administrators and property managers.

<!-- decisions 10, 16, 71, 134, 135 -->

## The contact list {#list}

**Contacts** in the menu lists all contacts with kind, email, phone and city. Search by name, company, email or city; filter by **Type**, **Kind** (person or company) and **Trade** of service providers; sort by name, email or city. A pin icon marks contacts with pinned notes, see [Notes on the overview](communication.md#notes-card). <!-- requirement 221 -->

![Contact list](contacts-list.png)

The page of a contact has the areas **Overview** (data, personal details, addresses, bank accounts), **Leases and ownerships** (with the tabs **Leases and ownerships** and **Portal**), **Operation** (**Tasks**) and **File** (**Documents** with access to sensitive data, **Communication**). Administrators and property managers open the history with **History** below the name.

### Types of contacts {#types}

The column **Type** shows what a contact is for you; you do not maintain it, the application derives it from the data:

| Type                 | When                                                                      |
| -------------------- | ------------------------------------------------------------------------- |
| **Tenant**           | tenant of an activated lease that has not ended (also future leases)      |
| **Former tenant**    | tenant of ended leases only                                               |
| **Owner**            | current owner of a property or unit, also in a WEG                        |
| **Service provider** | marked as service provider, or vendor of a bill or contractor of a ticket |
| **Portal user**      | has an active access to the tenant or owner portal                        |

The filter **Type** can combine several types, for example "Tenant" and "Owner".

<!-- decision 133 -->

## Creating a contact {#create}

1. Click **New contact** and choose the **Kind**: **Person** or **Company**.
2. For a person choose salutation and title and enter first and last name; for a company the company name. Which salutations, titles and frequent countries the form offers is set under [Selection lists](organization-settings.md#selection-lists).
3. Enter email and phone numbers as far as you need them, then **Save**. Phone numbers without country code are German numbers; the application saves them in the international format, for example `030 1234567` as `+49 30 1234567`.

On the page of the contact you then add:

- **Addresses:** the **Current** address, **Previous** addresses and a **Forwarding address** after moving out, each with an optional period of validity.
- **Bank accounts:** IBAN (checked automatically), optionally BIC and account holder (empty: the contact itself). The application uses the IBAN to recognize incoming payments of the contact.

![Contact page](contacts-detail.png)

The contact page also shows the contact's ownership, leases, portal access, tasks, documents and – for administrators – the history of changes.

### Service providers {#service-providers}

Tick **Service provider** in the contact form for craftsmen and other service providers and choose their **Trades**, for example "Hausmeister" and "Reinigung" – a service provider can have several. The **Emergency number** appears on the contact page for calling directly; the **VAT ID** recognizes the service provider in [e-invoices](bills.md#e-invoices). The trades are a selection list of the settings ([Selection lists](organization-settings.md#selection-lists)). A new service provider is found by the filter **Type** › **Service provider** right away – before the first bill or ticket. Record their running contracts under [Contracts](service-contracts.md).

<!-- decision 473 -->

The field **Correspondence language** decides the language of letters and emails to the contact: "Organization language" (default), German or English. See [Languages](templates.md#languages).

## Importing contacts {#import}

**Import** on the contact list reads contacts from a CSV file (separated by `;` or `,`, UTF-8 or Windows encoding) or an Excel file (.xlsx) – for example when you switch from another program. The file needs column titles in its first row and may have at most 5,000 rows and 10 MB.

1. Choose the file. It is only read, never stored.
2. **Assign the columns** to the fields. Titles in English or German (for example "Nachname", "PLZ", "E-Mail") are assigned automatically; correct the assignment where needed. A column for **Last name** or **Company** is required.
3. **Check** shows every row: **will be imported**, **not imported** with the reason (for example "Email: not a valid email address") or **duplicate**. Duplicates are contacts with the same email address, the same first name, last name and date of birth, or the same company name – compared with your contacts and with the rows above. Tick **import anyway** for a duplicate that is really a different contact. **Invalid rows** downloads the invalid rows with their reason, to correct them and import them again.
4. **Import** creates the contacts with their current address in one step.

The rules are those of the contact form: phone numbers are converted to the international format, salutations and countries may be written as text ("Frau", "Deutschland"), dates as 17.05.1980 or 1980-05-17. Bank accounts are not imported.

![Import preview](contacts-import.png)

<!-- decision 134 -->

## Exporting contacts {#export}

**Export** saves the contacts of the current list – with its search and filters, the trade included – as CSV (for Excel, separated by `;`) or Excel file. The columns are those of the import, so the file can be imported elsewhere. **Include date of birth and nationality** appears only for users who may see personal details; bank accounts are never exported. Every export is recorded in the audit log with the number of contacts.

<!-- decision 135 -->

## Personal details {#personal-details}

The section **Personal details** holds date and place of birth, nationality and ID card number. These are sensitive data under the GDPR:

- They are visible to administrators, property managers and clerks only and never appear in lists.
- Enter only what you really need, for example for a tenant's self-disclosure.
- In the audit log changes of these fields appear only as "changed", without the values.

<!-- decisions 10, 71, 85; requirement 003 -->

## Good to know {#good-to-know}

- A contact has at most one current address. When a tenant moves, change the old address to **Previous** and add the new one.
- The same IBAN cannot be stored twice for one contact.
- Letters greet a person with **Mr** or **Ms** with "Sehr geehrter Herr …" / "Sehr geehrte Frau …", a person with **Diverse** or **No salutation** with "Guten Tag" and the full name, for example "Guten Tag Kim Beispiel,". If a letter goes to a company, the greeting is "Sehr geehrte Damen und Herren,".
- Entries are checked for their format: names consist of letters (also hyphen, apostrophe and dot, for example "Jean-Luc" or "O'Brien"), email addresses need a domain such as `example.com`, phone numbers must exist, house numbers start with a digit ("12a", "12-14"), ID card numbers have 5 to 20 letters and digits, and a date of birth cannot be before 1900. Older entries that do not meet these rules are kept; you correct them the next time you edit the contact.
- A contact can only be deleted as long as it is not used – as owner, tenant, contractor, in a ticket or with documents. Otherwise the message says why.
- There is no automatic deletion or anonymization: check regularly which contacts you no longer need. If a contact is still used and cannot be deleted, remove the details you may no longer keep, such as phone number, date of birth or ID card number.

<!-- decisions 11, 129, 130; requirement 003 -->

## Legal background {#legal}

An export of contacts is a processing of personal data: export only what you need for a specific purpose and pass the file on only to recipients who may receive it (Art. 5 and 6 GDPR); delete it when the purpose is fulfilled. This help is not legal advice.

Personal data may only be processed as far as necessary (Art. 5 GDPR). Record sensitive details only if you need them for a lease, and delete documents such as ID card copies when they are no longer needed. This help is not legal advice.

## Related chapters {#related}

- [Communication: notes and timeline](communication.md)
- [Owners](ownership.md)
- [Documents](documents.md)
