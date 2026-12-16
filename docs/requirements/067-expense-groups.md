# Feature: Expense groups for costs that are not passed on

- **Phase:** 12 – Reports and landlord finances, item 2
- **Status:** Done (2026-11-28)

## Goal
- **All costs recorded:** landlords record all costs of a property as bills, not only the costs passed on to tenants. Repairs, management fees, bank charges or legal costs get their own cost types.
- **Grouping:** reports (repair cost development, finances) and the tax overview can group these costs.

## Users and roles
- **Cost types:** maintained as today by users with `ACCOUNTING_SETTINGS`.
- **Bills:** recorded as today by users with `ACCOUNTING_WRITE` and `MASTER_DATA_WRITE`.

## Flow (main scenario)
1. **Settings › Cost types:** the catalogue gets a column **Expense group** and a filter by group.
2. **New shipped cost types:** they are not apportionable and use the key "Direct assignment" only for statements, where they are never included.

   | Code | Name (de) | Expense group |
   |---|---|---|
   | `MAINTENANCE` | Instandhaltung und Reparaturen | Maintenance |
   | `MODERNIZATION` | Modernisierung (Herstellungsaufwand) | Modernization |
   | `MANAGEMENT_FEE` | Verwaltungskosten | Management |
   | `INSURANCE_NOT_APPORTIONABLE` | Versicherungen (nicht umlagefähig) | Insurance |
   | `BANK_CHARGES` | Kontoführung und Bankgebühren | Financing |
   | `LEGAL_ADVICE` | Rechts- und Beratungskosten | Legal and advice |
   | `TRAVEL` | Fahrtkosten | Other |
   | `OTHER_EXPENSES` | Sonstige Ausgaben | Other |
3. **Existing BetrKV cost types** get the expense group "Operating costs"; heating and hot water get "Heating".
4. **Own cost types** choose a group, with the default "Other" for existing own types.
5. **Tax category:** each cost type gets a tax category, which the tax overview uses (requirement 071).
   - **Defaults:** operating costs → "Umlagefähige Betriebskosten"; maintenance → "Erhaltungsaufwand"; modernization → "Herstellungskosten (AfA)", not deductible at once; management → "Verwaltungskosten"; financing → "Geldbeschaffungs- und Kontoführungskosten"; property tax (BetrKV 01) → "Grundsteuer"; insurance → "Versicherungen"; others → "Sonstige Werbungskosten".
   - Changeable per cost type.
6. **Bill form:**
   - the cost type select groups the cost types by expense group;
   - for maintenance bills linked to a ticket, the ticket is suggested (existing link).

## Rules
- **Groups** = `OPERATING`, `HEATING`, `MAINTENANCE`, `MODERNIZATION`, `MANAGEMENT`, `INSURANCE`, `FINANCING`, `LEGAL`, `OTHER` (enum; names translated).
- **Not apportionable:** cost types of the groups maintenance, modernization, management, financing, legal and other cannot be marked apportionable, and the statement never uses them. The check is in the cost type form and in the statement calculation.
- **Organization trigger:** `seed_cost_types` adds the new types for new organizations. A changeset adds them to existing organizations, without touching changed names.
- **Loan interest and repayment** are not bills: they come from the loans (requirement 070).

## Edge cases and error cases
- **Own cost type marked apportionable** and changed to group "Maintenance": the form refuses with "Maintenance costs cannot be passed on to tenants". Existing bills with an apportionable amount above 0 block the change.
- **Code collision:** an organization already has an own cost type with one of the new codes. Codes are unique per organization, so the migration uses the existing one and only sets the group.

## Data
- `cost_type.expense_group varchar(20) NOT NULL` with the backfill above.
- `cost_type.tax_category varchar(30) NOT NULL` with defaults by group.
- Updated trigger `seed_cost_types`.

## Implementation plan
- **Backend:**
  - enums `ExpenseGroup` and `TaxCategory` in `accounting`;
  - `CostTypeService` validation;
  - `StatementCalculator` ignores groups that are never apportionable (defence in depth);
  - API fields.
- **Liquibase:** changeset with columns, backfill, new cost types per organization, trigger update; dev seed bills for maintenance and management (part of the history changeset of requirement 068).
- **Frontend:** cost type list column and filter, form fields, grouped select in the bill form, Transloco de/en.
- **Tests:**
  - migration test (existing organization gets the types and groups, changed names stay);
  - validation (maintenance cannot be apportionable);
  - the statement ignores a maintenance bill;
  - Vitest;
  - E2E: record a maintenance bill.

## Acceptance criteria
- [ ] Given an existing organization, after the migration, then the catalogue has the eight new cost types and every cost type has a group and a tax category.
- [ ] Given a cost type of group "Maintenance", then it cannot be marked apportionable.
- [ ] Given a maintenance bill of 1.200,00 € in the statement period, when the statement is calculated, then it does not appear in any tenant's statement.
- [ ] Given the bill form, then the cost types are grouped by expense group.

## User documentation
- **Help:**
  - `cost-types.md` gets a new section `#expense-groups` with the table of groups and tax categories (screenshot of the list updated);
  - `bills.md#create` gets a sentence on the groups.
- "What's new".

## Implementation notes
- **Groups that can be passed on:** only `OPERATING` and `HEATING`. The check is in three places: a database constraint on `cost_type`, `CostTypeService` (`NotApportionableGroup`) and `BillService` (an apportionable amount above 0 is refused for the other groups). The utility statement reads only bills of the two groups (`StatementRepository.bills`).
- **Insurance:** the insurance of § 2 no. 13 BetrKV stays in the group "Operating costs" with the tax category "Insurance". The group "Insurance" holds the shipped type "Insurances (not apportionable)".
- **Backfill of own cost types:** a type is "Operating costs" if it is apportionable by default or has bills with an apportionable amount, otherwise "Other". This deviates from the plan ("Other" for all own types): there, bills already passed on would have dropped out of the statements.
- **No code collisions:** own cost types have generated codes (`CUSTOM_…`), so the new shipped codes cannot collide with them.
- **Not built:** the ticket suggestion in the bill form. Bills keep the existing manual link to a ticket.
- **List hint:** the hint above the cost type list now names the costs of the landlord too.

## Not included
- VAT handling (roadmap "Later").
- A chart of accounts. DATEV mapping stays as it is; the new cost types get DATEV accounts by the existing mapping screen.
