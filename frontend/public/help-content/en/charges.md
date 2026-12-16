# Account and charges

For every activated lease the application turns the monthly rent into charges – one per rent line and month – without you entering anything. The **Account** of the lease shows what the tenant owes, what has been paid and what is still open.

## Who may do it {#permissions}

Charges are created automatically. **Administrators**, **property managers** and **accountants** add manual charges; everybody else reads the account.

<!-- decisions 19, 71 -->

## The account of a lease {#account}

![Account of a lease](charges-account.png)

The section **Account** on the lease page lists the charges with due date, item, period, amount and open amount, and at the top the totals **Charged (due)**, **Paid** and **Open** – or a **Credit** if the tenant paid more.

Besides the rent the account contains the deposit, balances of utility statements, dunning fees and manual charges; for condominium owners also house money, special levies and settlements.

## Income and expenses {#direction}

The account (picture above) shows which way the money goes: the charges are expenses of the tenant with "−" and an arrow pointing out, the payments income with "+" and an arrow pointing in. The balance **Open** with "− €5.00" means €5.00 are still outstanding; a **Credit** shows "+ …".

Example: rent €800.00, payment €800.00 and a dunning fee of €5.00 appear as "− €800.00", "+ €800.00" and "− €5.00"; the balance is −800.00 + 800.00 − 5.00 = **Open "− €5.00"**. See [Income and expenses](payments.md#direction).

<!-- requirement 122, decision 360 -->

## When charges are created {#generation}

- Activating a lease creates the charges from its start month up to the current month.
- Every night the charges of the new month are added for all running leases.
- If your organization has an [accounting start](organization-settings.md#accounting-start), no charges are created for months before it.

<!-- requirement 007, decision 34 -->

## Due date {#due-date}

Rent is due on the **third working day** of the month: Monday to Friday, without nationwide public holidays. In the first month of a lease it is not due before the start.

Example: in January 2027, Friday the 1st is New Year's Day. Monday the 4th is the first working day, Tuesday the 5th the second – the rent is due on **Wednesday 6 January 2027**.

<!-- decision 23 -->

## Partial months {#partial-months}

If a lease starts or ends during a month, or the rent changes during a month, each line is charged by days: monthly amount × days covered ÷ days of the month, rounded to cents.

Example: move-in on 17 February 2027, base rent €750.00, utility prepayment €200.00. February has 28 days, 12 of them are covered:

| Line               | Calculation      |     Charge |
| ------------------ | ---------------- | ---------: |
| Base rent          | 750.00 × 12 ÷ 28 |     321.43 |
| Utility prepayment | 200.00 × 12 ÷ 28 |      85.71 |
| **Total**          |                  | **407.14** |

<!-- decision 24 -->

## Corrections {#corrections}

Charges are never changed afterwards. If you change the rent or the period of a lease for months that are already charged, the application adds a **Correction** for the difference, due on the day of the change.

- The rent of March 2027 (€750.00) is raised retroactively to €780.00 from 1 March: correction **+€30.00**.
- The lease is ended retroactively on 15 March: March is due only with 750.00 × 15 ÷ 31 = 362.90; correction **−€387.10**.

<!-- decision 25 -->

## Manual charges {#manual}

**Record charge** records a single amount, for example a replaced key or arrears from the time before the accounting start: description, amount, due date and optionally a period. Manual charges can be changed or deleted as long as no payment is assigned to them.

## Good to know {#good-to-know}

- Generated charges cannot be changed or deleted; change the lease instead and the correction follows.
- Drafts have no charges.
- Payments are assigned to the oldest open charges first; the details are in the chapter about payments.

<!-- requirement 007, decision 28 -->

## Related chapters {#related}

- [Leases](leases.md)
- [Organization settings](organization-settings.md#accounting-start)
