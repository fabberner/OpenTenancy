# Metering service amounts

Many properties have a metering service that reads the devices and calculates the heating and hot water costs per unit. You enter these amounts in the statement run instead of letting the application calculate them.

## Who may do it {#permissions}

Everybody who prepares utility statements: **administrators**, **property managers**, **clerks** and **accountants**.

<!-- decision 71 -->

## Entering the amounts {#enter}

1. Give the heating and hot water cost types of the property the key **Direct assignment** (see [Cost types and allocation](cost-types.md#rules)).
2. Open the statement run and its step **Costs and keys**; the metering service amounts are below the costs. It lists all units with their occupant periods in the billing period – tenant changes and vacancy included.
3. Enter per unit and period the amount and, if stated, the labour share for household-related services from the statement of the metering service.
4. Enter the **Total of the metering service** once. A difference between the total and the entered amounts is shown as a warning.

![Metering service amounts](external-cost-shares-tab.png)

Example: metering service total for heating €4,000.00; entered A 1,250.40, B 1,980.10, C (tenant) 402.75, C (vacant) 366.75 = 4,000.00 – no warning.

<!-- decision 41, requirement 014 -->

## Good to know {#good-to-know}

- Amounts are taken over exactly as entered; the application does not recalculate them.
- Vacant periods are borne by the owner.
- Attach the statement of the metering service to the run; the tenant's statement refers to it.
- If you prefer the application to calculate the heating costs from the readings, use the [heating cost calculation](heating-costs.md) instead.

<!-- requirement 014 -->

## Related chapters {#related}

- [Utility statements](utility-statements.md)
- [Heating costs](heating-costs.md)
