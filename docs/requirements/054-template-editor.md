# Feature: Template language and template editor

- **Phase:** 9 – Templates and languages, item 1 (roadmap item 2)
- **Status:** Done (2026-11-27)

## Goal
Administrators want to adapt the documents the application generates. They need an editor that:
- highlights the template syntax;
- offers the available variables;
- shows errors at the line;
- previews the result as today.

The template language must stay safe: no server-side template injection, and no free expressions (ADR-015). This item creates the language, its check and the editor. Items 2 and 3 use them.

## Users and roles
- **ADMIN:** edits HTML templates and the layout (`TEMPLATE_DESIGN`, Q1).
- **ADMIN, MANAGER:** edit letter text templates, as before (`TEMPLATE_WRITE`).
- **Everyone with `LETTER_WRITE`:** sees templates read-only, including the preview.

## Flow (main scenario)
1. An administrator opens **Settings → Templates** (letter text templates stay under **Letters → Templates**) and selects a template.
2. The editor shows the source with highlighting:
   - HTML, CSS and Thymeleaf attributes for document templates;
   - `{{…}}` and `**…**` for letter texts.
3. Typing `${` (or `{{`) offers the variables of the template with description and example; `row.` inside a `th:each` offers the fields of the row.
4. While typing (debounced) and on save, the server checks the template. Errors and warnings appear as markers at the line and in a list below the editor.
5. **Preview** renders the PDF (or email) with example data or with a chosen record, side by side on wide screens and in a tab on narrow ones.
6. **Save** stores the template (optimistic locking). **Discard** reverts to the stored version.

## Rules of the template language (ADR-027)
- **Allowed attributes:**
  - `th:text`, `th:if`, `th:unless` and `th:each="x : ${path}"`;
  - `th:src="${images.name}"` and `th:class`, the latter only with a variable;
  - inline `[[${path}]]` in text.
- **Expressions:** only `${a.b.c}` paths whose root is a variable of the template or a loop variable, and in conditions `not ${…}`. No literals, operators, method calls, `T(…)`, `@{…}`, `#…`, `*{…}`, `~{…}`, `__…__` or `[(…)]`.
- **Forbidden:**
  - every other `th:*` attribute;
  - `<script>`, `<link>`, `<iframe>`, `<object>`, `<embed>`, `<form>`, `<base>` and `on*` attributes;
  - `url(…)` in CSS except references to library images, and `@import`;
  - more than 200 kB per template.
- **Data:** the renderer receives only strings, booleans, lists and maps prepared by the backend. Amounts and dates are already formatted in the document language.
- **Check order:** markup parsed (AttoParser, already used by Thymeleaf) → attributes and elements → expressions against the whitelist → test render with example data. Any failure means the template is not saved.

## Edge cases and error cases
- Unclosed or misnested tags: the error names the line. OpenHTMLtoPDF needs well-formed XHTML, so the check renders once.
- A variable is used outside its loop: the error names the variable.
- Two administrators edit the same template: the second save gets `409` (version) with the usual dialog.
- Very large preview (statement with 200 rows): the preview has a 10-second limit and then shows an error.
- On a phone the editor is read-only and has a hint (Q9).

## Data
No new table in this item. Variable declarations live in code, one `TemplateVariables` definition per template type with name, type (`text`, `flag`, `list`, `map`, `image`), descriptions DE and EN, and example.

## Implementation plan
- **Backend (`shared/template`):**
  - `TemplateChecker`: pure, returns errors and warnings with line and column, and is unit-tested with a catalogue of attack strings (OGNL/SpEL injection, `T(java.lang.Runtime)`, `__${…}__`, `[(…)]`, `th:utext`, `th:insert`, `<script>`, CSS `url(http…)`);
  - `TemplateVariables` with the declarations;
  - `TemplateRenderer` on the existing `PdfRenderer`: string templates through a `StringTemplateResolver` that only accepts checked templates; the context is only maps and lists.
  - Letter text templates keep their renderer (ADR-015). The placeholder list gets descriptions and examples for the editor.
- **API:**
  - `POST /templates/check` (`{type, source}` → findings);
  - `GET /templates/types/{type}/variables`;
  - `POST /templates/preview` (`{type, source, language, recordId?}` → PDF or email preview).

  All operations have an explicit `operationId` and `@Tag`.
- **Frontend:**
  - `core/template-editor/template-editor.ts`: a standalone component on CodeMirror 6 (`@codemirror/view`, `state`, `lang-html`, `lang-css`, `autocomplete`, `lint`, all MIT), loaded lazily;
  - a Thymeleaf highlight extension and a `{{…}}` mode;
  - completion from the variables API, lint from the check API (debounced 500 ms);
  - theme tokens for light and dark mode;
  - the letter template dialog uses the editor instead of the text area; the letter dialog for a single letter keeps its text area with the same `{{…}}` completion.
- **License check:** the CodeMirror packages are added to the notices (requirement 050).
- **Tests:**
  - backend: the attack catalogue is refused, the allowed constructs pass, findings carry correct line numbers, and the preview has a time limit;
  - Vitest: completion and lint mapping;
  - E2E: an administrator edits a letter template with completion and sees an error marker for an unknown placeholder.

## Implementation notes
- **Backend, `shared/template`:**
  - `TemplateChecker`: pure. It parses with AttoParser (part of Thymeleaf) and does its own element balance check. Findings carry a line, a column, a code and parameters; the frontend translates them as `templates.findings.<code>`.
  - `TemplateVariable`: a declaration with kind, descriptions in German and English, and an example.
  - `CheckedTemplate`: can only be created by the checker.
  - `SafeTemplateEngine`: a Thymeleaf `StringTemplateResolver`. The data may only contain strings, booleans, lists and maps; anything else is a programming error.
  - `ExampleData`.
  - `TemplateValidator`: the check plus a test render to PDF (`PdfRenderer.pdf(html)`), with an optional wrapper for fragments such as a footer.
- **Checker rules beyond the plan:**
  - `data-th-*` attributes and `<th:…>` elements are checked like `th:*`;
  - prototype-only comment blocks (`<!--/*/ … /*/-->`) are refused, because Thymeleaf would process their content as markup;
  - static `src` and other resource attributes may only hold `data:image/…`; `href` only `#`, `http(s)`, `mailto` and `tel`;
  - `@font-face` and `expression(…)` in CSS are refused as well.
- **Letter texts:**
  - `TemplateRenderer.findings` reports unknown placeholders (errors), braces that are no placeholder and unpaired `**` (warnings), each with line and column;
  - `POST /letter-templates/check` (`checkLetterTemplate`, `LETTER_WRITE`) returns them for subject and body.
- **Frontend, `core/template-editor`:**
  - `template-model.ts`: pure; completion paths including the loop variables of `th:each`, the completion context, and finding positions;
  - `codemirror-editor.ts`: the lazy chunk, about 155 kB transferred; the initial bundle is unchanged;
  - `TemplateEditor`: a form control, read-only on phones;
  - `template-findings.ts`: the messages.
  - The colours come from the Material tokens (light and dark mode).
  - After a completion, the cursor is placed behind the closing braces.
- **Template dialog:** uses the editor with completion and the server check while typing (debounced 500 ms), shown as markers and as a list below the editor. The placeholder chips insert at the cursor (at the end before the editor was used).
- **Moved to later items:**
  - the generic `POST /templates/check`, `GET /templates/types/{type}/variables` and `POST /templates/preview` come with the first HTML template types (055, 056), together with the help section "Template language";
  - until then the HTML mode of the editor and `TemplateValidator` are covered by unit tests only;
  - the preview of letter templates stays as it is (preview of a letter).
- **Deviation:** the dialog for a single letter keeps its plain text area without completion; unknown placeholders show in its preview as before.
- **Tests:**
  - 63 checker cases, including the attack catalogue;
  - rendering, escaping and data safety;
  - letter text findings;
  - the check endpoint, including the permission;
  - Vitest for the model and the editor component;
  - E2E: completion and the error marker in the template dialog.

## Acceptance criteria
- [ ] Given an administrator types `${` in a document template, then the variables of that template are offered with description. *(Completion works in the HTML mode; the first HTML templates come with 055.)*
- [x] Given a template contains `${x.getClass()}`, `T(…)`, `th:utext`, `__…__` or `<script>`, when checked, then it is refused with the line of the error.
- [ ] Given a valid change, when the preview is opened, then the PDF shows the change with example data or with a chosen record. *(With 055 and 056.)*
- [x] Letter text templates have highlighting and completion; existing templates keep working unchanged.

## User documentation
- Chapter `templates`: "Template editor" `{#editor}` and "Template language" `{#language}`, with allowed constructs, examples and the error list;
- chapter `letters`: one sentence and a link;
- screenshots of the editor with completion and with an error;
- a "What's new" entry.

## Not included
- WYSIWYG editing.
- Conditions with comparisons (data offers ready-made flags instead).
- Own variables or calculations in templates.

## Open questions
None – answered as decisions 152–165 (see `phase-9.md`).
