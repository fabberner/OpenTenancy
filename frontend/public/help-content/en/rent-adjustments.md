# Rent adjustments

Wrong dates and amounts are the most frequent reason why rent increases fail. The application therefore computes for every lease when and by how much the rent may be raised, records the legally relevant dates and charges the new rent from the effective date automatically.

## Who may do it {#permissions}

- **Administrators**, **property managers** and **clerks** prepare rent increases and maintain the price index.
- Recording that the declaration was received, that the tenant consented or refused, is an approval: **administrators** and **property managers** only.
- **Accountants** and **read-only** users see the increases.

<!-- decisions 19, 71 -->

## Overview of possible adjustments {#overview}

**Leases** › **Rent adjustments** lists all running leases with their current base rent, the last change and the earliest next adjustment. Search by tenant, property or unit; filter by rent type, open increase and property; sort by each column. Bulk runs without selection use the leases shown.

![Rent adjustments](rent-adjustments-overview.png)

- Stepped rents show the next step.
- Index rents show the earliest effective date and the new rent from the latest index value.
- Standard rents show from when a declaration is possible, when it can take effect at the earliest and the maximum under the capping limit.
- Subsidized apartments are listed with the hint "Subsidized housing – not supported" (their cost rent is not calculated).
- **Bulk runs** prepares the increases of many leases at once.

<!-- requirement 010, decision 87 -->

## Three kinds of rent {#kinds}

| Rent type         | How the rent changes                                           | Law             |
| ----------------- | -------------------------------------------------------------- | --------------- |
| **Stepped rent**  | by the steps agreed in the lease, each at least one year apart | § 557a BGB      |
| **Index rent**    | following the consumer price index                             | § 557b BGB      |
| **Standard rent** | up to the local comparative rent, with the tenant's consent    | §§ 558–558b BGB |

Only the base rent changes; prepayments are adjusted with the utility statement.

## Stepped rent {#stepped}

Enter the steps in the lease window – when creating the lease (step 3, **Rent steps**) or later with **Edit**: **From** and **New base rent**, each step at least one year after the previous change. A step takes the prepayments and other lines of the rent in force the day before; only the base rent changes. The steps are charged automatically from their date. A step entered too early is marked at its row.

Steps that already took effect are shown read-only in the lease window; change them with **Change rent** on the lease page, which also corrects charges already made. Choosing another rent type removes the future steps when saving; past ones stay as rent history. A stepped rent gets no index or comparative rent increases.

<!-- requirement 222, decision 642 -->

## Index rent {#index}

1. Maintain the consumer price index on the tab **Price index** of the page **Rent adjustments** (monthly values of Destatis, base 2020 = 100, entered by hand).
2. On the lease page click **Prepare increase** in the section **Rent increases** and choose **Index adjustment**. The application proposes the new base rent from the change of the index; you may enter a lower amount, never a higher one.
3. Write the declaration (the letter button uses the template for index adjustments) and send it to the tenant.
4. Enter the date the tenant received it and click **Declaration received**. The new rent takes effect at the start of the month after next and is charged from then on.

![Rent increase on the lease](rent-adjustments-increase.png)

Example: index base 117.4, new index 121.8, base rent €800.00 → 800.00 × 121.8 ÷ 117.4 = **€829.98**. Declaration received on 20 May 2027 → effective from **1 July 2027**.

The rent must have been unchanged for at least one year when the increase takes effect. The first adjustment starts from the index base of the lease, every further one from the index of the last adjustment.

<!-- requirement 010 -->

## Increase to the comparative rent {#comparative}

1. Click **Prepare increase** and choose **Increase to the comparative rent**.
2. Enter the new base rent and the **Justification** (for example the field and value of the local rent index). The application shows the maximum under the capping limit.
3. Write and send the declaration, enter the date of receipt and click **Declaration received**. The status becomes **Awaiting consent** and the page shows the consent deadline and the effective date.
4. When the tenant consents, enter the date and click **Consented**: the new rent applies from the effective date. If the tenant refuses, click **Refused**.

The tenants can also consent online: **Ask for consent by link** next to the increase sends the demand letter to every tenant; when all of them confirmed, the consent is recorded – see [Confirmation by link](confirmations.md#proof).

Dates: consent deadline is the end of the second month after receipt, effective date the start of the third month. Example: received on 10 March 2027 → consent until **31 May 2027**, effective from **1 June 2027**.

Waiting periods: a declaration is possible at the earliest one year after the last increase took effect; the new rent takes effect at the earliest 15 months after it.

**Capping limit:** within three years the rent may rise by at most 20 % – or 15 % where a state ordinance applies (set on the property). Example: rent three years ago €700.00, current rent €760.00, limit 20 %: maximum 700.00 × 1.20 = €840.00, so at most **+€80.00**. Modernization increases are not counted.

The application does not check the comparative rent itself; that is what the justification is for.

<!-- requirement 010, decision 32 -->

## Status of an increase {#status}

| Status               | Meaning                                              |
| -------------------- | ---------------------------------------------------- |
| **Draft**            | prepared, not declared yet                           |
| **Awaiting consent** | comparative rent declared, consent deadline running  |
| **Effective**        | the new rent applies from the effective date         |
| **Refused**          | the tenant did not consent                           |
| **Cancelled**        | the increase was abandoned; the rent stays unchanged |

A lease can have only one open increase at a time. The application creates a task on the consent deadline of a declared increase.

<!-- decision 51 -->

## Good to know {#good-to-know}

- If the effective date lies in the past, the months already charged get corrections in the account.
- Modernization increases (§ 559 BGB), cost rent of subsidized housing and the rent cap ("Mietpreisbremse") are not calculated; record a modernization increase with **Change rent** and the reason **Modernization**.
- Rounding is commercial to the cent.

<!-- decision 32 -->

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

§ 557a BGB (stepped rent), § 557b BGB (index rent), § 558 BGB (comparative rent and capping limit), § 558b BGB (consent and effective date). A rent increase needs the text form; the application creates the letter, you send it. This help is not legal advice.

## Related chapters {#related}

- [Confirmation by link](confirmations.md)
- [Leases](leases.md#rent)
- [Properties and buildings](properties.md#capping-limit)
- [Account and charges](charges.md#corrections)
