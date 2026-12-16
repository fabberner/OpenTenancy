# Feature: Document and email templates

- **Phase:** 9 – Templates and languages, item 3 (roadmap item 3)
- **Status:** Done (2026-11-27)

## Goal
Today the dunning letter, the statements, meeting documents and protocols are fixed HTML files in the application. Their wording can only be changed by a developer, and the email texts are partly hard-coded in Java. Organizations want to see every generated document and email as a template, adapt the wording, and go back to the shipped version at any time. The help lists every template with its purpose and its variables.

## Users and roles
- **ADMIN:** changes and resets templates (`TEMPLATE_DESIGN`).
- **Users with `LETTER_WRITE`:** see the list and the preview.

## Flow (main scenario)
1. **Settings → Templates** lists every template type, grouped by "Letters and statements", "WEG", "Protocols" and "Emails". Each row shows the name, purpose, languages, and a status per language: "shipped", "changed on … by …" or "newer shipped version available".
2. Opening a template shows it in the template editor (requirement 054), with the variable reference beside it and the preview (example data or a chosen record).
3. **Save** checks the template:
   - the language rules (requirement 054);
   - the required content of the type (Q6): e.g. the utility statement must use `costs`, `keys`, `share` and `prepayments`.

   Missing required content refuses the save with the list.
4. **Reset to shipped version** deletes the own copy after a confirmation.
5. **Compare** shows the own copy and the current shipped version side by side (Q7).
6. When a document is generated (dunning run, statement, meeting invitation, protocol, email), the own copy is used if one exists, otherwise the shipped one.

## Template types (Q5)
| Group | Type | Variables (excerpt) | Required content |
|---|---|---|---|
| Letters | `LETTER` (frame of single and serial letters, text from the letter template) | sender, recipient, date, subject, paragraphs | paragraphs |
| Letters | `DUNNING_LETTER` (levels 1–3 as one template with `level`) | lease, rows, subtotal, fee, total, deadline, account, level flags | rows, total, deadline |
| Letters | `UTILITY_STATEMENT` | statement, period, costs, keys, share, prepayments, balance, heating | costs, keys, share, prepayments, balance |
| Letters | `OWNER_STATEMENT` and `OWNER_REPORT` | owner, period, income, expenses, payout | – |
| WEG | `UNIT_STATEMENT` and `COMMUNITY_STATEMENT` | community, plan, results, reserves | results |
| WEG | `MEETING_INVITATION`, `MEETING_MINUTES` and `RESOLUTION_REGISTER` | meeting, agenda, resolutions, votes | agenda (invitation), resolutions (minutes, register) |
| Protocols | `HANDOVER_PROTOCOL` | handover, rooms, meters, keys, photos, signatures | rooms, meters, signatures |
| Emails | `EMAIL_STAFF_INVITATION`, `EMAIL_PORTAL_INVITATION` | organization, link, code, expiry | link |
| Emails | `EMAIL_PORTAL_DOCUMENT`, `EMAIL_PORTAL_TICKET` and `EMAIL_PORTAL_SUBSIDY` | organization, link | link, unsubscribe note |
| Emails | `EMAIL_DOCUMENT` (accompanying text for statement, dunning, owner statement, meeting, written resolution and letter PDFs; one template with `kind`) | recipient, document title, date | – |

Email templates have a subject line (plain text with `[[${…}]]`) and an HTML body. A plain-text part is derived from the HTML body. Every email keeps an unchangeable footer: the reply address, and for portal emails the unsubscribe hint.

## Edge cases and error cases
- **Calculated content:** templates show data, they never calculate it. Sums, shares and balances come computed from the backend. Changing a template cannot change an amount, so the statement logic stays as it is and is covered by the existing hand-calculated tests.
- **Variable renamed or removed by an update:** the saved copy is checked at start-up and when listed. Broken copies are marked "needs fixing" and administrators get a task. Generating such a document fails with a clear message, without a silent fallback (Q8).
- **Bulk runs (dunning, statements):** the template is checked once before the run starts. A broken template stops the run before any letter is created.
- **Help:** the variable reference is generated from the declarations, so it cannot fall behind. A unit test checks that every template type is listed in the help chapter in both languages.

## Data
- `document_template` (tenant-scoped): `type`, `language` (DE or EN; EN from item 4, until then DE only), `subject` (emails), `body`, `shipped_hash` (SHA-256 of the shipped version the copy is based on), `broken` (boolean, set by the check), audit fields and version. Unique on (`tenant_id`, `type`, `language`).
- **Shipped templates:** `templates/shipped/<type>.<language>.html` on the classpath. They replace `templates/pdf/*.html`. Texts from `messages*.properties` move into the templates; only computed labels (charge components, types) stay in the message files.
- **Letter text templates** (`letter_template`) stay as they are.

## Implementation plan
- **Liquibase:** a changeset for `document_template` (RLS, audit trigger). A dev seed adds a changed dunning template for organization A (an extra sentence) so the status and reset can be tried.
- **Backend (`templates`):**
  - `TemplateType` enum with variables, required content and shipped file;
  - `DocumentTemplateService` (resolve own or shipped, check, save, reset, compare, broken check at start-up via `TenantContext.callWithTenant` per organization);
  - one data builder per type, extracted from the current letter classes (`DunningService`, `StatementLetters`, `OwnerStatementLetters`, `CommunityStatementLetters`, `MeetingLetters`, `HandoverPdf`, `InvitationService`, `PortalAccessService`, `PortalNotifications`). Each builder returns maps and lists of formatted values.
  - Rendering goes through the layout frame (requirement 055).
- **Regression:** before the move, a test records the extracted text of every document type from demo data (golden files). After the move the shipped templates must give the same text.
- **API:**
  - `GET /templates`;
  - `GET/PUT/DELETE /templates/{type}/{language}` (`DELETE` resets);
  - `GET /templates/{type}/{language}/shipped` (for the comparison);
  - plus the check, variables and preview endpoints of requirement 054.
- **Frontend:**
  - `pages/settings/templates-page` (list with status chips);
  - `template-edit-page` (editor, variable reference, preview, compare view with two read-only editors and the merge view of CodeMirror);
  - links from the dunning, statement and meeting pages ("Edit template", administrators only).
- **Tests:**
  - backend: required content per type, the broken check after a simulated variable rename, reset, compare, a bulk run stopping on a broken template, RLS isolation, and the golden text of every type;
  - Vitest: the status chips;
  - E2E: an administrator changes the dunning letter, a clerk generates a dunning letter with the new sentence, and the administrator resets it.

## Implementation notes
### Part A – PDF documents
- **Template language in practice:**
  - The ten shipped templates (`templates/pdf/*.html`) were changed to the restricted language: `${!list.isEmpty()}` became `${list}`, a ternary became two elements with `th:if` / `th:unless`, and a string concatenation became text with a `<span>`. Developer comments were removed.
  - `SafeTemplateEngine` treats empty lists as absent, so `th:if="${rows}"` means "has rows".
  - Paths may contain `_` (`text.table_amount`).
  - `th:src` also accepts texts (embedded photos of the handover protocol); the PDF renderer loads nothing but `data:image` URIs anyway.
- **Variables:**
  - `TemplateInference` reads the variables of a type from its shipped template: paths, lists from `th:each`, flags from conditions, and the element text as example. So the declarations cannot fall behind the shipped template.
  - Descriptions in German and English come from `templates/variables*.properties`, looked up from the most to the least specific path. A unit test checks that every variable is described.
- **Texts stay in the language files (deviation):** the shipped templates keep their texts as `text.*` variables from `messages*.properties` instead of fixed text, so one shipped file serves German and English (item 4). To change a wording, administrators replace `${text.…}` by their own text; the help explains this.
- **`DocumentTemplates`** (module `templates`) renders every PDF from the own copy for the document's language, or from the shipped template, in the frame of the letter layout. A stored copy that fails the check stops the document with `TEMPLATE_BROKEN` (409).
- **Strict mode for tests:** with `app.templates.strict` (set in Gradle for all tests), every generated document must carry every declared variable. It found two data builders that left fields out (minutes items without vote, key count as number); both are fixed.
- **Storage:** changeset `0071` creates `document_template` (type, language, body, shipped hash; RLS, audit log). The dev seed `0072` gives organization A a changed German dunning letter with office hours.
- **Required content (decision 157):** top-level variables per type that must appear in an expression; the shipped templates are tested to use them.
- **API:**
  - `GET /document-templates` returns the status per language: shipped, changed, newer shipped version, or needs fixing;
  - `GET/PUT/DELETE /document-templates/{type}/{language}`, plus `/shipped`, `/variables`, `/check` and `/preview` (page images with example data in the letter layout);
  - `PUT` checks the template language, the required content and a test render.
- **Frontend:**
  - Settings → Document templates lists the templates by group with status chips.
  - The template page has the editor with the check while typing, a preview and variable reference tab, a comparison with the shipped version (CodeMirror merge view, loaded lazily) and reset.
  - Read-only for everybody except administrators.
- **Fixed during the implementation:** own templates without `<head>`, `<body>` or a font could not become a PDF. The frame now completes the document and sets an embedded default font on `html`.
- **Deviations:**
  - The preview uses example data from the template, not a chosen record.
  - No task for administrators when a template breaks: the list shows "needs fixing", and creating the document fails with a message naming the template.
  - The links to the templates are in the organization settings, not on the dunning, statement and meeting pages.

### Part B – emails
- **Email types:** `EMAIL_DOCUMENT` (the accompanying text of document emails, used by `EmailDispatch.toLease` and `toContact`), `EMAIL_STAFF_INVITATION`, `EMAIL_PORTAL_INVITATION` and `EMAIL_PORTAL_NOTIFICATION`. The three planned portal notification types are one template; its texts come by kind: new document, damage report, subsidy binding.
- **Templates:** shipped in `templates/email/`. The subject is the text of `<title>`; the body becomes plain text with `EmailText` (paragraphs separated by blank lines). The emails stay plain text, as before; the HTML part is made from the text when sending.
- **Wording:** the shipped texts are unchanged and now come from `email.*` in `messages*.properties`. `EmailTemplates` assembles the data and always appends the unsubscribe hint of portal notifications.
- **Deviation:** emails of written letters use the letter's own text and have no email template.
- **Preview:** for emails it returns subject and text instead of page images.

## Acceptance criteria
- [x] Every document and email listed above appears under Settings → Templates with a preview.
- [x] Given an administrator adds a sentence to the dunning letter, when a dunning letter is generated, then it contains the sentence; after "Reset" it does not.
- [x] Given a utility statement template without the cost table, when saved, then the save is refused with "Required: costs" ("rows").
- [x] Given the shipped template is updated, then organizations with their own copy see "newer shipped version available" and can compare.
- [x] The help chapter lists every template type with purpose in both languages; the variables are listed beside the editor.

## User documentation
- Chapter `templates`:
  - "Document templates" `{#documents}`;
  - "Email templates" `{#emails}`;
  - "List of templates" `{#list}`, generated variable reference per type;
  - "Required content" `{#required}`, with the legal background, "not legal advice";
- chapters `dunning`, `utility-statements`, `weg-meetings` and `handover-protocols`: a sentence and a link;
- screenshots of the list, the editor and the comparison;
- a "What's new" entry.

## Not included
- Templates for exports (CSV, Excel, DATEV).
- Several templates of one type (e.g. two dunning layouts).
- Templates per property.

## Open questions
None – answered as decisions 152–165 (see `phase-9.md`).
