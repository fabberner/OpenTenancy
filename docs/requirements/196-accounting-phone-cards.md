# Feature: Accounting lists as cards on phones

- **Phase:** 41 – Portal, phone and interface guideline, item 2
- **Status:** Approved 2026-12-09 (decision 570; review proposal E1); done

## Goal
The accounting lists can be used on a phone like the main lists.

## Users and roles
Accountants, managers, administrators.

## Flow (main scenario)
1. Below 600 px the lists of payments, direct debits, open items, bills, deposits and loans show `pm-phone-cards`: title (supplier, tenant or lease), two or three facts (date, amount, property), status, row actions (requirement 194).
2. The header shows the main action and "More" (requirement 192); filters wrap.

## Edge cases and error cases
- **Amounts:** sign, colour and icon as in the tables (requirement 122).

## Data
None.

## Acceptance criteria
- [x] E2E `@mobile`: bills and payments at 390 px show cards, no sideways scrolling.

## User documentation
- **Help:** phone screenshots (`mobile: true`) of payments and bills.
- **What's new:** "Accounting on the phone".

## Not included
- Statements and DATEV (forms, not lists).

## Open questions
None.

## Implementation plan
- `core/layout/phone-cards.ts` as for the main lists; per page a card template.

## Implementation notes (2026-12-09)
- **Lists:** `pmPhoneCards` on payments (to check, all, bank accounts), open items, dunning drafts and notices, bills, deposits, loans and the lines of a direct debit run.
  - Titles: sender, tenants, cost type (bills; many bills have no supplier, which now shows "–"), lease, lender, debtor.
  - Columns left out on phones: purpose (all payments), oldest item and hint (open items), apportionable share (bills), type and interest (deposits), type (loans), mandate and sequence (debit lines).
- **Plain tables:** the directive also reads plain tables.
  - They name their columns with `data-column` on the header cells (or on a cell, as the sum rows of the deposits do); rows with merged cells keep their cells without labels.
  - Their component styles are more specific than the global card rules, so padding, borders, background and alignment of their cells are forced in the cards.
- **Fix found on the way:** headings inherited the 20 px line height of the body text; a title on two lines overlapped itself on phones (e.g. "Offene Posten und Mahnwesen"). `h1`–`h3` now have a line height of 1.25.
- **Tests:**
  - E2E `accounting-phone` (`@mobile`): bills, payments to check and deposits as cards at 390 px, without sideways scrolling.
  - A unit test for plain tables.
- **Help:** phone pictures of the payment and bill lists.
