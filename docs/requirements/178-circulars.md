# Feature: Circulars and stairwell notices

- **Phase:** 33 – Appointments and circulars, item 2
- **Status:** Done (2026-12-07), approved 2026-12-06 (decisions 488–493)
- **Related:** requirement 019 (serial letters to the tenants of a property)

## Goal
"The water is shut off on 12 January from 8 to 12" has to reach every tenant of a building: today this means a notice in the stairwell, emails and some letters. Afterwards one circular goes out in one step through the portal, by email, as letter for everybody without email or portal, and as a printable stairwell notice; the portal shows it during its display period and staff see who read it there.

## Users and roles
- Write and send circulars: `LETTER_WRITE` (ADMIN, MANAGER, CLERK).
- Read sent circulars: all staff roles. Recipients: tenants (and owners when chosen) in the portal.

## Flow (main scenario)
1. **Where:** "Correspondence → Circulars" ("New circular"), the property page (menu "Circular to tenants"), an appointment or an inspection ("Inform tenants", decision 493: template "Meter reading date" or "General" prefilled with date, time and place).
2. **Template (decision 492):** choose a template (water shut-off, heating failure/maintenance, meter reading date, construction work, chimney sweep, stairwell cleaning, general), templates are document templates of the new type `CIRCULAR` (requirement 056: editable, de/en). Placeholders: `circular.date`, `circular.from`, `circular.to`, `circular.place`, `property.*`, `organization.*`; no tenant placeholders, because the same text goes to everybody and to the notice.
3. **Recipients (decision 488):** property, optionally buildings or units; reference date (default today) → the current tenants (all tenants of activated leases running on the date); option "also owners" (owners of the units, WEG owners). The preview lists the households and the channel each gets.
4. **Channels (decision 489):** checkboxes
   - **Portal:** a notice in the portal with a notification (kind `PORTAL_CIRCULAR`, follows the portal user's notification settings);
   - **Email:** one email per household with an address (outbox);
   - **Letter:** one PDF with a letter per household that has neither email nor portal access (requirement 019 layout, address window);
   - **Stairwell notice:** one PDF per building, A4, large print, title and text, organization and contact, no names.
5. **Text:** subject and text edited in the dialog after choosing the template (paragraphs, lists as in requirement 173); language per recipient from the correspondence language (the template is rendered per language; the stairwell notice in the organization language, optionally both languages).
6. **Display period (decision 490):** from/to (default today until the date of the event + 1 day, or 14 days); the portal start page shows current circulars at the top, older ones under "Notices".
7. **Sent circular:** the list shows date, subject, property, channels, recipients count, read count; the detail shows per household channel and status: portal "read on …" / "not read", email "sent"/"failed", letter "in PDF" (decision 491: no tracking pixel). The PDFs can be downloaded again.

## Edge cases and error cases
- No recipients on the date → refused (`NO_RECIPIENTS`).
- A tenant with portal and email gets both when both are chosen; the letter only goes to households without email and without portal.
- Changing a sent circular is not possible; "Withdraw" removes it from the portal (status WITHDRAWN) and keeps the record.
- Ended leases after sending: the circular stays visible to them until the display period ends.

## Data
- `circular` (RLS, audit): `property_id`, `subject`, `body`, `template_key`, `language`, `event_date`, `visible_from`, `visible_to`, `channels` (text[]), `include_owners`, `status` (SENT, WITHDRAWN), `appointment_id`, `inspection_id`, `letters_document_id`, `notice_document_id`.
- `circular_scope` (building or unit), `circular_recipient` (`lease_id` or `contact_id`, `portal_account_id`, `channel`, `email_id`, `read_at`, `language`).
- Document template type `CIRCULAR` with the shipped templates; module `communication`.

## API
- `GET/POST /circulars` (`POST` = send), `POST /circulars/preview` (recipients + rendered text), `GET /circulars/{id}`, `POST /circulars/{id}/withdraw`, `GET /circulars/{id}/letters.pdf`, `GET /circulars/{id}/notice.pdf`.
- Portal: `GET /portal/circulars`, `POST /portal/circulars/{id}/read`.

## Acceptance criteria
- [x] Recipients on a date: running leases only, owners optional, scope by building/unit (unit tests of the selection).
- [x] Channels: letter only for households without email and portal (integration test); emails in the outbox; read status set by the portal.
- [x] Stairwell notice PDF without names (test checks the PDF text).
- [x] Templates de/en, rendered in the correspondence language.
- [x] E2E: send a water shut-off circular to a property; the tenant sees it on the portal start page and it shows "read".

## User documentation
- **Help:** new chapter "Circulars" (`circulars.md`, de/en); "Letters" (difference to serial letters); "Templates" (type circular); portal help ("Notices"); screenshots of the dialog, the notice PDF and the portal.
- **What's new**; website feature text.

## Deviations from the plan
- **Letter:** a household gets the letter when none of the *chosen* electronic channels reaches it (without the channel "Email", a household with an email address but no portal account gets a letter).
- **Language:** the circular is written in the language of its template. Households of the other correspondence language get the other language only while a shipped template is unchanged; the stairwell notice is in the language of the text (no two-language notice).
- **Data:** the scope is kept as `building_ids`/`unit_ids` on the circular (no table `circular_scope`); the text of the other language is kept on the circular (`alt_language`, `alt_subject`, `alt_body`); the template is referenced by `template_code`.
- **API:** recipients are a separate list (`GET /circulars/{id}/recipients`); withdrawing takes the version.
- **Portal:** a page "Notices" in the navigation and the current notices at the top of the start page; opening a notice marks it read.
- **Owners:** owners of a unit inside the scope and owners of the whole property.

## Not included
SMS or messenger channels, tracking pixels (decision 491), personalised text per tenant (use the serial letter).
