# Feature: Payment entry by property

- **Phase:** 19 – Design and usability, item 8
- **Status:** Implemented (2026-12-01); done

## Goal
- **Today:**
  - **Import:** the page "Payments" (Accounting) starts with an import card whose account field lists all bank accounts of the organization.
  - **Allocation:** the dialog searches all leases and unit accounts of the organization.
  - **Manual payment** (from the lease account) has no bank account at all.
  - **Accounts and properties:** an account can be linked to properties ("Used for properties", requirement 020), but this link only selects the account named in dunning letters. Nothing stops a payment on the account of property A from being allocated to a lease of property B.
- **Afterwards:**
  - **Property first:** the property is chosen first; after that only its accounts and its leases are offered.
  - **No wrong property:** a payment cannot be allocated to the wrong property.
  - **Clearer page:** the page is laid out more clearly.

## Users and roles
Unchanged: `canEditAccounting` for import, allocation and manual payments; reading with the existing permissions.

## Flow
1. **Payments page:**
   - At the top a property filter: "All properties" or one property.
   - The list, the open (unallocated) payments and the import refer to the property chosen.
   - The import moves into a dialog behind a button "Import bank statement", so the page starts with the list and its filters. The concept page (item 1) shows the layout.
2. **Import:**
   - The account field lists the accounts linked to the chosen property.
   - Accounts without any link are listed for every property, marked "for all properties".
   - With "All properties" every account is listed, grouped by property.
3. **Allocation:**
   - The search offers only leases and unit accounts of the properties linked to the payment's account.
   - An account without links offers all of them, as today.
   - Suggestions follow the same rule.
4. **Manual payment** (lease account):
   - Gets an optional "Account" field listing the accounts of the lease's property; it is preselected if there is exactly one.
   - The form gets the common layout: date and amount side by side, purpose, a short hint (item 3).
5. **Where accounts are linked to properties:**
   - The existing bank account dialog (Accounting › Payments › bank accounts), field "Used for properties".
   - The property detail page gets a read-only line "Bank accounts" with a link to that dialog, so the link can be found from both sides.
   - The help explains it.

## Edge cases and error cases
- **Allocation outside the account's properties:**
  - The backend rejects it with a problem detail (`PAYMENT_PROPERTY_MISMATCH`, 422).
  - Applies to the API as well, not only the frontend (Q-Z1).
  - Existing allocations stay as they are.
- **Account linked to several properties:** the union of their leases is offered.
- **Unit accounts (condominium owners):** belong to the property of the unit; same rule.
- **Changing an account's links:** allocations already made stay; only new allocations are checked.
- **Payments without account** (manual payments before this change): no check.
- **Demo data:** the dev seed links its accounts to properties so that the rule is visible. The E2E tests that allocate across properties are adapted.

## Data
- **No new table:** `managed_bank_account_property` exists already.
- **`payment.bank_account_id`:** already there for imported payments, now also set by manual payments when an account is chosen.
- **API:**
  - `propertyId` filter on the payments list;
  - `bankAccountId` (optional) in `recordPayment`;
  - lease and unit account search for allocation with `bankAccountId`;
  - the new problem code.

## Acceptance criteria
- [ ] With a property chosen, list, import accounts and allocation offer only what belongs to it; accounts without links appear everywhere.
- [ ] Allocating a payment to a lease of a property not linked to the account fails with `PAYMENT_PROPERTY_MISMATCH` (integration test), also through the API.
- [ ] Manual payment with account selection; the account is preselected when it is the only one.
- [ ] The property detail shows its bank accounts.
- [ ] Hand-calculated test: an import into an account linked to property A, with a payment allocated to a lease of A (open charges and amounts as in requirement 020's example). Allocation to B is rejected, and the balances of A stay right.

## User documentation
- **Help:**
  - "Payments and bank accounts" (both languages): property filter, import dialog, the rule for linked accounts, where accounts are linked;
  - "Properties" (bank accounts line);
  - screenshots.
- **What's new:** "Payment entry by property".
- **Website:** screenshot of the payments page if it is used there.

## Not included
- A bank account per lease.
- Moving existing allocations.

## Open questions
Q-Z1, Q-Z2, see `phase-19.md`.

## Implementation plan
- **Backend:**
  - `PaymentService` checks the property rule on allocation and on suggestions;
  - list filter `propertyId`;
  - `recordPayment` with `bankAccountId` (checked to belong to the lease's property);
  - search endpoint with `bankAccountId`;
  - `ProblemCodes.PAYMENT_PROPERTY_MISMATCH`.
- **Frontend:**
  - payments page with property filter and import dialog;
  - `PaymentAllocationDialog` passes the account;
  - `ManualPaymentDialog` with account;
  - property detail line.
- **Tests:**
  - backend integration (rule, filter, manual payment with account, hand-calculated example);
  - frontend unit tests;
  - E2E `payments.spec.ts` and `charges.spec.ts` adapted.

## Implementation notes (2026-12-01)
- **Rule:** `PaymentService` checks every allocation (by hand, automatic, manual payment with account) against the account's properties; an account without properties is used for all. The import and the suggestions match only the leases and unit accounts of the account's properties. The problem is a `409` with `PAYMENT_PROPERTY_MISMATCH` (the plan said 422; the other payment conflicts are 409 too).
- **Lists:** `listPayments` and `exportPayments` take `propertyId`; `listLeases` takes several `propertyId`s (the allocation search passes the account's properties).
- **Frontend:** property select on the payments page (kept in the address with the list filters), import as `BankStatementImportDialog`, the allocation dialog says when only the account's properties are searched, manual payments choose the account (the only one is preselected), the property page lists its bank accounts with a link to the tab **Bank accounts** (the payments page keeps its tab in the address now).
- **Demo data (deviation):** unchanged. Organization A has one account for all properties, which is the case "used for all"; linking it to one property would break the other demo payments. The rule is covered by the hand-calculated integration test (`PaymentIntegrationTest.paymentsOnAnAccountForOtherPropertiesCannotBeAllocatedToThisLease`).
