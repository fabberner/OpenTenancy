# Templates

Letters and emails are written from templates and placed into the letter layout of your organization. This chapter explains the template editor – it highlights placeholders, suggests the available ones while you type and marks mistakes at their line before you save – and the letter layout with letterhead, footer and image library.

## Who may do it {#permissions}

- **Administrators** and **property managers** change and add letter templates (**Correspondence** → **Templates**).
- Only **administrators** change the letter layout and the image library; everybody else sees them.
- Everyone who may write letters sees the templates when writing a letter.

<!-- decision 152 -->

## The template editor {#editor}

1. Open **Correspondence** → **Templates** and click the pencil symbol of a template, or **New template**.
2. Write the text in the field **Text**. Placeholders are shown in colour, `**` for bold text too.
3. Type `{{` to get the list of placeholders of the category. Continue typing to narrow the list, choose a placeholder with the arrow keys and press Enter – the closing braces are added. A click on a placeholder below the editor inserts it at the cursor as well.
4. While you type, the template is checked. A wavy underline marks a mistake; hover over it to read the message. All findings are also listed below the editor with their line:
   - **Error** (red): for example a placeholder the category does not offer. A template with an error cannot be saved.
   - **Warning** (orange): for example `**` without a partner in the paragraph or braces that are no placeholder. They are printed as they are; the template can be saved.
5. Click **Save**.

![The template editor suggests the placeholders of the category](templates-editor.png)

<!-- requirement 054, decisions 153, 160 -->

## Circulars {#circulars}

- Circular templates are letter templates of the category **Circular**. They are edited like all letter templates under **Correspondence** › **Templates**.
- They know only the placeholders of the property, the organization and the circular, such as the date, the times and the place (see [Placeholders](letters.md#placeholders)).
- The stairwell notice has no template of its own: it shows the text of the circular in a fixed layout in large print, with the building, your organization and its contact at the bottom – without names of tenants.

<!-- requirement 178 -->

## Letter layout {#layout}

The letter layout gives all letters and PDF documents the look of your stationery: dunning letters, utility statements, owner statements, WEG documents, handover protocols and the letters you write. It is found under **Settings** › **Templates** › **Letter layout**.

1. In the tab **Layout** choose the **Logo** from the image library and its position (**Left** or **Right**). Without a logo the name of your organization is shown.
2. **Sender line**: the small line above the address in the window of the envelope, for example "Demo Hausverwaltung A · Lindenstraße 12 · 10115 Berlin". Empty, the sender name of the organization settings is used.
3. **Footer**: up to four columns with up to six lines each – address, phone and email, bank account, managing directors and commercial register.
4. **Accent colour** (for example `#1f4e79`) for the name in the letterhead and the lines of header and footer; **Fold and punch marks**; **Page numbers** ("Page 1 of 2").
5. Click **Preview**: a sample letter of two pages is shown on the right (below on small screens). With **Preview with** you can also see a real **Dunning letter** or **Utility statement** in the layout you are changing: choose one of the 20 newest approved dunning letters or statements in the second list. It is shown in the recipient's language, as it would be sent; nothing is saved. Without one the list says "No dunning letter yet" or "No statement yet".
6. Click **Save**. New documents use the layout; documents created before stay as they are.

![Letter layout with preview](templates-layout.png)

The positions follow DIN 5008 (form B): the address field starts 45 mm from the top and 20 mm from the left and fits a window envelope (DL); the letterhead is on the first page only, following pages have a small header; the footer is on every page. **Reset to shipped layout** goes back to the neutral layout of the application; your images stay.

<!-- requirement 055, decision 154; requirement 217 -->

## Own HTML and CSS {#advanced}

In the tab **Advanced (HTML and CSS)** you can replace the letterhead, the header of following pages or the footer by your own HTML, and add CSS:

1. Click **Edit as HTML** at a part. The editor starts with the HTML the application generates from your fields.
2. Change it. Type `${` for the list of variables, for example `${layout.name}` or `${images.signature}`.
3. Mistakes are marked while you type and counted above the parts. A layout with errors cannot be saved.
4. **Back to the form** discards the own HTML of that part; **Remove CSS** the additional CSS.

![Own HTML of the footer](templates-layout-advanced.png)

<!-- requirement 055, ADR-027 -->

## Template language {#language}

Own HTML is HTML with a small part of Thymeleaf. Allowed are:

- `th:text="${layout.name}"` – shows a value (escaped, so values can never change the layout);
- `th:if="${layout.logo}"` and `th:unless="${…}"` – shows an element only if the value exists (or with `not ${…}` if it does not);
- `th:each="column : ${layout.footerColumns}"` – repeats an element for each entry of a list; inside, `${column.lines}` is available; at most four loops may be inside each other;
- `th:src="${images.logo}"` on an `img` – an image of the image library;
- `th:class="${…}"` – CSS classes from a value;
- `[[${layout.name}]]` inside a text.

Only variables of the list can be used, written as a plain path. Not allowed – and refused when saving – are method calls, calculations, texts in expressions, other `th:` attributes such as `th:utext`, scripts, forms, event attributes such as `onclick`, files from internet addresses, `@import` in CSS and Thymeleaf comments `<!--/* … */-->` (ordinary HTML comments `<!-- … -->` are allowed). Images are embedded from the image library only.

<!-- ADR-027, decisions 153, 159 -->

## Image library {#images}

The tab **Image library** holds the images of your layout – the logo, a signature, a seal:

- **Add image**: a PNG or JPEG of at most 1 MB and 4,000 × 4,000 pixels, with a **Name** of lower case letters and digits (for example `logo` or `signature2`). Location data and other metadata are removed.
- At most 20 images and 5 MB in total.
- In own HTML an image is used as `${images.<name>}`.
- An image used as logo or in own HTML cannot be deleted; an image used by name in own HTML cannot be renamed.

![Image library](templates-images.png)

<!-- decision 155 -->

## Document templates {#documents}

Every document the application generates – dunning letters, statements, WEG documents, protocols and the frame of your letters – is created from a template. Under **Settings** › **Templates** › **Document templates** you see all of them with their status:

- **Shipped**: the template of the application is used.
- **Changed**: your own copy is used.
- **Newer version**: your own copy is used, but an update brought a newer shipped version. Use **Compare with shipped version** to see the differences side by side, adopt what you need, or reset.
- **Needs fixing**: your copy no longer works with this version of the application, for example because a variable was renamed. Documents of this type cannot be created until it is fixed or reset; the message when creating a document names the template.

To change a template (administrators):

1. Click the template. The editor shows the template in use; on the right you find the **Preview** with example data in your letter layout and the list of **Variables** with descriptions and examples.
2. Change the wording, order or layout. Texts such as `${text.intro}` come from the language file of the application; replace them by your own text to change a wording. Amounts, dates and shares are calculated by the application – a template only shows them.
3. Mistakes and missing required content are marked while you type. Click **Preview** to check the result. A preview that takes longer than 10 seconds is stopped with a message; shorten the template or try again later. Saving stays possible.
4. Click **Save**. From now on documents of this type use your copy. **Reset to shipped version** deletes your copy.

![Document templates](templates-documents.png)

![Changing a template with preview](templates-document-edit.png)

<!-- requirement 056, decisions 156-159 -->

## List of templates {#list}

| Template                                | What it is for                                                                               | Required content                                                          |
| --------------------------------------- | -------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------- |
| Letter                                  | Frame of single and serial letters: subject and text of the letter template                  | subject, text                                                             |
| Dunning letter                          | Payment reminder and dunning notices                                                         | open items, total, deadline                                               |
| Utility statement                       | Statement of operating costs to the tenant                                                   | cost types with costs, keys and shares, total costs, prepayments, balance |
| Owner statement                         | Statement to the owner with the property report                                              | summary                                                                   |
| Monthly owner report                    | Monthly report to an owner with rent, arrears, vacancy, tickets, bills and inspections       | sections, totals                                                          |
| Unit statement (WEG)                    | Annual statement of a unit                                                                   | lines, settlement                                                         |
| Community statement (WEG)               | Annual statement of the community with asset report                                          | lines                                                                     |
| Meeting invitation                      | Invitation to the owners’ meeting                                                            | agenda                                                                    |
| Minutes                                 | Minutes of the owners’ meeting                                                               | agenda items with results, attendance                                     |
| Resolution register                     | All resolutions of the community                                                             | resolutions                                                               |
| Handover protocol                       | Move-in or move-out protocol                                                                 | rooms, meters, participants                                               |
| Landlord confirmation                   | Confirmation for the registration office (§ 19 BMG)                                          | landlords, event, date, address, persons                                  |
| Lease contract (Germany)                | Residential lease contract with clauses (sample, not legal advice)                           | landlords, tenants, address, rent                                         |
| Lease contract (Austria, framework)     | Structure and data without legally checked text                                              | landlords, tenants, address, rent                                         |
| Lease contract (Switzerland, framework) | Structure and data without legally checked text                                              | landlords, tenants, address, rent                                         |
| House rules                             | House rules of a property from the sample (not legal advice)                                 | topics                                                                    |
| Exposé                                  | Listing with pictures, key data and energy details (§ 87 GEG)                                | title, key data, energy details                                           |
| Email with a document                   | Accompanying text of emails with a statement, dunning letter, protocol or meeting invitation | text                                                                      |
| Invitation of a colleague               | Email inviting a new user to the organization                                                | link                                                                      |
| Portal invitation for tenants           | Email inviting a tenant to the tenant portal                                                 | link                                                                      |
| Portal invitation for owners            | Email inviting an owner to the owner portal                                                  | link                                                                      |
| Portal notification                     | Email on a new document, a damage report or a subsidy binding                                | link                                                                      |
| Backup problem                          | Email to the administrators of the installation when backups fail, and as daily reminder     | link, problems                                                            |
| Backup problem solved                   | Email to the administrators of the installation when the backups work again                  | link, problems                                                            |
| Notification of staff                   | Email with new notifications, right away or as the daily summary                             | link, lines                                                               |
| Email to an applicant                   | Confirmation, viewing, self-disclosure, documents with the personal link                     | link                                                                      |
| Rejection of an applicant               | Rejection without reasons, with the note on deletion                                         | –                                                                         |

The variables of each template are listed beside the editor.

## Email templates {#emails}

The emails of the application are templates as well, in the group **Emails** of the list: the accompanying text of emails with a document, the invitation of a colleague, the portal invitations for tenants and owners and the portal notifications.

- The **subject** is the text of the `<title>` element of the template; the body becomes the plain text of the email (paragraphs separated by blank lines).
- The **Preview** shows subject and text with example data.
- Portal notifications always end with the hint how to switch them off in the portal; a template cannot remove it.
- Letters sent by email use the text of the letter itself; they have no email template.

<!-- requirement 056 -->

## Required content {#required}

Some documents only have legal effect with certain content. A template without the variables carrying it cannot be saved:

- **Utility statement:** case law (BGH) requires the total costs per cost type, the allocation keys, the calculation of the tenant's share and the deduction of the prepayments; otherwise the statement is formally invalid and no additional payment can be claimed.
- **Dunning letter:** the open items, the total and the deadline.
- **Meeting invitation:** the agenda (§ 23 (2) WEG – resolutions need the subject announced in the invitation).
- **Minutes and resolution register:** the resolutions and their results (§ 24 (6) and (7) WEG).
- **Handover protocol:** rooms, meter readings and participants.
- **Lease contract:** landlords, tenants, address and rent. The clauses are shown under the conditions `clauses.…` – a clause you remove is missing in all future contracts. The shipped German template is a sample written from the statutory rules; have it checked before first use.

This is not legal advice.

<!-- decision 157 -->

## Languages {#languages}

Letters, documents and emails are written in the **correspondence language** of the recipient – German or English:

- **Organization language** (**Settings** › **Organization** › **Language of letters**): used for all contacts without their own language and for invitations of colleagues. Default: German.
- **Correspondence language** of a contact (contact form, import and export): "Organization language", German or English. Tenants and owners can change it themselves in the portal profile.
- For a lease with several tenants, or a unit with several owners, the language of the **first** one decides. If the others differ, the letter dialog says so.
- **Writing a letter:** the dialog starts in the recipient's language and offers the templates of that language; the buttons **German** and **English** switch the language, and a shipped template is replaced by its twin in the other language. Only the language you see is created, archived and sent. For English letters, **Attach German version** adds the German version of the shipped template as a second PDF and archives it too.
- **Dunning letters, statements, protocols and emails** are created automatically in the recipient's language; serial letters and bulk runs decide per letter. WEG documents for the whole community (invitation, minutes, resolution register, community statement) are written in the organization language; the emails to the owners in their language.
- **Templates:** every letter template and document template exists in German and English; your own copies are per language (see [Document templates](templates.md#documents)).
- English dates read "15 January 2027" in running text and "15/01/2027" in tables, amounts "€1,234.56"; key German legal terms are given in brackets, for example "base rent (Nettokaltmiete)".

![Letter in the language of the tenant](templates-language.png)

The English texts of the shipped templates are a translation without legal review. Have them read by a native speaker familiar with tenancy law before you use them for the first time.

<!-- requirement 057, decisions 161-165 -->

## Good to know {#good-to-know}

- Letter texts stay plain text: a blank line starts a new paragraph, `**text**` is bold, placeholders are written in double curly braces. There are no conditions or tables.
- On a phone templates can only be viewed; change them on a tablet or computer.
- The keys Ctrl+Z / Cmd+Z undo a change, Tab indents a line.
- Do not write personal data of tenants or owners into templates; they are inserted by the placeholders when a letter is written.
- If own HTML of the layout no longer works – for example after an update renamed a variable – no document is created until an administrator has fixed it; the message names the part of the layout.
- A template that needs fixing stops a [bulk run](bulk-runs.md#run) of statement letters or rent increase letters before the first letter, and approving dunning notices before any fee is charged; the message names the template and its language. <!-- requirement 217 -->
- The template **Utility statement** has a new structure since November 2026 with the result, positions, the heating page and the tax certificate (see [The letter](utility-statements.md#letter)). If you changed the template before, your version stays and shows **Newer version**; its variables still exist.

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

German law does not require letters to tenants or owners to be in German, and an English letter is just as valid. In a dispute, however, the court works in German, so for binding declarations (rent increase, termination, dunning before termination, statements) the German version attached to an English letter can help. This is not legal advice.

## Related chapters {#related}

- [Letters and emails](letters.md#templates)
- [Placeholders](letters.md#placeholders)
- [Organization settings](organization-settings.md)
