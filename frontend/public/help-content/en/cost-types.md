# Cost types and allocation

Every bill belongs to a cost type – property tax, water, waste disposal, caretaker and so on. The cost type decides whether the costs may be passed on to tenants and by which key they are split. For each property you can choose other keys and which units take part.

## Who may do it {#permissions}

**Administrators**, **property managers** and **clerks** maintain the cost types and set the allocation rules and the own statement positions of a property. The default statement positions are changed by **administrators** and **accountants**. Everybody else sees them.

<!-- decision 35, requirement 022, requirement 074 -->

## The cost type catalogue {#catalogue}

**Settings** › **Lists** › **Cost types for utility statements** lists the catalogue: the 17 cost types of § 2 of the Operating Costs Ordinance (BetrKV) plus "other operating costs". Each has a **Default allocation key** and the mark **Apportionable to tenants**.

![Cost types](cost-types-list.png)

- **New cost type** adds an own cost type, for example for a service your leases name separately.
- Cost types can be renamed and deactivated. A cost type that is used by bills cannot be deleted, only deactivated.
- Whether a cost type may really be passed on depends on your leases; the mark is the default for new bills.

<!-- decision 35, decision 7 -->

## Expense groups {#expense-groups}

Every cost type belongs to an **Expense group** and has a **Tax category**. The groups decide what can be passed on to tenants and how the reports and the tax overview sum up the costs. The chips above the list filter by group.

| Expense group             | Shipped cost types                            | Passed on to tenants | Tax category (default)                   |
| ------------------------- | --------------------------------------------- | -------------------- | ---------------------------------------- |
| **Operating costs**       | the cost types of § 2 BetrKV, smoke detectors | yes                  | Operating costs; property tax; insurance |
| **Heating and hot water** | heating, hot water, combined systems          | yes                  | Operating costs                          |
| **Maintenance**           | Maintenance and repairs                       | never                | Maintenance expenses                     |
| **Modernization**         | Modernization (construction costs)            | never                | Construction costs (depreciation)        |
| **Management**            | Management costs                              | never                | Management costs                         |
| **Insurance**             | Insurances (not apportionable)                | never                | Insurance                                |
| **Financing and bank**    | Account and bank charges                      | never                | Financing and account costs              |
| **Legal and advice**      | Legal and advisory costs                      | never                | Other income-related expenses            |
| **Other**                 | Travel costs, Other expenses                  | never                | Other income-related expenses            |

- Record **all** costs of a property as [bills](bills.md), also repairs and management fees: the reports and the tax overview use them.
- Costs of the groups from **Maintenance** on are borne by the landlord. Their cost types cannot be marked **Apportionable to tenants**, and their bills have no apportionable amount; they never appear in a utility statement.
- Own cost types choose their group when they are added. Existing own types that are passed on to tenants are operating costs, the others **Other**.
- The **Tax category** is used by the tax overview; change it if your tax advisor sorts a cost type differently.

<!-- decision 226, requirement 067 -->

## Allocation keys {#keys}

| Key                         | Splits the costs by                                             |
| --------------------------- | --------------------------------------------------------------- |
| **Living area**             | area of the units × days                                        |
| **Persons**                 | number of persons × days (person-days)                          |
| **Units**                   | number of units × days                                          |
| **Consumption**             | meter readings of a meter type (for example cold water)         |
| **Co-ownership share**      | co-ownership shares of the units × days                         |
| **Direct assignment**       | amounts entered per unit, for example from the metering service |
| **Heating cost regulation** | the application's own heating cost calculation                  |
| **Mixed key**               | two or three of these keys with shares, see below               |

<!-- decision 36 -->

## Rules of a property {#rules}

On the property page, section **Utility costs allocation**:

![Allocation rules of a property](cost-types-rules.png)

1. **Add rule**: choose the **Cost type**, the **Allocation key** (and for consumption the **Meter type**), the **Units** that take part and **Valid from**.
2. Cost types without a rule use their default key for all apartments and commercial units.
3. For the key **Co-ownership share** enter the shares of the units under **Co-ownership shares**, for example 125/1,000.

**Participating units:** by default apartments and commercial units take part; parking spaces, garages, cellars and other units only if you choose **Selected units**. A rule can also be limited to apartments only or commercial units only.

The rule valid at the end of the billing period applies to the whole period; a change of key during the period is not split.

<!-- decisions 36, 37; requirement 011 -->

## Mixed key {#mixed-key}

Some costs are better split by two keys, for example water half by area and half by persons, or cold water 30 % by area and 70 % by consumption.

![Mixed key in a rule](cost-types-mixed-key.png)

1. In the rule, choose the **Allocation key** **Mixed key**.
2. Set two or three keys with their **Share**; together they make 100 %. For **Consumption** choose the **Meter type**.
3. Possible keys are living area, persons, units, co-ownership share and consumption. **Direct assignment** and **Heating cost regulation** cannot be mixed.

Each part is split by its key and appears in the statement as a line of its own, for example "50 % Living area"; the shares are rounded to the cent per part. A part whose basis is missing (such as no co-ownership shares recorded) goes to the owner as before, with a warning.

<!-- decision 243, requirement 074 -->

## Statement positions {#positions}

Positions decide how the utility statement shows the cost types: which cost types form one line, its name and its order. The amounts per cost type do not change.

![Statement positions in the settings](cost-types-positions.png)

- **Default:** **Settings** › **Lists** › **Cost types for utility statements**, tab **Statement positions**. The preset is one position per cost type in catalogue order; **Wasserversorgung** (water supply) and **Entwässerung** (sewage) together form "Water and sewage". Drag a position by its handle to its place, give it a German and an English name and choose its **Cost types**; a cost type belongs to exactly one position. **Save positions** applies the changes, **Back to the preset** restores the preset.
- **Own positions of a property:** on the property page, tab **Costs and heating**, section **Statement positions**, choose **Own positions for this property**. The property gets a copy of the default that you can change; later changes of the default no longer apply to it. **Use the default** removes the own positions again.
- **Different keys:** if the cost types of a position use different keys or units in the property, a warning icon shows it. The statement then lists each cost type with its key under the position.
- **In the letter** a position of several cost types shows its sum; the cost types follow in small print below, with total costs, key and your share.

![Statement positions of a property](cost-types-property-positions.png)

<!-- decision 242, requirement 074 -->

## Good to know {#good-to-know}

- Vacancy is borne by the owner: the share of a vacant unit goes to the owner's statement. With the persons key a vacant unit counts as one person, so the remaining tenants do not pay for the vacancy.
- Changes during the year (move-in, move-out, number of persons) are counted by days or person-days.
- Smoke detectors: maintenance is apportionable by default, rental is not.
- A new own cost type that is in no position appears automatically as a position of its own at the end. Positions without cost types are not shown; a cost type deactivated later disappears from the list, its position stays.
- Final statements keep the position names that applied when they were calculated; later changes do not change old letters.
- The tab **Checks** beside the statement positions sets the [plausibility checks](utility-statements.md#check) of the statement runs.
- The report **Operating cost development** sums the costs by positions: by the property's positions when one property is chosen, otherwise by the default.

<!-- decisions 7, 39, 40, 242 -->

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

§ 556 BGB with § 2 BetrKV lists the operating costs that may be passed on if the lease says so; § 556a BGB makes the living area the statutory key unless agreed otherwise. This help is not legal advice.

## Related chapters {#related}

- [Bills](bills.md)
- [Utility statements](utility-statements.md)
