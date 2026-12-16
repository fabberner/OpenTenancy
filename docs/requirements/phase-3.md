# Phase 3 – Utility costs (phase run)

- **Status:** Done (2026-11-19) – all items implemented and merged (pull requests #28–#32; items 4 and 5 together in #31)
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase")

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `011-cost-types-and-allocation.md` – cost type catalogue (§ 2 BetrKV), allocation keys per property, manual allocation values (e.g. co-ownership shares) | units, leases | – |
| 2 | `012-bills.md` – incoming invoices with cost type, scope, service period, apportionable and § 35a amounts; link to outgoing payments | 1, documents, payments | – |
| 3 | `013-meters.md` – meters of buildings and units, readings (move-in, move-out, regular, replacement), consumption | units | – |
| 4 | `014-external-cost-shares.md` – heating and hot water costs per unit and occupant period from the metering service statement | 1, 3 | – |
| 5 | `015-utility-statements.md` – statement run per property and period, one statement per lease, mid-year changes, vacancy, balance as charge, prepayment proposal | 1–4, charges | – |
| 6 | `016-statement-pdf-and-deadlines.md` – statement letter as PDF, sending, corrections as new version, deadline overview (12 months) | 5, ADR-005 | – |

Each item is one branch and one pull request, merged when CI is green.

## Cross-cutting design
- **Module:** everything in `accounting`, except meters and readings in `property` (they belong to buildings and units). The statement calculation is a pure function (`StatementCalculator`) without database access, fully unit-tested with hand-calculated examples.
- **Money and quantities:** amounts `numeric(12,2)` HALF_UP (ADR-006); consumption `numeric(14,3)`; areas from the units (`areaSqm`).
- **Time-proportional shares** are computed in days of the billing period (both ends inclusive).
- **Permissions:** cost types, allocation rules, meters: master data (`ADMIN`, `MANAGER`); bills, readings, external cost shares and statements: also `ACCOUNTANT` (`ACCOUNTING_WRITE`, decision 19).
- **Documents:** bills, metering service statements and statement letters are stored with the document storage (requirement 005).
- **Demo data:** per item, so a complete statement of the demo property "Wohnanlage Lindenhof" for the previous calendar year can be produced at the end.

### Reference example (used across the requirements)
Property with three apartments, billing period calendar year 2027 (365 days):

| Unit | Area | Lease | Persons |
|---|---|---|---|
| A | 60 m² | whole year | 2 |
| B | 90 m² | whole year | 3 |
| C | 50 m² | until 30 June 2027 (181 days), then vacant (184 days) | 1 |

- **Property tax 1,200.00 €, key area (200 m²):** A 60/200 = **360.00**, B **540.00**, C 300.00 of which tenant 300.00 × 181/365 = 148.767… → **148.77**, owner (vacancy) **151.23**.
- **Water 900.00 €, key persons (person-days):** A 2 × 365 = 730, B 3 × 365 = 1,095, C tenant 1 × 181 = 181, C vacant 1 × 184 = 184 (Q6), total 2,190 → A 900 × 730/2,190 = **300.00**, B **450.00**, C tenant 900 × 181/2,190 = 74.383… → **74.38**, owner 900 × 184/2,190 = 75.616… → **75.62**; sum 900.00.
- **C's statement:** costs 148.77 + 74.38 + heating (Q7) …, minus prepayments of 6 months.

## Domain questions
**Answered on 2026-11-18: all recommendations taken** (recorded as decisions 35–50 in `domain-model.md`).

### Costs and keys
- **Q1 – Cost type catalogue:** every organization starts with the 17 cost types of § 2 BetrKV (plus "other operating costs"); own types can be added, names changed, types deactivated. Whether a cost type is agreed in a lease is not checked.
  *Recommendation: as proposed.*
- **Q2 – Allocation keys:** area, persons (person-days), units (equal share per unit), consumption (meters), co-ownership shares (entered per unit) and direct amounts (metering service). Default key per cost type; a property can set a different key per cost type. No deviating keys per lease.
  *Recommendation: as proposed.*
- **Q3 – Which units take part:** by default all apartments and commercial units of the property (or of the building for building bills); parking spaces, garages and cellars only if a rule says so. A rule can restrict a cost type to residential or commercial units. No automatic pre-deduction for commercial units (Vorwegabzug).
  *Recommendation: as proposed* – pre-deduction can be done by scoping bills to units or by restricting the rule.
- **Q4 – Allocation of bills to the period:** a) service period principle: bills are distributed over their service period and the part inside the billing period counts (days), bills without service period count with their invoice date; b) payment principle: bills count in the period they were paid.
  *Recommendation: a).*

### Mid-year changes and vacancy
- **Q5 – Move-in and move-out:** costs of area, unit and co-ownership keys are split by days; persons by person-days; consumption by the meter readings of move-in and move-out (if missing: by days, with a warning on the statement draft).
  *Recommendation: as proposed.*
- **Q6 – Vacancy:** shares of vacant days are borne by the owner (domain model). With the persons key a vacant unit counts with **one** person, so the remaining tenants do not carry the vacancy (reference example).
  *Recommendation: one person for vacant units.*

### Heating and hot water
- **Q7 – Metering service statement:** the per-unit (and per occupant period) amounts of heating and hot water are entered by hand from the metering service's statement (decision 6), including the § 35a labour share if stated; file imports of specific metering services follow later.
  *Recommendation: as proposed.*

### Statements
- **Q8 – Billing period:** any 12-month period per property (default: calendar year).
  *Recommendation: as proposed.*
- **Q9 – Leases with flat rate:** leases with a utility flat rate (`UTILITY_FLAT_RATE`) and without prepayments get no statement; leases with prepayments do, residential and commercial alike.
  *Recommendation: as proposed.*
- **Q10 – Balance:** an additional payment becomes a charge (`STATEMENT_BALANCE`) due 30 days after the statement is sent; a credit becomes a negative charge that is set off against the next rents (or paid out by hand).
  *Recommendation: as proposed.*
- **Q11 – Prepayment adjustment (§ 560 BGB):** the statement proposes new monthly prepayments = costs of the period ÷ 12, rounded up to whole euros; the user can accept (new rent term from the month after next following sending) or change the amount.
  *Recommendation: as proposed.*
- **Q12 – Rounding:** every statement line is rounded HALF_UP to cents; the total is the sum of the lines. Rounding differences between tenants and owner are not redistributed.
  *Recommendation: as proposed.*
- **Q13 – Corrections:** a sent statement is never changed; a correction creates a new version that replaces it, the balance difference becomes a correction charge.
  *Recommendation: as proposed* (domain model rule).
- **Q14 – Deadline (§ 556 (3) BGB):** the overview shows every run with the deadline (12 months after the end of the period), warns three months before and marks statements sent too late (additional payments can then no longer be claimed for residential leases). Automatic tasks follow in Phase 4.
  *Recommendation: as proposed.*

### Other
- **Q15 – Outgoing payments and bills:** imported outgoing payments can be linked to a bill (marks it paid with the payment date); suggestions by amount and vendor IBAN.
  *Recommendation: as proposed.*
- **Q16 – Meter calibration:** meters with an expired calibration date are marked; readings of such meters are still used. Tasks follow in Phase 4.
  *Recommendation: as proposed.*
