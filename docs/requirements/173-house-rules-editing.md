# Feature: Editable house rules

- **Phase:** single feature after phase 31 (asked for by the user on 2026-12-06)
- **Status:** Done (2026-12-06), approved 2026-12-06 (decisions 463–466)
- **Extends:** requirement 079 (house rules per property)

## Goal
The house rules wizard of requirement 079 turned the details of a property straight into a PDF; the text itself could not be changed. Now the wizard writes a proposal that the user edits, and an existing version can be revised and saved as a new version.

## Users and roles
As requirement 079: creating and revising with `MASTER_DATA_WRITE` and `LETTER_WRITE` (ADMIN, MANAGER, CLERK). Reading a version's text for the editor needs the same permissions.

## Flow
1. **Step 1 – details:** the form of requirement 079 (quiet hours, cleaning, waste …), prefilled with the newest version or the defaults. **Next: edit text** asks the backend for the sample text.
2. **Step 2 – edit the text:** the text by section, each with **Heading** and **Text**:
   - change, add, delete and move sections (up to 40);
   - a blank line starts a paragraph, a line starting with "- ", "* " or "• " is a list item;
   - the notes "Sample – not legal advice" and, outside Germany, "no legally checked text" are shown above the sections (decision 463);
   - **Valid from** (default today, not before the current version), **Preview (PDF)**, **Save**.
3. **Back to the details** after the text was changed asks first, because **Next** writes the text again from the details (decision 464).
4. **Revise:** every version in the list has **Revise as new version** (pencil). It opens step 2 with the version's text (and its details for step 1); saving stores a new version as in requirement 079: the new one is current and shared in the portal, the previous one stays as earlier version (decision 465).

## Rules
- The PDF carries no "Sample" note any more: once edited, the house rules are the landlord's own text (decision 463). The help keeps the legal background.
- Versions saved before this requirement have no stored text; revising them generates the text from their stored details in the version's language.
- Uploaded house rules PDFs are no versions of the wizard and cannot be revised; they stay usable as attachment (requirement 079).
- Formatting is plain text with paragraphs and lists (decision 466); no bold, links or tables.

## Decisions
| # | Decision |
|---|---|
| 463 | "Sample – not legal advice" and the framework note outside Germany are shown in the editor only, not in the PDF. |
| 464 | Going back to the details after editing the text asks first; "Next" replaces the text with a new sample. |
| 465 | Every version created in OpenTenancy can be revised; the result is always a new version. Uploaded PDFs cannot be revised. |
| 466 | Paragraphs by blank lines and list items by "- " at the start of a line; nothing else. |

## Data and API
- Changeset `0133-house-rules-content.xml`: `house_rules.content` (jsonb, nullable) with the sections `[{title, text}]`.
- `POST /properties/{id}/house-rules/proposal` – the sample text of the details, by section, with the notes.
- `GET /properties/{id}/house-rules/{versionId}` – details, text and notes of a version to revise.
- `POST …/house-rules/preview` and `POST …/house-rules` take `sections`; without them the sample text of the details is used (compatible with requirement 079).
- Template `house-rules.html`: sections with `blocks` (paragraph `text` or list `items`); `paragraphs` stays for templates customized before (list items with "•"). `sample` and `framework` are no template variables any more.

## Tests
- `HouseRulesTextTest`: paragraphs, lists, line endings, dashes inside sentences, data for old templates.
- `HouseRulesDataTest`: sample sentences from the form; no sample note in the template data.
- `HouseRulesIntegrationTest`: proposal by section with the note; the edited text in the PDF (paragraph lines joined, list items without the dash, nothing of the sample); revising as a new version; versions without stored text; permissions; empty headings refused.
- Vitest `house-rules.spec.ts`: proposal, editing, adding, moving, deleting, required headings, the question before going back, revising.
- E2E `house-rules.spec.ts`: a manager edits the sample, the tenant sees the PDF in the portal, the version is revised as a new one.

## Acceptance criteria
- [x] The wizard shows the sample text by section after the details; headings and text can be edited, sections added, moved and deleted.
- [x] The PDF shows the edited text with paragraphs and lists and no "Sample" note.
- [x] Every version can be revised and is saved as a new current version; the previous one stays as earlier version.
- [x] Going back to the details after editing asks first.
- [x] Help (de/en) with screenshots of both steps and the PDF, What's new, website feature text.
