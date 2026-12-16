# Feature: WEG annual statement and asset report

- **Phase:** 6 – Portals and extensions, item 4
- **Status:** Done

## Goal
After each year the management prepares the annual statement (Jahresabrechnung, § 28 (2) WEG): the community's income and expenses, allocated to the units by their keys, and per unit the settlement amount (Abrechnungsspitze) – the difference between the allocated costs and the advances due – on which the owners resolve. With it comes the asset report (Vermögensbericht, § 28 (4) WEG) with reserves, bank balances and open claims. Letting owners get the share apportionable to tenants and the § 35a labour costs for their own statements and tax return.

## Users and roles
`CONDOMINIUM_WRITE` prepares and calculates; `ACCOUNTING_APPROVE` finalizes and charges the resolved settlement amounts; every role reads.

## Flow (main scenario)
1. The user creates the statement for a community and year (like a utility statement run).
2. **Income and expenses:** bills of the community's property paid from the community bank accounts in the year (cash basis); heating and hot water by HeizkostenV for the consumption period (item 2); management fee as in the budget or as billed; reserve contributions as due; withdrawals from reserves (with resolution) are listed separately and not allocated.
3. **Calculation:** per cost type allocation by the community's key valid in the year (MEA, units, area, consumption, direct); per unit the allocated total, the advances due (Soll) from the budget, the advances paid (Ist, for information) and the settlement amount; check tab with warnings (unpaid bills, bills without cost type, key changes during the year, rounding).
4. **Asset report:** per reserve opening balance, contributions due, withdrawals, closing balance; bank balances of the community accounts on 31 December; open claims per unit (advances, levies, settlements); open liabilities (unpaid bills of the year).
5. **Documents:** the total statement and one individual statement per unit as PDF (sent to the owners with the meeting invitation, item 5); the individual statement shows the apportionable share (BetrKV) and § 35a labour costs.
6. **Resolution:** after the meeting the user records the resolution (item 5) and finalizes; the settlement amounts become charges on the unit accounts (SETTLEMENT; credits as negative charges), due on a date from the resolution (default 30 days); the statement is locked.

## Rules
- **Total statement:** all receipts and payments of the community accounts in the year, grouped by cost type and reserve; their balance reconciles with the bank balances (opening + receipts − payments = closing); a difference is an error in the check tab.
- **Allocation:** per cost type `amount × unit basis ÷ total basis`, each unit line rounded half-up to cents; the rounding difference of a cost type goes to the unit with the largest basis (as in owner statements, Phase 5). Consumption keys use the readings of the year; direct costs are booked to a unit on the bill.
- **Settlement amount:** allocated total (including reserve contributions due) − advances due (Soll) of the year; positive = additional payment, negative = credit. Open advances are not part of it; they remain open claims of the unit account (`phase-6.md`: W4's 205.00).
- **Owner change (Q22):** the statement of a unit goes to the owner at the time of the resolution, who owes the settlement; advances due of a former owner in the year are counted (they are Soll of the unit) and shown with the former owner's name for information.
- **Apportionable share:** per cost type the BetrKV flag and the bills' apportionable amounts (requirement 012) give "of which apportionable to tenants"; § 35a labour costs allocated with the same key; the property tax is not part of a WEG statement (owners pay it themselves).
- A finalized statement cannot be changed; corrections are a new version (like utility statements, decision 47) after a new resolution.

Hand-calculated example: `phase-6.md`, "WEG Ahornweg 5, budget and annual statement 2027" (settlement W1 180.00, W2 150.00, W3 150.00, W4 120.00; reserve 18,600.00).

## Edge cases and error cases
- Bill paid from a non-community account → not part of the statement; warning if it belongs to the property and a WEG cost type.
- Key changed during the year → the cost type is split by days at the change date (warning so the user checks).
- Unit without advances due (budget activated late) → settlement = full allocated total.
- Statement of a year without budget → all units have Soll 0, warning.

## Data
- **CommunityStatement:** `communityId`, `year`, `status` (DRAFT, FINAL), `calculatedAt`, `warnings`, `resolutionId`, `settlementDueDate`, `version`, `documentId` (total statement).
- **CommunityStatementLine:** per cost type/reserve: `amount`, `allocationKey`, `totalBasis`, `apportionableAmount`, `laborCost`.
- **UnitStatement:** `statementId`, `unitId`, `unitAccountId`, `allocatedTotal`, `advancesDue`, `advancesPaid`, `settlement`, `settlementChargeId`, `documentId`; **UnitStatementLine:** per cost type the unit's basis and share.
- **AssetReport** (stored with the statement as JSON): reserves, bank balances, open claims, open liabilities.

## Implementation plan
- **Backend (`condominium`):** changesets; `CommunityStatementCalculator` (pure; reference example, rounding to largest basis, key change split, owner change) ; `CommunityStatementService` (prepare from bills, payments of community accounts, budget Soll, HeizkostenV results via `accounting`; finalize with charges); PDF templates for total statement, individual statement, asset report (Thymeleaf → PDF as in requirement 016); controllers `/communities/{id}/statements`, `/community-statements/{id}` (+ calculation, finalization, unit statements, letters); bulk run kinds for letters and finalizing are not needed (one community = one run).
- **Frontend:** statements tab of the community: list, detail with tabs (total, units, asset report, check), PDF downloads, finalize dialog with resolution and due date; i18n en/de.
- **Tests:** calculator unit tests with the reference example and further hand-calculated cases (key change, rounding, credit, owner change, consumption key), integration test from bills and payments to settlement charges and PDF content, bank reconciliation error, isolation, permissions; E2E: demo WEG 2027 statement prepared, PDF downloaded, finalized with resolution, settlement charges on the unit accounts.
- **Demo data:** bills and payments 2027 of "Ahornweg 5" as in the reference example; draft statement.

## Acceptance criteria
- [x] The reference example gives settlement amounts 180.00 / 150.00 / 150.00 / 120.00 and reserve 18,600.00.
- [x] The total statement reconciles with the community bank balances; a difference is shown as error.
- [x] Open advances stay open claims and appear in the asset report, not in the settlement.
- [x] Individual statements show the apportionable share and § 35a labour costs.
- [x] Finalizing charges the settlement amounts to the unit accounts and locks the statement.

## Implementation notes
- **Database** (changeset `0055`): `community_bank_account` (managed bank account of the community with opening balance and date), `bill.reserve_id` (withdrawal from a reserve by resolution: listed separately, not allocated), `community_statement` (status DRAFT/FINAL, the calculation as JSON `result`: lines, payments per cost type, withdrawals, checks, asset report; resolution, settlement due date, document; `corrects_id` for corrections, one draft per community and year) and `unit_statement` (allocated total, advances due and paid, settlement, apportionable share, § 35a labour costs, lines and former owners as JSON, settlement charge, document). Demo data `0056`: house money account of "Ahornweg 5" with 20,000.00 opening balance, the bills of the current year as in the reference example paid from it (roof repair 5,000.00 from the reserve) and the owners' house money payments (W4 one month behind).
- **Calculation:** `CommunityStatementCalculator` (pure; reference example, rounding to the largest basis, key change split by days, credit, direct costs, undistributed lines); `CommunityStatementService` collects the figures through the public `accounting.CommunityAccounting` (bills with their payment account, bank movements, house money due/paid, open claims, allocation rules, heating). Heating uses the HeizkostenV calculation of requirement 028 with one occupant per unit for the whole year (`StatementService.heatingOfUnits`).
- **Keys:** the allocation rules of the property per cost type (requirement 012); without rule co-ownership shares (decision 104); persons and other keys a community cannot use fall back to MEA with a check. Management fee and reserve contributions come from the budget of the year, or the continued budget of an earlier year (check).
- **Checks:** errors (block finalizing): bank difference (payments of the community accounts ≠ bills paid from them), lines without basis; warnings: no bank accounts, bills from other accounts or without linked payment, unpaid bills, key changes, missing consumption, heating notes, heating paid ≠ allocated, no or continued budget, account opened during the year.
- **Finalizing** (`ACCOUNTING_APPROVE`): settlement amounts become SETTLEMENT charges of the unit account valid at the resolution date (credits negative; corrections charge the difference to the corrected statement), due 30 days after the resolution by default; total and individual statements are stored as PDF documents of the property/unit.
- **Deviations from the plan:** statement lines are stored as JSON on the statement instead of a `CommunityStatementLine` table; the asset report's bank balances are computed from the opening balance and the payments of the community accounts (bank statements carry no balances); § 35a labour costs follow the existing bill rule "labour ≤ apportionable amount" (requirement 012), so non-apportionable repairs carry no labour costs; no prepared draft in the demo data (it is created with one click); PDF letters in German like the other letters.

## Not included
Accrual-based statements, VAT of the community, tax certificate per § 35a as separate document (the values are in the individual statement), interest on reserve accounts as separate statement, audit by the advisory board inside the program (they get read access in the portal, item 6).

## Open questions
Q20–Q22 – see `phase-6.md`.
