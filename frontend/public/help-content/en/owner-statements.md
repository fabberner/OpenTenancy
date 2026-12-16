# Owner statements

Property managers account to the owners for what they collected and spent on their behalf. The owner statement shows per owner the income and expenses of a period, the management fee, the payouts and the balance – with an owner report as appendix.

## Who may do it {#permissions}

- **Administrators**, **property managers**, **clerks** and **accountants** create and calculate owner statements.
- Finalizing and sending them is an approval: **administrators**, **property managers** and **accountants**.
- Management fees and payouts are maintained by **administrators**, **property managers** and **accountants**.

<!-- decision 71, requirement 022 -->

## Preparing a property {#setup}

On the property page, section **Owner accounting**:

- **Management fee:** the net fee per unit type and month, valid from a date. 19 % VAT is added in the statement.
- **Payouts to owners:** link an imported outgoing payment as payout to an owner with **Link as payout**; the application suggests payments by the owner's IBAN. You can choose open outgoing payments from the property's accounts, from accounts without a property and payments entered without an account; if there are none, a note says where to enter the transfer. <!-- requirement 149 -->

The owners themselves are recorded in the section **Owners** (see [Owners](ownership.md)).

<!-- decisions 77, 78 -->

## Creating a statement {#create}

1. **Accounting** › **Statements** › **Owner statements** › **New owner statement**.
2. Choose the property and the period – a **Month**, **Quarter** or **Year** and its first month – and click **Create and calculate**.
3. The statement shows for each owner the balance carried forward, income, expenses, management fee with VAT, corrections of earlier periods, payouts and the resulting balance. The notes list what to check:
   - **Unassigned payments:** every open payment of the period on a bank account of the property, incoming or outgoing, for example "Payment of €450.00 received on 15/02/2027 is not assigned – it is not in the statement." **Open payments** leads to the list of all payments, filtered by status, property and period – assign the payment to the lease, link it to a bill or record it as payout.
   - **Unpaid bills:** every recorded bill of the property without paid date and invoiced up to the end of the period, older ones included, for example "Bill of 20/03/2027 over €238.00 is not paid – it is not in the statement." **Open bills** leads to the bills of the property – record the payment once it is made.
   - At most 20 lines of each kind are listed, then one line with the number of the others.
4. **Calculate again** after corrections; **Finalize** fixes the figures. The notes do not change the figures and do not stop finalizing.

The list **Owner statements** can be searched by property, filtered by property, year and status, and sorted by property, period or status.

![Owner statement](owner-statements-page.png)

## How it is calculated {#calculation}

- **Cash basis:** income is what was received in the period (payments assigned to charges of the property's leases), expenses are the bills paid in the period.
- **Deposits** are held in trust and are not income.
- **Who gets what:** income and bills of a unit with its own owners go to those owners; everything else is split by the shares of the owners of the whole property, on the day of each booking.
- **Management fee:** monthly fee per unit type × months; vacant units count as well. It is split like the expenses.
- **Rounding:** each owner's share is rounded to the cent; the remainder goes to the largest share, so the shares add up exactly.
- **Balance:** carried forward + share of income − share of expenses − share of the fee − payouts. A positive balance is owed to the owner, a negative one by the owner.

**Example** – first quarter 2027: A and B own the whole property, 1/2 each; C owns unit WE 03 alone; fee €25.00 net per apartment and month.

|                                                  | Whole property (A, B) |    WE 03 (C) |
| ------------------------------------------------ | --------------------: | -----------: |
| Income                                           |              5,400.00 |     2,640.00 |
| Expenses (insurance, caretaker; repair in WE 03) |             −1,904.00 |      −297.50 |
| Management fee incl. 19 % VAT                    |               −178.50 |       −89.25 |
| **Result**                                       |          **3,317.50** | **2,253.25** |

| Owner    | Carried forward | Share of result |   Payouts |              Balance |
| -------- | --------------: | --------------: | --------: | -------------------: |
| A (1/2)  |          120.00 |        1,658.75 | −1,500.00 | **278.75** owed to A |
| B (1/2)  |            0.00 |        1,658.75 | −1,700.00 | **−41.25** owed by B |
| C (unit) |            0.00 |        2,253.25 | −2,200.00 |  **53.25** owed to C |

<!-- decisions 75, 76, 78; phase-5 reference example -->

## Letters and sending {#send}

**Letter (PDF)** creates the statement per owner with the owner report as appendix: rent roll, vacancy, arrears, open tickets and lease ends of the next six months. **Print all letters** creates one file; **Send by email** sends the letter to the owner. The letters are stored with the owner contact and shared in the owner portal.

<!-- decision 79 -->

## Monthly owner report {#monthly-report}

Owners whose units or rental properties you let get a short report of the previous month on the 5th – automatically, without approval. Owners whose only property here is a flat in a WEG community get none.

**Accounting** › **Statements** › **Owner reports** lists the owners of a month with the state of their report.

![Owner reports](owner-statements-monthly-reports.png)

The report contains per property (or unit):

- **Rent:** per lease the rent due in the month, what was received on it by the month end and the arrears at the month end – leases by their number, without tenant names,
- **Vacancy:** the days a unit had no lease,
- **Tickets** reported or done in the month with the costs of their bills,
- **Bills** recorded in the month; owners of a share of the property see their share,
- **Inspections** due within two months, **Re-letting** (listings open or let in the month) and **Payouts** to the owner.

How the report reaches the owner:

- owners with access to the owner portal: under **Documents**, with the usual notification,
- other owners with an email address: by email with the PDF,
- owners without both: the PDF is stored with the contact only. You get a [notification](notifications.md#occasions) with the number of reports you have to send by post. <!-- requirement 211, decision 599 -->

**Preview** shows the figures of an owner as of now, also before the 5th; **PDF** downloads the report. **Create missing reports for … now** creates the reports of the shown month at once. The switch **Monthly report** turns the report off for one owner; **Create and send the reports automatically on the 5th** turns the automatic run off for the organization. The PDF is the adaptable template **Monthly owner report** (**Settings** › **Templates**).

<!-- requirement 186, decisions 536–539 -->

## Good to know {#good-to-know}

- A finalized statement is never changed. Bookings made later for a finalized period appear in the next statement as **Corrections of earlier periods**.
- The closing balance of a finalized statement is carried forward to the next one.
- House money a let condominium unit owes to its WEG is an expense of the owner statement.
- Payouts are not transferred by the application; there are no SEPA files.
- **Unassigned payments** are searched on the bank accounts linked to the property. A payment on an account used for several properties appears in the notes of each of their statements; an account linked to no property is not searched. For a condominium (WEG) property only bills of single units are listed as unpaid – the community's bills reach the owners through the house money.
- **Sale during the period:** income and expenses are assigned to the owner on the booking date – before the transfer to the seller, from the transfer to the buyer. Example: rent of €900.00 received on 3 April and 3 May, a repair of €300.00 for the unit paid on 20 April, transfer on 16 April: the seller gets €900.00, the buyer €900.00 − €300.00 = €600.00. See [Change of owner](ownership.md#owner-change).

<!-- decisions 75, 77, 115; requirement 213 -->

## Related chapters {#related}

- [Owners](ownership.md)
- [Payments and bank accounts](payments.md#outgoing)
- [DATEV export](datev-export.md)
