# Feature: Processes, setup, import and leases – what was planned

- **Phase:** 42 – Planned, not built
- **Status:** Approved (2026-12-15); done
- **Gaps:** L15 (requirement 062, line 178), L49 (requirement 154, lines 13, 17, 18), L50 (requirement 156, line 22), L52 (requirement 010, lines 13, 55)

## Goal
- **Today:**
  - A process step for a fixed user who has since been deactivated still goes to that user.
  - The setup card does not say how far the setup is, the templates step cannot switch templates off, and the email step cannot connect a mailbox.
  - The workbook check does not say which existing contacts it will use.
  - The steps of a stepped rent are entered one by one after the lease exists.
- **Afterwards:** each of these works as its requirement planned.

## Users and roles
No new permissions.
- **Processes:** `PROCESS_TEMPLATE_WRITE` for templates, as today; starting is unchanged.
- **Setup:** `ORGANIZATION_ADMIN`.
- **Templates:** switching templates on and off needs `TEMPLATE_WRITE`; administrators have it.
- **Shared mailboxes:** administrators.
- **Workbook import:** `PROPERTY_IMPORT`.
- **Leases and their steps:** `MASTER_DATA_WRITE`.

### L15 – A deactivated fixed assignee falls back
**Original plan** (requirement 062, line 178): "**Inactive assignee:** a fixed-user assignee who is deactivated falls back to the responsible user, otherwise to nobody, as for generated tasks."

**Today:**
- `ProcessService.java:197-202` takes `def.assigneeId()` for the rule `USER` without a check.
- The rule `RESPONSIBLE` takes `ProcessTasks.responsibleUser` (`ProcessTasks.java:30-32`, `TaskRepository.java:387-390`), which does not check either.
- Generated tasks do it right: `TaskRepository.insertGenerated` (`TaskRepository.java:214-222`) takes the given user if active, else the property's responsible user if active, else nobody.
- A step that waits gets its task later (`ProcessService.java:512`) with the assignee stored at the start.

**Change:**
- **At the start:**
  - Rule `USER`: the user if active, else the property's responsible user if active, else nobody.
  - Rule `RESPONSIBLE`: the responsible user only if active, else nobody, "as for generated tasks".
  - `STARTER` is the user starting, who is active.
- **When a waiting step opens:** the same check runs again. A user deactivated while the step waited is replaced in the same way, and the step stores the assignee its task got.
- **Implementation:** `ProcessTasks` gets `assignee(Long preferred, long propertyId)` with the query of `insertGenerated` (one shared private method in `TaskRepository`). `responsibleUser` returns active users only. `ProcessService.start` and `openTask` use it, and `ProcessRepository.setStepAssignee` keeps the step in line.
- **Not changed:** open tasks of a user who is deactivated later. Requirement 062 speaks of the assignee of a template step; reassigning existing tasks is not part of it.

### L49 – Setup progress, templates and mailbox
**Original plan** (requirement 154):
- Line 13: "the dashboard shows a card 'Setup: 2 of 4 steps done' until it is finished or dismissed".
- Line 17: "*Templates:* letterhead …, preview of a letter; the standard templates are on, each can be switched off."
- Line 18: "*Email:* sender address, provider hint … and test email; from phase 27 also connecting a mailbox."

**Today:**
- **Card:** `dashboard-page.html:44-57` shows "Finish the setup" with a fixed hint (`setup.card.hint`). It has no count and no way to dismiss it.
- **Templates step:** `setup-page.ts` (case `TEMPLATES`) shows `ot-letter-layout-page` and a link to all templates. Switching a template off is only possible one by one in the template dialog (`template-dialog.ts:170`, checkbox "active").
- **Email step:** `setup-page.ts` (case `EMAIL`) shows `ot-email-settings-section` only. Shared mailboxes exist (`mailbox-settings-section.ts`, requirement 158) in the organization settings.

**Change:**
- **Card:**
  - The title becomes "Setup: {{done}} of {{total}} steps done" (`setup.card.progress`). `done` counts the steps of `getSetup` that are in `SETUP_STEPS`, and `total` is 4. The dashboard loads `getSetup` only while `session.setupPending()`.
  - A text button **Hide** asks "Hide the setup? You can open the assistant at any time under Settings › Organization." After confirming, it calls `finishSetup` (`POST /organization/setup/completion`), the same as **Finish the setup** in the last step (Q222.2).
- **Templates step:**
  - Below the letter layout, the section "Standard templates" lists the shipped letter templates (`code` set) in the organization's letter language, grouped by category. Each has a slide toggle that shows whether it is on.
  - Switching a toggle sets all language versions of that template (Q222.1) through the new endpoint `PUT /letter-templates/shipped/{code}/active` (operationId `setShippedLetterTemplateActive`, `@Tag` of `LetterTemplateController`, `@PreAuthorize(TEMPLATE_WRITE)`, body `{ active }`). It is recorded in the audit log like every template change.
  - The hint says: "Switched-off templates are not offered when writing letters; switch them on again under Settings › Templates."
  - Own templates do not appear here.
- **Email step:** below the email settings, `<ot-mailbox-settings-section />` with the step hint "Optional: connect a shared mailbox, for example info@…". Nothing is required to continue.

### L50 – The workbook check names reused contacts
**Original plan** (requirement 156, line 22): "**Existing contact** (same email or same name + address): reused, shown in the preview."

**Today:**
- `ContactWorkbook.findOrCreate` (`ContactWorkbook.java:47-65`) reuses a contact with the same email, else the same name ("last name, first name" or company), and returns `Found(id, created)`.
- `WorkbookService.run` (`WorkbookService.java:82-112`) counts every imported row in `created`, reused or not.
- `WorkbookResultResponse` (`WorkbookController.java:67-79`) has counts and problems only. `property-workbook-dialog.ts:73-90` shows those.
- Leases name their tenants by name or email (`ContactWorkbook.find`, `WorkbookService.java:135`).
- The address is not compared (Q222.3).

**Change:**
- `Outcome` gets `reused: List<Reuse(sheet, row, contactId, displayName)>`.
- A row of OWNERS or TENANTS whose `findOrCreate` returns `created = false` is listed, unless the contact was created by an earlier row of the same workbook. The service keeps the IDs it created in this run.
- A lease row that names a tenant found by `find` is listed in the same way, when that contact was not created by the workbook.
- The same contact in several rows appears once per row, with sheet and row.
- `WorkbookResultResponse` gets `reused` (`WorkbookReuseResponse`: `sheet`, `row`, `contactId`, `name`). The check is a dry run that rolls back, so it reports what the import will do. The import response carries the same list.
- The dialog shows below the counts "Existing contacts used ({{count}})". Each line reads "Owners, row 3: Anna Beispiel"; the name is plain text, because the dialog does not leave the import.
- Contact names are shown to users with `PROPERTY_IMPORT`. All of them see contact names anyway, and no sensitive details (`PersonalDetails`) are shown.

### L52 – Stepped rent in the lease dialog
**Original plan** (requirement 010):
- Line 13: "**Stepped rent** … when creating or editing the lease, the user enters the steps (date and new base rent). They are stored as future rent terms with reason STEP and charged automatically from their date."
- Line 55 (implementation plan): "steps editor in the lease dialog".

**Today:**
- The lease dialog (`lease-form-dialog.html`/`.ts`) has the rent type (line 96) but no steps.
- Steps are entered after saving, one at a time, with "Change rent" and the reason `STEP` (`rent-term-dialog.ts:103`).
- The rules live in `LeaseService.validateTerm` (`LeaseService.java:290-315`):
  - only for stepped leases;
  - at least one year after the previous term (German rules, `RentIncreaseRules.earliestIndexEffect`);
  - within the lease period.
- `LeaseCreateRequest` and `LeaseUpdateRequest` (`LeaseApi.java:71, 104`) have no steps.

**Change:**
- **Dialog, new lease:**
  - With the rent type "Stepped rent", step 3 ("Tenants, rent and deposit") shows below the rent lines the section **Rent steps**: rows of **From** (date picker, ISO) and **New base rent** (€), **Add step** and a remove button per row.
  - The check step lists the steps.
- **Dialog, editing:**
  - A stepped lease shows the same section with its STEP terms.
  - Steps that have already taken effect (from today or earlier) are shown read-only with the hint "Change past steps with **Change rent** on the lease page" (Q222.5).
- **API:** `LeaseCreateRequest.steps` and `LeaseUpdateRequest.steps` are an optional `List<@Valid RentStepRequest>`, where `RentStepRequest(validFrom, baseRent, termId?, version?)`. `baseRent` has the same constraints as a rent component amount.
  - **Create:** after the initial term, every step becomes a rent term with reason STEP in the same transaction.
  - **Update:** with `steps = null` the steps stay as they are (other clients). With a list:
    - future STEP terms missing from the list are deleted;
    - rows with `termId` change date and base rent (version checked, `ConcurrentModificationException`);
    - rows without `termId` are added.
    - Rows for dates up to today are refused (`steps[i].validFrom`, code `StepNotInFuture`).
  - **Validation:** each row runs through `validateTerm` with its field path, for example `steps[1].validFrom` with `OneYearUnchanged`, so the dialog marks the row. Steps without rent type STEPPED are refused (`steps`, `StepRequiresSteppedRent`).
- **Components of a step:** the components of the term in force on the day before. Its base rent lines (`BASE_RENT`) are replaced by one base rent line with the step's amount and the description of the first base rent line. Prepayments and other lines are taken over.
- **Rent type changed away from stepped:** the dialog says under the field "Saving removes the future rent steps" and sends `steps: []`. Steps that already took effect stay as rent history.
- **Charges:** the existing `LeaseChanged` handling creates the charges from the step dates. An activated lease gets corrections only for months already charged, which cannot happen for future steps.

**Hand example (charges, integration test):**
- **Lease:** starts 1 Mar 2027. Base rent 800.00, utility prepayment 150.00, heating prepayment 70.00. Steps on 1 Mar 2028 (830.00) and 1 Mar 2029 (860.00).
- **Charges:**
  - Feb 2028: 800.00 + 150.00 + 70.00 = **1,020.00**;
  - Mar 2028: 830.00 + 150.00 + 70.00 = **1,050.00**;
  - Mar 2029: 860.00 + 150.00 + 70.00 = **1,080.00**.
- **Accepted and refused:**
  - a third step on 1 Mar 2030 is accepted (1 Mar 2029 + 1 year = 1 Mar 2030);
  - a step on 1 Feb 2029 instead of 1 Mar 2029 is refused with `OneYearUnchanged` (1 Mar 2028 + 1 year = 1 Mar 2029, later than 1 Feb 2029);
  - a first step on 1 Jan 2028 is refused, because the start 1 Mar 2027 + 1 year = 1 Mar 2028.

**Prepayment adjustment and later steps (Q222.4):**
- **Today:** `PrepaymentAdjustment.adjust` (`PrepaymentAdjustment.java:41-62`) inserts one term with new prepayments. Terms after it keep the prepayments they were created with. A step entered in advance would bring the old prepayment back from its date.
- **Hand example, same lease:** the statement sent in July 2028 adjusts the prepayments from 1 Sep 2028 to 253.00 in total. Split as today: heating 253.00 × 70 / 220 = **80.50**, utility 253.00 − 80.50 = **172.50**.
  - Sep 2028: 830.00 + 253.00 = **1,083.00**.
  - Mar 2029 today: 860.00 + 150.00 + 70.00 = **1,080.00** – the tenant pays less prepayment again.
  - Mar 2029 with the recommended change: 860.00 + 172.50 + 80.50 = **1,113.00**.
- **Recommended change:** the adjustment also sets the prepayment lines of every later term whose prepayment lines equal those of the term it replaced. A later term with different, deliberately entered prepayments stays.

## Implementation plan
1. **L15:**
   - `TaskRepository`: extract the active-assignee query of `insertGenerated` into `activeAssignee(Long preferred, long propertyId)`;
   - `ProcessTasks.assignee(...)`; `responsibleUser` returns active users only;
   - `ProcessService.start` (lines 197-202) and `openTask` (line 512) use it; `setStepAssignee` when it differs.
2. **L49:**
   - **Backend:** `LetterTemplateRepository.setActive(code, active)`, `LetterTemplateService.setShippedActive`, and the endpoint in `LetterTemplateController`.
   - **Frontend:**
     - `dashboard-page.html`/`.ts` (progress via `getSetup`, **Hide** with `confirm`);
     - new `setup/setup-templates.ts` (shipped templates with toggles);
     - `setup-page.ts` (templates section, `ot-mailbox-settings-section` in the email step).
   - **i18n:** `setup.card.progress`, `setup.card.hide`, `setup.card.hideConfirm`, `setup.steps.TEMPLATES.standard`, `setup.steps.TEMPLATES.standardHint`, `setup.steps.EMAIL.mailbox`.
3. **L50:**
   - `ContactWorkbook.Found` gets `displayName`; `find` returns it too (`Optional<Found>`, or a new `Match` record);
   - `WorkbookService` (`Outcome.reused`, set of created IDs);
   - `WorkbookController` (`WorkbookReuseResponse`);
   - `property-workbook-dialog.ts` and i18n `properties.workbook.reused`, `properties.workbook.reusedLine`.
4. **L52:**
   - **Backend:**
     - `LeaseApi` (`RentStepRequest`, the `steps` fields);
     - `LeaseService.create`/`update` (`saveSteps`, using `validateTerm` with the field path);
     - `LeasePartsRepository` (existing `insertTerm`, `updateTerm`, `deleteTerm`);
     - with Q222.4: `PrepaymentAdjustment.adjust` carries the new prepayments to later terms with the old ones.
   - **Frontend:**
     - new `leases/rent-steps-editor.ts` (`FormArray` of date and amount, `DATE_PICKER`);
     - `lease-form-dialog.html`/`.ts` (section in step 3 and in editing, `STEP_FIELDS`, summary, request mapping);
     - i18n `leases.steps.*`.
   - `openapi.yaml` regenerated.
5. **Help**, screenshots, and the "What's new" entry.

## Tests
- **L15:** `ProcessIntegrationTest`:
  - a template step with a fixed user who is deactivated goes to the property's responsible user;
  - without a responsible user, or with a deactivated one, it stays unassigned;
  - an active fixed user keeps it;
  - a waiting step whose user is deactivated before it opens gets the fallback when it opens.
- **L49:**
  - `LetterIntegrationTest` (or a new `LetterTemplateIntegrationTest`): switching a shipped code off sets both languages, 403 without `TEMPLATE_WRITE`, an unknown code gives 404.
  - Vitest:
    - `setup-page.spec.ts` (templates section, mailbox section);
    - `dashboard-page.spec.ts` (progress "2 of 4", Hide calls `finishSetup` after confirming).
  - E2E `setup.spec.ts`: switch off one template in the assistant; it is no longer offered in the letter dialog.
- **L50:**
  - `WorkbookIntegrationTest`:
    - an existing tenant by email and an owner by name are listed with sheet and row;
    - a tenant that the same workbook creates and a lease names is not listed;
    - the check and the import return the same list.
  - `property-workbook-dialog.spec.ts` shows the lines.
- **L52:**
  - `LeaseIntegrationTest`:
    - the hand example (charges Feb 2028, Mar 2028, Mar 2029);
    - refusal of a step less than one year after the previous one, with field `steps[1].validFrom`;
    - update keeps past steps, changes, adds and deletes future ones;
    - `steps` on a non-stepped lease is refused;
    - version conflict.
  - With Q222.4, `PrepaymentAdjustmentTest`: the example from Sep 2028 (80.50 and 172.50, Mar 2029 = 1,113.00); a later term with other prepayments stays.
  - `lease-form-dialog.spec.ts`: steps section only for stepped rent; request contains the steps; past steps read-only.
  - E2E `leases.spec.ts`: create a stepped lease with two steps; the lease page lists both as rent steps. Requirement 010 asked for E2E only for the index increase; this one covers the new dialog part.

## Acceptance criteria
- [ ] A process step for a deactivated fixed user is assigned to the responsible user of the property, or to nobody.
- [ ] The overview card says "Setup: 2 of 4 steps done" and can be hidden; hiding finishes the setup.
- [ ] In the templates step each standard template can be switched off and on again.
- [ ] In the email step a shared mailbox can be connected.
- [ ] The workbook check lists the existing contacts it will use, with sheet and row.
- [ ] Steps of a stepped rent are entered when creating or editing a lease and charged from their dates as in the hand example.
- [ ] Wrong steps are refused at the row that is wrong.

## User documentation
- **Help (de and en):**
  - `processes.md#good-to-know`: "A step for a fixed user who has been deactivated goes to the responsible user of the property, or stays unassigned."
  - `setup.md#steps` (templates: switch standard templates off; email: connect a shared mailbox) and `#later` (the card shows the progress, **Hide**).
  - `importing-data.md#workbook` (step 4: the check names existing contacts) and `#good-to-know`.
  - `leases.md#create` (step 3: rent steps for a stepped rent) and `#rent`.
  - `rent-adjustments.md#stepped` (enter the steps in the lease window; past steps with **Change rent**).
  - With Q222.4, `utility-statements.md#prepayment`: later rent steps take the new prepayments.
- **Screenshots** (both languages): `setup-steps.png`, `importing-data-workbook.png`, `leases-form.png` (if it shows step 3; otherwise a new picture `leases-form-steps.png` of the steps section).
- **What's new:** one entry "Rent steps in the lease window, a clearer setup and import". The fallback of L15 is a fix and is only mentioned in the help (decision 579).
- **Website:** label `no-website`, unless the feature list names the setup assistant's details (it names only "setup assistant").

## Not included
- Reassigning open tasks when a user is deactivated (L15 concerns template steps).
- Switching off own templates, document templates or process templates in the setup (the original names "the standard templates" of the templates step, which is the letter layout).
- Linking reused contacts from the import dialog.
- Steps as a percentage (§ 557a BGB requires amounts; requirement 010 says "each as an amount").
- Changing steps that already took effect from the lease dialog (Q222.5).

## Open questions
- **Q222.1 – Does switching off a standard template switch off both language versions?**
  - (a) Yes. The template is off as a whole; the letter language of a contact must not bring it back.
  - (b) Only the version in the organization's letter language.
  - **Recommendation: (a).**
- **Q222.2 – What does hiding the setup card do?**
  - (a) It finishes the setup, like **Finish the setup**; the assistant stays under Settings › Organization.
  - (b) It hides the card in this browser only.
  - **Recommendation: (a).** Requirement 154 says "until it is finished or dismissed", and a card hidden only in one browser comes back elsewhere.
- **Q222.3 – When is an existing contact reused by the workbook?**
  - (a) As today: same email, else same name. The check now names every match, so a wrong match is seen before the import.
  - (b) As requirement 156 wrote: same email, or same name **and** address. A tenant listed with the property's address would then not match the same person stored with an earlier address, and a duplicate appears.
  - **Recommendation: (a)**, with the help sentence kept as it is ("by its email address or name").
- **Q222.4 – Should a prepayment adjustment carry over to later rent steps?**
  - (a) Yes: later terms whose prepayments equal the replaced ones get the new prepayments (hand example: March 2029 is 1,113.00 instead of 1,080.00).
  - (b) No: as today. A step entered in advance sets the prepayments back to the old amount from its date, unless someone changes the step by hand.
  - **Recommendation: (a).** Entering steps in advance is what this gap makes common. A rent step under § 557a BGB changes the base rent only; the prepayments follow their own adjustment (§ 560 (4) BGB).
- **Q222.5 – May the lease window change steps that already took effect?**
  - (a) No. They are shown read-only; **Change rent** on the lease page changes them as today, with corrections of the charges.
  - (b) Yes, in the lease window too.
  - **Recommendation: (a).** A past step changes charges already made, and the lease window should not do that in passing.

## Decisions (2026-12-15)
All open questions answered as recommended: Q222.1 → decision 638, Q222.2 → decision 639, Q222.3 → decision 640, Q222.4 → decision 641, Q222.5 → decision 642.

## Implementation notes
Deviations from the plan above, each the closest sensible solution:
- **L49, template hint:** letter templates are switched on again under **Correspondence › Templates**, not "Settings › Templates" (that page holds the document templates). The hint and the help say so.
- **L49, endpoint:** `PUT /letter-templates/shipped/{code}/active` answers 204 without a body. The confirmation of **Hide** uses one more key, `setup.card.hideTitle` ("Hide the setup?"), as the title of the confirmation dialog.
- **L49, categories:** the list of standard templates shows the categories "Sale (tenants)" and "Consent to a sale", whose translations were missing (`letters.categories.SALE`, `SALE_CONSENT`); they came with #393 at the same time.
- **L49, screenshots:** `setup-steps.png` still shows the first step; the standard templates got their own picture `setup-templates.png`.
- **L15, waiting step with rule RESPONSIBLE:** when it opens, the stored assignee is kept if active, else the property's current responsible user if active, else nobody – the same check as for a fixed user.
- **L52, past steps when creating:** the refusal `StepNotInFuture` applies to editing only, as written; a new lease entered after its start may contain steps that already took effect.
- **L52, hand example in the test:** charges are generated up to the current month and the integration tests have no settable clock, so `LeaseIntegrationTest` uses the hand example four years earlier (start 1 Mar 2023, steps 1 Mar 2024 and 1 Mar 2025, third step 1 Mar 2026): Feb 2024 1,020.00, Mar 2024 1,050.00, Mar 2025 1,080.00. The refusals use the same shifted dates.
- **L52, changed steps:** a step changed in the dialog keeps its own other lines and gets the new base rent; a new step takes the lines of the term in force the day before.
- **L50, permission:** the workbook endpoints keep `MASTER_DATA_WRITE`, as before this requirement.
- **Help pictures:** the lease form picture shows step 1, so the steps section got the new picture `leases-form-steps.png`. Website: no change (the feature list names only the setup assistant) – label `no-website`.
