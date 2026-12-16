# Feature: Statement letters and deadline monitoring

- **Phase:** 3 – Utility costs, item 6
- **Status:** Done

## Goal
Every statement can be printed as a complete, comprehensible letter (minimum content according to BGH case law), its sending is recorded, the balance becomes a charge, and no statement deadline is missed.

## Users and roles
`ADMIN`, `MANAGER` and `ACCOUNTANT` generate, send and correct; `READONLY` reads.

## Flow (main scenario)
1. On a FINAL run the user generates the letters (one PDF per statement, or all as one file); they are stored as documents of the lease.
2. The user records the sending date (Q10): the statement becomes SENT, the balance becomes a charge due 30 days later (credit: negative charge), the accepted prepayment proposal becomes a rent term from the month after next (Q11).
3. A correction creates version 2 of the statement with a new letter; the difference becomes a correction charge (Q13).
4. "Statement deadlines" lists all properties with the last finished period, the deadline (end of period + 12 months), status, and warnings three months before (Q14).

## Rules
- **Letter content:** landlord and tenant, property and unit, billing and usage period, per cost type total costs, key, total basis, tenant basis, share; total; prepayments; balance with due date and bank account; § 35a labour costs; heating/hot water from the metering service with its statement attached as reference.
- **Deadline:** statements of residential leases sent after the deadline: an additional payment is not claimed (charge is not created, a hint is shown); credits are still paid. Commercial leases: hint only.
  Example: period 2027 → deadline 31 December 2028; sending date 2 January 2029 with additional payment 265.90 → no charge, hint "deadline missed".
- PDF/A as in ADR-005.

## Implementation plan
- **Backend (`accounting`):** template `utility-statement.html`, letter texts in `messages*.properties`, `StatementLetterService`, send/correct workflow, deadline query; documents via `DocumentArchive`.
- **API:** `/statements/{id}/letter` (generate), `/statement-runs/{id}/letters` (all), `/statements/{id}/send`, `/statements/{id}/correct`, `/statement-deadlines`.
- **Frontend:** actions on the run page, deadline overview page.
- **Tests:** PDF content (lines, totals, § 35a), sending creates balance charge and prepayment term, deadline rule with the example, correction versions; Vitest; E2E: send the demo statement and download the letter.

## Acceptance criteria
- [x] The letter contains all minimum contents and the amounts of the statement.
- [x] Sending creates the balance charge (or not, after the deadline for additional payments).
- [x] The deadline overview warns three months before and marks missed deadlines.

## Implementation notes
- **Letters** (`utility-statement.html`, texts `statement.*` in `messages*.properties`, PDF/A via `PdfRenderer`): landlord, tenants, property address, units, billing and usage period, per line cost type (with bill scope), total costs, key, the basis in words (e.g. "50,00 m² für 181 von 365 Tagen, gesamt 200,00 m²"; consumption as amounts; DIRECT "lt. Abrechnung des Messdienstes"), share; total, prepayments, additional payment with due date or credit; bank account and reference; § 35a labour costs; note on the metering service; the new prepayment if accepted. Letters are stored as lease documents (category STATEMENT); `GET /statements/{id}/letter` writes a missing letter, `GET /statement-runs/{id}/letters` merges all letters to be sent for printing. Letters and sending require a FINAL run and a lease with prepayments.
- **Sending** (`POST /statements/{id}/sending`): the letter is written again with the sending date; the balance becomes a `STATEMENT_BALANCE` charge due 30 days later (a credit a negative charge – changeset `0031` relaxes the amount check for this type); credit of the lease is allocated afterwards. After the deadline an additional payment of a residential lease is not charged; `deadlineMissed` marks the statement either way (commercial: hint only).
- **New prepayment:** the accepted amount becomes a rent term with the new reason `PREPAYMENT_ADJUSTMENT` from the first day of the month after next following sending (`tenancy.PrepaymentAdjustment`); with separate heating prepayments the amount is split in the ratio of the current ones. These terms do not count as rent changes for the waiting periods of rent increases.
- **Corrections** (`POST /statements/{id}/correction`): the statement is calculated again with the current bills and amounts as next version (draft, `correctsStatementId`); when it is sent the previous version becomes CORRECTED and only the difference is charged (origin CORRECTION), with the same deadline rule for a positive difference. Deviation from requirement 012: bills of final runs stay changeable, otherwise a correction could not change anything; the sent statement itself is never changed.
- **Deadline overview** (`GET /statement-deadlines`, page "Statement deadlines"): per property with activated leases the period due next – the latest run's period, or the following one once it has ended without a run, or the previous calendar year without any run – with deadline, sent/total and state DONE, OPEN, DUE_SOON (from three months before) or MISSED.

## Not included
Sending by email (Phase 4), tenant portal (Phase 6), receipt inspection appointments.

## Open questions
Q10, Q11, Q13, Q14 – see `phase-3.md`.
