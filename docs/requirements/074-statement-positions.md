# Feature: Statement positions and mixed allocation keys

- **Phase:** 13 – Statements, users and developer documentation, item 1
- **Status:** Approved (2026-11-28); done

## Goal
- **Positions:** organizations decide how their utility statements are structured, i.e. which cost types form one position, its name and its order. The default is set in the settings, and a property may differ from it.
- **Mixed keys:** a cost type can be split by a mixed key such as 50 % area and 50 % persons (decisions 242, 243).

## Users and roles
- **Defaults:** in Settings › Cost types, users with `ACCOUNTING_SETTINGS`.
- **Property positions and rules:** on the property page, users with `MASTER_DATA_WRITE` (as the allocation rules today).

## Flow (main scenario)
1. **Settings › Cost types › tab "Statement positions"**, the default for all properties:
   - a list of positions, each with a name (de/en) and its cost types;
   - drag to reorder;
   - a cost type belongs to exactly one position;
   - preset: one position per cost type in catalogue order, plus "Wasser und Abwasser" (BetrKV 02 + 03) and "Müll und Straßenreinigung" (as one cost type today).
2. **Property page › Utility costs allocation › "Statement positions":**
   - "Use the default" (preset);
   - or "Own positions for this property": a copy of the default to change. Later changes of the default no longer apply then, and a hint shows that the property differs.
3. **Rule check:** all cost types of a position must use the same allocation key and the same participating units in the property. Otherwise the position is shown with a warning, and the statement shows its cost types as separate lines under the position heading.
4. **Mixed key:**
   - in an allocation rule, the key **"Mixed"** with two or three parts, each a key with a percentage (sum 100 %);
   - e.g. 50 % area + 50 % persons, or 30 % area + 70 % consumption for cold water with meters.
5. **Statement:** a mixed key gives one line per part in the calculation (as the heating split today), and the position shows the sum.

## Rules
- **Positions** affect only the display and the grouping of the statement letter, the run's "Costs" tab and the reports (requirement 068). The amounts per cost type stay the same.
- **Rounding:**
  - single key: as today, per line;
  - mixed key: each part per lease to the cent, and the cost type's share is the sum of the parts;
  - a position shows the sum of its cost type lines.
- **Allowed parts:** area, persons, units, co-ownership share, consumption (with meter type). "Direct" and "Heating cost regulation" cannot be part of a mixed key.
- **Vacancy:** each part follows the vacancy rules of its key (decisions 39, 40).
- **Statements already final** keep their stored lines and position names (snapshot), so a later change of positions does not change old letters.

## Edge cases and error cases
- **Cost type not in any position** (a new own cost type): it is added at the end as its own position, automatically.
- **Position without cost types:** not shown.
- **Mixed key with a part whose basis is zero** (no persons recorded): that part goes to the owner as today, with the existing warning per part.
- **A property's own positions** refer to a cost type deactivated later: the position stays, without that cost type.

## Data
- `statement_position` (organization default when property_id null, else the property's): id, property_id, sort_order, name_de, name_en.
- `statement_position_cost_type` (position_id, cost_type_id).
- `cost_allocation_rule.allocation_key` gets `MIXED`.
- `cost_allocation_rule_part` (rule_id, allocation_key, meter_type, percent).
- `utility_statement_line.position_name` and `position_order` as the snapshot.

## Implementation plan
- **Backend:**
  - `StatementPositions` (resolve the positions of a property: own or default; check the rule consistency);
  - `Allocator` support for mixed keys (one basis per part);
  - snapshot in the statement lines;
  - API for defaults and property positions.
- **Liquibase:** changeset with the tables, the default positions per organization (trigger for new organizations) and the column backfill for final statements (position = cost type name).
- **Frontend:** settings tab with drag and drop (CDK), property section, mixed key in the rule dialog, Transloco de/en.
- **Tests:**
  - **mixed key by hand:** water 3,285.00 € by 50 % area + 50 % persons for the apartment of the layout example (72 of 420 m², 730 of 5,110 person-days):
    - area part 1,642.50 × 72 ÷ 420 = 281.57;
    - persons part 1,642.50 × 730 ÷ 5,110 = 234.64;
    - share 516.21;
  - grouping does not change amounts (existing statement tests unchanged);
  - a property's own positions;
  - the snapshot keeps old names;
  - inconsistent keys in one position;
  - Vitest; E2E: group two cost types and see one position in the run.

## Acceptance criteria
- [ ] Given the default "Wasser und Abwasser", when a statement is calculated, then the letter shows one position with 469.28 € (layout example, see the implementation notes) and the two cost types as small print.
- [ ] Given a property with own positions, then a change of the default does not change that property.
- [ ] Given the mixed key example, then the share is 516.21 €.
- [ ] Given a final statement, when the positions are renamed, then the stored letter and lines keep the old names.
- [ ] Given cost types with different keys in one position, then the settings show a warning and the statement lists them separately.

## User documentation
- **Help:**
  - `cost-types.md` gets new sections `#positions` and `#mixed-key` (screenshots of the settings tab and the rule dialog);
  - `utility-statements.md#calculation` (mixed key example).
- "What's new".

## Not included
- Different positions per lease, positions for WEG statements.

## Implementation notes
- **Backend:**
  - `StatementPositionService` resolves the positions of a property: its own, else the organization's stored default, else the preset (one position per cost type in catalogue order, `BETRKV_02` and `BETRKV_03` as "Wasser und Abwasser" / "Water and sewage"). Cost types in no position are added at the end; inactive cost types leave the editor but keep their place for statements. The rule check compares key, meter type, parts, scope and units of the rule valid today (or the default key).
  - API: `GET/PUT/DELETE /api/v1/statement-positions` (default; changing needs `ACCOUNTING_SETTINGS`), `GET/PUT/DELETE /api/v1/properties/{id}/statement-positions` (own positions; `MASTER_DATA_WRITE`). `PUT` replaces the whole list.
  - Mixed key: `AllocationKey.MIXED`, rule parts in `cost_allocation_rule_part`, `parts` in the rule API (2–3 parts, allowed keys, each key once, 0 < percent < 100, sum 100). `StatementCalculator` splits the cost by percentage (rounded to cents, the last part takes the remainder) and distributes each part as a cost of its own; its lines carry `percent`. A cost type's default key cannot be `MIXED`.
  - Snapshot: `utility_statement_line.position_name_de`, `position_name_en`, `position_order`, `allocation_percent`; existing lines were backfilled with the cost type name. Lines are read in position order.
  - The letter groups its rows by position: a position of one cost type is one row as before; otherwise a heading row with the sum and the lines in small print (`rows.style` = `position` / `detail`, the only change to the shipped template).
  - The costs tab of a run and the statement lines return the position; the operating cost report sums its series by position (the chosen property's positions, otherwise the default) with German and English names.
- **Frontend:** tab "Statement positions" under Settings › Cost types (drag and drop with CDK, names de/en, cost types, save, back to the preset); section "Statement positions" on the property's tab "Costs and heating" (use the default / own positions, warning for different keys); mixed key with 2–3 parts in the rule dialog; position column in the run's costs tab; position and percentage in the statement dialog; report series named by position.
- **Tests:** `StatementCalculatorTest` (mixed key by hand 281.57 + 234.64 = 516.21; parts adding up; a part without basis to the owner), `StatementPositionsTest` (preset, completion), `StatementPositionIntegrationTest` (default, letter, snapshot, own positions, different keys, mixed key via the API), Vitest `statement-positions.spec.ts` and `allocation.spec.ts`, E2E `statement-positions.spec.ts`.
- **Deviations:**
  - The layout example of the mock-up shows "Wasser und Abwasser" with 469.29 €, calculated as one line. By the rule of this requirement each cost type is rounded on its own: 1,825.00 × 730 ÷ 5,110 = 260.71 and 1,460.00 × 730 ÷ 5,110 = 208.57, so the position shows **469.28 €**. The acceptance criterion and the test use 469.28 €.
  - The default positions are not seeded per organization by a trigger: without stored positions the application uses the preset; the first save stores them.
  - The snapshot stores the position name in both languages, so a letter written later in the other language keeps the names of the calculation.
