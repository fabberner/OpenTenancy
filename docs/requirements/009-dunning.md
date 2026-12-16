# Feature: Open items and dunning

- **Phase:** 2 – Tenancies and payments, item 4
- **Status:** Done

## Goal
The user sees at a glance which tenants are behind with which amounts, and the system proposes dunning notices that the user checks and approves. Nothing is sent without approval.

## Users and roles
`ADMIN`, `MANAGER` and `ACCOUNTANT` approve, discard and cancel dunning notices and change the dunning settings (Q2); `READONLY` reads.

## Flow (main scenario)
1. "Open items" lists all leases with overdue charges: tenants, property, units, overdue amount, oldest due date, current dunning level, hint if the arrears are relevant for termination (Q15); filterable by property and level, sortable by amount and age. A total per property is shown.
2. A nightly job (and a button "Create proposals") creates dunning drafts for leases whose overdue amount reaches the minimum amount after the grace days and whose last notice's deadline has expired.
3. The user opens the drafts, sees the charges included, level, fee and deadline, and approves or discards each draft (or several at once).
4. Approval creates the notice, the fee as charge of type DUNNING_FEE and the letter as PDF document (Q14); the user downloads the PDFs (one file per notice or all at once) and sends them by post.
5. A paid-off lease leaves the open items; the next proposal starts again at level 1.
6. The user cancels a notice (e.g. sent by mistake); its fee is cancelled by a correction charge.

## Data
**DunningSettings** (per organization, per level 1–3): `name` (e.g. "Payment reminder"), `fee` (≥ 0, default 0.00), `deadlineDays` (default 14), plus for all levels `minimumAmount` (default 10.00) and `graceDays` after the due date (default 5).
**DunningNotice:** `leaseId`, `level` (1–3), `status` (DRAFT, APPROVED, DISCARDED, CANCELLED), `noticeDate` (date of approval), `deadline` (notice date + deadline days), `fee`, `totalOverdue`, `feeChargeId`, `documentId`.
**DunningNoticeItem:** `noticeId`, `chargeId`, `openAmount` (open amount of the charge when the draft was created).

## Rules
- A charge is **overdue** when its due date is before today and it is not fully paid.
- **Proposal:** overdue amount ≥ minimum amount and oldest overdue due date + grace days < today; level = last approved, not cancelled level + 1 if its deadline has expired and the lease has not been paid off in between, otherwise no proposal; level 3 is not exceeded (the lease shows "final notice sent").
- At most one draft per lease; a new proposal run updates the open draft (amounts) instead of creating a second one.
- Approval re-checks the amounts; if the lease has been paid off in the meantime, the draft is discarded with a message.
- **Hint relevant for termination** (Q15, § 543 (2) sentence 1 no. 3 BGB): arrears from rent (RENT charges) of two consecutive months exceed one monthly rent, or arrears over a longer period reach two monthly rents. Only a hint, wording "check termination" with the amount; no legal assessment.
- Fees: residential tenants may only be charged actual costs; the settings page shows this hint, the default is 0.00.
- The letter contains: landlord (organization), tenants and address of the unit, date, lease reference, list of overdue charges with period and open amount, fee, total, deadline, bank account for payment; texts per level from the i18n files in the language of the organization (German).

## Implementation notes
- **Restart at level 1:** a lease is considered settled when every charge listed in its last approved notice is paid; the next arrears start again at level 1.
- **Termination hint:** RENT charges only; (a) two consecutive months together above one monthly rent, or (b) more than two months with arrears of at least two monthly rents (current monthly rent of the lease). The same thresholds are used for commercial leases. It is a hint, not a legal assessment.
- **Fees** are charges of type DUNNING_FEE (origin GENERATED, not compared by the rent generator); cancelling a notice creates a negative correction.
- **Letters** are PDF/A-2b documents (category LETTER) of the lease, rendered from `templates/pdf/dunning-letter.html` with texts from `messages_de.properties`; they contain the organization, tenants, property address, reference, overdue charges, fee, total, deadline and the bank account used for the property (or the first one).
- A draft approved after the lease was paid off is discarded and the approval answers `409 NOTHING_OVERDUE`.
- The pages are "Open items and dunning" (`/accounting/dunning`), linked from the payments page; the lease page shows the letters among its documents.

## Implementation plan
- **ADR-005:** Thymeleaf templates rendered with OpenHTMLtoPDF (PDF/A-2b, embedded font, no external resources); `PdfRenderer` in `shared`.
- **Backend (`accounting`):** changesets for settings, notices, items; `DunningProposer` (pure logic, unit-tested), `DunningService` (approve with row lock on the lease), nightly job (ADR-007); documents are stored through the `documents` module (Q1, requirement 005).
- **API:** `GET /open-items` (paged), `/dunning-notices` (list, filter status), `POST /dunning-notices/proposals`, `POST /dunning-notices/{id}/approve`, `/discard`, `/cancel`, `GET /dunning-notices/{id}/letter` (PDF), `GET /dunning-notices/letters?ids=` (one combined PDF), `/dunning-settings` (get, update).
- **Frontend:** pages "Open items" and "Dunning" (drafts and approved notices, bulk approval, PDF download), dunning settings page, dunning section on the lease page; i18n en/de.
- **Tests:** proposer tests (thresholds, grace days, level progression, paid off in between, maximum level), termination hint with hand-calculated examples (monthly rent 950.00: 951.00 behind from two consecutive months → hint; 900.00 from two consecutive months → none; 1,900.00 spread over five months → hint; 1,899.99 spread over five months → none), PDF test (renders, contains amounts, no external requests), integration tests (approve creates fee charge and document, cancel creates correction, isolation, roles); Vitest; E2E: overdue demo lease → proposal → approve → PDF can be downloaded.
- **Demo data:** dunning settings with typical texts; one lease two months behind (level 1 notice approved), one lease with a partial payment.

## Acceptance criteria
- [x] The open items list shows every lease with overdue charges with correct amounts and totals.
- [x] Proposals respect minimum amount, grace days and deadlines; no notice is created without approval.
- [x] Approval creates the fee charge and a PDF letter that contains the overdue charges, total and deadline.
- [x] Cancelling a notice reverses its fee.
- [x] The termination hint appears exactly at the legal thresholds of the hand-calculated examples.
- [x] An accountant can approve, a reader cannot (403); notices of another organization are not visible (404).

## Not included
Default interest, sending by email (Phase 4), terminations and court dunning procedures, dunning of statement balances (follows with Phase 3 automatically, since they are charges), installment agreements.

## Open questions
Q1, Q13, Q14, Q15 – see `phase-2.md`.
