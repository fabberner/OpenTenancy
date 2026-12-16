# Loans

Record the loans that finance your properties. The application calculates the repayment plan – interest, repayment and remaining debt for every instalment – and uses the interest and repayment in the [reports](reports.md#finances). Six months before the fixed interest ends, a task reminds you to compare offers.

![Loan with repayment plan](loans-plan.png)

## Who may do it {#permissions}

Administrators, property managers and accountants record and change loans. Read-only users see them. Clerks do not see financing data.

<!-- decision 236 -->

## Recording a loan {#record}

1. Open **Accounting** › **Expenses** › **Loans**, or the tab **Financing** of a property, and click **Record loan**.
2. Choose the **Bank** (a contact), enter the **Loan number** and choose the **Owner** – leave it empty if the organization itself is the landlord.
3. Choose the **Property**. A loan for several properties gets one row per property with its **Share**; the shares add up to 100 %.
4. Choose the **Type**:
   - **Annuity loan**: the same **Monthly instalment** every month; the repayment grows as the interest falls.
   - **Repayment loan**: a fixed **Monthly repayment** plus the interest of the month.
   - **Bullet loan**: interest only, the whole amount is **Repaid on** a date.
5. Enter the **Loan amount**, **Paid out on**, **First instalment on**, the **Interest rate** and **Fixed interest until**, and **Save**.

## The repayment plan {#plan}

The loan page shows the **Remaining debt today**, a chart of the debt at the end of each year, the yearly sums of interest and repayment and the plan with every instalment.

**Example:** 200,000.00 € at 3.600 %, paid out on 1 January 2026, first instalment on 1 February, 1,000.00 € a month. The first instalment pays 200,000.00 × 3.6 % ÷ 12 = 600.00 € interest and 400.00 € repayment; the second 199,600.00 × 0.3 % = 598.80 € interest and 401.20 € repayment.

For annuity loans the page warns about what comes after the fixed interest:

- As long as **Fixed interest until** lies today or later and debt remains then, a notice says how much is still owed when the fixed interest ends, for example: "When the fixed interest ends on 31.03.2026, 199,198.80 € are still owed. Plan the follow-up financing in time." In the example above with the fixed interest until 31 March 2026, the last instalment before it is the one of 1 March: 200,000.00 − 400.00 − 401.20 = 199,198.80 €. This is the amount the follow-up financing has to cover.
- If the plan never repays the loan because the instalment does not cover the interest, a red notice says so, for example: "With the instalment of 1,000.00 € the loan is never repaid: the instalment does not cover the interest." In the example this happens after a new interest rate of 7.000 % from 1 March 2026: 199,198.80 × 7 % ÷ 12 = 1,161.99 € interest a month is more than the instalment.
- The loans list marks such loans with a warning sign; pointing at it shows the same text.

Repayment and bullet loans show no such notice: their end is fixed by the repayment or the end date.

<!-- decision 607, requirement 214 -->

## Changes {#changes}

Under **Changes** you record what changes the plan from a date on:

- **Special repayment**: the amount reduces the debt at once; the following interest is calculated on the lower debt.
- **New interest rate**: after the fixed interest ends, with the **New instalment** if it changes.
- **Debt according to the bank**: sets the debt on a date, for example from the yearly statement of the bank, if it differs by a few cents.

## Bank payments {#payments}

Imported outgoing payments can be assigned to an instalment with **Assign**: the plan suggests payments with the amount of the instalment within 10 days of its due date. Instalments due more than 10 days ago without a payment are marked **not in the bank statement**. This is a check only; the plan stays the source of interest and repayment.

## Good to know {#good-to-know}

- Interest is calculated monthly on the debt at the start of the month: debt × rate ÷ 12, rounded to the cent (30/360 method, as German banks calculate). A first period shorter or longer than a month is calculated by days ÷ 360.
- An annuity whose instalment does not even pay the first interest is refused – it would never repay the loan.
- A later **New interest rate** is accepted even if the instalment no longer covers the interest – the bank may have agreed different terms. The loan page then says that the loan is never repaid; record the **New instalment** of the bank to correct the plan.
- The reports and the tax overview count interest and repayment on the due date of each instalment, split by the shares of the properties.
- Six months before **Fixed interest until** the [task](tasks.md) "Fixed interest ends" is created for the responsible user of the property.
- **Property sold:** the loan stays with its owner; the application does not end it. When the loan is paid off – often from the sale price – record a **Special repayment** of the remaining debt on the day of repayment under [Changes](loans.md#changes); the plan then ends. If the buyer takes over the loan, record the repayment the same way and record the buyer's loan anew. <!-- requirement 070 -->

<!-- decision 235, requirement 070 -->

## Legal background {#legal}

The application calculates the plan from the terms you enter; the loan contract and the statements of your bank are binding. This is no financial advice.

## Related chapters {#related}

- [Reports](reports.md#finances)
- [Payments](payments.md)
- [Properties](properties.md)
