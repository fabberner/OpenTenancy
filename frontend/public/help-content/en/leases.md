# Leases

A lease records who rents which units from when, at which rent, with which deposit and how many persons live there. Charges, payments, dunning, rent increases and the utility statement all build on it.

## Who may do it {#permissions}

- **Administrators**, **property managers** and **clerks** create and change leases, tenants, rent, deposit and handover protocols.
- Declaring a rent increase and recording the tenant's consent is an approval: **administrators** and **property managers** only.
- **Accountants** and **read-only** users see the leases. Leases of an archived property cannot be changed.

<!-- decisions 19, 71; requirement 022 -->

## The lease list {#list}

**Leases** in the menu lists all leases with tenants, property, units, period, status and current rent. The tab **Re-letting** next to it holds the listings of vacant units.

![Lease list](leases-list.png)

- Search by tenant, property, unit or payment reference; filter by **Status** (several at once, for example "Active" and "Future") and **Property**; sort by tenant, property or period.
- **Rent adjustments** at the top leads to the overview of possible rent increases (see [Rent adjustments](rent-adjustments.md)).

**Export** saves the list with its search, filters and sorting as Excel or CSV; see [Exporting](reports.md#export).

## Creating a lease {#create}

A new lease is created in four steps; **Next** checks the entries of the step, **Back** keeps everything entered.

1. **Property and units:** click **New lease** and choose the **Property** and one or more **Units** of it – for example the apartment and a parking space.

   ![Step 1: property and units](leases-form-units.png)

2. **Period and terms:** **Start** and – for a fixed-term lease – **End**, **Use** (residential or commercial), **Rent type** (standard rent, index rent or stepped rent), **Notice period (months)**, the rent due date and, if known, contract date, key handover and move-in. For an index rent also the index base (month and value).

   ![Step 2: period and terms](leases-form-terms.png)

3. **Tenants, rent and deposit:** the **Tenants**, the rent as **Lines** (base rent, utility prepayment, heating prepayment, parking and so on), the **Deposit** and the number of **Persons**. For a stepped rent, **Rent steps** follows the lines: with **Add step** enter each step with **From** and **New base rent** (see [Stepped rent](rent-adjustments.md#stepped)).

   ![Step 3: tenants, rent and deposit](leases-form-tenants.png)

4. **Check:** the summary shows property, units, period, tenants, rent, rent steps and deposit. Tick **Activate now** to start the lease immediately, otherwise it is saved as a draft. Click **Create lease**.

   ![Step 4: check](leases-form-check.png)

If the application refuses an entry – for example because the unit is already let in the period – the assistant goes back to the step with the field.

<!-- requirement 138, decision 371 -->

![Rent steps of a stepped rent](leases-form-steps.png)

A draft can be completed later and is activated with **Activate** on the lease page. Only activated leases get charges, a payment reference and count for vacancy.

## Status {#status}

| Status     | Meaning                          |
| ---------- | -------------------------------- |
| **Draft**  | not activated yet; no charges    |
| **Future** | activated, starts after today    |
| **Active** | running today                    |
| **Ending** | an end date in the future is set |
| **Ended**  | the end date has passed          |

## The lease page {#detail}

![Lease page](leases-detail.png)

Above the tabs you always see the tenants, the status, the actions and warnings (for example a deposit above the limit). The page is grouped in areas, each with its tabs:

- **Overview** – **Overview** (period, dates of move-in and move-out, payment reference, deposit and number of persons) and **Tenants and guarantors**.
- **Finances** – **Rent** (rent with its history and rent increases) and **Account** (charges, payments, balance – not for drafts; see [Income and expenses](charges.md#direction)).
- **Operation** – **Meters and handovers**, **Tasks**, **Processes** (checklists such as "Termination and move-out", see [Processes](processes.md)).
- **File** – **Documents** and **Communication**.

The names of the units open their own page with all leases and vacancy periods of the unit, see [The unit page](units.md#unit-page).

Administrators and property managers open the history with **History** below the title.

The open tab is part of the address: reloading keeps it, and links from other pages – for example from dunning – open the **Account** directly.

**More actions** › **Plan appointment** opens a new appointment for the lease with the address of the property and the current tenants, see [Creating an appointment](calendar.md#create).

<!-- decision 132; requirement 216 -->

## Tenants and guarantors {#parties}

- **Add** in the section **Tenants and guarantors** adds a tenant or guarantor from your contacts, optionally with a period (**From**, **Until**).
- When one of several tenants moves out, set **Until** instead of removing the person; the lease history stays complete.
- An activated lease needs at least one tenant. If no tenant is valid today, the page warns: "The lease is running, but no tenant is valid today".

## Rent and rent changes {#rent}

The rent consists of lines (base rent, prepayments, flat rate, parking, furniture or subletting surcharge, other). The total and the **Base rent per m²** are shown for information.

- **Change rent** records a new rent from a date, with a reason: an agreement, a modernization or a prepayment adjustment. The previous rent ends the day before.
- Rent steps of a stepped rent are entered with the lease – when creating it or with **Edit** – and appear here with the reason **Rent step**. Steps that already took effect are changed with **Change rent**. <!-- requirement 222, decision 642 -->
- Index and comparative rent increases are prepared on the lease page under **Rent increases** (see [Rent adjustments](rent-adjustments.md)).
- Changes for months already charged become corrections in the [account](charges.md#corrections).

**Prepayment or flat rate?** With a utility _prepayment_ the tenant gets a utility statement every year; with a _flat rate_ the utility costs are settled, there is no statement.

<!-- decisions 24, 25, 43 -->

## Due date of the rent {#rent-due}

By law the rent is due in advance, at the latest on the third working day of the month (§ 556b BGB); for properties outside Germany on the first of the month. If the lease agrees another date, choose it under **Rent due date** in the lease form:

| Choice                            | Example for December 2026 |
| --------------------------------- | ------------------------- |
| **Default (statutory)**           | 3 December (Germany)      |
| **On working day … of the month** | working day 1: 1 December |
| **On day … of the month** (1–28)  | day 15: 15 December       |
| **On the last day of the month**  | 31 December               |

Working days are Monday to Friday; in Germany without the nationwide public holidays. The lease page shows the due date under **Rent due date**.

A new due date applies to the months not yet charged and to a charge of the current month that is not yet due and not paid. Months already due keep their date, so dunning and the account history stay as they were.

<!-- decision 220, requirement 066 -->

## Deposit {#deposit}

The section **Deposit** stores the type (cash deposit, savings account, bank guarantee, surety), the amount, the bank or insurer, the IBAN of the deposit account and when it was received (**Received on**) and returned.

- The agreed deposit becomes a charge of type deposit in the account, due on the start of the lease. A cash deposit or savings account can be paid in **Instalments** (1–3): the first is due on the start of the lease, the others with the second and third monthly rent; the last instalment takes the cents left over. For residential leases in Germany the tenant may pay in three instalments (§ 551 (2) BGB).
- Changing the amount or the number of instalments later changes only instalments that are not paid in full: a paid instalment keeps its amount, a partly paid one keeps at least what was paid, and the rest is split over the other instalments. Example: 3 × €680.00, February paid, March open; changed to 2 instalments in March: February stays €680.00, March becomes €1,360.00, there is no April instalment.
- If the deposit is lowered below what the tenant has already paid, the last paid instalment is lowered and the difference becomes credit on the tenant account, which pays the next charges. To refund it, use the [deposit settlement](leases.md#deposit-settlement) or a payment by hand.
- Bank guarantees and sureties are documents: they get no charge and are received by date only.
- Below the deposit data you see **Received**, the **Interest** and the **Balance**. With **Record interest** you enter the interest credited to the deposit account, for example once a year from the bank statement.
- The deposit is no income; it does not appear in the [tax overview](tax-overview.md).
- **Accounting** › **Income** › **Deposits** lists all deposits with lease, type, agreed and received amount, interest, balance and status, with sums per property, filters and export. The balance there is what you still hold: nothing once a deposit is repaid or kept, the retention while a settlement keeps one.

![Deposit overview](leases-deposits.png)

<!-- decisions 241, 608; requirements 072, 214 -->

## Deposit settlement {#deposit-settlement}

After the end of the lease, or once the move-out is recorded, **Settle deposit** opens the settlement in five steps:

1. **Balance:** the deposit received plus interest.
2. **Open items:** the open items of the tenant account are suggested as deductions; uncheck the ones not to offset or lower the amount.
3. **Other deductions:** for example a damage, with reason and amount.
4. **Retention:** an amount kept for a utility statement that is still pending, with a reason.
5. **Result:** the payout = balance − deductions − retention, and the account of the payout.

**Save draft** keeps the settlement to continue later. **Finalize** (accountants, property managers and administrators) offsets the deductions from the deposit – the open items are then paid and dunning stops for them; other deductions become charges first – and writes the letter **Deposit settlement** to all tenants. The payout is transferred by you; the application records it on the deposit.

**Example:** 2,040.00 € deposit plus 3.12 € interest = 2,043.12 €; open rent 450.00 € and a damage of 280.00 € are offset, 300.00 € are kept for the pending utility statement: payout 1,013.12 €.

![Deposit settlement, result](leases-deposit-settlement.png)

When the utility statement is final, **Release retention** offsets its back payment and pays out the rest – in the example a back payment of 186.40 € leaves 113.60 € to pay out – and writes a second letter. This happens only once.

- Deductions above the balance: the payout is 0 €, the rest stays open on the tenant account and the dunning applies.
- For a bank guarantee or surety, the settlement records when the document was returned or the claim made against the guarantor.
- The letter mentions § 551 BGB only for properties in Germany.

<!-- decision 241, requirement 072 -->

- For residential leases a deposit above three monthly base rents shows the warning "The deposit exceeds three monthly base rents (§ 551 BGB)". It is saved nevertheless, because the application cannot know every special agreement.

## WBS check for subsidized apartments {#wbs-check}

A subsidized apartment may only be let to a household with a housing entitlement certificate (WBS). For leases of subsidized apartments the application compares the WBS of the tenants – documents of the category "Housing entitlement certificate (WBS)" with their details, see [Validity and reminders](documents.md#validity) – with the lease and shows a warning above the tabs when

- no tenant has a WBS,
- no WBS is valid on the contract date (without contract date: on the start of the lease),
- the WBS is for fewer persons than the number of persons of the lease, or
- the apartment has more rooms or more area than the WBS allows.

One fitting WBS of any tenant is enough. The check only warns – you can still save and activate the lease. A warning icon in the lease list marks running leases with warnings, and the application creates the task "Check the WBS of lease …", due on the contract date. Leases that start after the end of the binding are not checked.

![Warning of the WBS check](leases-wbs-check.png)

<!-- requirement 048, decisions 140, 141 -->

## Exemption of the housing office {#exemption}

When the housing office allowed the letting without a fitting WBS, click **Record exemption** next to the warning and enter the date, the reason and – if you uploaded it to the lease – the decision letter. The warnings and the task disappear; the lease shows the exemption instead. **Delete** brings the warnings back.

<!-- decision 142 -->

<!-- decisions 21, 22 -->

## Number of persons {#persons}

Under **Persons** you record how many people live in the apartment, from a date. The utility statement uses it for costs allocated by persons; changes during the year are counted by days.

<!-- decision 36, decision 39 -->

## Co-residents {#occupants}

The section **Co-residents and permissions** in the tab with the tenants lists the persons who live in the dwelling without being a party of the lease – the spouse, a partner, children or others. Tenants report them in the portal as a request; you can also record them with **Add co-resident** (first name, last name, relationship, date of moving in). No date of birth is recorded.

- Moving in adds one person from that day to the number of persons, which is used for the allocation key "persons" of the utility statement; moving out removes one person from the day after.
- Partners, other relatives and other persons need the landlord's permission (§ 540 BGB). When such a person is recorded, the application writes the letter "Permission to take in a person", archives it with the lease and shares it with the tenants.

![Co-residents and permissions](leases-occupants.png)

Example: two tenants; a partner moves in on 01/07/2027. From then on the lease has three persons, so in the statement for 2027 it counts 2 × 181 + 3 × 184 = 914 person-days instead of 730.

When a tenant reports a co-resident in the portal, the review of the request shows the co-residents now, "2 persons since 01/01/2025" and "From 01/07/2027: 3 persons". For a move-out the change starts the day after; if the lease ends before that day, the review says "No change – the lease ends before".

<!-- requirement 061, decisions 174, 175; requirement 220 -->

## Sublease permissions {#sublease}

Tenants ask for permission to sublet in the portal (scope, subtenants, period, reason). Only administrators and property managers decide, because the permission is a declaration of the landlord.

1. While the request is open, its page shows the rent of the lease (current rent, total), the area, the number of persons and the earlier sublease permissions. A granted permission whose period overlaps the requested one gets a hint, for example "Overlaps the permission for Ana Lima from 01/03/2027 to 31/08/2027."
2. **Approve** writes the letter "Permission to sublet" with the **Conditions of the permission** you enter. A **Surcharge note** – for example "Subletting surcharge of 50.00 € a month from 01/09/2027 (§ 553 (2) BGB)" – is printed in the letter as its own paragraph after the conditions and listed with the permission. **Reject** writes the letter "Refusal to sublet" with your reason.
3. Both letters are archived with the lease, shared with the tenants and listed under **Permissions**. A task reminds you before a limited permission ends.
4. A surcharge is not booked automatically. On the approved request, **Add subletting surcharge** opens the rent change of the lease with the current rent, a **Subletting surcharge** row without amount and the start of the sublease; enter the amount and save. Nothing is stored before you save.

![Reviewing a sublease](requests-sublease.png)

<!-- decision 176; requirement 220, decisions 630, 631 -->

## Landlord confirmation {#landlord-confirmation}

Within two weeks after moving in, the landlord confirms the move to the registration office (Wohnungsgeberbestätigung, § 19 BMG). **Landlord confirmation** in the section **Co-residents and permissions** – or the approval of a tenant's request – creates it with:

- the landlord: the owners of the dwelling with their address, "represented by" your organization;
- move-in or move-out with its date and the address of the dwelling;
- the names of the persons you choose among the tenants and recorded co-residents.

The confirmation is archived with the lease as **Confirmation** and shared with the tenants; an English confirmation also gets the German version for the office. Without a recorded owner it cannot be created. A task reminds you 14 days after a move-in date if no confirmation exists.

When a tenant asks for the confirmation of a move-in in the portal, the review shows the deadline with the days left: for a move-in on 10/07/2027 "Due at the registration office by 24/07/2027 … – 5 days left" on 19/07/2027, "– 2 days overdue" (highlighted) on 26/07/2027. A move-out shows no deadline: a deregistration is only needed when the tenant moves abroad without a new dwelling in Germany (§ 17 (2) BMG).

<!-- requirement 220, decision 632 -->

<!-- decisions 177, 178 -->

## Creating the lease contract {#contract}

The application creates the contract as PDF from the data of the lease – also for drafts and future leases. The template follows the property's [jurisdiction](jurisdictions.md): Germany has a complete sample contract, Austria and Switzerland a framework without legally checked text.

1. Open the lease and the tab **Documents**. In the section **Lease contract** click **Create lease contract**.
2. **Check data:** landlords (the owners, represented by your management), tenants and rented units. If something is missing – for example an owner or the area of a flat – the wizard names it; add it where it belongs.
3. **Clauses:** choose the optional clauses. Fixed term, index and stepped rent follow from the lease; with an end date choose the **Reason for the fixed term**. **Cosmetic repairs by the tenant** are only possible if the flat is handed over renovated.
4. **Condition and keys:** the condition at handover, a description, the fittings (suggested from the unit's components) and the keys.
5. **Attachments:** house rules (document category **House rules**; the current [house rules of the property](properties.md#house-rules) are preselected), energy certificate and handover protocol if stored as PDF; if wanted an **English translation**.
6. **Preview** shows the PDF, **Create** stores it as document of the lease.

After signing click **Signed on …** at the contract: the date becomes the lease's contract date if it has none. Upload the signed scan as document. From then on, change the contract only with **Write addendum**.

![Creating the lease contract](leases-contract-wizard.png)

![Lease contract on the lease](leases-contract-section.png)

- Amounts, rent per square metre, deposit instalments and the limit of small repairs (8 % of the annual base rent) are computed by the application; the template only shows them.
- Until it is signed, every new run creates a new version; the older one stays as document.
- Only users who may write letters and see personal data create contracts (administrators, property managers, clerks). The application does not create commercial lease contracts.
- The shipped German contract is a sample written from the statutory rules and avoids clauses courts regularly strike down. It is not legal advice – have it checked before first use and adapt it in **Settings** › **Templates** › **Document templates**.

<!-- requirement 065, decisions 208-218 -->

## Ending a lease {#end}

When a lease is terminated, record the notice from the letter (see [Recording a termination from the letter](leases.md#termination)) or open **Edit** and enter the **End**; after moving out also **Move-out** and **Key return** (the move-out protocol fills them in for you). The status changes to **Ending** and, after the end date, to **Ended**. The application creates a task one month before the end.

When keys of the [key register](keys.md#issue) are still issued to a lease that ends or has ended, the page warns "Keys still issued to this lease, which ends on …: 3" with a link to the keys in the tab **Meters**. The warning disappears once the keys are taken back – in the register or with the move-out protocol.

<!-- decision 51; requirement 216 -->

## Recording a termination from the letter {#termination}

A tenant's notice of termination usually arrives as a letter, scan or email. **Record termination** in the menu **More actions** of the document (or in the Paperless-ngx inbox) records it in one step:

![Recording a termination](leases-termination.png)

1. **Lease:** preselected when the document belongs to a lease, or when its contact rents exactly one running lease; otherwise search it.
2. **Received on:** the day the letter came in – the upload day, or the day it was added to Paperless-ngx. Change it if the letter came earlier.
3. **End of the lease:** OpenTenancy suggests the end and explains it, for example "Received by the 3rd working day of the month (3 Dec): the period of 3 months counts from this month – end 28 Feb 2027". Check it; you can change it.
4. **Record termination** enters the end date (the status becomes **Ending**), starts the process **Termination and move-out** with its first step "Check the termination …" done, and stores the letter with the lease (a letter stored elsewhere is copied).

How the end is suggested:

- **Residential:** three months; a notice received by the third working day of a month counts for that month, the lease ends at the end of the second following month. Working days are Monday to Saturday without Sundays and nationwide holidays; if the third working day is a Saturday, the deadline is the following Monday. A shorter period agreed in the lease applies, a longer one does not.
- **Commercial:** the period agreed in the lease with the same deadline; without one there is no suggestion.
- **No suggestion** for a lease with a fixed term or a waiver of ordinary termination – the window says so.
- **Several tenants:** a notice must be given by all of them – the window reminds you.
- **An end date set before** is replaced only after ticking **Replace**. A process "Termination and move-out" that runs already is not started again.

Only notices by the tenant are recorded here; for a notice by the landlord write a letter.

<!-- requirement 171, decisions 455–458 -->

## Payment reference {#reference}

When a lease is activated it gets a **Payment reference** such as M-000123. Ask your tenants to use it in their transfers: incoming payments with this reference are assigned to the lease automatically.

<!-- requirement 006, decision 29 -->

## Good to know {#good-to-know}

- A unit can have only one activated lease on any day. An overlapping lease is rejected with a message naming the other lease; drafts are not checked.
- A draft can be deleted at any time. An activated lease can no longer be deleted once it has charges or documents – end it instead.
- Changing the start date moves the initial rent and the first number of persons with it.

<!-- requirement 006 -->

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

- § 551 BGB: the deposit of a residential lease may be at most three monthly base rents and may be paid in three instalments.
- § 556b BGB: the rent is due at the latest on the third working day of the month.
- § 573c BGB: the statutory notice period for tenants of residential leases is three months; a notice received by the third working day of a month counts for that month. A longer period to the disadvantage of the tenant is void (§ 573c (4) BGB). Saturday counts as working day for this deadline (BGH, 27 April 2005, VIII ZR 206/04); a deadline on a Saturday ends on the next working day (§ 193 BGB).
- § 568 BGB: a notice must be in writing and, with several tenants, be given by all of them.
- § 580a BGB: notice periods of commercial leases, as far as the lease does not agree others.
- § 553 (2) BGB: if the landlord can only be expected to allow a sublease with a reasonable rent increase, the permission may depend on the tenant agreeing to it.
- Subsidized housing: § 27 WoFG (for older subsidies § 4 WoBindG) and the housing laws of the federal states – a subsidized apartment may only be let to a household with a valid housing entitlement certificate; the housing office can grant an exemption (§ 30 WoFG, § 7 WoBindG).

This help is not legal advice.

## Related chapters {#related}

- [Tours of the pages](getting-started.md#page-tours) – in the help under **Tours of the pages**: this page in a few steps
- [Communication: notes and timeline](communication.md)
- [Account and charges](charges.md)
- [Rent adjustments](rent-adjustments.md)
- [Handover protocols](handover-protocols.md)
- [Units – Leases and vacancy](units.md#unit-leases)
