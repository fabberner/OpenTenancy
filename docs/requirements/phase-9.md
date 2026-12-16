# Phase 9 – Templates and languages (phase run)

- **Status:** Done (2026-11-27); all recommendations confirmed, recorded as decisions 152–165 in `domain-model.md`, ADR-027 and ADR-028 in `decisions.md`; pull requests #111, #112 and #114–#117 (implementation notes and deviations in requirements 054–057)
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase")
- **Scope:** the four items of Phase 9 in the roadmap. Requirements 054–057 hold one implementation plan each. The domain questions below are recorded as decisions 152 ff. in `domain-model.md` once answered.

## Items and order
The order differs from the roadmap on purpose: the template language and the editor come first because the layout (item 2) and the document templates (item 3) are edited with them.

| # | Requirement | Roadmap item | Depends on | New ADRs |
|---|---|---|---|---|
| 1 | `054-template-editor.md` – restricted Thymeleaf template language (checked on save), code editor with highlighting, placeholder completion, error markers and preview; also used for the existing letter templates | 2 | – | ADR-027 |
| 2 | `055-letter-layout.md` – letterhead, logo, image library, footer and CSS of all letters, edited by administrators | 1 | 1 | – |
| 3 | `056-document-templates.md` – all generated documents and emails as visible, adaptable templates with shipped defaults, reset and a "newer shipped version" notice; listed in the help | 3 | 1, 2 | – |
| 4 | `057-correspondence-language.md` – organization language, correspondence language per contact, templates in German and English, preview in both languages, sending in one | 4 | 3 | ADR-028 |

Each item has its own branch and pull request. Item 3 may be split into two pull requests (PDF documents first, then emails) if it gets too large to review.

**CI while GitHub Actions is unavailable:** each item is verified locally, as in Phase 8: backend build, frontend lint, format, unit tests and build, and the affected E2E tests on a fresh database. Then it is merged with administrator rights. The first full CI run follows at the beginning of December 2026.

## Cross-cutting design
- **One template language (ADR-027, replaces the template part of ADR-015):**
  - Document templates and the layout are HTML with a small, checked subset of Thymeleaf:
    - `th:text`, `th:if`, `th:unless` and `th:each`;
    - `th:src` for images of the image library;
    - inline `[[${…}]]`.
  - Every expression is a plain path from the whitelist of the template, e.g. `${lease.reference}`, `${row.amount}` or `not ${fee}`. Method calls, operators, `T(…)`, `@{…}`, `#…` utilities, preprocessing `__…__`, `th:utext`, `[(…)]`, fragments (`th:insert`, `th:replace`), `th:attr`, `th:with` and all other `th:*` attributes are rejected when a template is saved.
  - Forbidden elements: `<script>`, `<link>`, `<iframe>`, `<object>`, `<embed>`, `<form>` and event attributes.
  - CSS must not use `url(…)` other than library images and must not use `@import`.
  - Values are formatted strings, lists and maps prepared by the backend in the language of the document, never Java objects. So even an expression that slipped through could call nothing. The renderer keeps loading no external resources (ADR-005).
- **Letter texts stay simple (Q2):** the texts of letter templates and of single letters keep the plain format of ADR-015 (`{{placeholder}}`, paragraphs, `**bold**`), so clerks can write a letter without HTML. They get the same editor with highlighting and completion. The letter frame around them becomes a document template.
- **Data per template:** each template type declares its variables in one place: name, type, description in German and English, and an example value. The declaration feeds:
  - the save check (unknown paths are errors);
  - the editor completion;
  - the preview with example data;
  - the generated variable reference in the help.
- **Storage:**
  - `document_template` (tenant-scoped): `type`, `language`, `subject` (emails only), `body` and `shipped_hash`. `shipped_hash` is the hash of the shipped version the copy was based on.
  - `letter_layout` (one per organization).
  - `template_image` (image library, files in the document storage).
  - A template without its own row uses the shipped file from the classpath. "Reset" deletes the row. Changes are recorded in the audit log (old and new text).
- **Permissions (ADR-016):** new `TEMPLATE_DESIGN` (ADMIN) for the layout, the image library and the document templates. Letter text templates stay with ADMIN and MANAGER (`TEMPLATE_WRITE`, decision 52). Reading the templates and their preview is allowed with `LETTER_WRITE`.
- **Languages (ADR-028):**
  - The organization gets `language` (DE or EN, default DE); the contact gets `correspondenceLanguage` (null means the organization language).
  - Every template exists per language. The shipped templates come in German and English.
  - Formatting of dates, amounts and salutations follows the document language. The UI language stays a setting of the browser (ADR-011) and is independent of it.
- **Existing behaviour:** the shipped German templates reproduce today's documents. A regression test compares the text of each generated PDF before and after the change, using demo data; layout differences only come from the new letterhead. Statement and dunning calculations do not change.
- **Personal data:** example data for previews is fictitious. Previews with a real record need the read permission of that record. Template texts must not contain personal data; the help points this out.
- **Help:** a new chapter `templates` (both languages) with these sections:
  - layout;
  - template editor;
  - list of all templates with purpose and variables;
  - languages.

  The chapters `letters` and `organization-settings` link to it. Every item updates the help, its screenshots and "What's new" in the same pull request.
- **Demo data:**
  - organization A gets a layout with a demo logo, a footer with company details and bank account, and one changed document template (dunning letter with an extra sentence), so that "changed" and "reset" can be tried;
  - one demo tenant and one demo owner get English as correspondence language;
  - organization B keeps the defaults.

## Reference example: one dunning letter in two languages
Fictitious lease of a tenant "Ms Clarke", first reminder, two open items (base rent 750.00 EUR, utility prepayment 180.00 EUR), dunning fee 0.00 EUR, deadline 15.01.2027. The tenant's correspondence language is English and the organization language is German.

| Case | Expected |
|---|---|
| A – default | The preview shows the English letter: "Dear Ms Clarke," / "Payment reminder" / "€930.00" / "15 January 2027". It is created and archived in English. |
| B – switch in the preview | The user switches the preview to German: "Sehr geehrte Frau Clarke," / "Zahlungserinnerung" / "930,00 €" / "15.01.2027". It is sent in German, and only the German letter is archived. |
| C – own template | The organization changed the German dunning template only, so the English letter uses the shipped English template. The dunning page notes "German template changed, English template is the shipped one". |
| D – faulty template | An administrator saves `th:text="${lease.reference.toString()}"`: the save is refused with "Line 12: only variables of the list are allowed (method calls are not)". |
| E – several tenants | The two tenants of one lease have different languages: the letter uses the language of the first party. The preview says "The tenants have different correspondence languages" and offers the switch. |

## Domain questions
Please answer or confirm the recommendations. They are recorded as decisions 152 ff. in `domain-model.md`.

### Templates and layout
- **Q1 – Who edits what:**
  - letterhead, footer, CSS, image library and document templates: ADMIN only (new permission `TEMPLATE_DESIGN`);
  - letter text templates: ADMIN and MANAGER, as before;
  - viewing templates and the preview: everyone who may write letters.

  *Recommendation: as proposed.*
- **Q2 – Letter texts:** templates for single and serial letters (tenant letter, appointment notice, contractor order, rent increase …) keep the simple text format (`{{placeholder}}`, `**bold**`) and are still edited per letter before sending. Only the frame around them (letterhead, address block, date, subject) and the special documents become HTML templates.
  *Recommendation: as proposed – clerks keep writing letters without HTML.*
- **Q3 – Layout:**
  - one layout per organization, also for WEG letters (the management writes on behalf of the community);
  - first page: letterhead with logo, sender line and address field at the DIN 5008 position (window envelope);
  - following pages: a small header;
  - every page: footer (address, phone, email, website, bank account, managing directors, register court and number, VAT ID) and "Page x of y";
  - fold and punch marks can be switched on.

  Administrators can edit the generated HTML and CSS directly or use a form for the common fields.
  *Recommendation: as proposed.*
- **Q4 – Images:**
  - a library per organization with a logo and up to 20 further images (signature, seal, partner logos …): PNG or JPEG, at most 1 MB each and 5 MB in total;
  - referenced in templates by name;
  - external image URLs are not possible;
  - deleting an image that a template uses is refused with the list of templates.

  *Recommendation: as proposed.*
- **Q5 – Which documents become templates:**
  - PDF: the letter frame, dunning letter, utility statement, owner statement with property report, WEG annual statement (unit and community), meeting invitation, minutes, resolution register and handover protocol;
  - emails: staff invitation, portal invitation, the three portal notifications (new document, ticket status, subsidy binding), and the accompanying texts of statement, dunning, owner statement, meeting invitation, written resolution and letter emails.

  Not included: CSV and Excel exports and the DATEV export.
  *Recommendation: as proposed.*
- **Q6 – Required content:**
  - some documents need legally required content: the utility statement needs total costs, allocation keys, the share calculation and the deduction of prepayments (BGH); the dunning letter needs the open items and the deadline; the meeting invitation needs the agenda;
  - templates of these types must use the variables that carry this content, otherwise saving is refused with the list of missing items;
  - wording, order, styling and additional text are free.

  *Recommendation: refuse saving – a statement without these parts would be formally invalid.*
- **Q7 – New shipped versions:**
  - an organization's own copy stays in use when an update changes the shipped template;
  - the template list shows "A newer shipped version exists", with a side-by-side comparison and "Reset to shipped version";
  - there is no automatic merge.

  *Recommendation: as proposed.*
- **Q8 – History and faults:**
  - template changes appear in the audit log with old and new text; there are no named versions;
  - generated documents stay unchanged as archived PDFs;
  - if a saved template still fails when a document is generated (e.g. after an update renamed a variable), the document is not created, the user sees which template fails, and administrators get the task "Fix template …";
  - there is no silent fallback to the shipped template.

  *Recommendation: as proposed.*

### Editor
- **Q9 – Editor:**
  - CodeMirror 6 (MIT), loaded only when a template is opened;
  - highlighting for HTML, CSS, Thymeleaf attributes and `{{…}}`;
  - completion of the variables with description and example, and the server's check results as markers at the line;
  - preview with example data or with a chosen record (lease, statement, meeting …);
  - on phones, templates are shown read-only.

  *Recommendation: as proposed.*

### Languages
- **Q10 – Languages and defaults:**
  - German and English for now;
  - the organization language is a setting (default German) and is used for the staff invitation and all contacts without their own setting;
  - the contact gets "Correspondence language" in the form, in import and export, and in the portal profile (tenants and owners can change it themselves);
  - existing contacts get no value, so they use the organization language.

  *Recommendation: as proposed.*
- **Q11 – Several recipients:**
  - a letter to a lease with several tenants, or to a WEG unit with several owners, uses the language of the first party;
  - if the parties differ, the preview says so and offers the switch;
  - serial letters and bulk runs decide per letter, by the same rule.

  *Recommendation: as proposed.*
- **Q12 – "Generated in both languages, sent in one":** the preview of every letter, statement and email can switch between German and English. What is created, archived and sent is the chosen language only (default: correspondence language). For English letters, the option "Attach German version" adds the German PDF as a second attachment and archives it too; it is off by default.
  *Recommendation: as proposed. German law has no language requirement for these declarations, but in a dispute a German text helps; the help explains this ("not legal advice").*
- **Q13 – English style:**
  - British English;
  - dates in letters as "15 January 2027", in tables as "15/01/2027";
  - amounts as "€1,234.56";
  - salutation "Dear Ms Clarke," / "Dear Mr Dr Clarke," becomes "Dear Dr Clarke," / "Dear Kim Example," (diverse or none) / "Dear Sir or Madam,";
  - key German legal terms are given in brackets once, e.g. "utility statement (Betriebskostenabrechnung)".

  *Recommendation: as proposed.*
- **Q14 – English texts:** I write the English versions of all shipped templates. They are not legally reviewed. A native-speaker review before the first real use is recommended and noted in the help.
  *Recommendation: as proposed.*

## Not included
- More languages (French, Turkish, …): the design allows them, but they are added later on request.
- A WYSIWYG editor.
- Conditional paragraphs in letter texts.
- Templates per property.
- Electronic signature.
- Translating free texts that users type (letter bodies, ticket descriptions).
