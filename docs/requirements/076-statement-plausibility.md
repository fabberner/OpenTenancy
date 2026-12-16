# Feature: Plausibility checks for utility statements

- **Phase:** 13 – Statements, users and developer documentation, item 3
- **Status:** Approved (2026-11-28); done

## Goal
Before a statement run is finalized, the application points out what looks wrong: unusual changes, missing or duplicate bills, prepayments far from the costs, and implausible consumption. This adds to the completeness checks that exist today (decision 245).

## Users and roles
- **Warnings:** shown to users with `STATEMENT_PREPARE` in the run's "Check" tab, as today.
- **Thresholds:** in Settings › Cost types › "Checks", changed by users with `ACCOUNTING_SETTINGS`.

## Flow (main scenario)
The "Check" tab gets a second group, **"Plausibility"**, below the existing completeness warnings. Each warning names the cost type, unit or lease, the values compared and a link to the place to look.
1. **Cost type change:** the costs of a cost type differ by more than **25 %** from the previous year's final run of the property. Example: "Wasserversorgung: 2.410,00 € (Vorjahr 1.825,00 €, + 32,1 %)".
2. **Cost type missing:** a cost type had bills last year and has none this year. Example: "Gartenpflege: keine Rechnung 2026 (Vorjahr 840,00 €)".
3. **Possible duplicate bill:** two bills with the same vendor and amount, with invoice dates at most 7 days apart, or the same invoice number. Both are linked.
4. **Statement change of a lease:** the result of a lease differs by more than **30 %** from its previous year's costs. This is shown only for leases with 12 months in both years.
5. **Prepayments far from costs:** a lease's prepayments cover less than **70 %** or more than **130 %** of its costs, with a hint to adjust the prepayment.
6. **Consumption outlier:** a unit's consumption per m² for a meter type is above **200 %** or below **30 %** of the property average (units with readings only). This could be a reading or meter error.
7. **Persons missing:** a let apartment with 0 persons recorded while a cost type uses the persons key. Today this is counted as one person; the warning names it.

## Rules
- **Warnings only:** finalizing stays possible (as today). A warning can be marked "checked" with an optional note, which is stored with the run and visible in the audit log.
- **Previous year:** the last final run of the same property whose period ends 12 months (±31 days) before this one. Without one, checks 1, 2 and 4 are skipped with the note "no previous statement".
- **Thresholds:** per organization: change % (25), lease change % (30), prepayment coverage low and high (70/130), consumption factor high and low (2.0 / 0.3), duplicate window in days (7). Checks can be switched off one by one.
- **Calculated after "Calculate":** the existing check flow; no extra button.

## Edge cases and error cases
- **New property:** no previous year, so only checks 3, 5, 6 and 7 run.
- **Cost type renamed or regrouped:** compared by cost type ID, not by name or position.
- **Lease changes within the year:** checks 4 and 5 use the months of the lease in the period; check 4 is skipped below 12 months.
- **Meter replaced during the year:** consumption is the sum of both meters, as in the calculation.

## Data
- `statement_check_settings` per organization (thresholds, switches).
- `utility_statement_check_ack` (run_id, code, subject, note, acknowledged_by, at).

## Implementation plan
- **Backend:**
  - `StatementPlausibility` (pure functions over the run data and the previous run), results as the existing `Warning` with new codes;
  - settings API;
  - acknowledgement endpoint.
- **Liquibase:** changeset for the two tables with defaults per organization.
- **Frontend:** "Plausibility" group in the Check tab with "Mark as checked", settings tab "Checks"; Transloco de/en.
- **Tests:**
  - one test per check with a small hand-made example at the boundary: water 1,825.00 → 2,281.25 is exactly +25.0 % (no warning) and 2,281.26 warns; duplicate within 7 and 8 days; prepayments 70.0 % no warning and 69.9 % warns; consumption factor exactly 2.0;
  - skipped checks without a previous year;
  - acknowledgement with note;
  - Vitest;
  - E2E: the demo run 2026 of Lindenhof shows the seeded water increase.
- **Demo data:** the history changeset includes a water increase of 32 % and one duplicate bill in 2026.

## Acceptance criteria
- [ ] Given water 2,410.00 € in 2026 and 1,825.00 € in 2025, when the run is calculated, then the Check tab shows the change warning with both amounts and + 32,1 %.
- [ ] Given exactly + 25.0 %, then no warning is shown.
- [ ] Given two bills of the same vendor with the same amount 5 days apart, then both are listed as a possible duplicate.
- [ ] Given a warning marked as checked with a note, then it stays visible as checked and the note is in the audit log.
- [ ] Given a property without a previous statement, then checks 1, 2 and 4 are skipped with a note.
- [ ] Given changed thresholds, then the warnings follow them.

## User documentation
- **Help:** `utility-statements.md#check` (new section with the seven checks, the thresholds and "mark as checked", screenshot of the Check tab); `cost-types.md` (the settings tab).
- "What's new".

## Not included
- Comparisons with external values, automatic corrections, checks for WEG statements.

## Implementation notes
- **Backend:**
  - `StatementPlausibility` (pure) runs the seven checks after "Calculate" (`StatementService.calculate`); the warnings are stored with the run like the completeness warnings, with the group `PLAUSIBILITY`, the compared values (`params`), the bills concerned and a `subject` for "mark as checked". Codes `PLAUSIBILITY_*`; without a previous run one note `PLAUSIBILITY_NO_PREVIOUS`.
  - Previous year: the final run of the property whose period ends twelve months (± 31 days) earlier. Its costs per cost type are the bills of that period (as in its "Costs" tab), its lease costs the stored statements of leases with the whole period.
  - Duplicates: bills with an apportionable amount in the period, same vendor and same gross amount within the window, or same vendor and invoice number (ignoring case and blanks).
  - Consumption: meters of water, cold and hot water, heat, heat cost allocators, gas and electricity; the average is the mean of the units' values per m² (at least two units with readings).
  - API: `GET/PUT /api/v1/statement-check-settings` (changing needs `ACCOUNTING_SETTINGS`), `PUT/DELETE /api/v1/statement-runs/{id}/checks/{subject}` (`STATEMENT_PREPARE`) with an optional note; the run response shows who marked a warning and when. Changeset `0097`: `statement_check_settings` (one row per organization, defaults without a row) and `utility_statement_check_ack` (audit log).
  - The settings also hold the threshold from which the letter of requirement 075 marks changes against the previous year (3 %).
- **Demo data:** changeset `0098` adds a further water bill to Wohnanlage Lindenhof for last year (water + 32 % against the final run of the year before) and records last year's insurance bill a second time five days later.
- **Frontend:** group "Plausibility" in the run's tab "Check" with "Mark as checked" (dialog with note) and "Undo"; tab "Checks" under Settings › Cost types with switches and thresholds.
- **Tests:** `StatementPlausibilityTest` (boundaries: + 25.0 % / 2,281.26; 7 / 8 days; 70.0 % / 69.9 %; factor 2.0 / 2.5; switches and thresholds), `StatementPlausibilityIntegrationTest` (no previous year, + 32.1 %, duplicate, mark with note in the audit log, permissions, changed threshold), Vitest `plausibility.spec.ts`, E2E `statements` (demo run shows the water increase, marked as checked).
- **Deviations:**
  - Duplicate warnings link to the bill list, not to the single bills: the bill list has no deep link to one bill.
  - The demo run is last year's run (the run of the current year has no complete data); the demo data also shows other warnings (lease changes, cost types of the year before), because the historic demo statements are rough.
