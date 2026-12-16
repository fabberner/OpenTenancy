# Feature: Record a tenant's notice of termination from a document

- **Phase:** 31 – Actions from documents: ticket and termination, item 2
- **Status:** Done (2026-12-06, phase 31), approved 2026-12-05 (decisions 455–458)

## Goal
A tenant's notice of termination arrives as a letter or email. Recording it should take one step: the receipt date is taken from the document, OpenTenancy suggests the end of the lease, and confirming enters the end date, starts the process "Termination and move-out" and files the letter with the lease.

## Users and roles
Users who may change leases (`MASTER_DATA_WRITE`: ADMIN, MANAGER, CLERK). In the Paperless inbox additionally `DOCUMENT_INBOX`.

## Flow (main scenario)
1. **Where:** menu of a document and actions of an inbox document: "Record termination" (decision 453).
2. **Dialog "Record termination":**
   - **Lease:** preselected when the document belongs to a lease or its contact is a tenant of exactly one running lease; otherwise a lease search (running leases only).
   - **Receipt date:** the date the document came in (Paperless `added`, otherwise the upload date; decision 456), editable.
   - **End of lease (suggested):** computed as below, editable; the explanation is shown ("Received by the 3rd working day of December → end of February") with "Not legal advice – please check."
   - **Notice by:** the lease's tenants (display only; a notice by only one of several tenants gives a warning "A notice must be given by all tenants (§ 568 BGB) – check before confirming").
3. **Confirming** (decision 458):
   - sets `lease.end_date` (the lease becomes TERMINATED, as when editing the lease);
   - starts the process "Termination and move-out" (template `TERMINATION`) on the lease with step 1 ("Check the termination …") completed with the note "Recorded from document";
   - stores the document as category LETTER with the lease (an inbox document is filed there; a stored document of another target is copied to the lease, see "Data");
   - records the action in the audit log.

## End date suggestion (decision 457)
- **Residential lease, notice by the tenant (§ 573c (1) BGB):** the notice period is three months; a notice received by the **third working day** of a month counts for that month, the lease ends at the **end of the second following month**. Received later → one month more.
  - **Working days** for this deadline: Monday to Saturday without Sundays and the nationwide public holidays (BGH, judgment of 27 April 2005, VIII ZR 206/04: Saturday counts for the notice deadline); if the third working day is a Saturday, the deadline ends on the next working day (§ 193 BGB).
  - A shorter period agreed in the lease (`noticePeriodMonths` < 3) applies; a longer one does not (§ 573c (4) BGB: no disadvantage for the tenant).
- **Commercial lease:** with `noticePeriodMonths`: end of the month that is that many months after the receipt month, with the same third-working-day rule; without it: no suggestion (§ 580a BGB depends on the contract, the user enters the date).
- **Fixed-term lease or termination waiver** (`FIXED_TERM` / `TERMINATION_WAIVER` clause, or an end date already set): no suggestion; warning "This lease has a fixed term / a waiver of ordinary termination – an ordinary notice is not possible before …".
- **Rule as formula:** with a period of *p* months (3 for residential notices by the tenant) a notice received by the deadline of month *M* ends the lease at the end of month *M + p − 1*; received after the deadline at the end of month *M + p*.
- **Hand examples (unit tests):**
  - received Wed 2 Dec 2026 (working days Tue 1, Wed 2, Thu 3 → deadline Thu 3 Dec) → end **28 Feb 2027**;
  - received Fri 4 Dec 2026 → end **31 Mar 2027**;
  - October 2026: Thu 1, Fri 2, Sat 3 is German Unity Day (no working day) → deadline Mon 5 Oct; received Mon 5 Oct 2026 → end **31 Dec 2026**, received Tue 6 Oct 2026 → end **31 Jan 2027**;
  - July 2027: Thu 1, Fri 2, Sat 3 → the third working day is a Saturday, the deadline moves to Mon 5 Jul (§ 193 BGB); received Mon 5 Jul 2027 → end **30 Sep 2027**;
  - August 2026: Sat 1 counts → deadline Tue 4 Aug; received Tue 4 Aug 2026 → end **31 Oct 2026**, received Wed 5 Aug 2026 → end **30 Nov 2026**;
  - residential lease with `noticePeriodMonths` = 1, received 2 Dec 2026 → end **31 Dec 2026**;
  - commercial lease, `noticePeriodMonths` = 6, received 2 Dec 2026 → end **31 May 2027**.

## Edge cases and error cases
- **Lease already has an end date:** shown; confirming replaces it only after an explicit check box "Replace the end date 31.12.2027".
- **Lease is a draft or already ended:** not selectable.
- **Process "Termination and move-out" already running on the lease:** not started twice; the dialog says so and only sets the date and files the document.
- **Process template deleted/changed by the organization:** the process starts from the current template; step 1 is the first step of the template.
- **Special termination rights** (§ 561, § 563, § 580 BGB, extraordinary notice): not computed; the user enters the date.

## Data
No new tables. Uses `lease.end_date` and the processes. An inbox document is filed with the lease (category LETTER); a stored document of another target (e.g. a contact's correspondence) is copied as LETTER to the lease, so the lease file is complete and the original stays where it was. `paperless_filing.lease_id` is not needed: the filing's `document_id` points to the lease document.

## Acceptance criteria
- [x] Hand examples above as unit tests of `TenantNoticeCalculator`.
- [x] Confirming sets the end date, starts the process with step 1 done and files the document (integration test).
- [x] Running process: not started twice (integration test).
- [x] Fixed term / waiver: no suggestion, warning (unit, Vitest).
- [x] Inbox document: filed with the lease, tags switched (integration test with `FakePaperless`).
- [x] E2E: record a termination from a lease document; the lease shows "terminated" and the process.

## User documentation
- **Help:** "Leases" (record a termination, how the date is suggested, legal background "not legal advice", § 573c, § 568, § 580a BGB), "Documents" (action), "Processes" (started from a termination), "Paperless-ngx" (inbox action).
- **Screenshots:** the dialog with suggestion and explanation.
- **What's new:** "Record a termination from the letter".
- **Website:** feature list entry.

## Not included
The landlord's notice (decision 455); special termination rights; a confirmation letter to the tenant (the process step "Confirm the termination in writing" covers it with the existing letter templates).

## Implementation plan
1. **Backend:** `tenancy.TenantNoticeCalculator` (pure, uses a shared working-day helper with Saturday as working day); `GET /leases/{id}/termination-proposal?receivedOn=`; `POST /leases/{id}/termination` (`receivedOn`, `endDate`, `documentId` or `paperlessDocumentId`, `replaceEndDate`) – sets the end date (optimistic locking), starts the process through `ProcessService`, completes step 1, files/copies the document; Paperless inbox filing with `lease_id`.
2. **Frontend:** `termination-dialog` (lease picker, dates, explanation, warnings), actions in document menus and inbox; lease detail shows the process.
3. **Tests, help, screenshots** as above.

## Implementation notes
- **Calculator:** `TenantNoticeCalculator` (all hand examples as unit tests). The nationwide holidays moved from `accounting.WorkingDays` to `shared.time.GermanHolidays`, used by the rent due date and the notice deadline.
- **Endpoints:** `GET /leases/{id}/termination-proposal?receivedOn=` (lease, current tenants, current end, suggested end, deadline, months, in time, basis, process running, version) and `POST /leases/{id}/termination` (`MASTER_DATA_WRITE`); problem codes `LEASE_END_DATE_SET` (replace not ticked) and `LEASE_NOT_RUNNING` (draft or ended).
- **Process:** `processes.LeaseProcesses` starts "Termination and move-out" with step 1 done (by the user); not started when one runs.
- **Clauses:** fixed term and waiver are read from the newest generated lease contract (`lease_contract.clauses`); leases without a generated contract are treated as open-ended.
- **Letter:** a document of the lease stays; any other document is copied to the lease as LETTER (`DocumentArchive.copyToLease`). From the Paperless inbox the document is filed with the lease first (filing target lease, category LETTER), then the notice is recorded with it.
- **E2E** only opens the dialog and checks the suggestion (recording would end a demo lease other suites use); recording is covered by `LeaseTerminationIntegrationTest`.
