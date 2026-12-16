# Bills

Bills of suppliers and contractors are the basis of the utility statement and of owner statements. You record them once with cost type and service period; the application distributes them to the right billing periods.

## Who may do it {#permissions}

**Administrators**, **property managers** and **accountants** record, change and void bills; everybody else sees them.

<!-- decision 71, requirement 022 -->

## The bill list {#list}

**Accounting** › **Expenses** › **Bills** lists the bills with invoice date, vendor, property, cost type, service period, gross and apportionable amount and payment. Filter by property, cost type, year and status – the list starts with the status "Recorded", so cancelled bills appear only when you remove or change that filter; search by vendor, invoice number or description; sort by invoice date, vendor or gross amount.

![Bills](bills-list.png)

**Export** saves the list with its search, filters and sorting as Excel or CSV; see [Exporting](reports.md#export).

## Recording a bill {#create}

1. Click **Record bill**.
2. Choose the **Property** and – if the bill concerns only one building or unit – the **Building or unit**.
3. Choose the **Vendor** (a contact) and the **Cost type** – the list is grouped by [expense group](cost-types.md#expense-groups); enter **Invoice number**, **Invoice date** and the **Service period**.
4. Enter the **Gross amount** and the **Apportionable** part. For apportionable cost types it is preset with the gross amount, otherwise with 0. For repairs, management and other costs of the landlord it stays 0 and cannot be changed.
5. Enter the **Labour cost** for household-related services if the invoice states it.
6. **Attach document** adds the PDF of the invoice. **Save**.

![Record bill](bills-form.png)

For fuel bills (gas, oil, pellets) also enter the energy, fuel quantity, CO₂ emissions and CO₂ costs stated on the bill; the heating cost calculation needs them. A contractor invoice can be linked to its **Ticket**.

## From Paperless-ngx {#paperless}

With a Paperless-ngx connection, invoices in the document inbox are recorded with **Record as bill**: invoice number, amount, date and vendor come from Paperless-ngx, property and cost type from the vendor's last bill. See [Record invoices as bills](paperless.md#bills). Such a bill offers **Open in Paperless** in its window and in the menu of its row while the connection exists.

<!-- requirement 165 -->

## From a stored document {#from-document}

An invoice stored in OpenTenancy already – uploaded, received by email or filed from Paperless-ngx – becomes a bill with **Record as bill** in the menu of the document. The document becomes the bill's document without a copy; the values are entered by you. See [Tickets and bills from documents](documents.md#actions).

## From a dropped invoice {#drop}

Drag the PDF or e-invoice from the Explorer or Finder onto the application and choose **Record as bill** in the window that opens (for one file and a property). The window for a new bill opens with the file as receipt; enter or check the values and **Save**. Phones have no dragging; there you record the bill with **Record bill** and attach the file. See [Dragging files in](documents.md#drop).

<!-- requirement 157, decision 412 -->

## E-invoices {#e-invoices}

XRechnung and ZUGFeRD invoices are read instead of typed:

1. Click **Read e-invoice** in **Accounting** › **Expenses** › **Bills** and choose the XML file or the PDF with the embedded invoice.
2. The window **Record bill** opens with the invoice above the fields: seller, invoice number, totals, place of service, payment terms and – folded – the invoice lines.
3. Filled in from the invoice: **Invoice number**, **Invoice date**, **Service period**, **Gross amount** and the **Labour cost** of lines the seller marks as labour (hours or names such as "Monteurstunde").
4. Suggested: the **Vendor** by its VAT ID, its IBAN or its name; the **Property** by the place of service, the ticket number in the buyer or order reference (e.g. `T-000123`) or the vendor's last bill; **Cost type** and apportionable share from the vendor's [contract](service-contracts.md) at the property or its last bill. Suggestions are marked **Suggested**, read values **From the e-invoice**.
5. Check the values and **Save**. The file is attached to the bill.

![Bill from an e-invoice](bills-e-invoice.png)

If the seller is not among your contacts yet, **New service provider** creates it with name, VAT ID, address and IBAN of the invoice (for users who may change contacts). The VAT ID of a vendor without one is remembered with its first e-invoice, so the next invoice finds it directly.

E-invoices also become bills from an email attachment marked **E-invoice** in the [inbox](email.md#e-invoices), from the [Paperless-ngx inbox](paperless.md#bills) and from a stored document with **Record as bill**.

<!-- requirement 182, decisions 516–518 -->

### Checks {#e-invoice-checks}

The window warns – saving remains possible:

- mandatory content of § 14 UStG is missing (e.g. the seller's VAT ID or tax number, the buyer's name),
- the lines do not add up to the net total, the VAT differs from rate × net amount, or net plus VAT differs from the gross amount,
- the due date has passed,
- a bill of this vendor with this invoice number is recorded already,
- the invoice is not in euros (the amount is not taken over) or is a credit note.

<!-- decision 519 -->

## Service period {#service-period}

A bill is distributed by days of its **Service period**: only the part inside the billing period counts.

Example: building insurance €1,460.00 for 1 July 2026 – 30 June 2027 (365 days). For the statement 2027 count 181 days: 1,460.00 × 181 ÷ 365 = **€724.00**; the rest belongs to 2026.

Without service period the whole bill counts in the period containing its invoice date.

<!-- decision 38 -->

## Paying a bill {#payment}

**Link payment** shows imported outgoing payments with the amount of the bill or the IBAN of the vendor. Link the right one; the bill then shows **Paid on**.

<!-- decision 49 -->

## Voiding a bill {#void}

A wrong bill is not deleted but **voided**: it stays visible and no longer counts in statements. Bills used by a finalized statement cannot be changed any more; void them and record them again only together with a correction of the statement.

## Income and expenses {#direction}

Bills are expenses: the list shows the gross amount with a minus sign, an arrow pointing out and red text, for example "− €350.00". The payments of a bill are expenses too. A voided bill shows its amount without a direction. See [Income and expenses](payments.md#direction).

![Bills with their amounts as expenses](bills-list.png)

<!-- requirement 122, decision 360 -->

## Good to know {#good-to-know}

- If another bill of the same vendor has the same invoice number, the form warns – vendors number differently, so it is only a warning.
- The labour cost for household-related services (§ 35a EStG) is distributed like the costs and shown in the tenant's statement, so tenants can claim it in their tax return.
- WEG: a bill paid from the reserve by resolution is marked **Paid from reserve**.
- A bill shows the **Picture groups** linked to it, for example the pictures of the work it pays for; see [Picture groups](properties.md#picture-groups).
- Maintenance can be spread over 2–5 years for tax with **Spread for tax**; see [Spreading maintenance](tax-overview.md#spread).
- A pure XML e-invoice stays the original document of the bill. OpenTenancy files a readable PDF view beside it and links it as the bill's document; both are in the property's documents with the mark **E-invoice**. A ZUGFeRD PDF is readable itself and stays the only document.
- Labour cost is taken from an e-invoice only when the seller marks the lines clearly; otherwise enter it as before.
- A credit note is not recorded as a new bill: correct the original bill, e.g. reduce its amount.
- Only basic checks are made, not the full XRechnung validation. Sending e-invoices is not part of OpenTenancy.

<!-- decision 5, requirement 012, decisions 519–521 -->

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

Since 1 January 2025 every business in Germany – also landlords who let with VAT and property management companies – must be able to receive electronic invoices (§ 14 UStG as amended by the Growth Opportunities Act). An e-invoice is a structured file in the format of the European standard EN 16931, such as XRechnung or ZUGFeRD from profile EN 16931; a plain PDF is no e-invoice. Until the end of 2026 (for small businesses until the end of 2027) senders may still issue paper or PDF invoices. The e-invoice must be kept in its original form for the retention period, which is why the XML stays the original. Not legal advice.

<!-- requirement 182 -->

## Related chapters {#related}

- [Cost types and allocation](cost-types.md)
- [Utility statements](utility-statements.md)
- [Payments and bank accounts](payments.md#outgoing)
