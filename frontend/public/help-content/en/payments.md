# Payments and bank accounts

Incoming rent is imported from your bank statements and assigned to the open charges of the leases – mostly automatically, so you only handle the exceptions. Cash and other payments are recorded by hand.

Accounting has four areas as tabs at the top of each of its pages; below them are the pages of the area: **Income** (payments, direct debits, open items and dunning, deposits), **Expenses** (bills, loans), **Statements** (utility statements, owner statements, owner reports) and **Tax and export** (tax overview, DATEV export). <!-- decision 565 -->

<!-- requirement 134 -->

## Who may do it {#permissions}

- **Administrators**, **property managers** and **accountants** import statements, record and assign payments.
- Your own **bank accounts** are changed by **administrators** and **accountants**.
- Everybody else sees the payments. **Read only** sees the last four characters of an IBAN.

<!-- decisions 19, 71; requirement 022 -->

## Bank accounts {#bank-accounts}

Open **Accounting** and the tab **Bank accounts**.

![Bank accounts](payments-accounts.png)

1. Click **Add bank account** and enter a **Name** (for example "Rent account Lindenhof") and the IBAN.
2. Choose the properties the account is **Used for properties**. Payments on the account can then only be assigned to leases and unit accounts of these properties, its imports match only their leases, and dunning letters name this account for payment. An account without properties is used for all of them.
3. If your bank exports CSV instead of (or besides) CAMT, tick **Bank also exports CSV** and describe the file: separator, encoding, date format, decimal separator and the column headers. For savings banks **Use savings bank format (CSV-CAMT)** fills everything in. **Test with a file** shows the first rows as they would be imported: choose a CSV file of the bank, and the table below the mapping shows date, amount, sender or recipient, IBAN and purpose of the first five transactions. Column headers that are not in the file are named together with the headers the file has, so you can copy the right one; a date or amount that cannot be read is marked in its row. After changing the mapping, click **Test again**. Nothing is imported, and the file is not kept.

![Testing the CSV mapping](payments-csv-mapping.png)

<!-- decisions 26, 27, 339; requirement 115; requirement 214 -->

## Importing bank statements {#import}

1. Download the statement from your online banking as **CAMT.053** (XML or ZIP) or as CSV.
2. On the payments page click **Import bank statement**, choose the **Bank account**, **Choose file** and click **Import**. If you chose a property with the **Property** filter at the top of the page first, only its accounts and the accounts for all properties are offered. With all properties the accounts are grouped by property; an account used for several properties appears under each of them, and the accounts without a property are in the last group **For all properties**.

![Bank statement import](payments-import.png)

The result says how many transactions were read, allocated automatically, are to be checked and were already imported. All transactions are imported – incoming and outgoing –, but only incoming payments are matched to leases.

- The same file cannot be imported twice; transactions already imported from another file are skipped.
- The file itself is not stored, only the transactions.

<!-- decision 27, requirement 008 -->

## How payments find their lease {#matching}

The application looks for the lease in this order:

1. The purpose contains the **payment reference** of a lease (for example M-000123).
2. The sender IBAN belongs to exactly one tenant of an activated lease.
3. Sender name and amount match exactly one lease.

A payment is assigned automatically only if the lease is unambiguous **and** the amount equals the open amount or the current monthly rent of the lease. Everything else becomes a suggestion in **To be checked**.

<!-- decision 29 -->

## Checking payments {#check}

The tab **To be checked** lists the incoming payments that are not assigned yet. Choose a property with the **Property** filter at the top of the page to see only its payments: those assigned to its leases and the open ones on its accounts (and on accounts for all properties).

![Payments to check](payments-check.png)

- **Assign** opens the suggestions (with the reason: payment reference, tenant's IBAN or name and amount). Choose a suggestion or search the lease, then **Assign and allocate**.
- **Not rent-related** removes a payment from the list, for example a refund of the energy supplier. **Check again** brings it back.
- **All payments** can be searched (sender, IBAN, purpose), filtered by status, direction, bank account and booking period, and sorted by booking date, sender or amount.
- In **All payments** an allocation can be undone; the payment and the charges it paid become open again.

**Export** saves the list with its search, filters and sorting as Excel or CSV; see [Exporting](reports.md#export).

## Splitting a payment {#split}

Sometimes one transfer pays for several leases: a tenant pays for the flat and the garage at once, a job centre pays the rent of several tenants, an owner pays the house money of two flats. Split such a payment so that each lease or unit account gets its part.

1. In the tab **To be checked**, click **Assign** at the payment.
2. Click **Split between several leases**. Two rows appear; **Add part** adds more (up to 10).
3. In each row, choose the lease or unit account – the suggestions are offered, or type to search the leases – and enter its amount. **Still to split** shows live what is left.
4. When **Still to split** shows €0.00, click **Split and allocate**.

![Splitting a payment](payments-split.png)

The parts must add up to the payment exactly. In **All payments** the payment then shows the status **Split** with its parts below it; the lease accounts show each part as a payment with the note "Part of a payment of …". A split cannot be changed: open the "⋮" menu of the payment in **All payments**, choose **Undo split** and split it again. Undoing removes the parts and their allocations; the payment is open again.

Example: a tenant with a flat (open: base rent €750.00 and prepayment €200.00) and a garage (open: €60.00) transfers €1,010.00. Split €950.00 to the flat and €60.00 to the garage: both leases are paid in full. Split €900.00 / €110.00 instead: the flat's base rent €750.00 and €150.00 of the prepayment are paid (€50.00 stays open), the garage's €60.00 is paid and €50.00 becomes its credit.

Good to know:

- Each part pays its lease in the legal order, like an assigned payment (see [Order of allocation](payments.md#allocation-order)); a part larger than what is open becomes credit of that lease.
- The bank sees one transaction: the balance of the account rises once by the whole amount, and a second import of the same statement recognizes it. Owner statements, the tax overview, the reports and the DATEV export see the parts.
- Every lease or unit account must belong to the properties the account is used for, as for a single assignment.
- Only open incoming payments can be split. To split an assigned payment, undo its allocation first.

<!-- requirement 214, decisions 605, 606 -->

## Order of allocation {#allocation-order}

Once a payment is assigned to a lease, it pays the open charges in the legal order – unless the tenant determined otherwise:

1. open dunning fees,
2. then the oldest due charge first,
3. within the same due date: base rent, other rent lines, deposit, other.

Example: open are February and March, each with base rent €750.00 and prepayment €200.00. The tenant pays €1,200.00:

| Charge              |   Paid | Still open |
| ------------------- | -----: | ---------: |
| February base rent  | 750.00 |       0.00 |
| February prepayment | 200.00 |       0.00 |
| March base rent     | 250.00 |     500.00 |
| March prepayment    |   0.00 |     200.00 |

If a dunning fee of €2.50 were open as well, it would be paid first and March base rent would get €247.50.

<!-- decision 28; §§ 366, 367 BGB -->

## Overpayments and credit {#credit}

What remains of an assigned payment after all open charges becomes **credit** of the lease. It pays the next charges automatically when they are created – after a change of the lease and every night. The lease account shows the credit.

<!-- decision 29 -->

## Recording payments by hand {#manual}

On the lease page, section **Account**, **Record payment** records a cash payment or a transfer to an account you do not import. The amount pays the oldest open charges; any rest becomes credit. **Bank account** offers the accounts of the lease's property (the only one is preselected); choose **None (e.g. cash)** for cash.

## Outgoing payments {#outgoing}

Outgoing transactions (invoices you paid) are imported as well and marked **Outgoing**. They are not matched to leases; you link them to the bills of the utility costs, and owner payouts to the owner statement.

<!-- decisions 49, 77 -->

## Income and expenses {#direction}

All tables with amounts show at a glance which way the money goes:

- **Income** – a payment received, a credit or a refund to you – has a plus sign, an arrow pointing in and green text: "+ €800.00".
- **Expenses** – a payment you made, a bill, a charge on a tenant's account – have a minus sign, an arrow pointing out and red text: "− €350.00".
- Amounts without a direction (a rent, a budget, a cost limit) look as before.

The sign and the arrow carry the meaning, so it is clear without colours too; screen readers read "Income" or "Expense". In a lease account the charges are "−" and the payments "+"; the balance "− €5.00" means €5.00 are still open, "+" means a credit. Exports (CSV, Excel, DATEV) keep plain signed numbers.

![Payments with income and expenses](payments-list.png)

<!-- requirement 122, decision 360 -->

## Good to know {#good-to-know}

- **Direct debit:** collections of a [direct debit run](direct-debit.md) are allocated by their end-to-end reference; a returned debit gets the status **Returned debit** and opens the amounts again. See [Collections and returned debits](direct-debit.md#returns).
- **Wrong property:** a payment on an account that is used for other properties cannot be assigned to this lease – the message says so. Add the property to the account, or assign the payment to a lease of the account's properties. Where an account is used is also shown on the property page, under **Bank accounts**.
- Ask your tenants to state the payment reference of their lease in every transfer – it is the most reliable way to an automatic allocation.
- House money of condominium owners is matched and dunned the same way, on the owner's unit account.
- Payments are never deleted by an import; a manual payment can be deleted with its allocations.
- A [deposit settlement](leases.md#deposit-settlement) pays open items from the deposit: it shows as a payment of source **Deposit** on the tenant account.

<!-- decision 106, requirement 008 -->

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

§ 366 BGB: if the debtor does not determine which debt a payment settles, the law determines the order (due debts first, then the one with less security, the more burdensome, the older). § 367 BGB: costs and interest are settled before the main debt. The application applies this order with the details above. This help is not legal advice.

## Related chapters {#related}

- [Direct debit](direct-debit.md)
- [Tours of the pages](getting-started.md#page-tours) – in the help under **Tours of the pages**: this page in a few steps
- [Account and charges](charges.md)
- [Open items and dunning](dunning.md)
