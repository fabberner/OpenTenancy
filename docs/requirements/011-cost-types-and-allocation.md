# Feature: Cost types and allocation keys

- **Phase:** 3 – Utility costs, item 1
- **Status:** Done

## Goal
The organization has a catalogue of operating cost types, and every property states how each cost type is distributed over its units. This is the basis for recording bills (item 2) and for the statement (item 5).

## Users and roles
`ADMIN` and `MANAGER` change cost types, allocation rules and allocation values; all roles read.

## Flow (main scenario)
1. "Settings → Cost types" lists the catalogue: the 17 cost types of § 2 BetrKV plus "other operating costs", each with default key and "apportionable by default" (Q1). The user adds own types, renames or deactivates them.
2. The property page has a section "Utility costs": a table of the cost types used in the property with key, participating units (all, residential only, commercial only, chosen units) and valid from.
3. For keys that cannot be derived (co-ownership shares, custom key) the user enters a value per unit (e.g. 125/1,000).

## Data
**CostType** (per organization): `code` (e.g. `BETRKV_01_PROPERTY_TAX`, own types `CUSTOM_…`), `name`, `apportionableByDefault`, `defaultAllocationKey`, `active`, `sortOrder`. Seeded for every organization (also new ones).
**CostAllocationRule:** `propertyId`, `costTypeId`, `allocationKey` (AREA, PERSONS, UNITS, CONSUMPTION, CO_OWNERSHIP_SHARE, DIRECT), `unitScope` (ALL, RESIDENTIAL, COMMERCIAL, SELECTED), selected unit IDs, `meterType` (for CONSUMPTION), `validFrom`.
**UnitAllocationValue:** `unitId`, `allocationKey` (CO_OWNERSHIP_SHARE or CUSTOM), `value` (numeric 14,4), `validFrom`, `validTo`.

## Rules
- Without a rule of the property the cost type's default key applies with scope ALL (Q2).
- ALL = apartments and commercial units; parking spaces, garages, cellars and other units only with SELECTED (Q3).
- A rule with CONSUMPTION names the meter type whose readings are used (item 3).
- Rules apply from `validFrom`; the rule valid at the end of the billing period is used for the whole period (a key change during the period is not split).
- Cost types used by bills cannot be deleted, only deactivated.

## Implementation plan
- **Backend (`accounting`):** changesets for `cost_type` (seed via Java on organization creation and once for existing organizations), `cost_allocation_rule` (+ units), `unit_allocation_value`; `AllocationBasis` (pure: basis of a unit for a key and period, used by item 5).
- **API:** `/cost-types` (CRUD), `/properties/{id}/allocation-rules` (CRUD), `/units/{id}/allocation-values` (CRUD).
- **Frontend:** settings page cost types, utility cost section on the property page with rule dialog, allocation values in the unit dialog.
- **Tests:** seeding, defaults, scope resolution (all/residential/commercial/selected), validity dates, isolation, roles; Vitest; E2E: manager changes the key of a cost type for the demo property.

## Acceptance criteria
- [x] Every organization has the BetrKV catalogue; own types can be added and deactivated.
- [x] A property can override key and participating units per cost type.
- [x] Co-ownership shares can be entered per unit.

## Implementation notes
- **Seeding** happens in the database instead of Java: the function `seed_cost_types(organization_id)` (changeset `0025`) runs from an `AFTER INSERT` trigger on `organization` and once for existing organizations. 19 types: BetrKV no. 1–17 plus smoke detector maintenance (apportionable) and rental (not apportionable); codes `BETRKV_NN_…`, own types get `CUSTOM_…`.
- **Allocation values** are maintained per property (`/properties/{id}/allocation-values`) instead of per unit, in a table "Co-ownership shares" of the property's utility cost section; the unit dialog stays unchanged.
- **`AllocationBasis`** moves to item 5 (`StatementCalculator`), where it is needed together with leases, vacancy and readings.
- Rules are identified by property, cost type and `validFrom` (unique); a rule applies to periods starting on or after `validFrom`. A deactivated cost type cannot get new rules.
- Pages: "Cost types" (`/settings/cost-types`, linked from the organization settings), section "Utility costs allocation" on the property page.

## Not included
Splitting a key change within a billing period, agreed cost types per lease, pre-deduction (Vorwegabzug) as separate step.

## Open questions
Q1, Q2, Q3 – see `phase-3.md`.
