# Importing data

You take over data from another program or from Excel in three ways: a **whole property** with owners, tenants, leases, meters and accounts from one workbook, only **properties and units** from a table, or **contacts**. This chapter describes the workbook column by column.

## Who may do this? {#permissions}

**Administrators**, **property managers** and **clerks**. Rows of the sheet **Bank accounts** are imported only for users who may also manage the bank accounts of the organization (administrators, accounting); for others the check names them as not imported.

<!-- requirement 156 -->

## Importing a whole property {#workbook}

1. Open **Properties** and click **Import a whole property**.
2. **Download the empty workbook** loads an Excel file with one sheet per area, one example row each and the sheet **Instructions**.
3. Enter your data; you can overwrite or delete the example rows.
4. Upload the file. The **check** shows what will be created, the existing contacts it will use with sheet and row – for example "Owners, row 3: Beispiel, Anna" under **Existing contacts used** – and lists rows with problems with sheet, row and column.
5. **Import** creates everything; rows with problems are left out. Fix them and upload the same file again – existing properties, units and contacts are recognised.

![The check of a workbook](importing-data-workbook.png)

The sheets are read in this order: **Units**, **Owners**, **Tenants**, **Leases**, **Meters**, **Bank accounts**. The later sheets refer to the names of the sheet **Units**. Every row is checked with the same rules as the matching form. Leases are created as residential leases with standard rent and activated at once. You can also simply drag a file onto the application.

<!-- decisions 410, 411 -->

## The sheets and columns {#columns}

Column titles may be English or German; case and spaces do not matter. Dates like 2026-01-01 or 01.01.2026, amounts like 1234.56 or 1.234,56. * = one of the two columns is required.

### Units {#sheet-units}

The first sheet has the columns of the [property import](properties.md#import): one row per unit with property and building.

### Owners {#sheet-owners}

| Column                                  | Required | Values and notes                       |
| --------------------------------------- | -------- | -------------------------------------- |
| Property                                | yes      | name as in the sheet Units             |
| Unit                                    | no       | empty: ownership of the whole property |
| Salutation                              | no       | Mr, Ms, Diverse                        |
| First name                              | no       |                                        |
| Last name                               | *        | last name or company                   |
| Company                                 | *        |                                        |
| Email                                   | no       | recognises existing contacts           |
| Phone                                   | no       |                                        |
| Street, House number, Postal code, City | no       | postal address of the owner            |
| Share                                   | no       | e.g. 1/2; empty: 1/1                   |
| Owner since                             | no       | date                                   |

### Tenants {#sheet-tenants}

| Column     | Required | Values and notes             |
| ---------- | -------- | ---------------------------- |
| Salutation | no       | Mr, Ms, Diverse              |
| First name | no       |                              |
| Last name  | *        | last name or company         |
| Company    | *        |                              |
| Email      | no       | recognises existing contacts |
| Phone      | no       |                              |

### Leases {#sheet-leases}

| Column                 | Required | Values and notes                                                  |
| ---------------------- | -------- | ----------------------------------------------------------------- |
| Property               | yes      |                                                                   |
| Units                  | yes      | names, comma separated                                            |
| Tenants                | yes      | email or "last name, first name", several separated by semicolons |
| Start                  | yes      | date                                                              |
| End                    | no       | date; empty: open-ended                                           |
| Base rent              | yes      | euros per month                                                   |
| Utility prepayment     | no       | euros per month                                                   |
| Heating prepayment     | no       | euros per month                                                   |
| Deposit                | no       | amount (cash deposit)                                             |
| Notice period (months) | no       | empty: 3                                                          |
| Persons                | no       | for the utility statement                                         |

### Meters {#sheet-meters}

| Column       | Required | Values and notes                                                             |
| ------------ | -------- | ---------------------------------------------------------------------------- |
| Property     | yes      |                                                                              |
| Unit         | no       | empty: a meter of the building                                               |
| Meter number | yes      |                                                                              |
| Type         | yes      | Water, Cold water, Hot water, Electricity, Gas, Heating, Heat cost allocator |
| Last reading | no       | number                                                                       |
| Reading date | no       | date; empty: today                                                           |

### Bank accounts {#sheet-bank-accounts}

| Column   | Required | Values and notes                               |
| -------- | -------- | ---------------------------------------------- |
| Property | yes      |                                                |
| Name     | no       | empty: the IBAN                                |
| IBAN     | yes      | a known account then also serves this property |
| BIC      | no       |                                                |

## Good to know {#good-to-know}

- At most 5,000 rows and 500 columns per sheet and 10 MB per file.
- An existing contact is recognised by its email address or name and not created twice. The check names every contact found this way, so a wrong match is seen before the import; a contact the same workbook creates in an earlier row is not listed. <!-- requirement 222, decision 640 -->
- Open items, bookings and WEG data are not imported; enter balances at the cut-off date afterwards.
- The file is not stored and not logged.

## Related chapters {#related}

- [Properties](properties.md#import)
- [Contacts](contacts.md#import)
- [Leases](leases.md)
- [Meters](meters.md)
