# Tax overview

The tax overview shows the income and the deductible expenses (Werbungskosten) of a property for one year and one owner, grouped like the form "Anlage V" of the German income tax return. You or your tax advisor can fill in the tax return from it. It is a preparation – no tax advice and no tax form.

![Tax overview of a property](tax-overview-page.png)

## Who may do it {#permissions}

Administrators, property managers, accountants and read-only users see the tax overview. Administrators, property managers and accountants export it and enter the depreciation data of the buildings. Clerks do not see financial data.

<!-- decision 236 -->

## Step by step {#steps}

1. Open **Accounting** › **Tax and export** › **Tax overview**.
2. Choose the **Year** (preset: the previous year), the **Property** and the **Owner**. For a private landlord leave **The organization**; with several owners choose the owner whose return you prepare.
3. Read the **Income** and **Expenses** and the **Result**. Click the arrow of a line to see every amount behind it with its date.
4. Under **Depreciation of the buildings**, enter the data of every building that shows **not entered** (see [Depreciation](tax-overview.md#depreciation)).
5. **Export** the overview as Excel or CSV for your tax advisor.

## The lines {#lines}

- **Rent**: base rent and other rent parts such as parking, by the day they were received.
- **Apportioned costs (prepayments)**: the prepayments for operating and heating costs received.
- **Back payments and refunds from utility statements**: back payments received; refunds paid to tenants reduce the line.
- **Other income**.
- **Depreciation (AfA)**: of the buildings and of modernizations.
- **Loan interest**: the interest of the instalments of the owner's [loans](loans.md) due in the year.
- **Property tax**, **Operating costs**, **Management costs**, **Insurance**, **Financing and account costs**, **Other expenses**: the bills paid in the year, by the tax category of their [cost type](cost-types.md#expense-groups).
- **Maintenance**: repairs paid in the year, or the yearly part of maintenance spread over several years.

Deposits are no income and do not appear.

## Depreciation {#depreciation}

Click **Enter** next to a building and fill in **Acquired on**, **Purchase price incl. incidental costs**, **Share of the land** and **Year of completion**. The application suggests the **Rate** by the year of completion:

- completed before 1925: 2.5 %,
- completed from 1925: 2 %,
- completed from 2023: 3 %.

With an expert opinion you can enter another **Rate** or the **Basis (by hand)**. In the year of acquisition only the months from the month of acquisition count.

**Example:** bought for 450,000.00 € with 90,000.00 € for the land, completed in 1972: (450,000.00 − 90,000.00) × 2 % = 7,200.00 € a year. Bought on 15 April: 7,200.00 × 9 ÷ 12 = 5,400.00 € in the first year.

Bills of cost types of the group **Modernization** are manufacturing costs: they are not deducted at once but added to the basis from the year they were paid.

<!-- decision 239 -->

### Sale during the year {#sale}

When a share of the property changes hands during the year, each owner's depreciation follows the months they owned:

- A month counts for an owner if they held a share of the property on at least one day of it, with the highest share of that month. The seller counts the months up to and including the month of the transfer of benefits and burdens, the buyer the months from it. With the usual transfer on the 1st of a month the months do not overlap.
- The owner's depreciation = yearly amount × sum of their monthly shares ÷ 12. Modernization is split by the same months.
- The building data describe one acquisition. A buyer from a [recorded sale](ownership.md#owner-change) after that acquisition gets no depreciation from them, nor from modernization paid before their transfer; the building row says "Acquired on … – the depreciation of your own purchase price is not calculated here." Calculate the depreciation of the buyer's own purchase price with your tax advisor. An owner entered by hand (for example an heir) continues with the data.

**Example:** yearly amount 7,200.00 €, A and B own one half each, A sells to C with transfer on 15 April. A: January to April, 4 × ½ = 2 months → 7,200.00 × 2 ÷ 12 = 1,200.00 €. B: 12 × ½ = 6 months → 3,600.00 €. C: own purchase, not calculated here. With a transfer on 1 July A gets 6 × ½ = 3 months → 1,800.00 €.

<!-- decisions 601, 602 -->

## Spreading maintenance {#spread}

Larger maintenance can be deducted over 2 to 5 years (§ 82b EStDV). Choose **Spread for tax** in the [bill](bills.md#create) of a maintenance cost type. The tax overview then shows the yearly part in each of these years.

**Example:** 4,500.00 € paid in 2026 spread over 3 years: 1,500.00 € in 2026, 2027 and 2028.

<!-- decision 240 -->

## Good to know {#good-to-know}

- **By date of payment:** income counts in the year it was received, expenses in the year the bill was paid. Bills without a payment date are not included; the overview says how many there are.
- **Turn of the year:** rent paid and due within the 10 days around 1 January counts to the year it is due in – for example the January rent paid on 28 December.
- **Co-owners:** each owner sees their share of the property's amounts, by the ownership share on the day of the payment; the depreciation by the months owned (see [Sale during the year](tax-overview.md#sale)). A loan belongs to its owner only.
- **Owner use:** units used by the owner or left vacant without the intention to let are not taken into account; their costs may only be partly deductible.
- **Voided bills** no longer count, also not their spread parts.
- Only for properties in Germany; for other countries the overview is not calculated (see [Jurisdictions](jurisdictions.md)).

<!-- decisions 237, 238, requirement 071 -->

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

Income from letting and leasing (§ 21 EStG) is the surplus of income over Werbungskosten (§ 9 EStG), by the inflow and outflow principle (§ 11 EStG). Buildings are depreciated linearly (§ 7 (4) EStG); in the year of acquisition and of a sale only the months owned count (§ 7 (1) sentence 4 EStG, R 7.4 (8) EStR); maintenance may be spread over 2–5 years (§ 82b EStDV). This is a preparation of the tax return and no tax advice; ask your tax advisor in case of doubt.

## Related chapters {#related}

- [Loans](loans.md)
- [Bills](bills.md)
- [Expense groups](cost-types.md#expense-groups)
- [Reports](reports.md#finances)
