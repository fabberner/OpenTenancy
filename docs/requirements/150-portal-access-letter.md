# Feature: Access code letter and invitations per role

- **Phase:** 25, item 2
- **Status:** Done (2026-12-03, phase 25)

## Goal
When a tenant or owner gets portal access by letter, the letter is created at once and filed; tenants and owners each get an invitation email that fits them; the search in the portal header has room.

## Users and roles
Users who manage portal access (`PORTAL_MANAGE`); tenants and owners as recipients.

## Flow (main scenario)
1. **Access code letter (decision 397):** contact › portal access › "Access code by letter" creates the code and a letter from the new template "Portal access code" (salutation, address, what the portal offers, the address of the portal, the code, how long it is valid, a QR code to the registration page). The PDF opens for printing and is filed as a letter of the contact (category "Letter"); the code is shown nowhere else afterwards.
2. **Template:** editable under settings › templates like the other letters, in German and English, with the placeholders `portalUrl`, `accessCode`, `validUntil`, `qrCode`.
3. **Invitation emails (decision 398):** two email templates, "Portal invitation (tenant)" and "Portal invitation (owner)", chosen by the role of the access; owners read about statements, meetings and their units, tenants about damage reports, documents and their lease. Existing customised templates stay for tenants; owners get the new default.
4. **Portal header (decision 399):** the search field in the tenant and owner portal header gets the spacing of the staff app (padding, min width, gap to the bell and the help).

## Edge cases and error cases
- **New code for an existing letter access:** a new letter; the old code becomes invalid (as today).
- **Contact without postal address:** the letter is refused with a clear message.

## Data
New template kinds; no new tables.

## Acceptance criteria
- [ ] Access by letter creates a PDF filed under the contact's letters with the code (integration test reads the PDF text).
- [ ] Owner invitation uses the owner template, tenant the tenant one (integration test on the outbox).
- [ ] Portal header screenshot at 1280 and 390 px shows the search with space (E2E screenshot comparison not required, visual check + help screenshot).

## User documentation
- **Help:** "Portals for staff" (access by letter, two invitation templates), "Templates" (new kinds), portal screenshots.
- **What's new:** "Access code letter and invitations for owners".

## Not included
- Sending the letter by post (print service).

## Implementation plan
1. Template kinds and defaults (de/en) in `templates`; PDF rendering through the existing letter pipeline; file as letter.
2. Access controller: return the letter id; UI opens the PDF.
3. Invitation per role in the invitation mailer.
4. Portal header CSS.

## Implementation notes
- **Letter:** shipped letter template `PORTAL_ACCESS` ("Zugang zum Online-Portal" / "Access to the online portal", category contact) with the new placeholder `{{portal.url}}` (registration page `/portal/join`); `POST /contacts/{id}/portal/access-letter` (`writePortalAccessLetter`, permission `PORTAL_INVITE`) writes it through the normal letter pipeline in the contact's correspondence language, for post; the PDF is downloaded and filed with the contact.
- **Deviation:** no QR code in the letter – the letter pipeline renders text only; the address is printed instead. The code is no longer shown in the application; the endpoint `createPortalAccessCode` stays for the API.
- **Invitations:** `EMAIL_OWNER_PORTAL_INVITATION` with its own shipped template; owners who are not tenants of a lease get it.
- **Header:** the cramped search was a layout bug: the toolbar shrank in the flex column to the height of the search field (40 px instead of 64 px). It keeps its height now (staff app and portals). All screenshots with the header change slightly; the portal chapters are renewed here, the others with the phone review (item 4).
