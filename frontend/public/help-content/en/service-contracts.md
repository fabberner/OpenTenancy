# Contracts

Caretaking, cleaning, gardening, winter service, elevator and heating maintenance run under contracts that last for years. Record these service contracts per property: with term, notice period, price history and contract document. OpenTenancy calculates the last day of notice and reminds you in time. When a running contract has no bill, the check of the utility statement says so.

![List of contracts](service-contracts-list.png)

## Who may do this? {#permissions}

**Administrators**, **property managers** and **clerks** record and change contracts. All other roles – also accounting and read-only – see the contracts with their amounts.

<!-- decision 477 -->

## The list of contracts {#list}

**Maintenance** › **Service contracts** in the main menu shows the contracts of all properties, the tab **Contracts** of a property only its own. The list shows subject, service provider, the amount valid today, the **Status** (**Running**, **Notice given**, **Ended**) and the **Last day of notice**. When it is within the next 30 days, it is marked with a clock.

Filter by status, property, **Service provider** and **Trade** – also in the tab of a property – or search for subject, service provider, contract number or property. <!-- requirement 221 --> Without filters the list shows the running contracts.

## Recording a contract {#create}

1. Click **Record contract**.
2. Choose the **Property** and the **Service provider**. Only contacts marked as [service provider](contacts.md#service-providers) are offered; their trades are shown next to them.
3. Enter the **Subject**, for example "Caretaker service", and choose the **Trade**. The **Contract number** is optional.
4. **Applies to buildings/units**: leave it empty when the contract covers the whole property.
5. Choose the **Cost type** when the costs belong in the utility statement, and whether they are **apportionable**.
6. Under **Term and notice** enter the **Start**, a **Minimum term**, the **Automatic renewal** and the **Notice period** – for example "3 months to the end of the term". For a fixed term enter the **End** instead.
7. Enter the **Amount (gross)** and its **Period** (monthly, quarterly, half-yearly, yearly) and **Save**.

## The page of a contract {#contract}

![A contract with its price history](service-contracts-contract.png)

At the top are the status, the **Last day of notice** with the end a notice by then reaches, and the amount valid today. Below follow the contract data, the **Price history**, the **Contract documents** and the **Bills** of the contract.

- **Upload document** stores the file as contract document of the property and links it to the contract. **Remove from the contract** removes the link only; the document stays with the property.
- **Edit** changes the contract data; amounts are changed through the price history.

## Price changes {#price-change}

**Record price change** adds a new amount with **Valid from**. The previous amounts stay in the **Price history**, so you see how the price developed. There is at most one amount per day; the first one does not start before the contract.

## Notice and reminder {#notice}

- For running contracts OpenTenancy calculates the **Last day of notice**: the notice must reach the service provider on this day so that the contract ends at the end shown.
- 30 days before, the [task](tasks.md) "Last day of notice" appears for the person responsible for the property. It closes itself when you record the notice or when the day has passed – then the date of the next term applies.
- **Record notice** asks for the day the notice was received and suggests the end it reaches. The end can be changed. The contract is then **Notice given** and after the end **Ended**.

## Bills of the contract {#bills}

**Record bill** opens the [bill](bills.md) with service provider, property, cost type and the current amount filled in; the bill then belongs to the contract. There are no automatic bills – you record what was actually invoiced.

The [completeness check](utility-statements.md#step-2) of the utility statement warns when a contract with a cost type runs in the period and there is neither a bill of the contract nor a bill of the service provider with that cost type.

<!-- decision 476 -->

## Good to know {#good-to-know}

- **How it is calculated:** with a minimum term the first term ends the day before the start plus the minimum term; each renewal moves the end by its months. Without renewal the contract ends after the minimum term by itself – there is no reminder then. Without a minimum term, a contract with notice to the end of a month, quarter or year ends at the first such end that is at least the notice period away.
- **Example:** start 1 January 2026, minimum term 24 months, renewal by 12 months, notice 3 months to the end of the term: the first term ends on 31 December 2027, the last day of notice is 30 September 2027. From 1 October 2027 the end 31 December 2028 applies.
- A contract with bills cannot be deleted; record its end instead.
- The service provider of a contract stays marked as service provider.

<!-- decisions 474, 475, requirement 174 -->

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

The contract itself decides: notice periods, renewals and form requirements can differ, and consumer contracts have special rules (§ 309 no. 9 BGB). The calculation is an aid and not legal advice. Whether costs may be passed on to tenants depends on the Betriebskostenverordnung and the lease – see [Cost types](cost-types.md).

## Related chapters {#related}

- [Contacts](contacts.md#service-providers)
- [Bills](bills.md)
- [Tasks](tasks.md)
- [Utility statement](utility-statements.md#step-2)
