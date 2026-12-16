# Feature: Letter layout

- **Phase:** 9 – Templates and languages, item 2 (roadmap item 1)
- **Status:** Done (2026-11-27)

## Goal
All letters and PDF documents of an organization should look like its own stationery: letterhead with logo, sender line, address field for window envelopes, a footer with the legally required company details, and its own colours and fonts sizes. Administrators set this up once; every generated document uses it.

## Users and roles
- **ADMIN:** edits the layout and the image library (`TEMPLATE_DESIGN`).
- **Everyone else:** sees the result in every preview.

## Flow (main scenario)
1. An administrator opens **Settings → Letter layout**.
2. **Form** (default view):
   - **Logo:** upload and position (left or right).
   - **Sender line:** prefilled from the sender settings.
   - **Footer:** up to four columns of free lines, prefilled with name, address, phone, email, website, bank account, managing directors, register court and number, and VAT ID.
   - **Accent colour.**
   - **Fold and punch marks:** on or off.
   - **Page numbers:** on or off.
3. **Advanced:** the generated HTML of the letterhead (first page), the header of the following pages, the footer and the CSS can be edited in the template editor (requirement 054). Once the advanced view is changed, the form fields that it overrides are shown as "edited in HTML", with **Back to the form**.
4. **Image library:** upload, rename and delete images (PNG or JPEG, ≤ 1 MB, 20 images, 5 MB in total). Each image has a name used in templates (`${images.signature}`).
5. **Preview:** a sample letter of two pages, and optionally a dunning letter or a statement of a real record.
6. **Save:** from then on every new PDF uses the layout. Archived PDFs stay as they are.

## Layout rules
- A4, DIN 5008 form B: address field 45 mm from the top and 20 mm from the left, 85 × 45 mm, with the sender line above it; information block on the right; fold marks at 105 and 210 mm and a punch mark at 148.5 mm.
- The letterhead is on the first page only. Following pages have the small header (organization name and page). The footer is on every page, using CSS paged media running elements, which OpenHTMLtoPDF supports.
- Document templates (requirement 056) contain only the content. The address block, date, information block and subject come from the frame so every document has the same structure. Documents without an address (minutes, resolution register, handover protocol) use the letterhead without the address field.
- Fonts: Liberation Sans as now. More fonts are not included, because of embedding and licenses.

## Edge cases and error cases
- **Logo too large, or not PNG or JPEG:** refused with the reason. SVG is not supported because OpenHTMLtoPDF has no SVG support without an additional library.
- **CMYK and transparency:** images are converted to sRGB for PDF/A, as for pictures (requirement 049).
- **Footer too high:** if it takes more than 40 mm, saving shows a warning (content area too small).
- **Deleting an image that a template uses:** refused with the list of templates (Q4).
- **No layout set up:** the shipped neutral layout is used. This is today's look, with the organization name as letterhead.

## Data
- `letter_layout` (tenant-scoped, at most one row): `logo_image_id`, `logo_position`, `sender_line`, `footer_columns` (JSON array of string lists), `accent_color`, `fold_marks`, `page_numbers`, `letterhead_html`, `follow_header_html`, `footer_html` and `css`. The HTML and CSS fields are null while the form is used. The row has audit fields and a version.
- `template_image` (tenant-scoped): `name` (unique per organization, `[a-z0-9-]+`), `document_id` (file in the document storage, category `TEMPLATE_IMAGE`, not shown in the document lists), `width`, `height`, `size` and audit fields.

## Implementation plan
- **Liquibase:** changesets for the two tables (RLS, audit trigger) and the new document category in `document_category_check`. A dev seed creates the demo logo (generated PNG) and footer for organization A.
- **Backend (`communication` → new package `templates`):**
  - `LetterLayoutService` builds the frame HTML from the form or uses the edited HTML, and checks it with `TemplateChecker`;
  - `PdfRenderer` gets a `render(frame, content, data)` that puts the content into the frame;
  - all current callers (dunning, statements, meeting, handover, letters) move to the frame. With the shipped layout their output keeps today's text (regression test compares the extracted PDF text).
- **API:**
  - `GET/PUT /letter-layout`;
  - `POST /letter-layout/preview`;
  - `GET/POST /template-images`, `PUT/DELETE /template-images/{id}` and `GET /template-images/{id}/content`.

  All need `TEMPLATE_DESIGN`, except `GET`, which also works with `LETTER_WRITE`.
- **Frontend:** `pages/settings/letter-layout-page` with the form, the advanced tabs (template editor), the image library and the preview. A link from the organization settings.
- **Tests:**
  - backend: frame positions (address field in the PDF at the DIN position, using the PDF text coordinates), footer on every page, first-page letterhead only, image limits, refusal to delete a used image, RLS isolation;
  - Vitest: the form-to-HTML mapping;
  - E2E: upload a logo, change the footer, and see the preview with both.

## Implementation notes
- **Liquibase:**
  - `0069`: `template_image` (content as `bytea` in the database instead of the document storage, see deviations) and `letter_layout`, with RLS, audit fields and the audit log (the image content is excluded).
  - `0070` (dev): organization A gets a fictitious logo, a sender line, four footer columns, an accent colour and fold marks.
- **Module `templates`:**
  - `LetterFrames` (public) builds the frame of every PDF: `letter(recipient, info, locale)` and `document(info, locale)`.
  - `LetterLayoutService` / `LetterLayoutController` cover get, save, reset, check, preview (page images rendered with PDFBox, 80 dpi) and variables.
  - `TemplateImageController` handles the image library; `ProcessedImage` writes images again without metadata (PNG keeps transparency, JPEG becomes RGB).
  - New permission `TEMPLATE_DESIGN` (ADMIN).
- **Frame:**
  - The shipped parts are `templates/layout/letterhead.html`, `follow-header.html`, `footer.html` and `frame.css` (restricted template language, checked on every use).
  - `PdfRenderer.render(…, PageFrame)` adds the CSS to the head, adds the frame HTML at the start of the body, and wraps the document's content in `.pm-frame-content`.
- **Page model:** OpenHTMLtoPDF clips everything outside the page content box. The page therefore has a 4 mm left margin (for the fold marks), the content is indented to 25 mm, and the first page starts at 8 mm (for the letterhead). The positions of the first-page block are checked in `LetterFramesTest` from the PDF text positions: address at 25/62.7 mm, information block at 125 mm, text from about 98 mm, footer on every page, header from page 2.
- **The ten documents** now use the frame, and their own sender, address and date blocks were removed:
  - letters: letter, dunning letter, utility statement and owner statement (recipient and information block);
  - documents: community and unit statement, meeting invitation (with date), minutes, resolution register and handover protocol.
  - The existing PDF text tests of dunning, statements, owner statements and handover protocols pass unchanged.
- **Frontend:**
  - `settings/letter-layout` has three tabs: form, advanced (template editors with HTML and CSS mode, check while typing, "Edit as HTML" / "Back to the form") and image library. The preview shows the page images.
  - There is a link in the organization settings.
  - Administrators edit, everybody else sees the page read-only.
- **Fixed during the implementation:** the form stayed locked for administrators when the layout loaded before their permissions; enabling and the preview now wait for both.
- **Deviations:**
  - Images are stored in the database, not in the document storage. The library is small (5 MB at most), images must not appear in the document lists, and they are needed for every PDF.
  - The footer height is not checked (no warning above 40 mm); a too high footer shows in the preview.
  - The neutral shipped layout shows the organization's name as letterhead, page numbers, and a "Date" row in the information block. So documents do not look exactly as before, but they contain the same text.

## Acceptance criteria
- [x] Given a logo and footer are saved, when any letter, dunning letter or statement is generated, then page 1 shows the letterhead and every page the footer and page number.
- [x] Given a letter is printed and folded, then the address appears in the window of a DIN-lang envelope (address field at the DIN 5008 position).
- [x] Given an administrator edits the CSS in the advanced view, when saved, then the preview and new documents use it; `@import` and external `url(…)` are refused.
- [x] Given no layout is set up, then documents look as before (same content; neutral letterhead with the organization's name and page numbers).

## User documentation
- Chapter `templates`: "Letter layout" `{#layout}` and "Image library" `{#images}`;
- chapter `organization-settings`: a link;
- screenshots of the form, the advanced view and the preview;
- a "What's new" entry.

## Not included
- Several layouts (per property or per department).
- Own fonts.
- Background PDF stationery (uploading a PDF letterhead).
- Electronic signature.

## Open questions
None – answered as decisions 152–165 (see `phase-9.md`).
