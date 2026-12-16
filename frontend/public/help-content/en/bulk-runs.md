# Bulk runs

Bulk runs do the same step for many leases or properties at once: rent increases, utility statements, letters, sending dates, new prepayments. They follow exactly the rules of the single action, show a preview first and work in the background.

## Who may do it {#permissions}

**Administrators**, **property managers** and **accountants** start, stop and retry bulk runs. Each kind also needs the permission of its single action – for example declaring rent increases needs the approval permission of property managers.

<!-- decisions 71, 87 -->

## Kinds of bulk runs {#kinds}

| Bulk run                    | Started from       | Does                                                                                    |
| --------------------------- | ------------------ | --------------------------------------------------------------------------------------- |
| Index increases             | Rent adjustments   | draft increases to the rent of the latest index value                                   |
| Comparative increases       | Rent adjustments   | draft increases to a target rent per m² or by a percentage, capped by the capping limit |
| Increase letters            | Rent adjustments   | one letter per increase, by post or email                                               |
| Record receipt of increases | Rent adjustments   | records the date the tenants received the declarations                                  |
| Statement runs              | Utility statements | creates and calculates a run per property for a period                                  |
| Finalize statements         | Utility statements | calculates the selected runs again and finalizes them                                   |
| Statement letters           | Utility statements | letters as one PDF or emails                                                            |
| Record sending              | Utility statements | one sending date for all statements not sent yet                                        |
| Accept prepayments          | Utility statements | accepts the proposed prepayments                                                        |

<!-- decision 88 -->

## Running a bulk run {#run}

1. Select the leases or properties (or **Select all**) on the page of the action and enter the parameters, for example the target rent per m² and the justification.
2. **Preview** shows per item what will happen and which items are skipped and why. Nothing is saved yet.
3. **Start for …** queues the run. You can leave the page.
4. **Bulk runs** lists all runs with progress (filter by kind); each item shows **Done**, **Skipped** with reason or **Failed**. **Stop** halts a run; **Retry** processes failed items again.

When a run is finished you get a task "Bulk run finished – done / skipped / failed".

- **Letters per language**: runs that write letters show below the counts how many went out in which language, for example "Letters: 12 in German, 2 in English"; each item shows its own. Every letter uses the correspondence language of its recipient.
- **Properties outside Germany**: the statement letters refer to German law. The preview of the statement runs **Letters** and **Record sending** warns when items concern properties in Austria, Switzerland or another country and marks those items; starting stays possible. See [Jurisdiction](jurisdictions.md#framework).
- **Broken template**: before the preview, at the start and once more before the first item the run checks the templates it uses. If one of them needs fixing (see [Document templates](templates.md#documents)), the run is refused or stops before the first letter, and the message names the template and its language.

<!-- requirement 217, decision 202 -->

![Bulk run](bulk-runs-page.png)

**Example** – comparative increases to €12.00 per m², effective 1 June 2027:

| Lease |     Area | Current | 3 years ago | Capping limit | Target |            Proposal |
| ----- | -------: | ------: | ----------: | ------------: | -----: | ------------------: |
| 1     | 62.50 m² |  700.00 |      650.00 | 20 % → 780.00 | 750.00 |          **750.00** |
| 2     | 80.00 m² |  760.00 |      700.00 | 20 % → 840.00 | 960.00 | **840.00** (capped) |
| 3     | 62.50 m² |  700.00 |      650.00 | 15 % → 747.50 | 750.00 | **747.50** (capped) |

## Good to know {#good-to-know}

- Every item is processed on its own: a failing item does not stop the run, and items done stay done. The exception is a template that needs fixing: it stops the run before the first letter, because every letter would fail.
- Starting the same run again skips items already done.
- At most 1,000 items per run.
- A lease whose last increase took effect less than 15 months before, or with an open increase, is skipped with its reason.

<!-- decision 87, requirement 026 -->

## Related chapters {#related}

- [Rent adjustments](rent-adjustments.md#overview)
- [Utility statements](utility-statements.md)
