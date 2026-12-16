# Feature: Heating and hot water costs per HeizkostenV

- **Phase:** 6 – Portals and extensions, item 2
- **Status:** Done

## Goal
Landlords and managers with a central heating system calculate heating and hot water costs themselves from the meter readings, instead of entering the metering service's results by hand (requirement 014). The result is part of the utility statement and follows the HeizkostenV: consumption share, split of a combined system into heating and hot water, tenant changes, estimates for failed devices, and the CO₂ cost split between tenant and landlord.

## Users and roles
`STATEMENT_PREPARE` (ADMIN, MANAGER, CLERK, ACCOUNTANT) sets up the heating of a property and enters fuel stocks and readings (readings with `METER_READING_WRITE`, as today); the calculation runs with the utility statement (requirement 015).

## Flow (main scenario)
1. **Setup per property** (tab "Heating" on the property): system (heating only, hot water only, combined), fuel (gas, oil, pellets, electricity/heat pump, district heating), the heat meter of the hot water preparation (combined systems), consumption shares for heating and hot water (50–70 %, default 70 %), heated area per unit (default: unit area), valid from a date. Units are assigned their heating meters (heat cost allocators or heat meters) and hot water meters (existing meters, requirement 013).
2. **Costs:** bills of the cost types heating, hot water and combined heating/hot water (BetrKV no. 4–6) of the period; for oil and pellets the opening and closing stock (quantity) per period; fuel bills carry the quantity and the CO₂ emissions stated on them.
3. **Readings:** start and end of the period and at tenant changes (move-out readings of the handover protocol, requirement 020, are used); missing readings are estimated by hand with a reason.
4. **Calculation** with the utility statement run: the cost types with key `HEATING_COSTS` are calculated by HeizkostenV instead of being entered as metering service amounts; the "Check" tab shows the steps (energy split, costs per unit of consumption, per m², estimates) and warnings.
5. **Statement letter:** per lease the heating and hot water section with total costs, split, consumption and area shares, own consumption and area, and the CO₂ split (requirement 016 letter extended).

## Rules (HeizkostenV)
- **Costs (§ 7 (2), § 8 (2)):** fuel actually consumed (oil/pellets: opening stock + purchases − closing stock, valued first-in-first-out; gas, electricity, district heating: bills of the period), operating electricity, maintenance and cleaning of the system, chimney sweep, metering service and device rental – i.e. all bills of the three cost types in the period.
- **Combined systems (§ 9):** the energy for hot water is the heat meter reading of the hot water preparation; its share of the total energy (fuel energy from the bills, kWh) splits the costs. Without the heat meter: Q = 2.5 kWh/(m³·K) × hot water m³ × (60 °C − 10 °C); if the hot water volume is unknown, 32 kWh per m² heated area; the statement warns (the meter is mandatory).
- **Allocation (§ 7 (1), § 8 (1)):** consumption share (50–70 %) by the consumption of the unit (heat cost allocator units or kWh of heat meters; hot water m³), the rest by heated area; per property one consumption share each for heating and hot water.
- **Tenant change (§ 9b):** consumption by the interim reading; the area share of heating by degree days (table below), of hot water by days; without interim reading, the unit's whole heating share by degree days and hot water share by days, with a warning.
- **Degree days (‰ per month):** Jan 170, Feb 150, Mar 130, Apr 80, May 40, Jun 13⅓, Jul 13⅓, Aug 13⅓, Sep 30, Oct 80, Nov 120, Dec 160 (total 1,000); a partial month counts by days.
- **Estimates (§ 9a):** a reading marked as estimate counts like a reading; if estimated units cover more than 25 % of the heated area, all costs of that system in the period are allocated by area only, with a warning.
- **CO₂ split (CO2KostAufG):** for gas, oil and pellets: emissions of the period (from the fuel bills) ÷ living area of the building = kg CO₂/m²/year → tenant share by step (< 12: 100 %, 12–17: 90 %, 17–22: 80 %, 22–27: 70 %, 27–32: 60 %, 32–37: 50 %, 37–42: 40 %, 42–47: 30 %, 47–52: 20 %, ≥ 52: 5 %); commercial leases 50 %; the landlord's share of each lease's CO₂ costs is deducted in its statement and borne by the owner (owner statement). Vacant units: all costs to the owner as today.
- **Rounding:** costs per unit of consumption and per m² are not rounded; each lease's line is rounded half-up to cents; the difference to the total (a few cents) goes to the owner's line, as for other cost types.

Hand-calculated example: `phase-6.md`, "Heating costs per HeizkostenV" (6,000.00 € → A 1,828.00, B 2,910.00, C 1,262.00; tenant change C1 758.63, C2 503.37).

## Edge cases and error cases
- Consumption share outside 50–70 % → validation error.
- A unit without heating meter in a property with HeizkostenV setup → warning; it takes part by area only (and the program says the tenant may cut 15 %, § 12).
- Meter replaced during the period → readings of both meters are added (as for other consumption meters).
- Negative consumption (reading lower than before) → error at the reading (exists, requirement 013).
- Fuel stock missing for oil → error in the check tab; no calculation.
- No CO₂ values on the bills → warning; split not applied.

## Data
- **HeatingSetup:** `propertyId`, `validFrom`, `system` (HEATING, HOT_WATER, COMBINED), `fuel` (GAS, OIL, PELLETS, ELECTRICITY, DISTRICT_HEATING), `heatingConsumptionPercent`, `hotWaterConsumptionPercent`, `hotWaterHeatMeterId`, `fuelEnergyKwhPerUnit` (e.g. 10 kWh per litre oil, for the § 9 split).
- **UnitHeating:** `unitId`, `heatedAreaSqm` (optional), heating and hot water meters assigned via the existing meter (`heatingRole`: HEATING, HOT_WATER).
- **FuelStock:** `propertyId`, `date`, `quantity`, `unit` (LITRE, KG).
- **Bill:** new `fuelQuantity`, `fuelEnergyKwh`, `co2Kg`, `co2Costs` (fuel bills).
- **MeterReading:** new `estimated` (boolean) and `estimateReason`.
- **AllocationKey:** new `HEATING_COSTS`; **UtilityStatementLine:** detail fields for the heating section (consumption, basis, CO₂ shares).

## Implementation plan
- **Backend (`accounting` + `property`):** changesets for setup, stocks, bill and reading fields; `HeatingCostCalculator` (pure, BigDecimal, with the reference example and further hand-calculated cases: oil stock FIFO, missing hot water heat meter formula, 25 % estimate rule, CO₂ steps, tenant change with partial month) called by `StatementCalculator` for cost types with key `HEATING_COSTS`; inputs prepared by `StatementService` (readings per meter and occupant period via `MeterConsumptionQuery`, fuel bills, stocks); check-tab warnings `HOT_WATER_FORMULA`, `INTERIM_READING_MISSING`, `ESTIMATES_OVER_25_PERCENT`, `CO2_MISSING`, `UNIT_WITHOUT_HEATING_METER`, `FUEL_STOCK_MISSING`; letter template section; owner statement gets the landlord CO₂ share as expense.
- **Frontend:** property tab "Heating" (setup, unit assignment, fuel stocks), bill dialog fields for fuel bills, reading dialog "estimate" with reason, check tab heating steps, statement detail heating section; i18n en/de.
- **Tests:** calculator unit tests with hand-calculated examples (required by CLAUDE.md for billing logic), statement integration test from setup and readings to letter text, CO₂ in owner statement, coverage of existing metering-service path (DIRECT) unchanged; E2E: Lindenhof 2025 statement with heating calculated from demo readings.
- **Demo data:** Lindenhof gets a combined gas system, heat cost allocators and hot water meters per flat with readings for 2025 and a tenant change reading.

## Implementation notes
- **Database** (changeset `0051`): `heating_setup` (per property from a date: system, fuel, meter type of the units, consumption shares, heat meter of the hot water preparation, kWh per litre/kg), `fuel_stock`, `unit.heated_area_sqm`, fuel figures on `bill` (`fuel_quantity`, `fuel_energy_kwh`, `co2_kg`, `co2_costs`), `meter_reading.estimated`/`estimate_reason`, allocation key `HEATING_COSTS`, the steps of the calculation on the run (`utility_statement_run.heating`) and the parts per statement line (`utility_statement_line.heating`). Demo data `0052`: Lindenhof with a combined gas system, allocators, the heat meter of the hot water preparation and the bills of 2025; cost type "Verbundene Heizungs- und Warmwasseranlagen" uses the key from 2025.
- **Calculation:** `HeatingCostCalculator` (pure) with `DegreeDays` and `FuelValuation` (FIFO); `StatementCalculator` passes the occupied and vacant segments of every unit with their consumption and turns the shares into one line per lease (all its units) and one owner line for vacancy. `StatementService` pools all bills of the cost types with the key `HEATING_COSTS`, values oil and pellets from the stocks of the day before the period (or its first day) and of its last day (or the day after), and reads which units have meters and estimated readings.
- **Meters:** the units' heating meters are their meters of the type chosen in the setup (heat cost allocators or heat meters), hot water meters those of type HOT_WATER; no separate assignment table (plan: `UnitHeating`, `heatingRole`). The heated area is a column of the unit.
- **Interim readings:** a change of occupant counts as without interim reading if the consumption at the change had to be interpolated while the period's own readings exist.
- **Rounding:** each occupant's amount is rounded to cents, like all other cost types; the plan said the difference goes to the owner's line, which the existing calculation does not do for other keys either – kept consistent.
- **Units without heating meter** take part in the area part only (warning); hot water without meters (or volume) is allocated by area only.
- **Letter:** a section "Heiz- und Warmwasserkosten nach der Heizkostenverordnung" with the split, the tenant's consumption and area parts and the CO₂ deduction. **Owner statement:** the report names the CO₂ costs the landlord bore in the utility statements sent in the period; they already reduce the statement balances (cash basis), so no separate expense line.
- **UI:** "Heating (HeizkostenV)" box on the property (setups, fuel stocks), heated area in the unit dialog, fuel fields in the bill dialog for heating cost types, "estimated" with reason in the readings dialog, heating steps in the check tab and the parts per line in the statement.
- **Demo:** no tenant change in the demo period; the calculator and integration tests cover it with the reference example.

## Acceptance criteria
- [x] The reference example gives exactly A 1,828.00, B 2,910.00, C1 758.63, C2 503.37.
- [x] Oil and pellets are valued from stocks first-in-first-out; gas by bills.
- [x] Without hot water heat meter, the § 9 formula is used and the check tab warns.
- [x] More than 25 % estimated area switches the system to allocation by area with a warning.
- [x] The CO₂ split follows the ten steps; the landlord share is deducted and shown in the owner statement.
- [x] Properties without heating setup keep entering metering service amounts (requirement 014) unchanged.

## Not included
Monthly consumption information (§ 6a), rating factors per radiator, import of metering service files, remote reading, district heating with own allocation rules of the supplier, decentralised gas heating per flat, solar thermal/heat pump special rules (§ 11 exceptions), the tenant's 15 % cut (§ 12) as calculation.

## Open questions
Q8–Q14 – see `phase-6.md`.
