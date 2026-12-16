# Feature: Templates, letters and bulk runs as planned

- **Phase:** 42 – Planned, not built
- **Status:** Approved (2026-12-15); done
- **Gaps:** L6 (requirement 054), L38 (requirement 056, `phase-9.md`), L41 (requirement 056), L54 (requirement 055), L55 (requirement 057), L62 (requirement 064, `phase-11.md` Q8, decision 202), L68 (requirement 056), L69 (requirement 178), L9 (requirement 150)

## Goal
- **Today:** a template preview can run as long as the renderer needs; nothing guards the text of the generated documents against unnoticed changes; a dunning or statement run with a broken own template fails letter by letter; the layout preview only shows a sample letter; bulk runs do not say how many letters went out in which language; bulk runs and serial letters for properties outside Germany do not warn about German legal texts; the help misses some templates and links; the access code letter is written for contacts without an address.
- **Afterwards:** these work as requirements 054, 055, 056, 057, 064, 150 and 178 planned them.

## Users and roles
No change of permissions:
- **ADMIN** (`TEMPLATE_DESIGN`): letter layout and document templates, including the previews.
- **Users with `BULK_EXECUTE`** and the permission of the single action: bulk runs.
- **Users with `LETTER_WRITE`:** serial letters and circulars; **`ACCOUNTING_WRITE`:** dunning approval.
- **Users with `PORTAL_INVITE`:** the access code letter.

### L6 – Time limit for template previews
- **Original plan:** "Very large preview (statement with 200 rows): the preview has a 10-second limit and then shows an error." (requirement 054, line 48); tests: "the preview has a time limit" (line 74).
- **Today:** no limit. `PdfRenderer.pdf` (`shared/pdf/PdfRenderer.java:119`) runs OpenHTMLtoPDF on the request thread. `DocumentTemplateService.preview` (`templates/DocumentTemplateService.java:153`), its `check` (line 127, a test render while typing) and `LetterLayoutService.preview` (`templates/LetterLayoutService.java:101`) wait as long as the renderer needs. The page `document-template-page.ts:442` only shows template findings, so any other error of the preview stays silent.
- **Change:**
  - New `shared/pdf/RenderLimit`, a component with the setting `app.templates.preview-limit` (default `PT10S`). `RenderLimit.call(Supplier<T>)` runs the CPU-bound part (template engine, PDF, page images) on a small dedicated executor (two threads, named `pdf-preview`) and waits at most the limit. On timeout it cancels the task and throws `ConflictException(PREVIEW_TIMEOUT)` (409). The data is loaded before, on the request thread, so tenant, transaction and document language stay where they are.
  - OpenHTMLtoPDF cannot be interrupted. A render that runs over the limit finishes in the background and its result is dropped. The two threads make sure that such renders cannot take the whole server.
  - **Used by:** the document template preview, the letter layout preview (including L54), and the test render of `check` and `PUT` of document templates and of the letter layout (`TemplateValidator`).
  - **In the check (Q217.2):** a test render over the limit becomes the finding `RENDER_TIMEOUT` as a warning, so saving stays possible. The preview shows the error.
  - **Not limited:** the documents themselves (dunning letters, statements, bulk runs). They are generated with real data and must not fail because a server is busy.
  - **Frontend:** `common.errors.codes.PREVIEW_TIMEOUT` (en/de): "The preview took longer than 10 seconds and was stopped. Shorten the template or try again later." `document-template-page.ts` and `letter-layout-page.ts` show errors that are no findings as an `ot-notice` in the preview area, instead of dropping them. The finding text goes to `templates.findings.RENDER_TIMEOUT`.

### L38 – Golden texts of the generated documents
- **Original plan:** "before the move, a test records the extracted text of every document type from demo data (golden files). After the move the shipped templates must give the same text." (requirement 056, line 59; tests line 70; `phase-9.md`, line 47).
- **Today:** there are no golden files (`backend/src/test/resources` has none). Single integration tests assert some sentences of their PDF.
- **Change (tests only):**
  - New test helper `backend/src/test/java/org/opentenancy/templates/GoldenText.java`: `GoldenText.assertMatches(DocumentType type, String language, String pdfText, Map<String, String> volatileValues)`.
    - It normalizes the text: line endings, trailing spaces, and the values that change from run to run (today's date and dates computed from it, organization names with a random suffix, generated numbers), which the caller passes as `{today}`, `{organization}` and so on.
    - It compares the text with `backend/src/test/resources/golden/<type.file()>.<language>.txt` and shows a line diff on failure.
    - With `-DupdateGolden=true` (passed through in `build.gradle.kts` like `houseRulesImages`) it writes the file instead. A wanted change then shows up as a diff of the golden file in the pull request.
  - The integration tests that already create each PDF document type call the helper once with their PDF text:

    | Type | Test |
    |---|---|
    | `LETTER` | `LetterIntegrationTest` |
    | `DUNNING_LETTER` | `DunningIntegrationTest` |
    | `UTILITY_STATEMENT` | `StatementSendingIntegrationTest` |
    | `OWNER_STATEMENT` | `OwnerStatementIntegrationTest` |
    | `OWNER_REPORT` | `MonthlyOwnerReportIntegrationTest` |
    | `UNIT_STATEMENT`, `COMMUNITY_STATEMENT` | `CommunityStatementIntegrationTest` |
    | `MEETING_INVITATION`, `MEETING_MINUTES`, `RESOLUTION_REGISTER` | `MeetingIntegrationTest` |
    | `HANDOVER_PROTOCOL` | `HandoverIntegrationTest` |
    | `LANDLORD_CONFIRMATION` | the test that writes it today (`RequestTypesIntegrationTest`); if none reads its PDF, a new short test in `communication` |
    | `LEASE_CONTRACT_DE`, `_AT`, `_CH` | `LeaseContractIntegrationTest` |
    | `HOUSE_RULES` | `HouseRulesIntegrationTest` |
    | `EXPOSE` | `ListingIntegrationTest` |

  - Languages: German for every type. English in addition for `LETTER`, `DUNNING_LETTER` and `UTILITY_STATEMENT`, whose tests already write English documents.
  - New unit test `GoldenFilesTest`: every `DocumentType` with `folder() == "pdf"` has its German golden file, and the three types above also the English one. So a new document type cannot be added without one.
  - The integration tests use the real clock and random names, and there is no demo data in the test database. So the golden texts come from the scenarios of these tests, not from the demo data of profile `dev`. This is the closest version of the plan that runs in CI.

### L41 – A bulk run checks the template once
- **Original plan:** "Bulk runs (dunning, statements): the template is checked once before the run starts. A broken template stops the run before any letter is created." (requirement 056, line 44); tests: "a bulk run stopping on a broken template" (line 70).
- **Today:**
  - `DocumentTemplates.template` (`templates/DocumentTemplates.java:121`) throws `TEMPLATE_BROKEN` per document.
  - `BulkRunService.processNext` (`shared/bulk/BulkRunService.java:222`) marks every item failed one by one.
  - Approving several dunning notices is a loop in the browser (`dunning-page.ts:282`). `DunningService.approve` (`accounting/DunningService.java:270`) is `@Transactional(noRollbackFor = ConflictException.class)` and inserts the fee charge (line 297) before it renders the letter (line 303). So a broken dunning template leaves a fee charge without a letter.
- **Change:**
  - `DocumentTemplates.requireUsable(DocumentType type)`: checks the organization's own copies of the type in German and English (as `template()` does) and throws `TEMPLATE_BROKEN`. The problem names the template: properties `template` (type) and `language`. `LetterFrames.requireUsable()` does the same for the letter layout (letterhead, following header, footer, CSS) with `template = LAYOUT`.
  - `BulkAction` gets `default void requireReady(BulkParameters parameters) {}`. `BulkRunService` calls it:
    - in `preview` after `validate`, so the preview is refused with 409 and no run is created;
    - in `start`, so a template broken since the preview stops the start;
    - in `process` before the first item. If it fails there, the run stops as a whole with the existing `fail(runId)`: pending items count as failed with code `TEMPLATE_BROKEN`, and the user who started the run gets the task of a finished run (decision 599 rule).
  - **Implementations:**
    - `StatementBulkActions.Letters` and `Sending`: `UTILITY_STATEMENT`, plus `EMAIL_DOCUMENT` for the channel email, plus the layout.
    - `IncreaseLetterBulkAction`: `LETTER` and the layout.
    - Kinds that create no documents keep the default.
  - **Dunning:**
    - `DunningService.approve` checks `DUNNING_LETTER` and the layout before it changes anything.
    - It renders the letter before it inserts the fee charge, so no fee is left without a letter.
    - The loop of "Approve selected" already stops at the first error, so a broken template stops the approval before any letter.
  - `StatementSendingService.letters(runId)` (download "all letters of a run") checks once before the first letter.
  - **Frontend:** `common.errors.codes.TEMPLATE_BROKEN` uses the name when present: "The template “{{name}}” ({{language}}) has errors. Fix or reset it under Settings › Templates." (the name comes from `templates.types.<type>.name`; for `LAYOUT` "Letter layout"). Bulk dialog, dunning page and statement run page show it through `SaveFeedback` as today.
- **Edge case:** an own English copy that is broken stops a run even if all of its recipients read German. The message names the language, and the copy has to be fixed or reset anyway.

### L54 – Layout preview with a real record
- **Original plan:** "Preview: a sample letter of two pages, and optionally a dunning letter or a statement of a real record." (requirement 055, line 24).
- **Today:** `POST /letter-layout/preview` (`LetterLayoutController.java:162`) takes the unsaved layout and `language` only. The page shows the sample letter (`letter-layout-page.ts:287`).
- **Change:**
  - **Preview with:** the preview area of the letter layout page gets a select "Preview with": **Sample letter** (default), **Dunning letter**, **Utility statement**. For the two others, a second select offers the 20 newest records:
    - approved dunning notices, labelled "lease reference · level · date";
    - statements of leases with a letter or a final run, labelled "lease reference · year · property".
    - The labels hold no names.
  - **API:**
    - `GET /letter-layout/sample-records?kind=DUNNING_LETTER|UTILITY_STATEMENT` (`listLetterLayoutSampleRecords`, `TEMPLATE_DESIGN`, `@Tag` of the layout controller) returns `{id, label}`.
    - `POST /letter-layout/preview` gets the optional query parameters `sample` (`LETTER` default, `DUNNING_LETTER`, `UTILITY_STATEMENT`) and `recordId` (required when `sample` is not `LETTER`). An unknown record gives 404. The language parameter is ignored for records, which use the recipient's language as the real letter does.
  - **Backend:**
    - The module `templates` must not call `accounting`. So it declares the interface `LayoutSampleSource` (`kind()`, `recent(int limit)`, `render(long id)`), which `accounting` implements: `DunningLayoutSamples` and `StatementLayoutSamples`.
    - `LetterFrames.current()` uses the layout bound in the new `ScopedValue` `LetterFrames.PREVIEW_LAYOUT` when one is bound. `LetterLayoutService.preview` binds the unsaved layout, calls `render(id)` and turns the PDF into page images (`PdfPages.images`, at most three pages) within `RenderLimit` (L6).
    - **Dunning:** `DunningService.previewLetter(noticeId)` rebuilds the letter of an approved notice from its stored level, items, total, notice date and deadline, through the same private `letter(...)`. Nothing is saved.
    - **Statement:** `StatementSendingService.writeLetter` is split. The new `letterPdf(StatementRow, LocalDate)` builds the PDF and is used by `writeLetter` and by the preview, with the sent date or today. Nothing is stored.
  - **Personal data:** the page images show the real recipient. The layout preview is for administrators only, and they may read personal data (phase 9 rule: "Previews with a real record need the read permission of that record").
  - **Empty lists:** without approved dunning notices or statements, the second select says "No dunning letter yet" or "No statement yet", and the preview stays on the sample letter.

### L55 – Letters per language in the run summary
- **Original plan:** "Bulk runs (dunning, statements, serial letters): every letter uses its recipient's language. The run summary shows the count per language." (requirement 057, line 21); test "bulk run counts per language" (line 72).
- **Today:** the languages are used, but no summary counts them. `bulk-run-page.ts:99` shows done, skipped and failed. The serial letter result (`letter-actions.service.ts:66`) and the dunning approval loop show no languages.
- **Change:**
  - **Bulk runs:** the actions that write letters add the counts to the details of a done item: `lettersDe`, `lettersEn`. These are counts, never personal data.
    - `IncreaseLetterBulkAction`: one letter in the language of `written.letter().language()`.
    - `StatementBulkActions.Letters` and `Sending`: the statements of the run that got a letter, counted by `CorrespondenceLanguages.forLease`.
  - **API:** `BulkRunResponse` gets `letters` (`{de, en}`, both `int`), the sum over the done items, computed in `BulkRunRepository` from the `jsonb` details. No changeset is needed.
  - **Bulk run page:** under the counts, "Letters: 12 in German, 2 in English" (`bulk.letterLanguages`), only when the sum is above 0. The item details show their own counts (`bulk.details.letterLanguages`).
  - **Serial letters:** `SerialLetterResponse` gets `german` and `english`. The confirmation after writing reads "14 letters written: 12 in German, 2 in English" (`letters.serial.languages`), and the existing email message stays.
  - **Dunning:**
    - The response of `approveDunningNotice` gets `letterLanguage` (`de`/`en`). It is filled only by this call and not stored, because the notice keeps its PDF.
    - "Approve selected" ends with "5 dunning letters approved: 4 in German, 1 in English" (`dunning.approvedLanguages`). Approving a single notice shows no count.

### L62 – Warning about German law before bulk runs
- **Original plan:** decision 202: "German legal references in letters and documents for AT/CH properties: a warning before sending and before bulk runs; sending stays possible." (`domain-model.md:542`; `phase-11.md:82` Q8). Requirement 064 dropped the bulk part as a deviation (line 84: "Bulk runs show no extra warning") without changing the decision.
- **Today:** only the single letter dialog warns (`letter-dialog.ts:153` and `:297`: lease outside Germany and the text contains "§").
- **Decision of this plan:** build it as decision 202 says. The implementation pull request changes the deviation in requirement 064 to "built in phase 42 (requirement 217)". Decision 202 stays as it is.
- **Change:**
  - **Statement letters and sending (bulk):** the shipped utility statement refers to German law (§ 556 (3) BGB, HeizkostenV).
    - The preview of `StatementBulkActions.Letters` and `Sending` adds the detail `jurisdiction` (`AT`, `CH`, `OTHER`) for runs of properties outside Germany.
    - `bulk-dialog.ts` shows above the items: "3 items concern properties outside Germany. Their letters refer to German law – check them before sending." (`bulk.foreignLaw`), with a help link to `jurisdictions.md#framework`, and the hint at each item (`bulk.details.foreignLaw`). Starting stays possible.
  - **Rent increase letters:** already skipped outside Germany (requirement 064), no change.
  - **Serial letters:** `serial-letter-dialog.ts` loads the property (`getProperty`). When it is outside Germany and the text contains "§", it shows the notice of the letter dialog (`jurisdictions.letter`).
  - **Circulars:** `circulars/circular-dialog.ts` does the same for the chosen property.
  - **Dunning approval of several notices:** no warning. The shipped dunning letter has no German legal reference, and the termination hint is already left out outside Germany.
  - **Shared helper:** `core/jurisdiction/jurisdiction.ts` gets `germanLegalText(jurisdiction, text)`, used by the letter, serial letter and circular dialogs.

### L68 – Help: links and every template in the list
- **Original plan:** chapters `dunning`, `utility-statements`, `weg-meetings` and `handover-protocols` get "a sentence and a link" to the templates (requirement 056, line 123). "A unit test checks that every template type is listed in the help chapter in both languages" (line 45).
- **Today:**
  - `dunning` and `utility-statements` link to the templates. `weg-meetings` and `handover-protocols` do not (neither in German nor in English).
  - `templates.md#list` lacks "Backup problem" and "Backup problem solved" (`EMAIL_BACKUP_PROBLEM`, `EMAIL_BACKUP_SOLVED`).
  - These two have no names in `templates.types` of `en.json` and `de.json`, so the template list (`document-templates-page.ts:111`) shows the raw key.
  - The Vitest `help/template-help.spec.ts` checks only the names in `en.json`/`de.json` against the help, so it cannot notice a type without a name.
- **Change:**
  - `en.json`/`de.json`: `templates.types.EMAIL_BACKUP_PROBLEM` ("Backup problem" / "Problem mit der Sicherung", purpose: "Email to the administrators of the installation when backups fail, and as daily reminder.") and `EMAIL_BACKUP_SOLVED` ("Backup problem solved" / "Problem mit der Sicherung behoben").
  - `templates.md#list` (de/en): the two rows.
  - `weg-meetings.md#invite` (de/en): "The invitation, the minutes and the resolution register are document templates; see [Document templates](templates.md#documents)."
  - `handover-protocols.md#complete` (de/en): "The protocol is a document template; see [Document templates](templates.md#documents)."
  - New backend unit test `DocumentTypeHelpTest` (module `templates`). For every `DocumentType`, it checks that `templates.types.<TYPE>.name` exists in `../frontend/public/i18n/en.json` and `de.json`, and that the `{#list}` section of `../frontend/public/help-content/{en,de}/templates.md` has a row `| <name> |`. Reading the frontend from a backend test follows `HttpExamplesTest`, which reads `../docs`.

### L69 – Help: circular templates and the stairwell notice
- **Original plan:** help "Templates" covers the type circular; screenshots include "the notice PDF" (requirement 178, line 50).
- **Today:**
  - Circular templates are letter templates of the category `CIRCULAR` (`communication/CircularService.java:277`; the deviation of requirement 178 replaced the planned document template type). `templates.md` does not mention them; only `letters.md#templates` names the category.
  - `circulars.md` has screenshots of the list, the detail and the dialog, but none of the stairwell notice.
- **Change:**
  - `templates.md` (de/en), new section "Circulars" `{#circulars}` after `{#editor}`:
    - circular templates are letter templates of the category **Circular**, edited under **Correspondence** › **Templates**;
    - they know only the placeholders of the property, the organization and the circular (link to `letters.md#placeholders`);
    - the stairwell notice uses the text of the circular in a fixed large-print layout with the letterhead, and has no template of its own.
  - `circulars.md#channels` (de/en): the picture `circulars-notice.png`. It is made like the house rules picture: `PortalCircularIntegrationTest.helpPictures()` writes the first page of the notice PDF at 110 dpi in German and English when `-DcircularImages=<folder>` is set (`build.gradle.kts` passes it through like `houseRulesImages`). The images are committed in `frontend/public/help-content/images/{de,en}/`.

### L9 – Access code letter without postal address
- **Original plan:** "Contact without postal address: the letter is refused with a clear message." (requirement 150, line 20).
- **Today:** `LetterService.writePortalAccess` (`communication/LetterService.java:183`) only calls `requireInvitable`. `LetterDataRepository.forContact` (line 125) uses the current address of the contact, and without one the letter is written with the name only. The access code is created while rendering, and the old code becomes invalid.
- **Change:**
  - `writePortalAccess` checks the address before anything is created:
    - the contact's current postal address (type `CURRENT`, valid today);
    - otherwise (Q217.1) for a tenant of exactly one current lease, the address of the unit, as letters to a lease use it (`LetterDataRepository.forLease`).
  - Without an address it refuses with `ConflictException(NO_POSTAL_ADDRESS)`: "The contact has no current postal address. Add one before writing the access code letter." No code is created, and an existing code stays valid.
  - `ProblemCodes.NO_POSTAL_ADDRESS`; `common.errors.codes.NO_POSTAL_ADDRESS` (en/de). `portal-access-section.ts` shows it through `SaveFeedback` as today.
  - For the fallback, `LetterDataRepository.forContact` gets an optional fallback address passed by `writePortalAccess`. Other contact letters are unchanged.

## Implementation plan
One branch `feature/template-letter-gaps`, one pull request, in this order:
1. **L68 and L69 (help, i18n):**
   - i18n names of the backup templates; rows in `templates.md#list`; sentences in `weg-meetings.md` and `handover-protocols.md`; section `templates.md#circulars`;
   - `DocumentTypeHelpTest`;
   - `PortalCircularIntegrationTest.helpPictures`, `build.gradle.kts` (`circularImages`), the pictures `circulars-notice.png` (de/en) and their place in `circulars.md`.
2. **L9:** `ProblemCodes.NO_POSTAL_ADDRESS`, the check in `LetterService.writePortalAccess`, the fallback in `LetterDataRepository.forContact`, and the i18n of the error code.
3. **L6:**
   - backend: `shared/pdf/RenderLimit`, `app.templates.preview-limit` in `application.yml`, `ProblemCodes.PREVIEW_TIMEOUT`, `TemplateFinding.Code.RENDER_TIMEOUT`; use it in `DocumentTemplateService.preview`/`check`, `LetterLayoutService.preview`/`check` and `TemplateValidator`;
   - frontend: error notice in the two preview areas, and i18n.
4. **L41:**
   - `DocumentTemplates.requireUsable`, `LetterFrames.requireUsable`, and the `TEMPLATE_BROKEN` properties;
   - `BulkAction.requireReady` and its calls in `BulkRunService`; the implementations in `StatementBulkActions` and `IncreaseLetterBulkAction`;
   - the order and the check in `DunningService.approve`; the check in `StatementSendingService.letters`;
   - frontend message with the name.
5. **L55:**
   - the details in the letter bulk actions; `letters` in `BulkRunResponse` and `BulkRunRepository`; `german`/`english` in `SerialLetterResponse`; `letterLanguage` in the approval response;
   - frontend: `bulk-run-page.ts`, `bulk.ts` details, `letter-actions.service.ts`, `dunning-page.ts`; i18n.
6. **L62:**
   - `jurisdiction` in the preview details of the two statement bulk actions;
   - frontend: `bulk-dialog.ts` notice and hint, `germanLegalText` in `core/jurisdiction/jurisdiction.ts`, notices in `serial-letter-dialog.ts` and `circulars/circular-dialog.ts`; i18n;
   - requirement 064: update the deviation note.
7. **L54:**
   - `LayoutSampleSource`, `DunningLayoutSamples`, `StatementLayoutSamples`;
   - `DunningService.previewLetter`, `StatementSendingService.letterPdf`, `LetterFrames.PREVIEW_LAYOUT`;
   - the endpoint `listLetterLayoutSampleRecords` and the parameters of `previewLetterLayout`;
   - `letter-layout-page.ts`/`.html` selects; i18n.
8. **L38:** `GoldenText`, `GoldenFilesTest`, `updateGolden` in `build.gradle.kts`, the calls in the integration tests, and the golden files generated once and read through in review. This comes last, so the golden files contain the final texts of this pull request.
9. `openapi.yaml` regenerated by `OpenApiSpecificationTest`; help screenshots; "What's new"; website feature list.

## Tests
- **Backend unit:**
  - `RenderLimitTest`: a task over the limit gives `PREVIEW_TIMEOUT`, a fast one its result, and a third task waits for a free thread within the limit;
  - `DocumentTypeHelpTest`; `GoldenFilesTest`.
- **Backend integration:**
  - New `TemplatePreviewLimitIntegrationTest` (own property `app.templates.preview-limit=PT0.001S`): the document template preview and the layout preview give 409 `PREVIEW_TIMEOUT`, and the check reports `RENDER_TIMEOUT` as a warning.
  - `BulkRunIntegrationTest` (`requireReady` in preview, start and process):
    - a broken own `UTILITY_STATEMENT` copy refuses the preview of statement letters with `TEMPLATE_BROKEN`, and no run is created;
    - broken after the preview, the start is refused;
    - broken after the start, the runner fails the run, no document is stored, and the starter gets the task.
  - `DunningIntegrationTest`: with a broken dunning template, approval is refused, no fee charge and no document are created, and the draft stays a draft.
  - `LetterLayoutIntegrationTest`: the preview with an approved dunning notice and with a statement in an unsaved layout shows the unsaved footer (PDF text of the rendered pages through the service), nothing is stored, a clerk gets 403, an unknown record 404, and `sample-records` lists the 20 newest without names.
  - `BulkRunIntegrationTest` / `StatementSendingIntegrationTest`: a run with an English and a German tenant shows `letters` 1/1. `LetterIntegrationTest`: serial letters count per language.
  - `StatementBulkActions`: the preview of a run of the Vienna property carries `jurisdiction=AT`.
  - `PortalAccessIntegrationTest`:
    - a tenant without own address but with a current lease gets the letter with the unit address;
    - an owner without address is refused with `NO_POSTAL_ADDRESS`;
    - an existing code still works after the refusal.
  - The golden calls in the integration tests listed under L38.
- **Vitest:**
  - `document-templates.spec.ts` (preview error notice);
  - `letter-layout-page.spec.ts` (the "Preview with" selects call `previewLetterLayout` with `sample` and `recordId`);
  - `bulk.spec.ts` (language line, foreign law notice);
  - `letters.spec.ts` (serial letter confirmation with languages, the § notice in the serial letter dialog);
  - `circular-dialogs.spec.ts` (§ notice); `dunning-page.spec.ts` (language summary);
  - `portal.spec.ts` (`NO_POSTAL_ADDRESS` message); `help/template-help.spec.ts` stays.
- **E2E:** none new. The original requirements asked for no E2E of these cases: the E2E of requirement 055 covers logo, footer and preview, and stays. The demo data has no approved dunning notice to preview, and a broken template cannot be saved through the interface.

## Acceptance criteria
- [ ] Given a template whose preview takes longer than the limit, when the preview is requested, then it stops after 10 seconds with "The preview took longer than 10 seconds …", and the server keeps answering.
- [ ] Given a change to a shipped PDF template or to a text of its language file, when the backend tests run, then the golden test of that document type fails with a diff until the golden file is updated.
- [ ] Every PDF document type has a German golden file; letter, dunning letter and utility statement also an English one.
- [ ] Given a broken own copy of the utility statement, when a bulk run of statement letters is previewed or started, then it is refused with the template's name and no letter is created; when it breaks during the run, the run stops before the first letter and the starter is told.
- [ ] Given a broken dunning template, when notices are approved, then the first approval is refused and no fee charge is created.
- [ ] Given an administrator on the letter layout page, when "Dunning letter" and a notice are chosen, then the preview shows that dunning letter in the unsaved layout; nothing is saved.
- [ ] Given a statement letter run with tenants in German and English, then the run page shows "Letters: n in German, m in English"; serial letters and the approval of several dunning notices say the same.
- [ ] Given a statement letter run of a property in Austria, when previewed, then the dialog warns that the letters refer to German law; starting stays possible.
- [ ] Given a serial letter or circular with "§" for a property outside Germany, then the dialog shows the warning.
- [ ] The template list shows names for the backup emails; the help lists every document type in both languages (test); `weg-meetings` and `handover-protocols` link to the templates; `templates` explains circular templates; `circulars` shows the stairwell notice.
- [ ] Given a contact without a postal address (and without a current lease as tenant), when the access code letter is written, then it is refused with a clear message and no code is created.

## User documentation
- **`templates` (de/en):**
  - `{#layout}`: "Preview with" a dunning letter or a statement;
  - `{#documents}`: a preview stops after 10 seconds;
  - `{#list}`: the two backup emails;
  - new `{#circulars}`;
  - `{#good-to-know}`: a broken template stops bulk runs before the first letter.
- **`bulk-runs` (de/en):** `{#run}`: letters per language; warning for properties outside Germany; a broken template stops the run. `{#good-to-know}`: replace "a failing item does not stop the run" by its exception for broken templates.
- **`jurisdictions` (de/en):** `{#framework}`, row "Letters": also before serial letters, circulars and statement letter runs.
- **`letters` (de/en):** `{#serial}`: languages in the confirmation, the § warning. **`dunning` (de/en):** approving several shows the languages.
- **`weg-meetings`, `handover-protocols` (de/en):** the sentences of L68.
- **`circulars` (de/en):** `{#channels}`: picture of the stairwell notice; `{#create}`: the § warning.
- **`portals-staff` (de/en):** `{#invite}`: the access code letter needs a postal address; tenants without one get it at their flat.
- **Screenshots:**
  - `templates-layout.png` (the new select), `circulars-notice.png` (new, from the integration test);
  - `bulk-runs-page.png` only if the run it shows writes letters (then with the language line).
  - The other pages show no change in their pictures.
- **"What's new"** (one entry, decision 579), e.g. "Templates and bulk runs: the layout preview shows a real dunning letter or statement; bulk runs count letters per language, warn about German law outside Germany and stop before the first letter when a template is broken; template previews stop after 10 seconds." Bug fixes of this pull request (the fee charge without letter, the raw key in the template list) are not listed.
- **Website:** `website/src/features.ts` only if its template or bulk run entries name these functions; otherwise the label `no-website`.

## Not included
- A time limit for generating real documents (dunning letters, statements, bulk runs).
- Golden files for emails (covered by `DocumentTemplateIntegrationTest`) and for PDFs that are no document template (stairwell notice, key receipt, SEPA mandate, inspection plan, site inspection, confirmation proof, consumption information).
- Making the stairwell notice an adaptable document template (requirement 178 deviation stays).
- A choice of the record in the preview of document templates (requirement 054 deviation stays: example data).
- Address checks for other letters to contacts.
- Language counts in the bulk preview (before the run).

## Open questions
- **Q217.1 – Access code letter for a tenant without own address (L9):** many tenants have no address of their own in the contact, because they live in the let unit.
  - **(a)** Refuse whenever the contact has no current address of its own (the plan word for word).
  - **(b)** Use the address of the unit of their single current lease, as letters to a lease do, and refuse only without either.
  - **Recommendation: (b).** Owners and tenants without a current lease still need an own address.
- **Q217.2 – Template check that runs over the time limit (L6):** the check renders the template once with example data.
  - **(a)** A test render over 10 seconds is an error, and the template cannot be saved.
  - **(b)** It is a warning, saving stays possible, and only the preview shows the error.
  - **Recommendation: (b).** A busy server must not make a correct template unsaveable; real documents have no limit anyway.

## Decisions (2026-12-15)
All open questions answered as recommended: Q217.1 → decision 617, Q217.2 → decision 618.

## Implementation notes
- **Changeset:** none (the reserved `0169` is not used; the letter counts come from the `jsonb` details).
- **L6, previews with a record (L54):** the record is loaded and its PDF rendered on the request thread, because the tenant, the transaction and the `ScopedValue` of the unsaved layout belong to it; only turning the PDF into page images runs within `RenderLimit`. The sample letter and the document template previews are limited as planned.
- **L38, utility statement:** the golden texts come from `StatementLetterLayoutIntegrationTest`, not `StatementSendingIntegrationTest`: it renders a complete letter (heating page, tax certificate) from fixed input in German and English, while the sending test has random dates and few positions.
- **L38, dunning letter:** `DunningIntegrationTest` keeps only three months of charges and moves them to January–March 2025 (base rent due on the 3rd, prepayment on the 4th) before the nightly job, so the golden letter has the same rows on every day.
- **L38, comparison:** the golden files keep their lines, but the comparison counts only the words and their order: random organization names of different width wrap the same text into different lines. A real change still shows the line diff.
- **L38, defects found and fixed:** the handover protocol printed the names of its text keys instead of the heading "Schlüssel" (`text.keys` is the key set of the map; now `text.keysTitle`); the Swiss lease contract read "für der Schweiz" (the country now comes from `contract.jurisdiction.*`); the heating cost rows of the utility statement changed their order from run to run (`Map.copyOf`; the given order is now kept).
- **L41, transactions:** `DocumentTemplates.requireUsable` and `LetterFrames.requireUsable` are `@Transactional(readOnly = true, noRollbackFor = ConflictException.class)`; otherwise the refused check marked the approval's transaction rollback-only and turned the 409 into a 500.
- **L41, messages:** the frontend has two keys, `templateBroken` (with name and language) and `layoutBroken` (the layout has no language).
- **L54, tests:** the previews with a dunning letter and with a statement are tested in `DunningIntegrationTest` and `StatementSendingIntegrationTest`, where these records exist (helper `templates/LayoutPreviews`); `LetterLayoutIntegrationTest` covers the missing record id (400), an unknown record (404) and the permission (403). The limit of 20 records is not tested with 21 records.
- **L55, serial letters:** when some letters went by email, the existing email message and the language count are shown together in one message.
- **L69, stairwell notice:** the help describes the notice as it is built – the text of the circular in large print with the building, the organization and its contact at the bottom – not with the letterhead.
- **Website:** no change; `website/src/features.ts` already names the template editor with preview and the recipient's language (label `no-website`).
