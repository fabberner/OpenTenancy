# Properties and buildings

A property (German: _Liegenschaft_) is a plot with one or more buildings – a single-family house, an apartment building or a whole housing estate. Everything else hangs on it: units, owners, leases, meters, bills and utility statements.

## Who may do it {#permissions}

**Administrators**, **property managers** and **clerks** create and change properties, buildings and units. **Accountants** and **read-only** users see them but cannot change them.

<!-- decision 16, requirement 022 -->

## The property list {#list}

**Properties** in the menu shows all properties as picture tiles – on the computer and on the phone: a large picture, address, buildings and units, the occupancy today ("6 of 7 let") and the open tickets.

![Properties as picture tiles](properties-grid.png)

- Search by name, street, postal code or city; filter by **Type** (rental property or condominium (WEG)); sort by name, city or number of units.
- **My properties** shows only the properties you are responsible for.
- **Show archived** also shows properties you no longer manage.
- **List** (right of the filters) shows the properties as a table with address and the number of buildings and units; **Picture tiles** switches back. Your browser remembers the view.

![Property list](properties-list.png)

<!-- requirement 137, decisions 375 and 540 -->

## Creating a property {#create}

1. Click **New property**.
2. Enter the **Name** (for example "Wohnanlage Lindenhof") and the **Address**; the description is optional.
3. Optionally choose who is **Responsible** for the property and the **Capping limit** for rent increases.
4. Click **Save**.

![New property](properties-form.png)

The application creates the first building with the same address automatically. Private landlords with one house never need to think about buildings.

<!-- decision 12, requirement 001 -->

## The property page {#detail}

The page of a property collects everything about it in five areas; an area with several parts shows them as tabs below it:

- **Overview** – data, bank accounts, buildings and units.
- **Letting** – **Leases**.
- **Finances** – **Owners and accounting**, **Costs and heating**, **Financing** ([loans](loans.md)), **WEG**.
- **Operation** – **Meters and components**, **Tickets and tasks**, **Contracts** ([service contracts](service-contracts.md)), **Inspection plan**, **Keys** ([keys](keys.md)), **Processes**.
- **File** – **Pictures**, **Documents**, **Communication**.

The open tab is part of the address, so links and reloading keep it. Administrators and property managers open the history with **History** below the title, see [History of a record](audit-log.md#history).

![Property page](properties-detail.png)

- **Overview:** master data with the **Bank accounts** used for the property (see [Bank accounts](payments.md#bank-accounts)) and – with one building – the building data (year of construction, floors, residential and commercial area, listed building), **Buildings** (with more than one building) and **Units** – the name of a unit opens its own page, see [The unit page](units.md#unit-page),
- **Owners and accounting:** owners and the owner accounting,
- **Costs and heating:** utility cost allocation and heating,
- **WEG:** the WEG community of a condominium,
- **Meters and components:** meters, components and maintenance,
- **Inspection plan:** the inspections of the property with due dates and proofs, see [Inspection plan](inspection-plan.md#plan),
- **Tickets and tasks**, **Leases**, **Documents** and **History**,
- **Processes:** the processes of the property and of its leases, units and tickets, and the scheduled yearly and half-yearly processes, see [Processes](processes.md#schedules).

The sections are described in their own chapters. At the top you find **Letter to all tenants** (a serial letter) and **Edit**; behind the three dots (**More actions**) **Plan appointment** (with the address of the property, see [Creating an appointment](calendar.md#create)), **Circular to tenants**, **Archive** and **Delete**.

## Buildings {#buildings}

A property can have several buildings, for example a front and a rear building or several houses of an estate.

- **Add building** creates another building. From then on the page shows the section **Buildings**; with only one building its data are shown as part of the property.
- A building has its own name (unique within the property), optionally its own address ("Same as property" otherwise), year of construction, floors, residential and commercial area and whether it is a listed building.
- Units always belong to a building; with several buildings you choose the building when you create a unit.

## Responsible user {#responsible}

Each property can have a responsible colleague. The filter **My properties** shows that colleague their properties, and tasks the application creates for the property (deadlines, maintenance) are assigned to them. Being responsible does not restrict access: every colleague still sees all properties.

<!-- decision 74 -->

## Capping limit {#capping-limit}

The capping limit restricts rent increases up to the local comparative rent within three years to 20 % – or to 15 % where a state ordinance says so (§ 558 (3) BGB). The default is 20 %; choose **15 % (state ordinance)** if your property lies in such an area. The application checks comparative rent increases against this limit.

## Pictures {#pictures}

The tab **Pictures** of a property shows thumbnails of the pictures of the property and its units, newest first.

- **Add pictures** stores several pictures at once – choose a **Picture type** (for example "Exterior", "Floor plan" or "Damage"), optionally a unit and a **Caption** for all of them. On phones and tablets **Take photo** opens the camera.
- Pictures are JPEG, PNG or WebP files of up to 20 MB. They are stored upright as JPEG, and the location and all other metadata of the camera are removed. Plans as PDF stay documents of the category "Plan".
- Filter by **Unit** and by picture type with the buttons above the pictures: **All types** or one type, each with the number of its pictures. A second click on the chosen type shows all again. The types are in the order of the selection list "Picture types"; types no longer in the list come last.
- Next to them you switch the view: **Grid** shows all pictures, newest first; **By type** shows one section per picture type with heading and number. The browser remembers your choice.
- Click a picture to see it in full size. The arrow keys or the arrows show the previous and next picture in the order of the view. Here you change type and caption, **Download** it, or **Delete** it.
- **Cover of the property** shows the picture in the property list and next to the name of the property; **Cover of WE 01** shows it in the list of units. A star marks cover pictures.
- The gallery of a unit also shows the photos of its handover protocols (type "Condition") and of its tickets (type "Damage") with a link to where they belong; they are changed there.

![Pictures of a property](properties-pictures.png)

![Pictures grouped by type](properties-pictures-by-type.png)

Only users who may change master data add, change and delete pictures; everybody else sees them. Your own picture types are set in [Selection lists](organization-settings.md#selection-lists).

<!-- requirement 049, decision 145 -->

## Picture groups {#picture-groups}

Pictures that belong together – for example a renovation of the bathroom or the new paint of the staircase – are kept in a **group** with a title, a date or period and a description.

1. Choose the view **By group** in the tab **Pictures** and click **New group**.
2. Enter **Title**, **Date or start** and, for a period, **End**; optionally a **Unit** (the group then belongs to the unit), a **Description**, the **Ticket** and the **Bills** of the work.
3. **Show to the owners in the portal** shows the group with its pictures to the owners of the property or of the unit – without ticket and bills. Tenants never see groups.
4. **Add pictures** chooses pictures for the group and their **Phase**: **Before**, **During**, **After** or none. A group of a unit takes pictures of that unit only, a group of the property pictures of the property and all its units.
5. With a picture **Before** and one **After**, **Compare** shows them side by side.

![A picture group with before and after](properties-picture-groups.png)

- A picture is in at most one group; adding it to another group moves it. The menu **⋮** of a picture sets its phase or takes it out of the group.
- **Without group** lists the own pictures of the property that are in no group. Photos of handover protocols and tickets cannot be grouped; link the ticket instead.
- A group linked to a ticket also shows the ticket's photos under **From the ticket**; they stay with the ticket and cannot be added to the group. <!-- requirement 095 -->
- Deleting a group keeps its pictures, without group and phase.
- The ticket page and the bill show the groups linked to them.

<!-- requirement 095, decisions 270, 281 -->

## House rules {#house-rules}

On the property page, tab **Documents**, section **House rules**, create the house rules from a sample with the details of the property.

1. **Create house rules** (later **New version**) opens the wizard, prefilled with the last version or with defaults.
2. **Step 1 – details:** enter the details per topic: **Quiet hours** (night rest, if you like midday rest), **Cleaning and winter service**, **Waste**, **Washing and drying**, **Balcony and grilling**, **Playing, bicycles, parking and doors**, **Contacts** (caretaker, emergency services) and **Own additions**. Empty fields leave their sentence out. **Next: edit text** writes a sample text from them.
3. **Step 2 – edit the text:** the text stands in sections with **Heading** and **Text**. Change what you like; **Add section**, the arrows and **Delete section** add, move and remove sections. A blank line starts a new paragraph, a line starting with "- " becomes a list item.
4. **Preview (PDF)** shows the document, **Save** stores it as a new version, valid from the chosen day.

![Step 1: the details of the house rules](properties-house-rules-form.png)

![Step 2: the text of the house rules](properties-house-rules-text.png)

![The house rules as PDF](properties-house-rules-pdf.png)

### Revising a version {#house-rules-revise}

To change existing house rules, click the pencil **Revise as new version** in the list of versions. The text of this version opens in step 2; after saving it is the new current version, the previous one stays as earlier version. **Back to the details** writes the text again from the details – your changes to the text are lost, so OpenTenancy asks first.

<!-- requirement 173, decisions 463–466 -->

### Good to know {#house-rules-good-to-know}

- The house rules are stored as PDF in the language of the organization with the property (document category **House rules**). All tenants of the property see the **current version** in the portal under **Documents**; earlier versions stay as documents, the portal does not show them.
- The [lease contract wizard](leases.md#contract) preselects the current house rules as attachment. Existing leases do not change with a new version.
- Only the newest version can be deleted; then the previous one is current again.
- An uploaded PDF of the category **House rules** can still be used; it is offered as attachment as well.
- Users who may change master data and write letters may create them (**administrators**, **property managers**, **clerks**). Administrators change the template **House rules** under [Templates](templates.md#documents).

**Sample – not legal advice.** The note stands in the wizard, not in the PDF: once you have revised the text, the house rules are yours. The sample text follows common practice: no general bans on visitors or pets, quiet hours as a recommendation with a reference to the local rules, duties such as cleaning or winter service only if the lease provides them. House rules bind tenants only as part of the lease or within the right of the landlord to set rules for living together. For Austria and Switzerland the wizard notes that the text is not legally checked.

<!-- decisions 248, 463; requirements 079, 173 -->

## Importing properties {#import}

Properties, buildings and units can be taken over from a CSV or Excel file, for example from another program or a spreadsheet. Administrators and property managers import.

1. Click **Import** on the property list.
2. If you start from scratch, download **Template (Excel)** or **Template (CSV)**: all columns with example rows; the Excel template explains every column on the sheet "Help".
3. Choose your file. It has **one row per unit** with its property and building.
4. Check the assignment of the columns; German and English column titles of the template and many usual titles ("Objekt", "PLZ", "Wohnung", "Wohnfläche" …) are recognised. **Property**, **Unit** and **Type** are required.
5. **Check** lists every row: **Will be created**, **Exists – skipped** or **Invalid** with the reason, and above it how many properties, buildings and units are new. **Invalid rows (CSV)** downloads them with the reason, to correct and import again.
6. **Import** creates everything in one go – or nothing, if an error occurs.

![The check of an import](properties-import.png)

| Column                                                                                           | Required                                             | Values                                                                                  |
| ------------------------------------------------------------------------------------------------ | ---------------------------------------------------- | --------------------------------------------------------------------------------------- |
| Property, Street, House number, Postal code, City                                                | property name always; the address for new properties | as in the form                                                                          |
| Country                                                                                          | no                                                   | DE (default), AT, CH or the name of the country                                         |
| Building                                                                                         | no                                                   | empty: the first building, named like the property                                      |
| Year of construction, Listed building, Residential area, Commercial area, Floors of the building | no                                                   | as in the building form                                                                 |
| Unit, Type                                                                                       | yes                                                  | Type: apartment, commercial, parking space, garage, cellar, other (German or English)   |
| Floor, Area, Heated area, Rooms, Bathrooms, Balconies, …                                         | area for apartments and commercial units             | numbers with comma or point; rooms in half steps; yes/no as "ja", "nein", "x", "1", "0" |

- **Existing records are never changed:** a property with the same name or the same street, house number and postal code is taken as existing, as is a building with the same name in it and a unit with the same name in its building. New buildings and units are added to an existing property; units of an archived property are refused.
- Rows of the same property must have the same address; a differing row is invalid.
- At most 5,000 rows and 10 MB; CSV in UTF-8 or Windows-1252 with ";" or ",". The file is not stored.
- Leases, owners, meters and bank accounts are taken over by **Import a whole property** with a workbook (see [Importing data](importing-data.md#workbook)); record WEG shares afterwards. <!-- requirement 156 -->

<!-- requirement 096, decisions 271, 282-284 -->

## Archiving and deleting {#archive}

- **Archive** a property you no longer manage. It disappears from the list (filter **Show archived**) and becomes read-only, including its buildings, units and owners. **Restore** makes it editable again.
- **Delete** is only possible as long as the property has no units and no documents; the buildings are deleted with it. A property with units can only be archived.
- A building can only be deleted if it has no units and is not the last building of the property.

<!-- requirement 001, requirement 002, requirement 005 -->

## Good to know {#good-to-know}

- Addresses in Germany need a five-digit postal code; for other countries choose the country, then any postal code is accepted.
- The country of the property decides its [jurisdiction](jurisdictions.md): for properties outside Germany the German automatics are switched off and the field **Capping limit** is not shown.
- If a colleague changed the property while you were editing it, saving shows "Someone else changed this record in the meantime" – reload and apply your change again.
- Archived properties keep all their data, for example for later questions about old utility statements.

<!-- decision 14, ADR-013 -->

## Related chapters {#related}

- [Tours of the pages](getting-started.md#page-tours) – in the help under **Tours of the pages**: this page in a few steps
- [Communication: notes and timeline](communication.md)
- [Units and components](units.md)
- [Owners](ownership.md)
- [Loans](loans.md)
- [Inspection plan](inspection-plan.md)
- [Documents](documents.md)
