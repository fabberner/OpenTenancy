# Feature: Loans

- **Phase:** 12 – Reports and landlord finances, item 5
- **Status:** Done (2026-11-29)

## Goal
Private landlords, and managers on behalf of owners, record the loans of a property. The application then shows:
- how much is still owed and how much interest falls due per year;
- when the fixed interest rate ends.

Interest and repayment are used by the finance report and the tax overview.

## Users and roles
- **Writing:** users with `ACCOUNTING_WRITE` (ADMIN, MANAGER, ACCOUNTANT).
- **Reading:** users with `FINANCE_READ` (ADMIN, MANAGER, ACCOUNTANT, READONLY). CLERK sees no loans (decision 236).

## Flow (main scenario)
1. **Property page › tab "Financing"** (only with `FINANCE_READ`), or Accounting › Loans for all properties.
2. **New loan:**
   - lender (contact), loan number, purpose (purchase, modernization, other);
   - owner (one of the owners of the property, or the organization itself for private landlords);
   - property, optional units;
   - principal, payout date, nominal interest rate, fixed interest until;
   - type: **annuity** (monthly instalment), **repayment loan** (fixed repayment plus interest) or **bullet** (interest only, repayment at the end);
   - instalment or repayment rate, first instalment date, end date (bullet).
3. **Repayment plan:** the application calculates it month by month (interest, repayment, remaining debt) and shows it as a table and a chart of the remaining debt.
4. **Changes** are entered as events from a date on:
   - **special repayment** (amount);
   - **new interest rate** and instalment, e.g. after the fixed interest ends;
   - **remaining debt according to the bank**, a correction that sets the debt on that date; the plan continues from it.
5. **Bank payments:** outgoing payments from the bank import can be assigned to an instalment ("Link payment", as for bills). Instalments without a payment after 10 days are shown as "not found in the bank statement". This is only a check; the plan stays the source of interest and repayment.
6. **Task:** six months before the fixed interest ends, a task "Fixed interest of loan … ends on …" is created for the responsible user of the property (decision 235).
7. **Yearly summary per loan:** interest paid, repayment, remaining debt on 31.12., used by the tax overview (071) and the finance report (068).

## Rules
- **Interest:**
  - monthly on the remaining debt at the start of the month: debt × rate ÷ 12 (30/360 method, the usual German loan practice);
  - rounded to the cent per month, half up;
  - the repayment of the instalment is the instalment minus the interest.
- **Annuity:** the instalment is entered (as in the loan contract), not computed. When the plan would not repay the loan, a warning shows the remaining debt at the end of the fixed interest.
- **Repayment loan:** fixed repayment per month plus the interest of the month.
- **Bullet:** interest only, the principal on the end date.
- **Events** apply from their date. A special repayment reduces the debt at once; a new rate applies from the next month.
- **Several owners:** the loan belongs to one owner contact (or the organization). Shares of co-owners in the tax overview follow the loan's owner, not the ownership shares.
- **Amounts** in BigDecimal, interest rates with 3 decimals (e.g. 3.450 %).

## Edge cases and error cases
- **Payout in the middle of a month:** the first month's interest is calculated by days (actual days ÷ 360) up to the first instalment.
- **Special repayment above the remaining debt:** refused.
- **Loan for several properties:** split by percentages, one loan with several property shares (decision 235).
- **Property sold:** the loan stays with its owner. The handbook text says to record the repayment event.
- **Negative interest:** not supported (rate ≥ 0).

## Data
- `loan`: lender_contact_id, number, purpose, owner_contact_id (null = organization), type, principal, payout_date, interest_rate, fixed_until, instalment, repayment_rate, first_instalment_date, end_date, notes; audit fields, RLS.
- `loan_property`: loan_id, property_id, share_percent (sum 100).
- `loan_event`: loan_id, date, type (`SPECIAL_REPAYMENT`, `RATE_CHANGE`, `DEBT_CORRECTION`), amount, interest_rate, instalment.
- `loan_payment`: loan_id, month, payment_id.

## Implementation plan
- **Backend:**
  - module `finance` (new) with `LoanRepository`, `LoanPlanCalculator` (pure function: loan + events → monthly lines), `LoanService`, `LoanController`, yearly summary query;
  - task provider for the fixed-interest end;
  - payment assignment reusing the outgoing payment search of bills.
- **Liquibase:** changeset `NNNN-loans.xml` (four tables, RLS, audit trigger); demo loan for Lindenhof in the history changeset.
- **Frontend:** property tab "Financing", list Accounting › Loans, loan form, plan table and remaining debt chart (`pm-chart`), events dialog, payment linking; Transloco de/en.
- **Tests:**
  - `LoanPlanCalculator` with a hand-calculated example: 200,000.00 € at 3.600 % from 01.01.2026, annuity 1,000.00 €/month;
    - January: interest 200,000.00 × 0.036 ÷ 12 = 600.00, repayment 400.00, debt 199,600.00;
    - February: interest 598.80, repayment 401.20, debt 199,198.80;
    - a special repayment of 10,000.00 € on 01.07.2026 and a rate change to 4.000 % from 01.01.2027 with the next month's interest checked by hand;
  - repayment and bullet loans;
  - payout in the middle of a month;
  - permissions (CLERK 403);
  - the task six months before;
  - Vitest;
  - E2E: an accountant records a loan and sees the plan.

## Acceptance criteria
- [ ] Given the example loan, then the plan shows January 600.00 interest / 400.00 repayment and February 598.80 / 401.20.
- [ ] Given a special repayment on 01.07.2026, then the remaining debt drops by 10,000.00 that day and the following interest is calculated on the reduced debt.
- [ ] Given a fixed interest ending on 30.06.2027, then a task appears on 31.12.2026 for the responsible user.
- [ ] Given a CLERK, then the tab "Financing" is not shown and the API answers 403.
- [ ] The yearly summary 2026 shows interest, repayment and the remaining debt on 31.12.2026.

## User documentation
- **Help:** new chapter `loans` (de/en) covering what it is for, who, recording a loan, the plan, changes, linking bank payments, the task, "good to know" (30/360, rounding) and the legal background (no financial advice); screenshots of the form and the plan.
- **Links:** from `properties` and `reports`.
- "What's new".

## Implementation notes
- **Backend:**
  - module `finance`:
    - `LoanPlan` is a pure function: terms and events give the monthly lines and the yearly sums;
    - `LoanRepository`, `LoanService`, `LoanController` under `/api/v1/loans`;
    - `LoanQuery` lets other modules read instalments by property share and the ends of the fixed interest;
  - tables `loan`, `loan_property`, `loan_event`, `loan_payment` (changeset `0088`);
  - the task `LOAN_FIXED_INTEREST_END`, six months before the fixed interest ends, through the task generator;
  - the finance report (requirement 068) shows `LOAN_INTEREST` and `LOAN_REPAYMENT` per due month.
- **Permissions:** reading needs `FINANCE_READ` (class level), changing needs `ACCOUNTING_WRITE`.
- **Frontend:**
  - page Accounting › Loans and the loan page `/accounting/loans/:id`, with tiles, a remaining-debt chart, the yearly table, changes and the plan with bank payments;
  - tab "Financing" on the property, form dialog with contact search for bank and owner and several properties with shares.
- **Demo data:** changeset `0089` adds an annuity loan for Lindenhof (2019) with a special repayment in 2023. Its fixed interest ends in five months, so the task appears in the demo.
- **Found and fixed by the E2E tests:** the check constraint `task_kind_check` did not allow the new task kind, so the task job failed. `TaskKindConstraintIntegrationTest` now checks every `TaskKind` against the constraint.
- **Deviations:**
  - Interest of a whole month is debt × rate ÷ 12. Only a first period that is not one month long is calculated by days ÷ 360, as planned.
  - The example's special repayment shows on the instalment of 1 August 2026, the first period that starts on or after the event date.
  - Payment suggestions use the exact amount of the instalment within ±10 days. The check "not in the bank statement" applies to instalments due more than 10 days ago.
  - There is no separate loan export; the loan page shows the yearly sums, and the finance report export contains interest and repayment.

## Not included
- Automatic import of loan statements, KfW subsidies with repayment grants (can be entered as a special repayment), other currencies.
