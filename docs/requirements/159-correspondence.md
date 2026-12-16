# Feature: Correspondence

- **Phase:** 27, item 2
- **Status:** Done (2026-12-04, phase 27)

## Goal
Letters and emails live together: the page "Letters" becomes "Correspondence"; an email from the inbox is taken over with property, unit and contact in two clicks.

## Users and roles
Users with `DOCUMENT_WRITE` take emails over; all staff read correspondence (personal data rules as today).

## Flow (main scenario)
1. **Rename (decision 417):** menu, page, help and links "Letters" → "Correspondence"; filters kind (letter, email), direction (incoming, outgoing), property, contact, period.
2. **Take over (decision 416):** in the inbox, "Take over" on one or several emails opens a dialog with contact, lease or unit and property pre-filled from the sender address (contact with that email → its current lease → unit → property; several matches → choose); category and title editable.
3. The email is stored as `.eml` document plus its attachments as documents of the same place; the correspondence entry shows sender, subject, date, text and attachments; the email in the mailbox gets the IMAP flag/keyword "OpenTenancy" so it shows as taken over.
4. The communication timeline of property, unit, lease and contact (requirement 093) shows the email.

## Edge cases and error cases
- **Taken over twice:** recognised by Message-ID; offered to open the existing entry.
- **Unknown sender:** fields empty; "Create contact" from the sender.

## Data
`correspondence` view or table over letters and emails (kind, direction, message id, mailbox, links); documents keep the files.

## Acceptance criteria
- [ ] Take over an email from a known tenant: lease, unit, property pre-filled; stored with attachments (integration + E2E against GreenMail).
- [ ] Old links to `/letters` redirect.

## User documentation
- **Help:** "Letters" chapter becomes "Correspondence" (anchors kept), "Email and mailboxes" (take over), "Communication".
- **What's new:** "Correspondence: letters and emails together".

## Not included
- Automatic taking over by rules.

## Implementation plan
1. Changeset for correspondence entries; take-over service with sender matching.
2. Rename in frontend (route redirect), help chapter rename with anchors.
3. Inbox take-over dialog; timeline.
