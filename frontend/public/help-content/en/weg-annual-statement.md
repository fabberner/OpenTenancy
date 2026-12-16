# Annual statement

After the end of the year the community accounts for its actual costs: the annual statement (_Jahresabrechnung_) with an individual statement per unit and the asset report (_Vermögensbericht_). The owners resolve on the settlement amounts; afterwards the application charges them on the unit accounts.

## Who may do it {#permissions}

- **Administrators**, **property managers** and **clerks** prepare and calculate annual statements.
- Finalizing after the resolution and charging the settlements: **administrators**, **property managers** and **accountants**.

<!-- decision 71 -->

## Preparing the statement {#prepare}

On the community page, **Annual statements** › **Prepare statement** for a year. The statement shows:

- **Total statement:** the payments of the year from the community accounts by cost type and reserve, the management fee and the reserve contributions; heating by the Heating Costs Ordinance.
- **Individual statements:** per unit the allocated costs, the house money due (**Advances due**), the house money paid (for information) and the **Settlement**.
- **Asset report:** reserves, bank balances on 31 December, open claims and open liabilities.
- **Checks:** notes such as bills paid from an account outside the community, a changed key or a missing budget. Errors prevent finalizing.

![Annual statement](weg-annual-statement-page.png)

**Recalculate** after corrections. **Total statement (PDF)** and **Individual statement (PDF)** create the documents for the owners' meeting.

<!-- decision 108, requirement 030 -->

## How it is calculated {#calculation}

- **Cash basis:** what the community accounts paid in the calendar year.
- **Allocation:** each cost type by the community's key valid in the year, rounded to the cent per unit; the rounding difference goes to the unit with the largest basis.
- **Settlement** = allocated costs (including reserve contributions due) − house money due. Positive: additional payment; negative: credit.
- **Unpaid house money** is not part of the settlement: it stays an open claim of the unit account and appears in the asset report.

**Example** – WEG "Ahornweg 5", 2027 (budget see [Budget and house money](weg-house-money.md#budget)): actual operating costs 7,800.00 (insurance 2,400, caretaker 4,000, electricity 1,400), management fee 1,200.00, reserve contributions 3,600.00; W4 paid only eleven months.

| Individual statements  |         W1 |         W2 |         W3 |         W4 |      Total |
| ---------------------- | ---------: | ---------: | ---------: | ---------: | ---------: |
| Operating costs by MEA |   2,340.00 |   1,950.00 |   1,950.00 |   1,560.00 |   7,800.00 |
| Management fee         |     300.00 |     300.00 |     300.00 |     300.00 |   1,200.00 |
| Reserve contribution   |   1,080.00 |     900.00 |     900.00 |     720.00 |   3,600.00 |
| Allocated total        |   3,720.00 |   3,150.00 |   3,150.00 |   2,580.00 |  12,600.00 |
| Advances due           |   3,540.00 |   3,000.00 |   3,000.00 |   2,460.00 |  12,000.00 |
| **Settlement**         | **180.00** | **150.00** | **150.00** | **120.00** | **600.00** |

W4's unpaid €205.00 stays an open advance claim and appears in the asset report as receivable, not in the settlement. **Reserve:** 20,000.00 on 1 January + 3,600.00 contributions due − 5,000.00 roof repair (by resolution) = **18,600.00** on 31 December; W4's arrears are not deducted from the reserve.

<!-- decisions 108, 109; phase-6 reference example -->

## Finalizing after the resolution {#finalize}

After the owners' meeting resolved the settlements, **Finalize after the resolution** with the date the **Settlements due on** (default 30 days after the resolution) and **Finalize and charge**. The settlements become charges on the unit accounts – credits as negative charges. A finalized statement cannot be changed; a correction is a new version after a new resolution.

## Change of owner in the year {#owner-change}

The statement of a unit goes to the owner at the time of the resolution, who owes the settlement. House money due of a former owner in the year counts as advances due of the unit and is shown with the former owner for information.

<!-- decision 110 -->

## Good to know {#good-to-know}

- The individual statement shows per cost type "of which apportionable" to tenants and the labour costs for household-related services (§ 35a EStG), so owners who let can use it for their utility statement.
- Property tax is not part of a WEG statement; each owner pays it directly.
- A key changed during the year is split by days at the change date; the check points it out.

<!-- requirement 030 -->

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

§ 28 (2) WEG: the owners resolve on the payments to settle (settlement amounts) and the adjustment of the advances. § 28 (4) WEG: the asset report after the end of the year. This help is not legal advice.

## Related chapters {#related}

- [Budget and house money](weg-house-money.md)
- [Meetings and resolutions](weg-meetings.md)
- [Heating costs](heating-costs.md)
