# Feature: Documentation – utility costs and statements

- **Phase:** 7 – User documentation, item 5
- **Status:** Done

## Goal
A new user can prepare a complete utility statement: cost types and keys, bills, meters and readings, heating costs, calculation, checking, sending, deadlines and corrections.

## Chapters
| Chapter (id) | Sections |
|---|---|
| `cost-types` | catalogue of § 2 BetrKV, own cost types, apportionable or not, allocation keys and participating units per property |
| `bills` | recording bills, service period, household-related services (§ 35a EStG), link to outgoing payments, contractor invoices |
| `meters` | meters and their types, readings (regular, move-in, move-out, estimated), calibration |
| `external-cost-shares` | amounts per unit from a metering service, occupant periods |
| `heating-costs` | own calculation per HeizkostenV: consumption share, heated area, fuel costs (bills, stock FIFO), hot water split, tenant change with degree days, estimates, area-only allocation, CO₂ cost split |
| `utility-statements` | create and calculate, check the result, PDF, finalize and send (letter or email, portal), balance (additional payment, credit), prepayment adjustment, deadlines, corrections |

## Good to know (special cases and decisions to document)
- Cost types and keys: area, persons (person-days), units, consumption, co-ownership share, direct; default per cost type, overridable per property; parking spaces, garages and cellars only if chosen (decisions 35–37).
- Bills are allocated to the period by service period and days; without service period by invoice date (decision 38).
- Mid-year changes by days or person-days; consumption from move-in/move-out readings, otherwise estimated by days with a warning (decision 39).
- Vacancy is borne by the owner; with the persons key a vacant unit counts as one person (decision 40).
- Billing period: any 12 months, default calendar year; statements only for leases with prepayments, none for flat rates (decisions 42, 43).
- Balance: additional payment due 30 days after sending; credit set off against the next rents (decision 44).
- Prepayment adjustment proposal = costs ÷ 12 rounded up to whole euros, from the month after next following sending (decision 45; § 560 (4) BGB).
- Rounding per line, total = sum of lines (decision 46).
- Finalized statements are read-only; corrections create a new version and a correction charge (decision 47).
- Deadline: warning three months before; after 12 months no additional payment for residential leases (decision 48; § 556 (3) BGB).
- Heating per HeizkostenV: supported systems, 50–70 % consumption share (default 70 %), fuel costs, § 9 (2) formula with warning, § 9b tenant change, § 9a estimates and the 25 % rule, CO₂ ten-step model and 50 : 50 for commercial leases (decisions 96–102) – with the reference example of `phase-6.md`.
- External cost shares remain possible when the metering service calculates (decision 41).

## Screenshots (both languages)
Cost type list, allocation rules of a property, bill form, meter readings, heating settings of a property, heating result table, statement overview with warnings, statement PDF (first page), deadline overview, correction.

## Context help
Cost types, bills, meters, heating, statement list and detail, deadline overview.

## Implementation plan
As in requirement 034: chapters from requirements 011–016 and 028 and the decisions above; worked examples (allocation by area with a vacancy, the heating reference example 6,000 € with tenant change); screenshot scenarios in `frontend/help-screenshots/utility-statements.spec.ts`; `HelpLinkComponent` in the listed pages; glossary terms.

## Acceptance criteria
- [x] The whole flow from bill to sent statement and correction is described in both languages with screenshots.
- [x] Every special case listed above appears under "Good to know" with its source comment; the heating chapter contains the reference example with its figures.
- [x] The "?" buttons of the listed pages open the matching sections.

## Implementation notes
- Chapters `utility-statements`, `cost-types` ("Cost types and allocation"), `bills`, `meters` ("Meters and readings"), `heating-costs` and `external-cost-shares` ("Metering service amounts") in both languages with the reference examples of `phase-3.md` (property tax and water by area and persons, C's statement 625.90 − 360.00 = 265.90), requirement 012 (insurance by service period), 013 (interpolation), 014 (metering service amounts) and the heating example of `phase-6.md` with the tenant change and the CO₂ steps.
- Permissions as implemented: cost types and allocation rules `MASTER_DATA_WRITE`; bills `ACCOUNTING_WRITE`; preparing runs and heating `STATEMENT_PREPARE` (incl. clerks and accountants); finalizing, sending, accepting prepayments and corrections `ACCOUNTING_APPROVE`.
- "?" buttons on the cost type page, the allocation, meter and heating sections, the bills page, the statement runs, a run and the deadline overview.
- **Finding:** the statements of the demo data showed no prepayments – months before the accounting start have no charges. Decided as decision 127 and fixed in its own pull request (#73).
- The screenshot scenario creates and calculates a statement run of the previous year and deletes it again; the screenshot helper waits until snack bars have disappeared.

## Not included
Explanations of every BetrKV cost type beyond the catalogue names.
