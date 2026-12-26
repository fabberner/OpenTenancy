# Utility statements

Once a year every tenant with prepayments gets a statement of the utility costs: the costs of the property are split by the agreed keys, the tenant's share is compared with the prepayments, and the result is an additional payment or a credit. The application calculates the statements, creates the letters, books the balances and watches the deadline.

## Who may do it {#permissions}

- **Administrators**, **property managers**, **clerks** and **accountants** create, calculate and check statement runs, enter metering service amounts and write the letters.
- Finalizing a run, recording the sending, accepting a new prepayment and correcting a statement are approvals: **administrators**, **property managers** and **accountants**.

<!-- decision 71, requirement 022 -->

## Before you start {#prerequisites}

- All [bills](bills.md) of the period are recorded with cost type and service period.
- The [allocation rules](cost-types.md#rules) of the property are set.
- [Meter readings](meters.md) exist for the start and end of the period and for tenant changes.
- The number of [persons](leases.md#persons) is recorded if a cost type uses the persons key.
- Heating: either the [metering service amounts](external-cost-shares.md) or the [heating cost calculation](heating-costs.md).

## Creating and calculating a run {#run}

**Accounting** › **Statements** › **Utility statements** › **New statement run**: choose the property and the period – any period of up to twelve months, usually the previous calendar year – and **Start**. The run opens as a flow of six steps; the bar at the top shows each step with its state (done, with hints, calculate again), on a phone **Step 3 of 6 · Costs and keys** with a menu. **Continue** goes to the next step and the run remembers how far it got; finished steps stay clickable. The list of runs shows the step of each draft ("Step 4 of 6").

### Step 1: Property and period {#step-1}

![Step 1: property and period](utility-statements-step-1.png)

The property and the period of the run. They cannot be changed; if they are wrong, delete the run and create a new one.

### Step 2: Completeness {#step-2}

![Step 2: completeness](utility-statements-step-2.png)

Before calculating, the step checks the run and lists what is missing or unusual in five groups, each with the way to fix it:

| Group                   | What is checked                                                                                                                                                                                                                                                                                                                                             | Fix                                                                                                                                                                                                         |
| ----------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Bills per cost type** | a cost type with bills in the previous period but none now (error); a sum that changed by more than the threshold of the [plausibility checks](utility-statements.md#check), 20 % by default (warning); possible duplicate bills (warning); a running [contract](service-contracts.md#bills) without a bill in the period (warning); no previous run (hint) | **Open bills**                                                                                                                                                                                              |
| **Meter readings**      | units without readings (error); readings missing at the start, the end, a change of tenant or a meter replacement – more than 7 days away from the nearest reading (error, naming meter and date); estimated by days within 7 days (warning)                                                                                                                | **Record reading** opens the readings of the meter with the date filled in; **Request readings from tenants** asks the tenants through the portal for the readings at the end of the period, due in 14 days |
| **Persons**             | leases without a number of persons where a cost type is split by persons (error)                                                                                                                                                                                                                                                                            | **Record persons** on the lease                                                                                                                                                                             |
| **Heating**             | heating costs without metering service amounts or heating setup (error); missing fuel stock at the start or end of the period for oil or pellets (error); amounts that do not add up to the bill or missing meters (warning)                                                                                                                                | **Enter metering service amounts** (step 3); for the fuel stock **Open heating** of the property                                                                                                            |
| **Areas and keys**      | units without area or co-ownership share (error); keys without basis (warning)                                                                                                                                                                                                                                                                              | **Open** the unit or property                                                                                                                                                                               |

Errors must be fixed – the check runs again with every visit – or accepted: **Accept with note** asks why the statement can be calculated anyway; the note appears in step 4 under **Accepted before calculating** and in the history of the run. **Continue** is possible once no error is open; warnings and hints may stay.

An accepted missing reading is estimated by days from the nearest readings, as before; an accepted missing fuel stock means the fuel bills of the period are used as consumption (see [Heating costs](heating-costs.md#costs)). Finalizing – also in a bulk run – needs a check without open errors.

<!-- requirement 148, decision 388; requirement 213, decisions 603, 604 -->

### Step 3: Costs and keys {#step-3}

![Step 3: costs and keys](utility-statements-step-3.png)

The bills per cost type with their share in the period and their allocation key, and below them the [amounts of the metering service](external-cost-shares.md).

### Step 4: Calculate and check {#step-4}

![Step 4: calculate and check](utility-statements-step-4.png)

**Calculate** creates a statement for every lease with prepayments in the period and the owner's share for vacancy. Below are the steps of the heating calculation, the warnings – for example missing readings, missing persons or bills without key – and the [plausibility checks](utility-statements.md#check). Solve them and calculate again; if costs or shares change after calculating, the step shows **calculate again**.

### Step 5: Letter and preview {#step-5}

![Step 5: letter and preview](utility-statements-step-5.png)

One statement per lease with costs, prepayments and balance; open a row to see the statement, its letter and the [new prepayment](utility-statements.md#prepayment).

### Step 6: Send {#step-6}

![Step 6: send](utility-statements-step-6.png)

**Finalize** fixes the run, then send the statements – see [Statements, letters and sending](utility-statements.md#send). Afterwards all steps are read-only.

<!-- decisions 42, 43, 387; requirements 015, 147 -->

The list of runs can be searched by property, filtered by property, year and status (draft, final) and sorted by property, period or deadline.

## How a statement is calculated {#calculation}

For each cost type: the lease's share = costs × basis of the lease ÷ total basis, rounded to the cent per line. The bases are area × days, person-days, units × days, co-ownership share × days, consumption or the amounts entered directly.

**Example** – three apartments, calendar year 2027: A 60 m², 2 persons; B 90 m², 3 persons; C 50 m², 1 person, tenant until 30 June (181 days), then vacant (184 days).

- **Property tax €1,200.00 by area (200 m²):** A €360.00, B €540.00, C €300.00 – of which the tenant 300.00 × 181 ÷ 365 = **€148.77**, the owner for vacancy **€151.23**.
- **Water €900.00 by persons:** A 2 × 365 = 730, B 3 × 365 = 1,095, C tenant 181, C vacant 1 × 184 = 184 person-days (a vacant unit counts as one person), together 2,190. A €300.00, B €450.00, C tenant 900 × 181 ÷ 2,190 = **€74.38**, owner **€75.62**.
- **C's statement:** property tax 148.77 + water 74.38 + heating from the metering service 402.75 = **€625.90** costs; prepayments 6 × €60.00 = **€360.00**; additional payment **€265.90**.

Prepayments are the prepayment charges of the period – as charged, not as paid; unpaid prepayments stay open in the account.

**Mixed key** – an apartment with 72 of 420 m² and 2 of 14 persons all year (730 of 5,110 person-days), water €3,285.00 split 50 % by area and 50 % by persons:

- Area part 1,642.50 × 72 ÷ 420 = **€281.57**, persons part 1,642.50 × 730 ÷ 5,110 = **€234.64**, together **€516.21**. Each part is a line of its own in the statement, see [Mixed key](cost-types.md#mixed-key).

**Positions:** the statement groups cost types into [statement positions](cost-types.md#positions), for example water supply €1,825.00 and sewage €1,460.00 into "Water and sewage". Each cost type is rounded on its own (€260.71 + €208.57), the position shows the sum **€469.28**.

<!-- decisions 39, 40, 46, 242, 243; requirements 015, 074 -->

## Plausibility checks {#check}

After **Calculate**, step 4 shows, below the completeness warnings, the group **Plausibility**: values that look unusual and deserve a second look. These are warnings only; the run can still be finalized.

![Plausibility warnings in step 4](utility-statements-check.png)

| Check                                   | Warning if … (default)                                                                                          |
| --------------------------------------- | --------------------------------------------------------------------------------------------------------------- |
| **Cost type against the previous year** | the costs of a cost type are more than 25 % above or below the previous year                                    |
| **Cost type missing**                   | a cost type had bills last year but has none in this period                                                     |
| **Duplicate bill**                      | two bills of the same vendor have the same amount and are at most 7 days apart or carry the same invoice number |
| **Lease against the previous year**     | the costs of a lease differ by more than 30 % from the previous year (only with twelve months in both years)    |
| **Prepayments**                         | the prepayments cover less than 70 % or more than 130 % of the costs                                            |
| **Consumption**                         | a unit's consumption per m² is more than 2 times or less than 0.3 times the average of the property             |
| **Persons**                             | a let apartment has 0 persons while a cost type is split by persons                                             |

- **Previous year** is the last final run of the property whose period ends twelve months (± 31 days) earlier. Without one the comparisons with the previous year are skipped; a note says so.
- The comparison is per cost type, not per position; a renamed cost type stays the same.
- **Mark as checked** records, with an optional note, that the warning is fine. It stays visible with your name and date; the note is kept in the audit log. **Undo** reverts it.
- **Settings:** **Settings** › **Lists** › **Cost types for utility statements**, tab **Checks**. There **administrators** and **accountants** switch single checks off and change the thresholds, also from which change the [letter](utility-statements.md#letter) marks the previous year (3 %).

![Settings of the checks](utility-statements-check-settings.png)

<!-- decision 245; requirement 076 -->

## Statements, letters and sending {#send}

1. **Finalize** fixes the run; afterwards it cannot be calculated again.
2. Step 6 **Send** shows each statement with costs, prepayments and balance. **Letter (PDF)** or **All letters (PDF)** creates the letters; they are stored with the leases.
3. Send the letter and **Record sending** with the date – or **Send by email**, which records today as sending date.

When the sending is recorded:

- an **additional payment** becomes a charge, due 30 days later;
- a **credit** becomes a negative charge. The letter announces the transfer to the tenant's account; transfer the credit and record the payment. Without a transfer it is set off against the next rents;
- the statement is shared in the tenant portal.

If the email does not arrive, the statement shows **Email not delivered**. Then send the letter by post and choose **Sent by post** in the menu of the statement – or send the email again with a corrected address. The sending date and the charge stay unchanged.

<!-- decisions 44, 92; requirement 016 -->

### The letter {#letter}

The letter puts the result first and can be checked with a calculator. It has up to four pages:

1. **Result:** additional payment (please transfer within 30 days of the letter date) or credit (transferred to the tenant's account; without an IBAN the letter asks for the bank details), beside it the costs, the prepayments and the costs of the previous year. One sentence names the change against the previous year and the position with the largest change in euros. Below are the payment details and the new prepayment with the previous and the new amount.
2. **Operating costs:** one row per [statement position](cost-types.md#positions) with the costs of the building, the shares of the building, the tenant's shares, the tenant's amount and the previous year; changes from 3 % are marked (a setting, see [Plausibility checks](utility-statements.md#check)). Below, one sentence per key explains the split, and the tenant's data (area, persons, lease period).
3. **Heating and hot water** (only with heating costs): costs of the heating system, the hot water share, the calculation for heating and hot water as the formula "costs ÷ all shares × your shares", the CO₂ split and the tenant's meters. If a metering service bills, its amount is shown with the reference to its enclosed statement.
4. **Tax certificate and explanations:** the labour costs under § 35a EStG split into household services (cleaning, garden, caretaker, street cleaning, laundry) and craftsmen's services (all others), then explanations of the period, the prepayments, inspecting the bills and the objection deadline, and the contact person of the property and – if the tenant uses it – the tenant portal.

![Page 1: result](utility-statements-letter-1.png)

![Page 2: operating costs](utility-statements-letter-2.png)

![Page 3: heating and hot water](utility-statements-letter-3.png)

![Page 4: tax certificate and explanations](utility-statements-letter-4.png)

- The pictures show a fictitious example: an apartment with 72 of 420 m², two persons, all year.
- Outside Germany the tax certificate, the references to the heating cost regulation and the objection deadline are left out.
- If your organization changed the template of the letter, its version stays; the template list then shows a newer shipped version, see [Templates](templates.md#documents).

<!-- decision 244; requirement 075 -->

## New prepayment {#prepayment}

Each statement proposes a new monthly prepayment: costs ÷ 12, rounded up to whole euros. **Accept prepayment** creates a new rent from the month after next following the sending.

Later rents with the old prepayments – for example rent steps of a stepped rent entered in advance – take the new prepayments too; a later rent with prepayments of its own keeps them. <!-- requirement 222, decision 641 -->

<!-- decision 45 -->

## Corrections {#correction}

A sent statement is never changed. **Correct** calculates it again with the current bills and amounts as a new version with a new letter; the difference to the first version becomes a correction charge.

<!-- decision 47 -->

## Deadlines {#deadlines}

**Statement deadlines** lists every property with the last finished period, the deadline – twelve months after the end of the period – and how many statements are sent. Three months before the deadline the status becomes **Due soon** and the application creates a task.

Statements whose email was not delivered do not count as sent: the deadline stays open until the email is sent or you record **Sent by post**. What counts is when the statement reaches the tenant. <!-- requirement 209, decision 592 -->

If a statement of a residential lease is sent after the deadline, an additional payment can no longer be claimed: no charge is created and the statement shows "Sent after the deadline". Credits are still paid. For commercial leases it is a hint only.

Example: period 2027 → deadline 31 December 2028. Sent on 2 January 2029 with an additional payment of €265.90 → no charge.

<!-- decision 48 -->

## Good to know {#good-to-know}

- Statements and their emails are written in the correspondence language of the (first) tenant; see [Languages](templates.md#languages).
- Flat rates are not settled: leases with a utility flat rate and without prepayments get no statement.
- Rounding is per line; the total is the sum of the lines; rounding differences are not redistributed.
- The owner's vacancy share appears as "Owner's share (vacancy)" and in the owner statement.
- Statements for many properties at once can be prepared as a bulk run.

<!-- decisions 43, 46, 88 -->

- **Notifications:** four weeks before the deadline of a statement, the responsible user of the property (else everyone who prepares statements) is reminded. See [Notifications](notifications.md#occasions).
- **Explanation for tenants:** letters to tenants with a portal account contain a sentence with the link to the portal help that explains the statement step by step (decision 389).

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

§ 556 (3) BGB: the statement must reach the tenant at the latest twelve months after the end of the billing period; afterwards additional payments are excluded unless the landlord is not responsible for the delay. § 560 (4) BGB: after a statement both sides may adjust the prepayments to an appropriate amount. § 35a EStG: tenants may deduct labour costs of household-related services. This help is not legal advice.

## Related chapters {#related}

- [Tours of the pages](getting-started.md#page-tours) – in the help under **Tours of the pages**: this page in a few steps
- [Bills](bills.md)
- [Heating costs](heating-costs.md)
- [Account and charges](charges.md)
