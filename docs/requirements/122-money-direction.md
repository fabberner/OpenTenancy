# Feature: Income and expenses marked in money tables

- **Phase:** 21 – Usability, history and operation, item 2
- **Status:** Approved (2026-12-01, phase 21); done

## Goal
In every table with amounts, one sees at a glance what is money coming in and what is money going out, without reading the sign of a number.

## Users and roles
All staff who see money (ADMIN, MANAGER, ACCOUNTANT, CLERK, READONLY as today) and portal users in their account view.

## Flow (main scenario)
1. **One display rule** for an amount with a direction, in a shared component `pm-money`:
   - income (payment in, credit, refund to the organization): "+ 1.200,00 €", green text and an arrow-down-into-tray icon;
   - expense (payment out, bill, debit): "− 350,00 €", red text and an arrow-up icon;
   - neutral amounts (a rent, a budget, a limit): unchanged, no colour.
   - The direction is also in the accessible name ("Income 1.200,00 €"), so colour and icon are never the only sign (WCAG 1.4.1).
2. **Where:**
   - payments (bank and manual) – by `direction`;
   - lease and unit accounts – charges as debit, payments as credit, the balance with "outstanding" / "credit" text;
   - bills – as expenses; bill payments;
   - deposits – paid in / paid back;
   - owner statements, tax overview, loans – income and expense lines;
   - portal account of tenants and owners.
3. **Totals** keep their own line with the same rule (a negative balance "− …" in red with the word "outstanding").

## Edge cases and error cases
- **Amounts of zero** are neutral.
- **Cancelled payments** (reversed) show the direction of the reversal.
- **Exports** (CSV, Excel, DATEV) are unchanged: signed numbers, no colours.
- **Dark mode and colour schemes (item 6):** the green and red come from the scheme's tokens with checked contrast.

## Data
None; the direction comes from existing fields (`direction`, record type).

## Acceptance criteria
- [ ] Every table listed above uses `pm-money` for amounts with a direction (a unit test lists the components).
- [ ] Income and expense differ by sign, icon and accessible name, not only by colour; axe passes in light and dark.
- [ ] Hand-checked example in the tests: a lease account with rent 800,00 € (debit), payment 800,00 € (credit) and a dunning fee 5,00 € (debit) shows "− 800,00", "+ 800,00", "− 5,00" and the balance "− 5,00 € outstanding".

## User documentation
- **Help:** "Payments", "Lease account", "Bills" – one short section "Income and expenses" with a screenshot; "Portal" for the account view.
- **What's new:** "Income and expenses at a glance".

## Not included
- Free bookings without lease or bill (interest, refunds, fees) – a later item (decision 360).

## Open questions
None.

## Implementation notes (2026-12-01)
- `core/money.ts`: component `pm-money` (`amount`, `direction: 'in' | 'out' | 'signed' | null`), tokens `--pm-income` and `--pm-expense` in `styles.scss`; icons `call_received` / `call_made`; the accessible name "Income" / "Expense".
- Used in: lease account, payments (to be checked, all), bills (a credit note shows as income, a void bill neutral), owner statement (summary and lines by kind), owner payouts, tax overview (tiles and both sections), portal rent account and house money account, the WEG unit account.
- **Deviations:** the deposit overview shows stock values (agreed, received, interest, balance), not movements, and loan plans are schedules, not bookings – both stay neutral. The portal rent account now uses the same convention as the staff view (charges "−", payments "+", open balance "−"); its hint text says so.

## Implementation plan
- `core/format/money.ts` component `pm-money` (`amount`, `direction: 'in' | 'out' | null`, `total`), tokens `--pm-income`, `--pm-expense` in `styles.scss` per scheme.
- Replace `formatMoney` cells in the listed pages; unit tests per page; one E2E for the lease account; screenshots.
