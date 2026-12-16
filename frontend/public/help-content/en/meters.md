# Meters and readings

Meters measure the consumption of water, heat, gas or electricity – for a building or a single unit. Their readings are the basis of allocation by consumption and of the heating cost calculation.

## Who may do it {#permissions}

- **Administrators**, **property managers** and **clerks** add, change, replace and delete meters.
- Readings are recorded by **administrators**, **property managers**, **clerks** and **accountants**.
- **Read-only** users see meters and readings.

<!-- decision 71, requirement 022 -->

## Meters of a property {#list}

The property page has a section **Meters**: the meters of its buildings and units with type, meter number, unit of measure, calibration and last reading.

The meters of one unit and of its building are also on the [unit page](units.md#unit-page), tab **Meters and components**.

![Meters](meters-section.png)

**Add meter**: choose the **Building or unit**, the **Type** (water, cold water, hot water, electricity, gas, heat meter, heat cost allocator), the **Meter number**, the **Unit of measure** (m³, kWh, units), **Installed on** and **Calibrated until**.

## Recording readings {#readings}

**Readings** in the row of a meter opens its readings. **Record reading** with date, value, reason (regular reading, move-in, move-out, meter replacement, special reading), who read it, a comment and optionally a photo.

![Readings of a meter](meters-readings.png)

- Readings can only rise: a value lower than an earlier reading (or higher than a later one) is rejected.
- At move-in and move-out, **Record move-in/out readings** on the lease page lists all meters of the leased units at once. The handover protocol records them as well.

## Consumption between readings {#consumption}

The consumption of a period is the reading at its end minus the reading at its start. If there is no reading on a day the statement needs – for example a move-out –, the value is interpolated by days.

Example: 120.000 m³ on 1 January, 170.000 m³ on 31 December (364 days later), move-out on 30 June without reading (180 days after the first reading): 50.000 × 180 ÷ 364 = **24.725 m³** until 30 June.

In a utility statement the nearest reading decides (decision 604):

- **Within 7 days** of the day needed – the start or end of the period, a change of tenant, the removal or installation of a meter – the value is estimated by days and the statement warns about it.
- **More than 7 days away**, or no reading at all: [step 2](utility-statements.md#step-2) shows an error naming the meter and the date, for example "WE 03: meter WZ-03 has no reading within 7 days of 30/06/2025 (change of occupant)". **Record reading** opens the readings of the meter with that date filled in. If no reading can be had, **Accept with note**: the value is then estimated by days as above. In the example the move-out reading is 180 days away – an error until it is recorded or accepted.

<!-- decision 39, requirement 013; requirement 213, decisions 603, 604 -->

## Replacing a meter {#replace}

**Replace meter** records the final reading of the old meter and the number and start reading of the new one on the same day. The old meter is kept; the consumption continues across both meters. Without this final and start reading a utility statement misses the readings at the removal and installation: if the nearest reading is more than 7 days away, step 2 shows an error until they are recorded or accepted with a note (see [Consumption between readings](meters.md#consumption)).

## Estimated readings {#estimated}

If a device failed, record the reading as **Estimated (device failed)** with the **Basis of the estimate**, for example the previous period or comparable rooms. The heating cost calculation treats it like a reading but watches the share of estimated area.

<!-- decision 100 -->

## Readings by tenants {#tenant-readings}

Tenants report the readings of the meters of their units in the portal, each with a photo. A meter marked **Read by the metering service** in its form (for example radio heat cost allocators) is not offered to them.

1. The portal checks every value at once. It refuses a date in the future, before the lease or not after the last reading, a value below the last reading and too many decimals (m³ and kWh three, units none).
2. It warns about an unusual consumption: the consumption per day since the last reading is compared with that between the last two readings. More than 2.0 times or less than 0.5 times is unusual, and the tenant has to confirm the value.
3. The readings of a lease arrive as one request of the kind **Meter readings** under **Requests**. Each meter shows the photo, the value, the two **Earlier readings** before the reported date (with who read them) and the factor, marked as usual or unusual. Click the photo to see it in full size; **Rotate left** and **Rotate right** turn the view, the stored photo stays as it is.
4. **Approve** stores a reading per meter with the reader "Tenant (portal)"; the photo moves to the pictures of the unit. Untick **Approve this meter** to leave a meter out, or enter a **Corrected value** – for example a digit misread on the photo – with a **Note to the tenant**. The corrected value is checked as you type, with its own factor below the field. If a corrected value is unusual, **Approve** asks you to confirm it.
5. In the list of requests filtered to open meter readings, **Approve all plausible** approves every report without a warning at once; the others stay for a look.

![Reviewing meter readings](meters-tenant-review.png)

Example: a cold water meter read 950.000 m³ on 31/12/2025 and 1,000.000 m³ on 31/12/2026 – 0.137 m³ a day. The tenant reports 1,075.500 m³ on 30/06/2027: 75.500 m³ in 181 days, 0.417 m³ a day, about 3.0 times as much. The portal asks the tenant to check the value, and you see "Unusually high: 3 × the usual consumption" next to the photo. If the tenant had reported 1,035.000 m³ (35.000 m³ in 181 days, factor 1.4, usual) and you correct it to 1,075.500 m³ after looking at the photo, **Approve** asks: "The corrected value of meter … is about 3 times the usual consumption. Approve anyway?" A correction to 1,030.000 m³ (factor 1.2) is stored without a question.

If the meter was replaced after the report, the review says so: a reading from before the replacement is stored for the old meter as usual. If the replacement was recorded with a date before the reading date, the reading cannot be stored for the old meter – the meter starts unticked; leave it out and ask for a reading of the new meter.

<!-- requirement 060, decisions 179-182; requirement 220 -->

## Reading requests {#reading-requests}

Before the annual statement, ask the tenants for their readings: in the property tab **Meters and components**, click **Request readings** in **Reading requests**, choose the whole property or one building, the reading date, the date to report by and the reason (regular or interim reading), and click **Ask the tenants**.

- The tenants with portal access get an email with a link, and the portal shows the request on its start page and on the page **Meter readings**.
- The request lists each unit with meters the tenants report: **reported**, **approved**, **rejected** or **missing**.
- After the date to report by, **Remind missing** sends one reminder to the tenants of the units still missing. Read the remaining meters yourself as usual, then **Close** the request.

![Reading requests](meters-reading-request.png)

<!-- decision 183 -->

From a utility statement, **Request readings from tenants** in step 2 creates such a request for the end of the period. See [Completeness](utility-statements.md#step-2).

## Good to know {#good-to-know}

- An expired calibration is marked "Calibration has expired"; the application creates a task three months before the calibration ends.
- A meter with readings is not deleted when it is replaced, so earlier statements stay traceable.

<!-- decisions 50, 51 -->

## Related chapters {#related}

- [Heating costs](heating-costs.md)
- [Consumption information](consumption-information.md) – monthly values from the metering company
- [Handover protocols](handover-protocols.md#fill-in)
- [The unit page](units.md#unit-page)
