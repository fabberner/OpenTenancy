# Feature: WEG community, budget and house money

- **Phase:** 6 – Portals and extensions, item 3
- **Status:** Done

## Goal
Management companies also manage owners' associations (Wohnungseigentümergemeinschaft, WEG): the community of all owners of a divided property. They need the units with their co-ownership shares, a yearly budget (Wirtschaftsplan) that determines each owner's monthly house money (Hausgeld), and the collection of house money and special levies with the existing payment matching and dunning. This is the base of the annual statement (item 4), the meetings (item 5) and the owner portal (item 6).

## Users and roles
`CONDOMINIUM_WRITE` (new; ADMIN, MANAGER, CLERK) maintains community, shares, keys and budget drafts; `ACCOUNTING_APPROVE` (ADMIN, MANAGER, ACCOUNTANT) activates a resolved budget, charges special levies and approves dunning; every role reads.

## Flow (main scenario)
1. **Community:** on a property the user switches on "Condominium (WEG)" and enters the community name (e.g. "WEG Ahornweg 5"), the total of co-ownership shares from the declaration of division (e.g. 1,000), the voting principle (head, unit or share; used in item 5), the community bank account(s) (managed bank accounts in the community's name, requirement 008) and per unit its co-ownership share (MEA). Owners are the unit owners from `Ownership` (requirement 004).
2. **Allocation keys:** per cost type used by the community a key – MEA (default), units, area, consumption (meters), direct – valid from a date, optionally with the resolution that changed it.
3. **Budget (Wirtschaftsplan):** for a calendar year the user lists expected costs per cost type (with key), the management fee (per unit and month, or total) and reserve contributions per reserve (e.g. "Erhaltungsrücklage", by MEA); the preview shows per unit the year total and the monthly house money (reference example in `phase-6.md`: W1 295.00, W2 250.00, W3 250.00, W4 205.00). The draft becomes the proposal of a meeting (item 5).
4. **Activation:** once resolved, the user records the resolution (link to the register entry, or date and number until item 5 exists) and activates the budget from a month on; house money charges are generated monthly on the unit accounts, due on the 3rd working day. "Continues until a new budget" is a flag of the resolution.
5. **Unit accounts:** per unit and owner period an account with payment reference (W-000001); charges (house money, special levies, settlement amounts of item 4), payments and balance like the rent account; incoming payments are matched by reference or IBAN to unit accounts as to leases (requirement 008); dunning works on unit accounts (letters to the owner, requirement 009).
6. **Special levy (Sonderumlage):** amount, purpose, key, due date, resolution → one charge per unit for the current owners.
7. **Owner change:** the user enters the transfer date (land register); the account of the former owner ends, a new one starts; charges after the date go to the new owner; arrears stay.

## Rules
- A WEG property's units must all have a share (MEA); the sum must equal the total from the declaration of division, otherwise the budget cannot be activated (warning in the community view).
- A unit can have several owners (shares, requirement 004): the unit account belongs to all of them jointly (they are jointly liable); letters go to all owners of the unit (one letter, all names) unless one is marked as recipient.
- House money = sum over the budget's lines of the unit's share by key ÷ 12, rounded half-up to cents per month; the year total of the unit is the monthly amount × 12 (rounding differences of the year stay with the community and show up in the annual statement).
- The budget is per calendar year; a new budget replaces the old one from its activation month; already generated charges are not changed (corrections as manual charges with reason).
- Without a new budget and without "continues" flag no charges are generated from January; a task reminds the responsible user in December.
- Rental management in the same property (single units let for their owners) keeps working; how the house money of such units appears in owner statements is item 6 / Q27.

## Edge cases and error cases
- Unit without owner → house money cannot be activated; the community view lists the unit.
- Owner change in the middle of a month → the charge of that month stays with the owner on its due date (no proration); the user can correct by a manual charge.
- Payment to the community account without matching reference → stays unassigned (requirement 008).
- Budget with zero total → validation error.
- Archived property → community read-only.

## Data
- **Community:** `propertyId` (one per property), `name`, `totalShares`, `votingPrinciple` (HEAD, UNIT, SHARE), `managementStart`, `managementEnd`.
- **Unit:** new `coOwnershipShare` (MEA; numeric, e.g. 300).
- **CommunityKey:** `communityId`, `costTypeId`, `allocationKey` (CO_OWNERSHIP_SHARE, UNITS, AREA, CONSUMPTION, DIRECT), `validFrom`, `resolutionId`.
- **Budget:** `communityId`, `year`, `status` (DRAFT, ACTIVE, REPLACED), `activeFrom`, `continues`, `resolutionId`; **BudgetLine:** `costTypeId` or `reserveId` or fee, `amount`, `allocationKey`; **BudgetUnitAmount:** per unit year total and monthly house money (stored on activation).
- **Reserve:** `communityId`, `name`, `openingBalance`, `openingDate`.
- **UnitAccount (ADR-020):** `communityId`, `unitId`, `reference`, `validFrom`, `validTo`, owners via Ownership of the period.
- **Charge:** exactly one of `leaseId` or `unitAccountId`; new types HOUSE_MONEY, SPECIAL_LEVY, SETTLEMENT; **Payment:** `unitAccountId` as alternative to `leaseId`; **DunningNotice:** `unitAccountId` alternative.

## Implementation plan
- **ADR-020** "House money on unit accounts": charges, payments and dunning get a debtor that is either a lease or a unit account (check constraint: exactly one); every existing query that means rents filters `lease_id IS NOT NULL`; a `Debtor` value type in `accounting` replaces raw lease IDs where both apply (matching, dunning, account view). Alternative considered: separate tables for house money – rejected because payment import, matching and dunning would be duplicated.
- **Backend (new module `condominium` + `accounting`):** changesets (community, unit share, keys, budget, reserves, unit accounts; debtor columns on charge, payment, payment allocation views, dunning); `CommunityService`, `BudgetCalculator` (pure; reference example plus rounding cases), `BudgetService` (draft, preview, activate), `HouseMoneyGenerator` in the nightly charge job (requirement 007), `SpecialLevyService`; payment matching extended by unit account references; dunning letters to owners; controllers `/communities`, `/communities/{id}/budgets`, `/communities/{id}/unit-accounts`, `/unit-accounts/{id}/account`; permission `CONDOMINIUM_WRITE`; `RolePermissions`.
- **Frontend:** property tab "Community" (settings, shares, keys, reserves), budgets page with preview table per unit and activation, unit accounts list and account view (reused rent account component), special levy dialog, owner change dialog; payments allocation dialog searches unit accounts too; i18n en/de.
- **Tests:** `BudgetCalculatorTest` (reference example, rounding), integration tests (activation generates monthly charges, owner change, special levy, payment matching by W-reference, dunning of a unit account, isolation, permissions, existing rent flows unchanged), coverage tests for new tables; Vitest; E2E: create community for the demo WEG, activate budget, see charges, match a payment.
- **Demo data:** property "Ahornweg 5" (WEG, 4 flats, MEA 300/250/250/200, owners incl. `owner.a`), budget 2027 as in the reference example, active, with house money charges and payments.

## Acceptance criteria
- [x] The reference budget gives monthly house money 295.00 / 250.00 / 250.00 / 205.00.
- [x] An activated budget generates house money charges monthly; payments with the unit reference are matched automatically.
- [x] Owner changes split the unit account at the transfer date; arrears stay with the former owner.
- [x] Special levies are charged by key to the current owners.
- [x] Rent charges, payments and dunning behave as before.

## Implementation notes
- **Database** (changeset `0053`): `community` (one per property), `reserve`, `budget` (one per community and year), `budget_line`, `budget_unit_amount` (stored on activation), `unit_account` (reference `W-000001`, unique per organization), `special_levy`; debtor columns `unit_account_id` on `charge`, `payment` and `dunning_notice` with check constraints (ADR-020); charge types HOUSE_MONEY, SPECIAL_LEVY, SETTLEMENT (negative amounts only for SETTLEMENT); one house money charge per unit account and month (unique index). Demo data `0054`: "Ahornweg 5" with W1–W4, MEA 300/250/250/200, four owners (`owner.a@example.com` for item 6), reserve and the reference budget, active and continuing.
- **Deviations from the plan:**
  - Co-ownership shares are not a new unit column but the existing allocation values of the unit with key CO_OWNERSHIP_SHARE (requirement 011), so statements and budgets use the same figures; the community page shows them and warns if they do not add up.
  - No separate `CommunityKey` table: budget and special levy lines carry their key (CO_OWNERSHIP_SHARE, UNITS, AREA); keys of cost types for the annual statement come with item 4 from the existing allocation rules.
  - Resolutions are recorded as date and reference until item 5 (register).
  - The demo budget is for the current year (not 2027), so house money charges exist right after the start (`app.condominium.generate-on-start` in profile `dev`).
  - The house money is generated by its own nightly job (`CondominiumJob`, 02:45, ShedLock `house-money`) instead of inside the rent charge job.
  - No December reminder task "budget missing" (follows with item 5, where the budget resolution is prepared).
- **Accounting:** `Debtor` (lease or unit account) is used by payment matching (`W-` and `M-` references), allocation, credit allocation and dunning; `UnitAccountLedger` charges house money, levies and settlements and builds the account. Dunning letters of unit accounts are stored as documents of the unit and emailed to the owners of the account; the dunning fee is a charge of the unit account. Open items and the dashboard still list leases only; the manual payment search finds leases, unit accounts are offered as suggestions by reference, name or amount.
- **Vacancy:** units of a WEG property count as vacant only if they ever had a lease (`VacancyQuery`), so owner-occupied flats are not reported.

## Not included
Annual statement (item 4), meetings and resolutions (item 5, until then resolutions are recorded as date and number), SEPA direct debit of house money, interest on arrears, hardship rules, sub-communities (Untergemeinschaften), mixed-use VAT, loans of the community.

## Open questions
Q15–Q19 – see `phase-6.md`.
