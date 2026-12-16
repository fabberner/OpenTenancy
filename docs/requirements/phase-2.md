# Phase 2 – Tenancies and payments (phase run)

- **Status:** Done (2026-11-18) – all items implemented and merged (pull requests #20–#26)
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase")

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 0 | `005-document-storage.md` (Phase 1, step 6, Q1 = a) | – | ADR-004 |
| 1 | `006-leases.md` – leases with parties, rent, deposit, occupancy | contacts, units | – |
| 2 | `007-charges.md` – monthly receivables generated automatically | 1 | ADR-007 (background jobs) |
| 3 | `008-payments.md` – own bank accounts, manual payments, CAMT.053/CSV import, matching | 2 | – |
| 4 | `009-dunning.md` – open items list, dunning drafts, approval, dunning letter | 3 (and 0 for letters) | ADR-005 (PDF) |
| 5 | `010-rent-adjustments.md` – stepped, index and comparative rent with deadline checks | 1, 2 | – |

Each item is one branch and one pull request (`feature/<short-name>`), merged when CI is green.

## Cross-cutting design
- **Modules:** leases, parties, rent terms, deposits and rent increases in `tenancy`; charges, payments, bank accounts, imports and dunning in `accounting` (domain model). `accounting` reads leases through a small query interface of `tenancy`, not through its tables.
- **Money:** `numeric(12,2)`, `BigDecimal`, `HALF_UP` (ADR-006). Every split of an amount (pro rata, allocation) has a test with a hand-calculated example.
- **Permissions:** see Q2. Proposed: new expression `Permissions.ACCOUNTING_WRITE` (`ADMIN`, `MANAGER`, `ACCOUNTANT`) for charges, payments and dunning; leases and rent increases use `MASTER_DATA_WRITE`.
- **Background jobs (ADR-007):** Spring `@Scheduled` with ShedLock (lock table in PostgreSQL, listed as RLS exception). Jobs iterate over organizations and bind each with `TenantContext.callWithTenant`. Every job is idempotent and can also be triggered for one lease right after a change, so the UI never waits for the night run.
- **PDF (ADR-005):** HTML templates (Thymeleaf) rendered to PDF with OpenHTMLtoPDF; fonts embedded, no external resources. First used for dunning letters, reused for statements in Phase 3.
- **"Today"** is the date in Europe/Berlin (`Clock` bean), as for ownerships.
- **GDPR:** leases, payments and bank statements contain personal data: redacted `toString()`, no purpose texts or names in logs, no personal data in error responses. Bank statement files are not stored as files; only the parsed transactions are kept. Retention of payment data (10 years, GoBD) is part of the deletion concept.
- **Demo data:** each item extends the `dev` seed so the next item can be tried out immediately (leases for the existing units, then charges, payments, an overdue lease, an index lease).

## Domain questions
**Answered on 2026-11-18: all recommendations taken** (recorded as decisions 18–33 in `domain-model.md`).
Q9: no specific bank named; CAMT.053 and a configurable CSV mapping are implemented and tested with anonymized sample files created for the tests.

### General
- **Q1 – Document storage (Phase 1, step 6):** a) first item of this run, b) after Phase 2, c) postponed.
  *Recommendation: a)* – dunning letters (and later rent increase letters and statements) are stored as documents.
- **Q2 – Permissions:** leases and rent increases for `ADMIN` and `MANAGER`; charges, payments, imports and dunning also for `ACCOUNTANT`.
  *Recommendation: as proposed.*
- **Q3 – VAT on commercial leases:** a) not in Phase 2 (all amounts without VAT; VAT option before the DATEV export in Phase 5), b) optional VAT rate per lease now.
  *Recommendation: a).*

### Leases
- **Q4 – Deposit cap (§ 551 BGB, three monthly net base rents for residential leases):** a) warning, b) error.
  *Recommendation: a)*, like the ownership shares (decision 13), because old leases and special cases must be recordable. Instalments and deposit interest are not modelled.
- **Q5 – Deposit as receivable:** the agreed deposit becomes a charge of type `DEPOSIT`, so its payment is matched like rent and shows up in the open items.
  *Recommendation: yes.*
- **Q6 – Due date of the rent (§ 556b BGB):** a) third working day of the month (Monday to Friday, without nationwide public holidays; Saturday does not count), b) fixed day of the month per lease (default 3).
  *Recommendation: a).*

### Charges
- **Q7 – Partial months** (move-in, move-out, rent change in the middle of a month): a) monthly amount ÷ calendar days of the month × days, b) 30-day method.
  *Recommendation: a)*, rounded to cents (HALF_UP).
- **Q8 – Changes with retroactive effect** (rent or lease period changed for months that already have charges): existing charges stay unchanged; the difference becomes a correction charge (positive or negative) for the affected month.
  *Recommendation: yes* (nothing booked disappears; traceable for the tenant and the tax advisor).

### Payments
- **Q9 – Bank formats:** CAMT.053 first; CSV with a column mapping saved once per bank account. Which bank(s) do you use? An anonymized sample file would help.
  *Recommendation: CAMT.053 plus configurable CSV.*
- **Q10 – Own bank accounts:** new master data "bank account of the organization" (IBAN, name, optional properties it is used for); an import is only accepted for a recorded account. All transactions are imported (outgoing ones are needed for bills in Phase 3), only incoming ones are matched in Phase 2.
  *Recommendation: as proposed.*
- **Q11 – Order of allocation** when a tenant pays less and does not say what for (§§ 366, 367 BGB): fees first (§ 367), then the oldest due charge; within the same month base rent before prepayments. Manual reallocation is always possible.
  *Recommendation: as proposed – please confirm with your practice or tax advisor if you handle it differently.*
- **Q12 – Automatic matching:** a payment is allocated automatically only if it is unambiguous (sender IBAN belongs to exactly one tenant of an active lease and the amount equals the open amount or the monthly rent); otherwise it is shown as a suggestion to confirm. Overpayments stay as credit on the lease.
  *Recommendation: as proposed*; the match rate is measured, not fixed in advance.

### Dunning
- **Q13 – Levels, fees, deadlines:** three levels (payment reminder, first dunning notice, final dunning notice); per level a configurable fee (default 0 €, because only actual costs may be charged to residential tenants), payment deadline (default 14 days), minimum amount and grace days after the due date. No default interest in Phase 2.
  *Recommendation: as proposed.*
- **Q14 – Dunning letter:** a) PDF letter generated on approval and stored as document; you send it by post (email follows in Phase 4), b) only record the notice, letters later.
  *Recommendation: a)* (needs Q1 = a).
- **Q15 – Arrears relevant for termination (§ 543 (2) no. 3 BGB):** show a hint in the open items list when the arrears reach the legal thresholds; no termination function.
  *Recommendation: yes, hint only.*

### Rent adjustments
- **Q16 – Scope:** stepped rent (§ 557a), index rent (§ 557b), increase to the local comparative rent (§ 558). Not included: modernization (§ 559), cost rent of subsidized housing, rent cap for new leases (§ 556d).
  *Recommendation: as proposed.*
- **Q17 – Consumer price index:** monthly index values (Destatis, base 2020 = 100) are maintained per organization by `ADMIN`/`MANAGER`; automatic import from Destatis later.
  *Recommendation: as proposed.*
- **Q18 – Capping limit (§ 558 (3)):** setting per property, 20 % (default) or 15 % (area with a state ordinance); comparative rent values (rent index) are entered per increase as justification, no rent index import.
  *Recommendation: as proposed.*
- **Q19 – Letters for rent increases:** a) Phase 2 calculates and records the increase (date of receipt → effective date, consent deadline); the letter follows with form letters (Phase 4), b) PDF letter already now.
  *Recommendation: a).*
