# Consumption information

Where remotely readable meters are installed, tenants must receive their consumption every month. OpenTenancy fetches the monthly consumption from the metering companies – through their web service or as a file – and sends every tenant the monthly information in the portal, by email or as a letter.

## Who may do it {#permissions}

**Administrators** add, change and delete the access to a metering company (it contains passwords). **Administrators** and **property managers** test the connection, fetch, import files, assign the units and create the information; the letters to print need the right to write letters. Everybody sees the consumption on the unit page. Tenants see only their own consumption in the portal.

<!-- decision 522 -->

## Metering services {#metering-services}

**Settings** › **Organization** › **Metering services** lists the metering companies with their billing units, the last fetch and problems.

![Metering services](consumption-information-services.png)

1. Click **Add metering service** and enter the **Name**.
2. Choose how the **Data come as**:
   - **Web service with user and password** or **Web service with OAuth 2.0 client**: enter the **Address of the web service** and the access data from your contract with the metering company.
   - **Files (CSV or Excel)**: the metering company sends files that you import.
3. **Save**. **Test connection** signs in and counts the billing units.

<!-- requirement 183, decision 522 -->

## Fetching from the web service {#web-service}

Many metering companies offer the web service "consumption-data" agreed in their association (bved/ARGE HeiWaKo). OpenTenancy fetches every night: the billing units, then every new or updated month of the last two years. **Fetch now** does it at once. If fetching fails three nights in a row, the administrators get a notification; the card shows the problem, e.g. **Sign-in refused**.

## Importing a file {#file-import}

1. Click **Import file** on the card of the metering company and **Choose file** (CSV or Excel, one row per residential unit, month and service).
2. Name the columns: **Billing unit**, **Residential unit**, **Month**, **Service**, **Consumption**, **Unit of measure** and optionally **Average user**. They are saved for the next file of this company.
3. **Import**. Rows that cannot be read are listed with their number; all others are stored.

Months may be written as 2026-11, 11/2026 or 30.11.2026; services as Heizung/Heating, Warmwasser/Hot water, Kaltwasser/Cold water; units as kWh, m³ or Einheiten (heat cost allocator units).

<!-- decision 522 -->

## Assigning billing and residential units {#mapping}

The metering company counts in **billing units** (usually a property) and **residential units** (usually a unit). Below the cards, choose the **Property** of every billing unit and the **Unit** of every residential unit. OpenTenancy proposes them when the data carry our numbers: the name of the property and the name of the unit (e.g. "WE 01"). Remarks of the company, e.g. **No radio equipment**, are shown next to the units.

<!-- decision 523 -->

## The monthly information {#information}

Every night, after fetching, OpenTenancy creates the information of the previous month for every unit whose data arrived, for the tenant whose lease runs on the last day of that month:

- consumption per service in kWh (water in m³), compared with the **previous month**, the **same month last year** and the **average user** of the metering company,
- a note for estimated or faulty values, and for heat cost allocator units not converted to kWh,
- the legal background and that the management answers questions.

Who gets it how:

- tenants with portal access: in the portal under **Consumption** – the PDF is shared with the lease, and they get a notification,
- other tenants with an email address: by email with the PDF,
- everybody else: **Letters to print** under **Consumption information** downloads all letters of the month as one PDF. If new letters are created at night, you get a [notification](notifications.md#occasions). <!-- requirement 211, decision 599 -->

**Create information now** creates the information of the chosen month at once, e.g. after an import. A unit gets every month only once.

<!-- decisions 524–525 -->

## Consumption on the unit and property {#staff}

The tab **Meters** of a unit shows **Consumption from the metering company**: a chart per service with the average user, the remarks of the newest month and the last information sent. On the property, **Consumption data of the units** lists every unit with its newest month – units not assigned or without data stand out.

![Consumption of a unit](consumption-information-unit.png)

## Good to know {#good-to-know}

- Passwords and client secrets are stored encrypted and never shown again; leave the field empty to keep them. If you change the address of the web service or the token address, enter the password or client secret again: a stored secret is never sent to an address it was not entered for. <!-- open-source audit, finding 5.4 -->
- The information is about the previous month; data that arrive up to two months late are sent the night they arrive.
- If the lease changes within the month, the tenant of the last day of the month gets the information.
- Units without remotely readable meters get no information.
- The annual heating cost statement stays as before; the monthly values are for information only.
- Meter readings for the heating cost statement from the web service and the annual data exchange (bved Standard 3.10) are not part of this.
- On an installation of the self-hosting package the address of the web service must not point into the network of the installation itself; OpenTenancy refuses it with a message. <!-- requirement 188, decision 548 -->

<!-- requirement 183, decision 526 -->

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

Since 2022 the Heating Costs Ordinance requires the landlord to inform users monthly about their consumption where remotely readable meters are installed (§ 6a HeizkostenV): the consumption of the previous month, compared with the previous month, the same month of the previous year and an average user. The information may be given in the portal or by email. If it is missing, tenants may reduce the heating costs by 3 % (§ 12 HeizkostenV). Not legal advice.

<!-- requirement 183 -->

## Related chapters {#related}

- [Meters and readings](meters.md)
- [Heating costs](heating-costs.md)
- [Portal access for tenants and owners](portals-staff.md)
