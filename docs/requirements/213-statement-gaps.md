# Feature: Statements and taxes – what was planned but not built

- **Phase:** 42 – Planned, not built
- **Status:** Approved (2026-12-15); done
- **Gaps:** L2 (requirement 023), L7 (requirement 071), L17 (requirement 148), L18 (requirement 028), L39 (requirement 030)

## Goal
- **Today:** the owner statement keeps quiet about payments nobody assigned and bills nobody paid; a property sold during the year gives the whole year's depreciation to whoever owns it on 31 December; missing meter readings and a missing oil stock only produce warnings, so a utility statement can be calculated on estimates without anybody deciding that; the WEG annual statement has no hand-calculated test for an owner change and a consumption key.
- **Afterwards:** each of these works as the original requirements planned: the owner statement lists what to check, the depreciation follows the months of ownership, missing readings and stocks stop the utility statement flow until they are fixed or accepted with a note, and the WEG calculation is covered by hand-calculated tests.

## Users and roles
Unchanged:
- **Owner statements:** `ADMIN`, `MANAGER`, `CLERK` and `ACCOUNTANT` calculate; `READONLY` reads (requirement 023).
- **Tax overview:** `FINANCE_READ` reads, `ACCOUNTING_WRITE` enters depreciation data (requirement 071).
- **Utility statements:** `STATEMENT_PREPARE` runs the completeness check and accepts errors with a note (requirement 148).
- **WEG annual statement:** no user-visible change.

## Gaps

### L2 – Owner statement: warnings for unassigned payments and unpaid bills
**Original plan** (requirement 023, line 14): "a check tab lists warnings (unallocated payments of the property, bills without payment, shares not adding up to 1/1)".

**Today:**
- `OwnerStatementCalculator` raises only `NO_OWNER`, `OWNER_SHARES` and `LEASE_SPLIT` (`accounting/OwnerStatementCalculator.java:254`, `:361`, `:370`).
- Income are payments assigned to leases (`OwnerStatementRepository.payments`, line 316), expenses are bills with a paid date (`OwnerStatementRepository.bills`, line 400). An open payment on the property's account and a recorded bill without paid date are left out without a word.
- The help claims the opposite: `help-content/en/owner-statements.md:28` – "The notes list what to check, for example unassigned payments."

**Change:**
- **Open payments:** every payment with status `OPEN` (not assigned to a lease or unit account), booking date in the period, on a bank account linked to the property (`managed_bank_account_property`). Incoming and outgoing: an open outgoing payment may be an unlinked bill or payout. Accounts without any property link are not counted: they would put every orphan payment into every statement.
- **Unpaid bills:** every bill of the property with status `RECORDED`, no paid date and an invoice date up to the end of the period, including older ones still unpaid. For a WEG property only the bills of single units, as `OwnerStatementRepository.bills` already filters (`BILL.UNIT_ID.isNotNull()` for communities).
- **Warnings:** one line per payment (`OPEN_PAYMENT`, params `date`, `amount`, `direction`) and per bill (`UNPAID_BILL`, params `date`, `amount`, `billId`). The params hold no personal data, as the `Warning` record requires (no names, no purpose). At most 20 lines of each kind; beyond that one line `OPEN_PAYMENTS_MORE` / `UNPAID_BILLS_MORE` with `count`.
- **Links:** the payment lines link to Accounting › Payments, tab "All payments", filtered by status Open, the property and the period (the existing list filters `status`, `propertyId`, `from`, `to`). The bill lines link to Accounting › Bills filtered by property and the year of the invoice.
- **The figures do not change.** The warnings are information; finalizing is still possible.
- **Final statements:** keep the warnings of their last calculation (stored in `owner_statement.warnings`, no migration).

**Hand-calculated example** (statement Q1 2027, Lindenhof):
- Income 3,600.00, expenses 1,190.00 – unchanged by the warnings.
- Open incoming payment of 450.00 on 15.02.2027 on the Lindenhof account → line "Payment of 450.00 € received on 15.02.2027 is not assigned – it is not in the statement."
- Bill of 20.03.2027 over 238.00 € without payment → line "Bill of 20.03.2027 over 238.00 € is not paid – it is not in the statement."
- An open payment of 99.00 € on an account linked only to another property → no line.

### L7 – Tax overview: depreciation of a property sold during the year
**Original plan** (requirement 071, line 59): "Property sold during the year: income and expenses up to the sale; AfA by months."

**Already done:** income and expenses are split by the ownership share on the day of each payment (`TaxOverviewService.share`, line 241). A seller's ownership ends the day before the transfer of benefits and burdens (`sales/SalePlan.java:11`), so the seller already gets income and expenses up to the sale and the buyer from it.

**Today (gap):**
- The depreciation of a building is shared by the ownership on **31 December** (`finance/TaxOverviewService.java:171`: `share(…, last)`). The seller gets nothing for the months before the sale, the buyer gets the whole year – computed from the seller's purchase price.
- Modernization is shared by the share on its paid date (line 137) and then depreciated every year for that owner, also after the sale.
- `TaxOverviewServiceTest` has no case with a sale.

**Change – month rule (see Q213.1):**
- **The owner's months:** a month counts for an owner if they held a share of the whole property on at least one day of it; if the share changed within the month, the highest share of that month counts. In the year of acquisition of the building data, months before the month of acquisition do not count (as today, § 7 (1) sentence 4 EStG).
- **The owner's depreciation of a year** = yearly amount × (sum of the owner's monthly shares) ÷ 12, rounded half up to cents per building and once for the modernization.
- So the seller gets the months up to and including the month of the transfer, the buyer the months from the month of the transfer. With a transfer on the 1st of a month (the usual notarial practice) the months do not overlap.
- Source: § 7 (1) sentence 4 and (4) EStG; R 7.4 (8) EStR: in the year of a sale only the part of the yearly amount that falls on the time between the start of the year and the sale. Practice counts whole months, the month of the sale included.
- **Modernization:** the depreciation of a modernization bill uses the same monthly shares of the overview's year, instead of the share on its paid date.
- **Buyers (Q213.2):** the building data describe one acquisition. A buyer from a recorded sale (`sale`/`sale_buyer` of the property, transfer after the acquisition date of the data) gets no depreciation from them. The building row says "Acquired on 15.04.2026 – the depreciation of your own purchase price is not calculated here." Modernization paid before the buyer's transfer is not theirs either; modernization paid later is shared by their months as above.
- **Property without ownership records** or the overview for "The organization": unchanged (full amounts, all months from the acquisition).

**Hand-calculated example** (test `TaxOverviewServiceTest.saleSplitsDepreciationByMonths`):
- **Building:** acquired 01.03.2015, 450,000.00 incl. incidental costs, land 90,000.00, completed 1972 → rate 2 %, yearly 7,200.00 (600.00 a month).
- **Owners in 2026:** A 1/2 and B 1/2 since 2015. A sells their 1/2 to C, transfer 15.04.2026 (A's ownership ends 14.04.2026, C owns 1/2 from 15.04.2026).
- **Modernization:** a bill of 20,000.00 paid on 10.03.2025 → 20,000.00 × 2 % = 400.00 a year.

| Owner | Months × share 2026 | Building AfA 2026 | Modernization 2026 | Today (building / modernization) |
|---|---|---|---|---|
| A (seller) | Jan–Apr: 4 × 1/2 = 2 | 7,200.00 × 2 ÷ 12 = **1,200.00** | 400.00 × 2 ÷ 12 = 66.666… → **66.67** | 0.00 / 200.00 |
| B | Jan–Dec: 12 × 1/2 = 6 | 7,200.00 × 6 ÷ 12 = **3,600.00** | 400.00 × 6 ÷ 12 = **200.00** | 3,600.00 / 200.00 |
| C (buyer) | – (own purchase, Q213.2) | **0.00** with the hint | **0.00** (paid before C's transfer) | 3,600.00 / 0.00 |

- **Transfer on 1 July instead:** A's last day is 30.06 → Jan–Jun: 6 × 1/2 = 3 → 7,200.00 × 3 ÷ 12 = 1,800.00.
- **2027:** A has no months → 0.00 for the building and the modernization (today: still 200.00 modernization).

### L17 – Completeness: missing meter readings are errors
**Original plan** (requirement 148):
- Line 15: "Meter readings: missing readings at the start and end of the period and at each change of tenant, per meter (error for meters used by a key)."
- Line 23: "Meter replaced in the period: readings of the old meter's removal and the new meter's installation are required instead of start/end."

**Already done:** a unit without any reading is an error (`MISSING_CONSUMPTION`, `StatementCompleteness.java:68`).

**Today (gap):**
- A missing reading at the start, the end, a change of tenant, a removal or an installation is interpolated or extrapolated by days (`property/Consumption.java:91`, decision 39). It surfaces only as `ESTIMATED_CONSUMPTION`, a **warning** (`StatementCompleteness.java:69`). `INTERIM_READING_MISSING` (heating) is a warning too (line 70).
- `Consumption.Result` only knows "estimated or not", not which date was missing or by how far.
- The help describes today's behaviour: `utility-statements.md#step-2` ("estimated by days (warning)") and `meters.md#consumption`.

**Change (see Q213.3 and Q213.4):**
- **Which dates need a reading:** per meter used by a consumption key or the HeizkostenV calculation – the start and the end of the period, every change of occupant (move-in, move-out, vacancy), and for a meter replaced in the period its removal and the new meter's installation instead of start/end.
- **When a reading counts as missing:** when the nearest real reading of that meter is more than **7 days** away from the date needed (Q213.4). Within 7 days the value is interpolated as today and stays a warning (`ESTIMATED_CONSUMPTION`). A reading marked "estimated (device failed)" with a reason counts as a reading (§ 9a HeizkostenV, as today).
- **Severity:** a missing reading is the new finding `READING_MISSING`, an **error** in the group "Meter readings", one per meter and date, with the params `meter` (number), `date` and `kind` (`START`, `END`, `CHANGE`, `REMOVAL`, `INSTALLATION`).
- **Errors are handled as all errors of step 2:** fixed (record the reading, request it from the tenants) or accepted with a note. After acceptance the calculation interpolates by days as today (decision 39). See Q213.3.
- **Heating:** `INTERIM_READING_MISSING` stays a warning: § 9b (2) HeizkostenV itself provides the split by degree days when no interim reading exists. A heating meter whose reading at a change is missing by more than 7 days gets the `READING_MISSING` error as well.
- **WEG annual statement:** unchanged (it uses its own check list, requirement 030).

**Example** (taken from `meters.md#consumption`):
- Water meter of WE 03: 120.000 m³ on 01.01., 170.000 m³ on 31.12.; move-out on 30.06. without reading.
- The nearest reading to 30.06. is 180 days away → error `READING_MISSING` (kind `CHANGE`, date 30.06.).
- Accepted with the note "Tenant moved out without handover": 50.000 × 180 ÷ 364 = 24.725 m³ until 30.06., as today.
- With a reading on 03.07. (3 days after the move-out) → no error; the value of 30.06. is interpolated between 01.01. and 03.07. and the warning `ESTIMATED_CONSUMPTION` stays.

### L18 – Completeness: missing fuel stock is an error
**Original plan** (requirement 028, line 36): "Fuel stock missing for oil → error in the check tab; no calculation."

**Today:**
- `StatementService.heatingInput` (line 674) adds `FUEL_STOCK_MISSING` when the opening or closing stock of oil or pellets is missing; the fuel bills of the period are then taken as they are.
- `StatementCompleteness` rates it a **warning** (line 80).

**Change (see Q213.3):**
- `FUEL_STOCK_MISSING` becomes an **error** in the group "Heating", for oil and for pellets (both are valued from the stock).
- As every error it is fixed (record the stock of the day before the period or its first day, and of its last day or the day after) or accepted with a note.
- "No calculation" is read as "the flow does not continue": without acceptance step 2 blocks. With an accepted note the calculation uses the fuel bills of the period, as today. A calculation that is impossible even after a conscious decision would leave the landlord without any statement, for example when nobody measured the tank at the start.
- Fix button: "Open heating" (the property's heating box with the fuel stocks).

### L39 – WEG annual statement: tests for owner change and consumption key
**Original plan** (requirement 030, line 45): "calculator unit tests with the reference example and further hand-calculated cases (key change, rounding, credit, owner change, consumption key)".

**Already done:** `CommunityStatementCalculatorTest` covers the reference example, rounding, key change, credit with direct costs, undistributed line and reserve. The owner change logic exists in `CommunityStatementService` (lines 404–433: advances of all accounts of the unit count, the account at the resolution owes the settlement, former owners are listed, decision 110).

**Today (gap):** no test for the owner change and none for the consumption key.

**Change (tests only, no change of behaviour):**
- **Consumption key** (`CommunityStatementCalculatorTest.consumptionKey`): water 2,000.00 by consumption, W1 41.000 m³, W2 35.000, W3 35.000, W4 9.000 (total 120.000):
  - 2,000.00 × 41 ÷ 120 = 683.333… → 683.33; × 35 ÷ 120 = 583.333… → 583.33 (twice); × 9 ÷ 120 = 150.00;
  - sum 1,999.99, the 0.01 goes to the largest basis W1 → **683.34 / 583.33 / 583.33 / 150.00**, total basis 120.000, key `CONSUMPTION`.
- **Owner change** in the calculator (`CommunityStatementCalculatorTest.ownerChangeCountsTheAdvancesOfBothOwners`): reference example 2027, W2 sold on 01.07.2027:
  - old owner: due 6 × 250.00 = 1,500.00, paid 1,500.00; new owner: due 1,500.00, paid 1,250.00;
  - the unit's advances due 3,000.00, paid 2,750.00;
  - settlement W2 3,150.00 − 3,000.00 = **150.00**, as in the reference example; the open 250.00 is not part of it.
- **Owner change through the service** (`CommunityStatementIntegrationTest.ownerChangeChargesTheOwnerAtTheResolution`), because the split by unit accounts happens in the service, not in the pure calculator:
  - same figures with two unit accounts of W2;
  - finalizing charges 150.00 to the new owner's account;
  - the unit statement lists the former owner with due 1,500.00 and paid 1,500.00;
  - the asset report shows the 250.00 as an open claim of the new account.

## Implementation plan
1. **L2 – backend:**
   - `OwnerStatementRepository.openPayments(propertyId, from, to)` and `unpaidBills(propertyId, to)` (date, amount, direction or bill id);
   - `OwnerStatementCalculator.Input` gets `openPayments` and `unpaidBills` (the shorter constructors pass empty lists, so existing tests stay);
   - the calculator adds `OPEN_PAYMENT`, `UNPAID_BILL`, `OPEN_PAYMENTS_MORE`, `UNPAID_BILLS_MORE`;
   - `OwnerStatementService.calculate` passes the lists.
2. **L2 – frontend:**
   - `owner-statement-page.html`: warning lines with formatted `date`/`amount` and the links of the new codes;
   - i18n `ownerStatements.warnings.*` en/de.
3. **L7 – backend:**
   - `Depreciation.monthsShare(…)`, pure: the monthly shares of an owner in a year from the `Share` list and the month of acquisition;
   - `Depreciation.ofOwner(yearly, monthsShare)`;
   - `TaxOverviewService.overview` uses them for buildings and modernization;
   - `TaxOverviewRepository.saleTransfers(propertyId)` (buyer contact, transfer date) for buyers;
   - `BuildingDepreciation` gets `ownAcquisitionDate` (nullable);
   - OpenAPI regenerated.
4. **L7 – frontend:** `tax-overview-page.ts` shows the hint for `ownAcquisitionDate` in the building row; i18n `taxOverview.depreciation.ownAcquisition` en/de.
5. **L17 – backend:**
   - `Consumption.MeterReadings` gets the meter id and number (`MeterRepository` lines 229 and 238);
   - `Consumption.Result` gets `gaps` (date, kind, meter, days to the nearest real reading);
   - `StatementCalculator.Warning` gets `params`, `StatementCalculator.consumption` (line 598) and the HeizkostenV meter values add `READING_MISSING` for gaps over `Consumption.READING_TOLERANCE_DAYS = 7`, keeping `ESTIMATED_CONSUMPTION` for the others;
   - `StatementCompleteness`: rule `READING_MISSING` → READINGS/ERROR, and the subject includes meter and date;
   - fix "Record reading" opens the reading dialog for that meter with the date filled in.
6. **L18 – backend:** `StatementCompleteness` rule `FUEL_STOCK_MISSING` → HEATING/ERROR; fix link to the heating box of the property.
7. **L17/L18 – frontend:** i18n `statements.warnings.READING_MISSING` (with meter, date and kind) and the completeness fix button.
8. **L39 – tests:** the three tests above.
9. **Demo data and E2E:** check that the demo runs of Lindenhof (readings on 01.01. and 31.12., gas heating) produce no new error, so `e2e/statements.spec.ts`, `e2e/statement-sending.spec.ts` and the help screenshots stay valid; otherwise add the missing demo readings in a changeset `NNNN-dev-seed-readings.xml`.
10. **Help, "What's new"** (see below).

## Tests
- `OwnerStatementCalculatorTest`: open payments and unpaid bills become warnings, the figures stay; more than 20 → the "more" line.
- `OwnerStatementIntegrationTest`: the example above, payment on another property's account not listed, WEG unit filter.
- `DepreciationTest`: monthly shares (transfer on the 15th and on the 1st, share changed within a month, year of acquisition).
- `TaxOverviewServiceTest.saleSplitsDepreciationByMonths`: the table above for A, B and C, and 2027.
- `TaxOverviewIntegrationTest`: a recorded sale through the API gives the buyer the hint.
- `ConsumptionTest`: the gaps (start, end, change, removal, installation, reading within and beyond 7 days, extrapolation).
- `StatementCalculatorTest`: `READING_MISSING` vs `ESTIMATED_CONSUMPTION`.
- `StatementCompletenessTest`: `READING_MISSING` and `FUEL_STOCK_MISSING` are blocking errors; accepted with a note they no longer block.
- `StatementIntegrationTest`: the move-out example blocks step 2 and calculates 24.725 m³ after acceptance; the oil property without stock blocks.
- `CommunityStatementCalculatorTest` and `CommunityStatementIntegrationTest`: the L39 cases.
- Vitest: `owner-statements.spec.ts` (new lines and links), `tax-overview.spec.ts` (hint), `statements.spec.ts` (error with meter and date).

## Acceptance criteria
- [ ] Given an open payment of 450.00 € on the property's account in the period, when the owner statement is calculated, then the check lists it and the figures are unchanged.
- [ ] Given a recorded bill without paid date with an invoice date up to the end of the period, then the check lists it.
- [ ] Given the sale example, then the 2026 depreciation is A 1,200.00 + 66.67, B 3,600.00 + 200.00, and C 0.00 with the hint.
- [ ] Given a move-out without a reading within 7 days, then step 2 shows an error for that meter and date and blocks until it is fixed or accepted with a note.
- [ ] Given an oil or pellet heating without opening or closing stock, then step 2 shows an error and blocks until it is fixed or accepted with a note.
- [ ] `CommunityStatementCalculatorTest` contains the consumption key (683.34 / 583.33 / 583.33 / 150.00) and the owner change (W2 settlement 150.00), the integration test the charge to the new owner.

## User documentation
- **`owner-statements.md#create`** (de/en): the notes list unassigned payments on the property's accounts and unpaid bills, with what to do. Screenshot `owner-statements-page.png` only if the demo statement shows such a note.
- **`owner-statements.md#good-to-know`:** a payment on an account used for several properties appears in each of their statements.
- **`tax-overview.md#depreciation`** (de/en): new paragraph "Sale during the year" with the month rule and the example (A 1,200.00, B 3,600.00); the buyer's own purchase is not calculated. **`#legal`:** R 7.4 (8) EStR added. Hidden source comment with the new decision.
- **`utility-statements.md#step-2`** (de/en): the row "Meter readings" says "readings missing at the start, the end, a change of tenant or a meter replacement – more than 7 days away (error); estimated by days within 7 days (warning)"; the row "Heating" lists the missing fuel stock among the errors. Screenshot `utility-statements-step-2.png` is regenerated if the demo shows a changed finding.
- **`meters.md#consumption` and `#replace`** (de/en): when a missing reading is an error, and that it can be accepted with a note.
- **`heating-costs.md`** (fuel stock paragraph): a missing stock stops the statement until it is entered or accepted.
- **"What's new"** (one entry for the package): the owner statement names unassigned payments and unpaid bills; the tax overview splits the depreciation in the year of a sale; missing readings and fuel stocks must be fixed or accepted before a utility statement is calculated.
- **Website:** the feature list already names owner statements, the tax overview and the completeness check → label `no-website`.

## Not included
- Depreciation data per owner (the buyer's own purchase price), see Q213.2.
- Changing the HeizkostenV calculation itself, for example treating a reading 2 days after a change as an interim reading. The heating split stays as decided in requirement 028.
- The same reading errors in the WEG annual statement.
- Blocking the owner statement because of open payments or unpaid bills.

## Open questions
- **Q213.1 – Which months of the year of a sale count for whom?**
  - (a) The seller every month in which they owned on at least one day, the month of the transfer included; the buyer from the month of the transfer (§ 7 (1) sentence 4 EStG). With a transfer in the middle of a month both count that month.
  - (b) The seller only the months before the month of the transfer, so that the months add up to twelve.
  - **Recommendation: (a).** It is the usual practice for R 7.4 (8) EStR ("time between the start of the year and the sale", counted in whole months, the month of the sale included). With the usual transfer on the 1st of a month there is no overlap.
- **Q213.2 – What does the buyer get from the building's depreciation data?**
  - (a) Nothing: the data describe the seller's acquisition, the buyer's basis is their own purchase price. The building row says so, and modernization paid before the transfer is not the buyer's.
  - (b) Depreciation data per building **and owner**, so the buyer can enter their own purchase (new column, dialog per owner) – larger, new scope.
  - (c) As today: the buyer continues with the seller's data (only right for inheritance and gifts, § 11d EStDV).
  - **Recommendation: (a)** now; (b) as a later requirement if managers keep the buyers as clients. A new owner without a recorded sale (for example an heir entered by hand in the ownerships) continues with the data, which fits § 11d EStDV.
- **Q213.3 – Do missing readings and a missing fuel stock really block the utility statement?**
  - (a) Error that blocks step 2 until it is fixed or accepted with a note (like all other errors of decision 388); after acceptance the calculation estimates by days or uses the fuel bills, as today.
  - (b) Hard block without acceptance: no statement until the reading or stock is entered.
  - (c) Keep the warning.
  - **Recommendation: (a).** It makes somebody decide and write down why, as the original plan wants. (b) would leave landlords without a statement when a tenant moved out without handover or nobody measured the tank. The statement deadline (§ 556 (3) BGB) still has to be met.
- **Q213.4 – How far may a reading be from the date it is needed before it counts as missing?**
  - (a) 0 days: only a reading on the exact day.
  - (b) 1 day: the day before or after (e.g. 31.12. for 01.01.).
  - (c) **7 days**.
  - (d) 14 days.
  - **Recommendation: (c) 7 days.** Readings at a handover are often a few days off the move-out date, and interpolating a few days changes the consumption only slightly. (a) and (b) would turn many correct statements into errors; with (d) estimates over two weeks would pass without a decision.

## Decisions (2026-12-15)
All open questions answered as recommended: Q213.1 → decision 601, Q213.2 → decision 602, Q213.3 → decision 603, Q213.4 → decision 604.

## Implementation notes
- **L18 test:** the oil property without stock is tested in `HeatingStatementIntegrationTest.oilWithoutStockBlocksUntilAccepted`, not in `StatementIntegrationTest`, because the heating setup helpers live there. It checks the blocking error, the acceptance with a note and the calculation with the fuel bills (2,400.00).
- **L17, meters without any reading:** a meter in use without any reading now adds `READING_MISSING` for its start and end (no distance to a reading) beside the existing `MISSING_CONSUMPTION` error of the unit, so step 2 names the meter. A segment whose readings are all missing no longer adds `ESTIMATED_CONSUMPTION` on top.
- **L17, heating:** `READING_MISSING` is added for the heating and hot-water meters of the units; a building heat meter for hot water is not checked (it has no change of occupant).
- **L17, fix button:** the "Record reading" button opens the readings dialog of the meter with the date filled in only for users with `METER_READING_WRITE`; others keep the link to the unit.
- **Texts:** `ESTIMATED_CONSUMPTION` and `FUEL_STOCK_MISSING` were reworded to say "within 7 days" and "accept that the fuel bills of the period are used".
- **Demo data (plan item 9):** the demo run of Lindenhof for the previous year got two new errors (WE 03, heat cost allocator and hot water meter, move-out at the end of September). Changeset `0160-dev-seed-readings.xml` adds a move-out reading, interpolated by days, for every meter of an ended Lindenhof lease without a reading within 7 days. With it the heating split of WE 03 uses the reading instead of degree days, so the warning `INTERIM_READING_MISSING` is gone from the demo run as well; the screenshots of steps 2, 4, 5 and 6 and of the plausibility check were regenerated.
- **Owner statement screenshot:** the demo statement of Lindenhof lists twelve unpaid demo bills, so `owner-statements-page.png` was regenerated.
