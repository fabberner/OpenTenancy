# Feature: Meters and readings

- **Phase:** 3 – Utility costs, item 3
- **Status:** Done

## Goal
The user records the meters of buildings and units and their readings, so consumption-based costs can be distributed and move-ins and move-outs are documented.

## Users and roles
`ADMIN` and `MANAGER` manage meters; they and `ACCOUNTANT` record readings; `READONLY` reads.

## Flow (main scenario)
1. The property page has a section "Meters": meters per building and unit with type, number, unit of measure, calibrated until, last reading.
2. The user records readings (date, value, reader, reason; comment for SPECIAL; optional photo as document).
3. On move-in and move-out the lease page offers to record the readings of all meters of the leased units (reason MOVE_IN / MOVE_OUT).
4. A meter replacement records the final reading of the old meter and the start reading of the new one; consumption continues across both.

## Data
**Meter:** `buildingId` or `unitId`, `officialId`, `type` (WATER, COLD_WATER, HOT_WATER, ELECTRICITY, GAS, HEATING, HEAT_COST_ALLOCATOR), `measurementUnit` (M3, KWH, UNITS), `installationDate`, `calibratedUntil`, `replacedByMeterId`, `removedDate`.
**MeterReading:** `meterId`, `readingDate`, `value` (numeric 14,3), `reader`, `reason`, `comment`, `documentId`.

## Rules
- Readings of a meter increase over time; a lower value is rejected unless the reason is METER_REPLACEMENT on the new meter.
- **Consumption in a period** = reading at the end − reading at the start; readings on other days are interpolated linearly by days (Q5).
  Example: readings 120.000 m³ on 1 January and 170.000 m³ on 31 December (364 days apart), move-out on 30 June without reading (180 days after the first reading): 50.000 × 180 ÷ 364 = 24.725… → **24.725 m³** consumption until 30 June (three decimals).
- Expired calibration is marked (Q16).

## Implementation plan
- **Backend (`property`):** changesets `meter`, `meter_reading`; `Consumption` (pure: consumption and interpolation, with the example), services, controllers; a query for the accounting module (consumption per unit, meter type and period).
- **API:** `/properties/{id}/meters`, `/meters/{id}` (CRUD, replace), `/meters/{id}/readings` (CRUD), `/leases/{id}/meter-readings` (move-in/out form).
- **Frontend:** meter section on the property page, reading dialog, move-in/out reading dialog on the lease page.
- **Tests:** `ConsumptionTest` (example, replacement, missing readings), monotony, isolation, roles; Vitest; E2E: reading on move-out.
- **Demo data:** cold and hot water meters per apartment of Lindenhof with readings at the start and end of the previous year.

## Acceptance criteria
- [x] Meters of buildings and units can be recorded, replaced and read.
- [x] Consumption of a period, with interpolation, matches the hand-calculated example.
- [x] Move-in and move-out readings can be recorded from the lease page.

## Implementation notes
- **Permissions:** meters (add, change, replace, delete) need `MASTER_DATA_WRITE`; readings (including move-in/out and photos) need `ACCOUNTING_WRITE`, so accountants record them.
- **Readings:** one per meter and day; values never decrease relative to the neighbouring readings (`MonotonicReading`); readings outside the meter's installation and removal dates are rejected; SPECIAL needs a comment. Photos are uploaded with `POST /meters/{id}/readings/{id}/photo` and stored as pictures of the property (of the unit for unit meters).
- **Replacement** (`POST …/meters/{id}/replacement`): final reading of the old meter (reason METER_REPLACEMENT), removal date and `replacedByMeterId`; the new meter gets the same place, type and unit with its start reading. Meters with readings cannot be deleted, only replaced.
- **`Consumption`** (pure): reading at the end minus reading at the start; values without reading are interpolated linearly by days or extrapolated from the two nearest readings, marked as estimated (decision 39); several meters of a unit and type (replacements) are summed over the days each was in use. `MeterConsumptionQuery` offers this to the statement (item 5).
- **Leases:** `GET /leases/{id}/meters` lists the meters in use in the leased units; `POST /leases/{id}/meter-readings` records MOVE_IN or MOVE_OUT readings of several meters on one day. The lease page shows a "Meters" section; the dialog suggests move-out on the end date if the lease has one, otherwise move-in on the start date.
- **Calibration** (decision 50): `calibrationExpired` in the response, shown as warning icon.
- Units, buildings and properties with meters cannot be deleted (`HAS_METERS`).
- `meterType` of consumption allocation rules (requirement 011) is now checked against the meter types.
- Demo data (changeset `0029`): cold and hot water meter per apartment of Wohnanlage Lindenhof with readings on 1 Jan and 31 Dec 2025; the hot water meter of WE 01 has an expired calibration.

## Not included
Remote reading, heat cost allocators' own calculation (later, decision 6), tasks for calibration (Phase 4).

## Open questions
Q5, Q16 – see `phase-3.md`.
