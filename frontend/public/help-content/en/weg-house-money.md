# Budget and house money

Every year the owners resolve a budget (_Wirtschaftsplan_). From it each unit owes monthly house money (_Hausgeld_). The application computes the house money per unit, charges it on the unit accounts, matches the payments and dunns arrears – like rent.

## Who may do it {#permissions}

- **Administrators**, **property managers** and **clerks** prepare budgets and reserves.
- Activating a budget and charging special levies: **administrators**, **property managers** and **accountants**.

<!-- decision 71 -->

## Preparing a budget {#budget}

On the community page click **New budget** and choose the **Year**, then add the **Budget lines**:

- **Cost:** the expected amount per year of a cost type, with its key.
- **Management fee:** per unit and month or as a total.
- **Reserve:** the contribution to a reserve (for example the maintenance reserve), usually by co-ownership shares.

The preview **House money per unit** shows the year total and the monthly house money of each unit.

![Budget](weg-house-money-budget.png)

**Example** – WEG "Ahornweg 5", budget 2027; co-ownership shares W1 300, W2 250, W3 250, W4 200 of 1,000:

| Budget 2027                                                                  |           W1 |           W2 |           W3 |           W4 |         Total |
| ---------------------------------------------------------------------------- | -----------: | -----------: | -----------: | -----------: | ------------: |
| Operating costs by MEA (insurance 2,400, caretaker 3,600, electricity 1,200) |     2,160.00 |     1,800.00 |     1,800.00 |     1,440.00 |      7,200.00 |
| Management fee per unit (4 × 12 × 25.00)                                     |       300.00 |       300.00 |       300.00 |       300.00 |      1,200.00 |
| Reserve contribution by MEA                                                  |     1,080.00 |       900.00 |       900.00 |       720.00 |      3,600.00 |
| **Year**                                                                     | **3,540.00** | **3,000.00** | **3,000.00** | **2,460.00** | **12,000.00** |
| **House money per month**                                                    |   **295.00** |   **250.00** |   **250.00** |   **205.00** |      1,000.00 |

<!-- phase-6 reference example -->

## Activating the budget {#activate}

After the owners' meeting resolved the budget, **Activate** it with the **House money from (month)**, the date and reference of the resolution and, if resolved, **Continues until a new budget is resolved**. From then on the house money is charged every month, due on the third working day.

- A new budget replaces the previous one from its activation month; charges already created are not changed.
- Without a new budget and without "continues", no house money is charged from January; a task reminds you in December. The task is due on 31 December and closes itself when the next budget is activated; a draft is not enough. <!-- decision 105, requirement 215 -->

<!-- decision 105 -->

## Unit accounts {#accounts}

Each unit has an account per owner period with a reference such as W-000001. It works like the account of a lease: charges (house money, special levies, settlements), payments, balance. Incoming payments are matched by this reference or the owner's IBAN; arrears are dunned like rent.

![Unit account](weg-house-money-account.png)

<!-- decision 106, ADR-020 -->

## Change of owner {#owner-change}

When a unit is sold, record the sale with **Record sale** (see [Change of owner](ownership.md#owner-change)): it changes the ownerships and splits the account at the transfer of benefits and burdens. Without a recorded sale, use **Change of owner** with the **Transfer date**. The account of the former owner ends, a new one starts for the new owner; charges after the date go to the new owner, arrears stay with the former one. The charge of the month of the change stays with the owner on its due date.

## Special levies {#levy}

**Charge special levy**: purpose, amount, key, due date and resolution. The amount is split by the key and charged to the current owners of the units.

<!-- decision 107 -->

## Reserves {#reserves}

Under **Reserves** record each reserve with its opening balance and date. Contributions come from the budget; withdrawals are bills paid from the reserve by resolution (**Paid from reserve** on the bill).

<!-- decision 109 -->

## Good to know {#good-to-know}

- House money per month = the unit's share of the year ÷ 12, rounded to the cent; rounding differences of the year stay with the community and appear in the annual statement.
- A unit without owner or without co-ownership share prevents the activation; the community page lists it.
- Further charges on a unit account (for example a correction) are entered with **Further charge**.

<!-- requirement 029 -->

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

§ 28 (1) WEG: the owners resolve the advances (house money) on the basis of a budget. § 19 (2) no. 4 WEG: an appropriate maintenance reserve. This help is not legal advice.

## Related chapters {#related}

- [WEG community](weg-community.md)
- [Annual statement](weg-annual-statement.md)
- [Open items and dunning](dunning.md)
