# Feature: End-to-end scenarios across several users

- **Phase:** outside a phase run (test quality, requested on 2026-12-04)
- **Status:** Done (2026-12-04)

## Goal
Today's E2E suites test one page or one hand-over between two users: for example, a tenant reports damage and the
management answers. No test plays a business process from start to end across three or more roles. That leaves out
the errors that happen *between* the steps: a ticket that does not reach the bill, a bill that does not reach the
owner statement, a statement that the tenant cannot see, a permission that blocks the next role.

Afterwards, five scenario tests each play one process the way an organization runs it. Each user works in their own
browser session, and every hand-over is checked from the receiving side.

## Users and roles
Demo users of organization A: `manager.a` (MANAGER), `clerk.a` (CLERK), `accountant.a` (ACCOUNTANT), `reader.a`
(READONLY), `admin.a` (ADMIN). Organization B is represented by `admin.b`. Portal users are newly registered per run
(tenant and owner of the scenario property) through access code and self-registration, as a real tenant would do.
The fixed portal users `tenant.a` and `owner.a` stay untouched, because other suites rely on their data.

## Scenarios

Each scenario runs in its own property, `E2E-Szenario <n> <timestamp>`, so the scenarios share no data with each
other or with the other suites. Preconditions that are not under test (property, units, owner, ownership) are created
through the API; every step under test runs through the UI. Each hand-over is one `test.step`, so a failure names the
step, for example "accountant records the contractor bill".

Amounts are calculated by hand and written into the test (quality rule for statement and billing logic).

### S1 – New letting: from lease to the first rent payment
1. **Manager:** creates the tenant contact and a lease for unit WE 01 (cold rent 750.00, advance payment 150.00,
   start on the 1st of the current month) and activates it.
2. **Manager:** creates the portal access letter for the tenant. The letter is filed in the correspondence; the code
   is taken through the API, because it stands only in the printed letter.
3. **Tenant (new):** registers with the code and sees the lease. The rent account shows 900.00 due.
4. **Accountant:** records the payment of 900.00 on the lease, as a cash payment or by assigning an imported bank
   payment.
5. **Tenant:** sees the payment; the balance is 0.00.
6. **Reader:** sees lease and payment, without actions.
7. **Admin of organization B:** does not find the property in the search, and opening its address gives "not found".

### S2 – From damage to the owner statement
Precondition: rental management for an owner. The property has one owner, with the owner statement switched on.
1. **Tenant (new):** reports damage with a photo in the portal.
2. **Manager:** sees the notification at the bell, opens the ticket, orders a contractor and sets the ticket to "in
   progress".
3. **Tenant:** sees the new status and the reply of the management.
4. **Accountant:** records the contractor's bill (476.00 gross, repair, linked to the ticket). The ticket shows the
   bill.
5. **Manager:** completes the ticket.
6. **Accountant:** creates and finalizes the owner statement of the month. The cost of 476.00 is in it, and the
   payout is the rent received minus 476.00 minus the management fee.
7. **Owner (new):** registers with the access code of the owner invitation and sees the final owner statement in the
   portal, with the same amounts.

### S3 – Utility statement up to the tenant's question
Precondition: a property with two units (60 m² and 40 m²). Both leases have run since 1 January of the previous
year, each with an advance payment of 50.00 a month.
1. **Accountant:** records a property tax bill for the previous year, 1,500.00, apportioned by area.
2. **Accountant:** creates the utility statement for the previous year with the statement assistant and finalizes
   it.
   - Expected for WE 01: share 900.00 (60 %), advances 600.00, additional payment 300.00.
   - Expected for WE 02: share 600.00, advances 600.00, balance 0.00.
3. **Accountant:** sends the statement to the portal and records the sending.
4. **Tenant WE 01 (new):** sees the statement in the portal documents with 300.00, and sends a request ("question
   about the statement").
5. **Manager:** answers the request and approves it.
6. **Tenant:** sees the answer.
7. **Reader:** sees the statement and the deadline overview, without actions.

### S4 – Condominium: meeting and owner portal
Precondition: a condominium (WEG) with three units and three owners, one of them a member of the board.
1. **Manager:** creates the meeting with an agenda and sends the invitation (the letter is filed).
2. **Owner (new, board member):** sees the invitation in the portal.
3. **Manager:** runs the meeting: attendance, a vote by head principle, register entry.
4. **Owner:** sees the resolution in the register.
5. **Accountant:** records a bill of the community.
6. **Owner (board member):** sees the bill and its receipt, as the board checks the receipts.

### S5 – Rights along the process
One process, the S1 lease, seen by each role:
- **Clerk:** prepares a lease draft and a letter, but has no actions for the bookings.
- **Accountant:** books, but cannot change the lease master data.
- **Reader:** sees everything, has no actions, and gets 403 on a changing API call.
- **Admin:** sees the history of all changes with the names of the users.
- **Admin of organization B:** sees none of it, neither in the UI nor through the API (404).

## Edge cases and error cases
- **A scenario fails halfway:** the remaining steps are skipped. The cleanup still runs (`afterAll`), so the next run
  starts clean.
- **Concurrent sessions:** two users work in parallel windows. S1 additionally checks that the tenant's open rent
  account shows the payment after a reload, without a new login.
- **Time:** due dates and the previous year are taken from the current date, so the scenarios run in every month.
  No scenario depends on the waiting days for missing rent.
- **Emails:** the scenarios do not depend on email delivery (Mailpit, or GreenMail in `bootTestRun`). Access codes
  come from the API, and notifications are checked at the bell.

## Implementation plan
1. **Location and tag:** files in `frontend/e2e/scenarios/*.spec.ts`, tag `@scenario`.
   - Own Playwright project `scenarios`: Chromium, one worker, test timeout 10 minutes, trace kept on failure.
   - The project `chromium` excludes the folder.
2. **Helpers** (`frontend/e2e/support/`):
   - `actors.ts` – `openActor(browser, user)` logs a user in, in a context of their own; `registerPortalUser(browser,
     code)` registers a new portal user with a unique name and redeems the code.
   - `scenario-data.ts` – creates the scenario property and its preconditions through the API, and cleans up
     afterwards.
   - `keycloak-admin.ts` – deletes the portal users registered by the scenario through the Keycloak admin API (dev
     realm only).
3. **Cleanup:** what the application allows to delete is deleted.
   - Drafts, tickets and requests are deleted.
   - Final statements and bookings stay, as in real operation, inside the scenario property, which is then archived.
   - Registered Keycloak users are deleted.
4. **Commands:**
   - `npm run e2e:scenarios` against the started backend, as `npm run e2e` does.
   - `npm run e2e:scenarios:stack` against the Docker stack.
   - Included in `scripts/ci-local.sh --all` and as the CI job "E2E · scenarios" (runs once Actions works again).
5. **Docs:** a section "Scenarios" in `docs/developer/e2e-coverage.md`, and the commands in `CLAUDE.md`.
6. **Order:** S1 first, together with the helpers; then S2, S3, S4, S5, each as its own PR. No user-visible change,
   so each PR carries the label `no-docs`.

Expected run time: 2–4 minutes per scenario, about 15 minutes for all five.

## Acceptance criteria
- [x] The five scenarios pass on a fresh stack with demo data, twice in a row (cleanup works).
- [x] The other suites pass unchanged, whether the scenarios ran before them or not (see the implementation notes).
- [x] A broken hand-over is reported with the name of the step, for example by temporarily hiding the bill in the
      owner statement.
- [x] `docs/developer/e2e-coverage.md` lists the scenarios and the hand-overs they cover.

## User documentation
None (label `no-docs`): tests and developer docs only.

## Not included
- Emails through a real mailbox (IMAP) and OAuth: the E2E stack has no mail server. These stay covered by the
  integration tests against GreenMail. (Since requirement 218 the local stack has a GreenMail container, and
  `e2e/inbox.spec.ts` covers the inbox against it; OAuth stays without E2E.)
- Firefox, WebKit and phones: the scenarios run in Chromium. Phones are covered by the `@mobile` suites.
- Dunning, DATEV export, loans and sales: possible as later scenarios.

## Open questions
Answered by the user on 2026-12-04:
1. **When they run:** separately – `npm run e2e:scenarios`, in `scripts/ci-local.sh --all` and before every release;
   not part of `npm run e2e`.
2. **Data after the run:** cleaned up as far as the application allows; the scenario property is archived.
3. **Scope:** all five scenarios.
4. **Language:** English, the default UI language.

## Implementation notes
- **S1 (2026-12-04):**
  - The lease runs for the current month only, so no further charges arise after the run. Its status is therefore
    "Ending", not "Active".
  - Names contain letters only (decision 129), so the tenant's name comes from `uniqueName`.
  - A run takes about 12 seconds.
- **S2:** the owner statement shows the income per rent component (750.00 and 150.00) rather than one sum of 900.00. The
  hand-calculated closing balance is 394.25, as planned.
- **S3 – period:** the demo organization's accounting starts on 2026-10-01, and charges before that date do not exist.
  The statement therefore covers the two full months before the current one, instead of the previous year.
  - Property tax 250.00, split 60/40 by area.
  - Prepayments 2 × 50.00 per unit.
  - Result: WE 01 has an additional payment of 50.00, WE 02 a balance of 0.00. The plan's 1,500.00 / 300.00 needed a
    whole year of prepayments.
- **S3 – sending:** only the statement of WE 01 is sent, the one whose tenant takes part.
- **S3 – the tenant's question:** asked as an "other request", answered when approving, with no follow-up task.
- **S4:** the association's units get co-ownership shares (334/333/333) through the API, because owners and the board
  require them.
- **S5:** the clerk's letter is the portal access letter.
- **Run time:** all five take about one minute, against an estimate of about 15 minutes. A stuck action fails after 30
  seconds (`actionTimeout` of the project).
- **Other suites after a scenario run** (fresh stack each time):
  - Without the scenarios, the suite had 204 passed and 4 failed. Two of these, dunning (Café Linde 1,750.00 instead of
    3,500.00) and the community statement, failed in every run. The other two, the global search ("/" focus) and the
    audit log, did not fail in every run.
  - After one scenario run, the suite had 202 passed and 6 failed. The failures were the same tests plus three that
    passed when run alone (cost types, request types, tasks).
  - The DATEV suite failed at first because the repair bill of S2 has a cost type without a DATEV account in the demo
    data. S2 therefore voids its bill during the clean-up, after the owner statement is final.
- **Many runs on one stack:** the leases of the archived scenario properties stay in the lease list. After about 20
  runs they push the demo leases (M-000001) off its first page, and suites that click those rows fail. The scenarios
  are therefore meant for a fresh stack (CI, `scripts/ci-local.sh --all`) or a stack that is reset afterwards.
