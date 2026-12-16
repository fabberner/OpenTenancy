# Feature: Owners and WEG – what was planned and not built

- **Phase:** 42 – Planned, not built
- **Status:** Approved (2026-12-15); done
- **Gaps:** L1, L51, L53, L71 (rows of the audit sheet of 2026-12-15); from requirement 029 (lines 23, 26, 67), `phase-6.md` Q17 (line 122), decision 105, requirement 032 (line 16) and requirement 070 (lines 51, 88)

## Goal
- **Today:** a WEG whose budget does not continue simply stops charging house money in January, and nobody is told, although the help says a task reminds you. Letters about a unit with several owners always go to all of them; the owners cannot name one of them as recipient. The owner portal start page shows a generic card instead of the balance of the house money account and the next meeting. The help of reports and properties does not lead to loans, says loans come "later", and does not say what to do with a loan when a property is sold.
- **Afterwards:** the responsible user gets a task in December when next year's budget is missing; the owners of a unit can have one recipient of letters; owners see their house money balance and the next owners' meeting on the portal start page; the help on loans is complete and linked.

## Users and roles
- **Budget task:** created by the nightly task job for the responsible user of the property (decision 74), as the other generated tasks; seen by everyone who sees tasks.
- **Letter recipient:** set on the ownership by everyone with `MASTER_DATA_WRITE` (ADMIN, MANAGER, CLERK), like the rest of the ownership; read by all staff roles.
- **Portal start page:** owners with a portal account (requirement 032); they see only their own unit accounts and the meetings of their communities.
- **Help:** no roles.

### L1 – Reminder in December when the budget does not continue

**Original plan.** Requirement 029 line 26: "Without a new budget and without 'continues' flag no charges are generated from January; a task reminds the responsible user in December." `phase-6.md` line 122 (Q17) and decision 105 (`domain-model.md` line 430): "otherwise no charges are generated and a task reminds the manager." Requirement 029 line 67 recorded the deviation "No December reminder task 'budget missing' (follows with item 5 …)"; item 5 (meetings) never added it.

**Today.**
- `tickets/TaskKind.java` has no such kind; `TaskGenerator.Facts` has no budget facts.
- `condominium/CondominiumJob.java:46` only charges house money (`service::generate`); `CondominiumService.generate` (line 230 ff.) silently stops at December of a budget that does not continue.
- The help claims the task exists: `weg-house-money.md:41` (en: "a task reminds you in December"; de: "eine Aufgabe erinnert Sie im Dezember").

**Change.**
- New generated task kind `BUDGET_MISSING`, produced by `TaskGenerator` like `LOAN_FIXED_INTEREST_END` (the task job runs nightly, ADR-064; no new job).
- **Fact:** for each community whose property is not archived, take its `ACTIVE` budget (there is at most one; `CondominiumService.activate` replaces the others). If it does **not** continue, and the community's management does not end before 1 January of the following year (`community.management_end` empty or ≥ that day), the fact is `BudgetMissingFact(communityId, communityName, propertyId, year = budget.year + 1)`.
- **Task:** due on 31 December of the budget year, visible from 1 December (`VISIBLE_DAYS` = 30 before the due date, as for all generated tasks); source key `BUDGET_MISSING:<communityId>:<year>`; subject "<community name> <year>", e.g. "WEG Ahornweg 5 2027"; type `DEADLINE`; property set, so `TaskRepository.insertGenerated` assigns the responsible user of the property (decision 74), else nobody.
- **Closing:** the task closes itself (as every generated task, `TaskService.generate`) as soon as the fact is gone: a budget of the next year was activated (the old one is then `REPLACED`), or the management ended. A draft budget for the next year does **not** close it – no house money is charged until it is activated.
- **Overdue:** if nothing happens, the task stays open after 31 December and shows as overdue in January; no second task.
- Communities without any active budget get no task (they never charged house money).
- The subject contains no personal data.

**Edge cases.**
- A budget activated for a past year that does not continue (e.g. budget 2025 active, today December 2026): the fact is for 2026, the task is overdue from the start – correct, because no house money has been charged since January 2026.
- Jurisdiction: the rule is about the budget, not about German law; it applies to every community.

### L51 – One owner of a unit as recipient of letters

**Original plan.** Requirement 029 line 23: "A unit can have several owners (shares, requirement 004): the unit account belongs to all of them jointly (they are jointly liable); letters go to all owners of the unit (one letter, all names) unless one is marked as recipient."

**Today.**
- "One letter, all names" is built: dunning letters of unit accounts list all owners (`accounting/DunningRepository.unitAccountPayer`, `DunningService.java:461, 484`), individual statements name all owners (`condominium/CommunityStatementService.owners`, line 669; template `pdf/unit-statement.html:27`).
- The recipient flag is missing: `ownership` (changeset `0013`) has no such column; `property/OwnershipApi.OwnershipRequest` and `OwnershipResponse` (lines 31–70) have no field; `ownership-form-dialog.ts` has no checkbox.
- Emails go to every owner: dunning of a unit account (`DunningService.java:343–347`, one email per owner contact), meeting invitations (`MeetingService.invite`, lines 222–235, one email per owner, the others listed for the post).

**Change.**
- **Data:** `ownership.letter_recipient boolean NOT NULL DEFAULT false`.
- **Rule:** only an ownership of a single unit (with `unitId`) can be the recipient; at most one recipient among the ownerships of the same unit whose periods overlap. Violations are field errors: `letterRecipient` / `UnitOwnershipOnly` and `letterRecipient` / `OneRecipientPerUnit`. When the recipient's ownership ends (sale), the flag ends with it; a new owner starts without it.
- **Where it applies (letters about the unit of a WEG):**
  - **Dunning of a unit account:** if one of the owners of the account period is the recipient (the marked ownership overlapping the account period; if the recipient changed within the period, the one valid on the notice date, else the latest), the letter is addressed to the recipient's name only and only the recipient gets the email; otherwise as today. The letter language follows the recipient (`DunningService.language`).
  - **Individual statement of the annual statement:** the address line "Owners: …" names the recipient only; the statement is still the statement of the unit account (the settlement is charged to the account of all owners as today).
  - **Meeting invitation:** for a unit with a recipient, only the recipient is invited (email or post list); a co-owner who owns another unit without a recipient is still invited through that unit. See Q215.1.
- **Not affected:** proposals of written resolutions (each owner consents, `ResolutionService.sendWritten`, see Q215.2), owner statements and monthly reports of rental owners (per owner contact by design, requirements 023 and 186), circulars (one per recipient contact, requirement 178), the owner portal (every owner with an account sees the unit).
- **UI:** the ownership dialog gets the checkbox **Recipient of letters for this unit** (only when a unit is chosen) with the hint "Letters about the unit – dunning of house money, individual statements, meeting invitations – go to this owner only." The owners list of the property marks the recipient with a small "Recipient of letters" label.

### L53 – Balance and next meeting on the owner portal start page

**Original plan.** Requirement 032 line 16: "**Home:** the owner's properties and units (current ownerships), the latest documents, and per WEG unit the balance of the unit account and the next meeting."

**Today.**
- `pages/portal/portal-home-page.ts:105–130`: an owner without lease sees a generic card "Ownership" with a hint and links; an owner who is also a tenant sees nothing of the WEG. The latest documents are shown (done).
- The data exist elsewhere: balances of unit accounts and meetings are on the community page (`portal-community-page.ts`, from `getPortalCommunity`, `PortalCommunityQuery.view`), but `listPortalCommunities` (`portal/PortalOwnerController.java:396`, record `OwnerCommunityEntry` lines 84–89) returns only id, name, property and board membership.

**Already done (in another form).** The owner's properties and units are on **My properties** (`portal-ownership-page.ts`, requirement 135 moved them there); the start page links to it. This stays.

**Change.**
- `listPortalCommunities` returns per community also:
  - `accounts`: the owner's unit accounts that are current (no end, or end ≥ today) or still have a balance other than zero, each with `id`, `unitName`, `reference`, `balance` (open amount; negative is credit) – the same accounts and balances as `PortalCommunityQuery.accounts`;
  - `nextMeeting`: the first meeting with status `INVITED` whose start is now or later, with `id`, `startsAt`, `place`, `invitationDocumentId`; empty if none. Planned meetings that are not yet invited are not shown (as on the community page).
- **Start page:** for owners (`me.owner`), one card per community in the left column, below the leases (also for owners who are tenants): title community name, per account "W1 · W-000001" with "Due 295.00 €" (red), "Credit 10.00 €" or "Settled", and "Next meeting: Thu 12 March 2027, 18:00 · Gemeinschaftsraum" with the button **Invitation** (download) when it exists, or "No meeting invited"; the button **Open** leads to the community page. The generic owner card stays for owners without lease and without community.
- No new endpoint; the communities list is already loaded by the ownership page and is small.

### L71 – Help: loans in properties and reports, sold property

**Original plan.** Requirement 070 line 88: "**Links:** from `properties` and `reports`." Line 51: "**Property sold:** the loan stays with its owner. The handbook text says to record the repayment event."

**Today.**
- `reports.md:9` (en, de): "The tab **Finances** – income, expenses and later loans – …"; the finances section (`reports.md#finances`) does not mention the loan lines although the report shows `LOAN_INTEREST` and `LOAN_REPAYMENT` (`finances-report.ts:204`); "Related chapters" has no loans.
- `properties.md:45` names the tab **Financing** without a link; "Related chapters" has no loans.
- `loans.md` has no text for a sold property.

**Change (help only, both languages, same anchors).**
- `reports.md#permissions`: "income, expenses, and the interest and repayment of [loans](loans.md)".
- `reports.md#finances`: one sentence: "Interest and repayment of [loans](loans.md#plan) appear as expenses on the due date of each instalment, split by the shares of the properties."
- `reports.md#related`: add "[Loans](loans.md)".
- `properties.md` (areas list): "**Financing** ([loans](loans.md))"; `properties.md#related`: add "[Loans](loans.md)".
- `loans.md#good-to-know`, new bullet: "**Property sold:** the loan stays with its owner; the application does not end it. When the loan is paid off – often from the sale price – record a **Special repayment** of the remaining debt on the day of repayment under [Changes](loans.md#changes); the plan then ends. If the buyer takes over the loan, record the repayment the same way and record the buyer's loan anew." <!-- requirement 070 -->
- Cross-check of the German texts: "später Kredite" goes away in `de/reports.md:9`.

### Decision 613 – Dunning letters of unit accounts go to the owner's address
**Found while planning** (Q215.4, decision 613): `DunningService.java:484` builds the address block of every dunning letter from the property's street and town. For a lease that is the tenant's home; for a WEG unit account the owners often live elsewhere, so the letter goes to the wrong address.

**Change:**
- For a payer that is a unit account, the address block uses the postal address of the marked letter recipient (L51) if one is marked, otherwise the address of the first owner with a postal address; the names stay "all names, one letter" as today.
- If no owner has a postal address, the property's address stays as the fallback (today's behaviour), and the dunning proposal shows the existing hint style "No postal address – the letter goes to the property".
- Leases are unchanged.
- Test: `DunningIntegrationTest` – a unit account whose owner lives elsewhere gets a letter with the owner's street (PDF text); with a marked recipient that recipient's street; without any owner address the property's street.
- Help `dunning.md` (de/en), section on WEG unit accounts: one sentence on the address.

## Implementation plan
1. **Changeset `NNNN-owner-gaps.xml`** (one changeset): `addColumn` `ownership.letter_recipient boolean NOT NULL DEFAULT false`; `<sql>` to replace `task_kind_check` with the full list plus `BUDGET_MISSING` (as in `0136-inspection-plan.xml`), with `<rollback>` restoring the previous list and dropping the column. List it in `db.changelog-master.xml`.
2. **L1 backend:**
   - `condominium/BudgetDeadlineQuery` (public, `@Component`, read-only transaction, like `finance/LoanQuery`): `List<MissingBudget> missingBudgets()` with record `MissingBudget(long communityId, String communityName, long propertyId, int year)` built from `CondominiumRepository.communities()` and `budgets(communityId)` as described.
   - `tickets/TaskKind.BUDGET_MISSING` with Javadoc (requirement 029, decision 105); `TaskGenerator.BudgetMissingFact` and a new `Facts` component `budgetsMissing` (add it as last component and keep the shorter constructors working); loop in `TaskGenerator.desired`; `TaskService` gets `BudgetDeadlineQuery` and maps the facts.
3. **L51 backend:**
   - `property/OwnershipData` + `OwnershipApi.OwnershipRequest` (`Boolean letterRecipient`, default false) + `OwnershipResponse` (`boolean letterRecipient`, required); `OwnershipRepository.values` and `toOwnership`; validation in `OwnershipService.validate` (whole property → `UnitOwnershipOnly`; second overlapping recipient of the unit → `OneRecipientPerUnit`, checked under the existing property lock); `OwnershipChanges.OwnershipRow` unchanged (sales create ownerships without the flag).
   - `accounting/DunningRepository.ownerContacts(unitAccountId)` → `recipientContacts(unitAccountId, LocalDate day)`: the marked owner if any, else all; used by `unitAccountPayer` (names), `DunningService.emailIn` and `language`.
   - `condominium/CondominiumRepository.owners(unitId, from, to)` gets a variant `letterNames(unitId, from, to, day)` with the same rule; `CommunityStatementService.owners` uses it for the PDF.
   - `condominium/MeetingRepository.owners(unitIds, day)`: `Owner` gets `boolean recipient`; `MeetingService.invite` skips the other owners of a unit that has a recipient (contact set as today).
4. **L53 backend:** `PortalCommunityQuery.nextMeeting(communityId)` and the account filter; `PortalOwnerService.communities` passes `scope.ownedPeriods(propertyId)`; `PortalOwnerController.OwnerCommunityEntry` gets `accounts` (`List<OwnerUnitAccount>`, required, reusing the record) and `nextMeeting` (`OwnerMeeting`, optional). Regenerate `backend/openapi.yaml` (`OpenApiSpecificationTest`).
5. **Frontend:**
   - `tasks.generated.BUDGET_MISSING` in `en.json` / `de.json`: "No budget for {{subject}} – house money stops in January" / "Kein Wirtschaftsplan für {{subject}} – ab Januar kein Hausgeld".
   - `pages/properties/ownership-form-dialog.ts`: checkbox `ownership.fields.letterRecipient` + hint, shown when a unit is chosen (cleared when the scope changes to the whole property); `ownership-section.ts/.html`: label `ownership.letterRecipient`; validation messages `OneRecipientPerUnit`, `UnitOwnershipOnly` in `core/forms/validation-messages.ts` and i18n.
   - `pages/portal/portal-home-page.ts`: resource `listPortalCommunities` when `me.owner`; community cards as described (`ot-info-card` or `mat-card` like the lease card, `data-testid="portal-home-community-<id>"`, `portal-home-balance-<accountId>`, `portal-home-meeting`); keys `portal.home.community.*` en/de; reuse `balanceText` and `downloadShared`/`downloadPortalDocument` for the invitation.
6. **Help and screenshots** (see "User documentation"), "What's new", website.
7. **Demo data:** none. The demo budget of "Ahornweg 5" continues, so no task appears in the demo; the portal start page of `owner.a` shows the balance of W1 and "No meeting invited".

## Tests
- `TaskGeneratorTest`: budget 2026 not continuing → no task on 30 November 2026, task on 1 December 2026 due 31 December 2026 with key `BUDGET_MISSING:<id>:2027`; continuing budget → none; still listed on 15 January 2027.
- `TaskIntegrationTest` (or `CondominiumIntegrationTest`): community with an active, non-continuing budget of the current year and clock on 1 December → task for the responsible user of the property; activating a budget of the next year and running the job again → task closed automatically; management end on 31 December → no task. `TaskKindConstraintIntegrationTest` covers the new kind against the constraint.
- `OwnershipIntegrationTest`: flag stored and returned; two overlapping recipients of one unit → 400 `OneRecipientPerUnit`; recipient on a whole-property ownership → 400 `UnitOwnershipOnly`; non-overlapping recipients (before and after a sale) allowed; CLERK may set it, READONLY 403.
- `DunningIntegrationTest`: unit account with two owners, one marked → the letter names only the recipient and one email is queued; without a mark → both names and two emails (unchanged).
- `MeetingIntegrationTest`: unit with two owners and a recipient → invitation emailed to the recipient only; the other co-owner is not in the post list.
- `CommunityStatementIntegrationTest`: individual statement PDF text names the recipient only.
- `OwnerPortalIntegrationTest`: `listPortalCommunities` returns the own accounts with balance and the next invited meeting; a planned (not invited) or past meeting is not returned; accounts of other units are not returned (isolation).
- Vitest: `ownership-form-dialog.spec.ts` (checkbox only with a unit, sent in the request); `owner-portal.spec.ts` (community card with due amount, credit, next meeting and "No meeting invited").
- Help: `help-content.spec` (links and anchors) after the help changes.

## Acceptance criteria
- [ ] Given an active budget 2026 without "continues", when the task job runs on 1 December 2026, then the responsible user of the property has the task "No budget for WEG … 2027" due 31 December 2026.
- [ ] Given that task, when a budget 2027 is activated, then the next run closes the task.
- [ ] Given a continuing budget, then no task is created.
- [ ] Given two owners of a unit and one marked as recipient, when a dunning notice of the unit account is approved and emailed, then the letter names only the recipient and only the recipient gets the email.
- [ ] Given the same unit, when the meeting invitation is sent, then only the recipient is invited for this unit.
- [ ] Given a second owner of the same unit is marked for an overlapping period, then saving is refused with a message at the checkbox.
- [ ] Given owner `owner.a`, when the portal start page opens, then the community "WEG Ahornweg 5" shows the balance of the account of W1 and the next invited meeting (or "No meeting invited").
- [ ] The help of reports and properties links to loans, "later loans" is gone, and the loans chapter says what to do when a property is sold (both languages).

## User documentation
- `weg-house-money.md#activate` (en, de): the sentence stays; add "The task is due on 31 December and closes itself when the next budget is activated." <!-- decision 105, requirement 215 -->
- `tasks.md#generated` (en, de): new row "Budget for next year missing | 31 December, listed from 1 December, if the budget does not continue".
- `ownership.md#create` (en, de): step 3 gets "For a unit with several owners, **Recipient of letters for this unit** sends letters about the unit to this owner only"; `ownership.md#good-to-know`: which letters follow the recipient and which go to every owner (written resolutions, owner statements, circulars).
- `weg-meetings.md#invite` and `dunning.md#good-to-know` (en, de): one sentence each about the recipient.
- `portal-owner.md` (en, de): new section `## Start page {#home}` before `#properties` (balance per unit account, next meeting with invitation, link to the community) inside the `weg-owner` audience block or with its own `<!-- audience: weg-owner -->`; screenshot `portal-owner-home.png` with `mobile: true` (new test in `help-screenshots/portals.spec.ts`, login `owner.a`, `/portal`; listed in `images/mobile.json` by the tool).
- `reports.md`, `properties.md`, `loans.md` as in L71.
- Screenshots: `portal-owner-home(.mobile).png` new; no other screenshot changes (the demo has no joint owners with a recipient, `ownership-section.png` stays).
- **What's new** (one entry for this PR): "Reminder when next year's budget is missing; one owner of a unit as recipient of letters; balance and next meeting on the start page of the owner portal." Website: `website/src/features.ts` WEG feature text (both languages) mentions the reminder and the portal start page, or label `no-website` if the feature list has no fitting line.

## Not included
- Recipient flag for ownerships of a whole property and for rental owner statements (per owner by design).
- The postal address of dunning letters of unit accounts: they carry the property's address (`DunningService.java:484`), also for owners who live elsewhere. This was not part of the original plan; noted here for a later requirement.
- A notification (bell or email) for the missing budget besides the task.
- New demo data (joint owners with recipient, an invited future meeting).
- Listing the owner's properties and units on the start page (they are on **My properties**, requirement 135).

## Open questions
- **Q215.1 – Meeting invitations to the recipient only?** Options: (a) the recipient replaces all owners of the unit also for meeting invitations; (b) invitations always go to every owner, the recipient applies to dunning and statements only. Under § 24 WEG every owner is invited; co-owners of one unit may name a person to receive declarations for all of them, and the flag records exactly that.
  *Recommendation: (a)*, with the help saying "mark only when the co-owners named this owner to receive letters for all of them, best in writing".
- **Q215.2 – Written resolutions:** proposals of written resolutions (§ 23 (3) WEG, consent of all owners in text form) keep going to every owner, regardless of the recipient.
  *Recommendation: yes, unchanged* – the consent of each owner is recorded per owner today.
- **Q215.3 – Budget reminder timing:** the task is listed from 1 December and due on 31 December of the budget year; it stays open (overdue) until the next budget is activated, also when only a draft exists.
  *Recommendation: as proposed.*

## Decisions (2026-12-15)
All open questions answered as recommended: Q215.1 → decision 610, Q215.2 → decision 611, Q215.3 → decision 612, Q215.4 → decision 613.

## Implementation notes
- **Changeset:** `0165-owner-gaps.xml` (one changeset: column `ownership.letter_recipient`, `task_kind_check` with `BUDGET_MISSING`).
- **L1 integration test:** there is no adjustable clock in the integration tests, so `TaskIntegrationTest` uses a non-continuing budget of the previous year (the overdue edge case): task for the responsible user due on 31 December of last year, a draft of the current year does not close it, activating it closes the task; a management that ended on 31 December of last year gives no task. The 30 November / 1 December boundary, the key `BUDGET_MISSING:<id>:2027` and the listing on 15 January are tested in `TaskGeneratorTest`.
- **Dunning tests:** the recipient, the emails and the address (decision 613) are tested in `CondominiumIntegrationTest.dunningLettersOfUnitAccountsGoToTheRecipientOfLettersAtTheOwnersAddress`, not in `DunningIntegrationTest`: the WEG fixture lives there and `DunningIntegrationTest` is lease-only. The test covers a marked recipient (one name, one email, the recipient's street), an owner without postal address (the property's street, `ownerAddressMissing`) and two unmarked owners (both names, two emails, the address of the first owner by name who has one).
- **Decision 613, hint in the proposal:** no hint of that style existed for dunning drafts. `DunningNoticeResponse` got `ownerAddressMissing` (true for a unit account whose recipients have no current postal address), and the drafts list shows "No postal address – the letter goes to the property" below the names. "First owner with a postal address" is the first by display name among the letter's recipients.
- **Dunning letter language** follows the recipient of letters (as planned); the language of the individual statement still follows the first current owner (unchanged, not part of the plan).
- **Individual statement test:** added to `CommunityStatementIntegrationTest.referenceExampleFromBillsAndPaymentsToSettlementCharges` (a co-owner of W1 marked after finalizing; the PDF of W1 names only that owner).
- **Translation keys:** the ownership texts are under `ownerships.*` (the existing namespace), not `ownership.*`.
- **Owner portal start page:** owners with a community no longer see the general "Ownership" card (as planned); the E2E test `portal-layout.spec.ts` that clicked "My properties" on that card now checks the community card and uses the menu. The help link of the start page for owners points to `portal-owner.md#home`.
- **What's new:** the portal bullet links to `portals-staff.md`, because "What's new" is staff help and may not link into the portal help.
- **Website:** the WEG feature points (both languages) mention the reminder, the recipient of letters and the portal start page; no website screenshot shows a changed page (the owner portal shot is the development page).
- **"Not included":** its bullet on the postal address of dunning letters is superseded by the section "Decision 613", which is built.
