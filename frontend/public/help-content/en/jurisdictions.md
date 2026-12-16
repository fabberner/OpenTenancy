# Jurisdiction

The rules for rents, statements and condominium ownership depend on the country where the building stands. The application therefore derives a property's **jurisdiction** from the **country of its address**: Germany, Austria, Switzerland or another country. The legal rules are implemented for Germany. For Austria, Switzerland and other countries there is a **framework**: all functions work, but the German automatics – deadlines, limits, legal texts – are switched off.

## Who may do it? {#permissions}

- The jurisdiction follows from the country of the property. Users who may **change master data** (administrators, property managers, clerks) change the jurisdiction with the country.
- Everybody else sees it in the property header.

<!-- decision 195 -->

## How to see the jurisdiction {#display}

- The header of every property shows its country, for example **Germany** or **Austria – framework**.
- For properties outside Germany a line below explains that deadlines, limits and legal texts are not checked. The same line appears on the pages of their units and leases.
- The affected functions say what is not checked – for example on the utility statement or with the heating costs.

![Header of a property in Austria](jurisdictions-property.png)

<!-- decision 206 -->

## What applies in the framework {#framework}

| Area                             | Germany                                                                                  | Austria, Switzerland, other countries                                                                         |
| -------------------------------- | ---------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------- |
| Due date of rent and house money | third working day of the month                                                           | first day of the month                                                                                        |
| Deposit                          | warning above three base rents                                                           | no check                                                                                                      |
| Rent increase                    | wizard with capping limit, periods, index and stepped rent                               | not offered; enter a new rent as a rent change                                                                |
| Utility statement                | twelve-month deadline, exclusion of late additional payments, labour costs of § 35a EStG | calculation as usual, without deadline, exclusion and § 35a                                                   |
| Heating costs                    | consumption share 50–70 %, estimate rule, CO₂ cost split                                 | consumption share 0–100 %, no CO₂ split                                                                       |
| Dunning                          | hint on arrears relevant for termination                                                 | dunning levels as usual, without this hint                                                                    |
| Landlord confirmation            | document of § 19 BMG, task after the move-in, request in the portal                      | not offered                                                                                                   |
| Subsidized housing (WBS)         | check and binding                                                                        | hidden                                                                                                        |
| Sale                             | tenant letter "Change of landlord", administrator's consent, pre-emption right           | wizard as usual; these steps are skipped                                                                      |
| WEG                              | invitation period of three weeks                                                         | the period is not checked; hint on German WEG law                                                             |
| Letters                          | –                                                                                        | warning when the text refers to German sections (§); also serial letters, circulars and statement letter runs |
| Lease contract                   | complete sample contract with optional clauses                                           | framework with the notice "no legally checked text"; no template for other countries                          |

Process steps whose function is not offered in the framework are skipped automatically when a process starts – with the reason "Not covered by the application in Austria".

<!-- decisions 196, 198–205; requirement 217 -->

## Changing the country of a property {#change-country}

1. Open the property and click **Edit**.
2. Choose the new **Country** of the address.
3. If the property moves into or out of Germany, the application asks: **Change the country?** with a list of what changes. Confirm with **Change country**.

Data already created – rent changes, statements, letters – stays as it is. Buildings with an own address must lie in the same country as their property; change their address first.

<!-- decision 197 -->

## Good to know {#good-to-know}

- Amounts stay in euros, also for properties in Switzerland.
- The jurisdiction belongs to the property, not to the organization: a German management company can manage properties in Austria.
- Austrian and Swiss rules are planned for later; until then you are responsible for deadlines, limits and texts yourself.

<!-- decisions 196, 207 -->

## Legal background {#legal}

Leases of residential property follow the law of the country where the flat is located (Art. 4 (1) (c) Rome I Regulation). The application implements German law only. This help is not legal advice.

## Related chapters {#related}

- [Properties](properties.md)
- [Rent adjustments](rent-adjustments.md)
- [Utility statements](utility-statements.md)
- [Heating costs](heating-costs.md)
