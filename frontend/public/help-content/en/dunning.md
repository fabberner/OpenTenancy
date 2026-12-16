# Open items and dunning

You see at a glance which tenants are behind with which amounts. The application proposes dunning notices, you check and approve them – nothing is sent without approval.

## Who may do it {#permissions}

- **Administrators**, **property managers** and **accountants** create proposals, approve, discard and cancel notices.
- The dunning **settings** are changed by **administrators** and **accountants**.
- Everybody else sees the open items.

<!-- decision 71, requirement 022 -->

## Open items {#open-items}

Open **Accounting** › **Income** › **Open items and dunning**. The tab **Open items** lists all leases with missing charges: tenants, property, missing amount, oldest due date, its **Age** and the last dunning level. The highest missing amount comes first.

- The chips above the list filter by **Property**, by dunning **Level** ("No notice" or the names of your three levels, for leases whose last notice has that level) and by **Age**: up to 30 days, 31–60 days, 61–90 days or over 90 days after the due date.
- Click the column header **Overdue** or **Age** to sort by the missing amount or by the age, once more for the other direction.
- Below the list, **Total per property** shows for each property the leases in arrears and their missing amount, and in the last row the **Total**. The totals follow the filters, not the page of the list.
- Filters and sorting are kept in the address of the page, so a bookmark or the browser's back button returns to the same list.

![Open items](dunning-open-items.png)

Example: Lindenhof has two leases missing €450.00 and €1,210.50, Gartenstraße one lease missing €95.00. The totals show Lindenhof with 2 leases and €1,660.50, Gartenstraße with 1 lease and €95.00, and a total of €1,755.50. With the filter **Level** set to your first level (for example "Payment reminder") only the leases whose last notice had that level remain, and the totals show only their amounts.

<!-- requirement 214 -->

A charge is **missing** when it is not fully paid after its due date plus the days of the setting **Rent counts as missing after (days)** (default 3; for example due on 3 December, missing from 7 December). The same rule applies to the overview, the reports and the tenant portal, so everyone sees the same amounts. Dunning proposals keep their own grace days (see [Settings](dunning.md#settings)).

**Check termination** marks leases whose arrears reach the thresholds of § 543 (2) no. 3 BGB: rent arrears of two consecutive months above one monthly rent, or over a longer period at least two monthly rents. It is a hint, not a legal assessment.

<!-- decisions 31, 221, 231 -->

**Export** saves the list with its search, filters and sorting as Excel or CSV; see [Exporting](reports.md#export).

## Dunning proposals {#proposals}

Every night – or when you click **Create proposals** – the application creates dunning drafts for leases where

- the overdue amount reaches the **Minimum amount**,
- the oldest overdue charge is due for longer than the **Grace days after the due date**, and
- the deadline of the last notice has expired.

The level rises with every notice up to **Level 3 (final)**. Each lease has at most one draft; a new run updates it.

## Approving notices {#approve}

![Dunning drafts](dunning-drafts.png)

1. Open the tab **Drafts** and check the charges, level, fee and deadline of each draft.
2. **Approve** a draft or select several and **Approve selected**. **Discard** removes a draft you do not want to send.
3. Approval creates the letter as PDF in the documents of the lease and the fee as a charge. Download it with **Letter (PDF)** – or **All letters on this page (PDF)** – and send it by post, or use **Send by email**.

If the tenant has paid in the meantime, the approval is refused and the draft discarded.

**Approve selected** ends with the number of letters per language, for example "5 dunning letters approved: 4 in German, 1 in English"; each letter is written in the correspondence language of its recipients. If the dunning template needs fixing, the approval is refused before any fee is charged; fix or reset it under [Document templates](templates.md#documents). <!-- requirement 217 -->

## Notices sent and cancelling {#cancel}

The tab **Notices sent** lists all approved notices; search by tenant or payment reference, filter by level, property and date, sort by date, level or amount. **Cancel notice** – for example after a notice sent by mistake – reverses its fee with a correction; the letter stays in the documents of the lease.

When all charges of the last notice are paid, the lease is settled; new arrears start again at level 1.

## Settings {#settings}

The tab **Settings** defines the three levels:

| Setting                                             | Default |
| --------------------------------------------------- | ------- |
| Name of each level (for example "Payment reminder") | –       |
| **Fee** per level                                   | €0.00   |
| **Payment deadline (days)**                         | 14      |
| **Minimum amount**                                  | €10.00  |
| **Grace days after the due date**                   | 5       |
| **Rent counts as missing after (days)**             | 3       |

The **grace days** decide when a dunning notice is proposed; **Rent counts as missing after** decides when a charge appears as missing in the open items, the overview and the tenant portal.

Residential tenants may only be charged the actual costs of a dunning notice; therefore the default fee is €0.00. The application charges no default interest.

<!-- decision 30 -->

## Good to know {#good-to-know}

- Dunning letters and their emails are written in the correspondence language of the (first) tenant or owner; see [Languages](templates.md#languages).
- Dunning letters are created in German and contain your organization, the tenants, the address of the unit, the payment reference, the overdue charges, the fee, the total, the deadline and the bank account for payment.
- Dunning letters are letters to the tenant: they are shared in the tenant portal when sent.
- House money of condominium owners is dunned the same way. The letter names all owners of the unit account and goes to every owner – or only to the [recipient of letters](ownership.md#good-to-know) of the unit, if one is marked. <!-- requirement 215 -->
- The letter about a unit account goes to the postal address of the recipient of letters, otherwise of the first owner (by name) who has one; only if no owner has a postal address does it go to the property, and the draft shows **No postal address – the letter goes to the property**. <!-- decision 613 -->

<!-- requirement 009, decisions 92, 106 -->

- **Notifications:** when the nightly run finds new arrears, the responsible user of the property (else everyone who works on accounting) is notified. See [Notifications](notifications.md#occasions).

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

§ 286 BGB: the tenant is in default without a reminder once the rent is not paid by its due date, because the due date is fixed by the calendar. § 543 (2) no. 3 BGB: the landlord may terminate without notice if the arrears reach the amounts named above. This help is not legal advice.

## Related chapters {#related}

- [Payments and bank accounts](payments.md)
- [Account and charges](charges.md)
