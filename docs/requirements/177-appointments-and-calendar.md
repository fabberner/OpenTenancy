# Feature: Appointments and calendar

- **Phase:** 33 – Appointments and circulars, item 1
- **Status:** Done (2026-12-06), approved 2026-12-06 (decisions 482–487)

## Goal
Handovers, repair visits, viewings, meter readings and owners' meetings are appointments with people inside and outside the management. Today they are written in private calendars and phone calls. Afterwards appointments are records in OpenTenancy with participants and invitations, the calendar page shows them with the due tasks, every user sees them in the own calendar app through a feed, and tenants pick one of the offered time slots in the portal.

## Users and roles
- Create and change appointments, offer slots: `TASK_WRITE` (everyone except READONLY).
- Read the calendar: all staff roles. Feed: every staff user for the own feed.
- Tenants and owners: book offered slots and see their booked appointments in the portal.

## Flow (main scenario)
1. **Appointment (decision 482):** "New appointment" (calendar page, or on a ticket, lease, unit, property, inspection or handover protocol): title, start (date and time, Europe/Berlin), duration (default 60 min) or all day, place (free text, default the address of the object), participants (staff users and contacts), object, note.
2. **Invitation (decision 483):** on saving, contacts with an email address can be invited ("Send invitation", default on for contacts): an email from the template `APPOINTMENT_INVITATION` (de/en, correspondence language) with an .ics attachment (`METHOD:REQUEST`, UID stable per appointment, SEQUENCE increased on every change). Changing time or place sends an update; cancelling sends `METHOD:CANCEL`. Staff participants get a notification (new kind `APPOINTMENT`) instead of an email.
3. **Calendar page:** "Operations → Calendar" with month and week view (own component, no external library), filters "my appointments / all", property; shows appointments and – as separate marks – due tasks and inspections; click opens the appointment or the object. A list view for phones.
4. **Feed (decisions 484, 485):** in the profile menu "Calendar subscription": "Create address" shows a secret URL `/api/v1/calendar/feed/{token}.ics`; "Renew" invalidates the old one, "Remove" deletes it. The feed contains (from 3 months back to 12 months ahead): appointments where I take part, my open tasks with due date (all-day events), owners' meetings of the organization, inspections I am responsible for (all-day on the due date). **Titles never contain names of tenants or other contacts**, only occasion and object ("Handover – flat 3, Lindenweg 5"); description = link into OpenTenancy. The feed is read only (decision 487).
5. **Slots (decision 486):** on a ticket, a portal request or a planned handover "Offer appointments": 1–10 slots (start, duration), place, note; the tenant(s) of the lease get a portal notification and an email "Please choose an appointment". In the portal the record shows the slots; the tenant picks one → the appointment is created with that slot, the other slots are released, staff get a notification, the tenant gets the confirmation email with .ics. The tenant can cancel up to 24 hours before; then the slots can be offered again.
6. **Portal:** "My appointments" on the portal start page (booked, upcoming).

## Edge cases and error cases
- Times are stored as UTC instants; all-day events as dates. DST changes are handled by the .ics `TZID=Europe/Berlin` with a VTIMEZONE block.
- Overlapping appointments of a participant are allowed; the dialog shows a hint.
- A contact without email: no invitation; the appointment says "Not invited (no email)".
- Slots in the past cannot be offered; a slot picked by someone else meanwhile (two tenants of one lease) → "This appointment is no longer available" (optimistic check).
- Feed token: 32 random bytes, stored as SHA-256 hash; the feed request needs no login (ADR-052), is rate limited and answers 404 for unknown tokens; the token is bound to the user and the tenant (organization); a deactivated user's feed answers 404.
- Deleting an object deletes its appointments only after confirmation; past appointments stay as history.

## Data
- `appointment` (RLS, audit): `title`, `starts_at`, `ends_at`, `all_day`, `place`, `note`, `status` (PLANNED, CANCELLED), `sequence`, object references (`ticket_id`, `lease_id`, `unit_id`, `property_id`, `inspection_id`, `handover_protocol_id`, `portal_request_id`).
- `appointment_participant` (`appointment_id`, `user_id` or `contact_id`, `invited_at`, `invitation_email_id`).
- `appointment_slot` (`offer_id`, `starts_at`, `ends_at`, `appointment_id` when booked), `appointment_offer` (object references, `lease_id`, `place`, `note`, `status` OPEN/BOOKED/WITHDRAWN, `booked_by_portal_account_id`).
- `calendar_feed` (`user_id`, `token_hash`, `created_at`, `last_used_at`); not tenant-scoped lookup by hash through a security-definer function (ADR-052).
- New module `appointments` (appointments, offers, feed, .ics writer).

## API
- `/appointments` (list by range, create), `/appointments/{id}` (get, update, cancel), `/appointment-offers` (create), `/appointment-offers/{id}` (withdraw), `/calendar` (range: appointments + tasks + inspections), `/calendar/feed` (create/renew/delete for the current user), `GET /calendar/feed/{token}.ics` (public).
- Portal: `GET /portal/appointments`, `GET /portal/appointment-offers`, `POST /portal/appointment-offers/{id}/book`, `POST /portal/appointments/{id}/cancel`.

## Acceptance criteria
- [x] .ics writer: unit tests for REQUEST, update (SEQUENCE), CANCEL, all-day, DST (hand-checked output), line folding at 75 octets.
- [x] Feed contains the four sources without contact names; unknown/renewed token → 404 (integration tests).
- [x] Invitation email with attachment sent through the outbox (GreenMail test).
- [x] Slot booking: tenant books, other slots released, double booking refused; tenant of another lease cannot see the offer (isolation).
- [x] E2E: create an appointment with a contact on a ticket; tenant books a slot in the portal.

## User documentation
- **Help:** new chapter "Calendar and appointments" (`calendar.md`, de/en: appointments, invitations, subscribing in Outlook/Google/Apple, data protection of the feed, slots); "Tickets", "Requests", "Handover protocols" (offer appointments); portal help (book an appointment); screenshots (calendar month/week, dialog, portal slots, mobile).
- **What's new**; website feature text.

## Deviations from the plan
- **Invitations:** the .ics uses `METHOD:PUBLISH` (no organizer address needed; calendar apps add or update the event by its UID and SEQUENCE); a cancellation is a PUBLISH with `STATUS:CANCELLED`. The email text comes from the messages (de/en, correspondence language) wrapped by the document email template, not from a new template `APPOINTMENT_INVITATION`. Outgoing emails got a column `calendar` for the .ics text.
- **Titles in the feed:** appointments keep the title staff enter; the dialog asks to leave names out (decision 485). Tasks and inspections use their subject and the property.
- **Calendar entries:** my open tasks and the inspections due (all, or of the chosen property); owners' meetings appear in the feed only.
- **Slots:** offered on tickets and leases (requests and handovers can link an offer through the API; no button yet). The tenant who books becomes the contact participant; staff are notified with kind `APPOINTMENT`, tenants with `PORTAL_APPOINTMENT`.
- **Rate limit:** in memory per token (120 requests per hour), see `RequestLimiter` (also used by requirement 180).
- **Portal:** a page "Appointments" (navigation) instead of a card on the start page.

## Not included
Two-way synchronisation (decision 487), room/resource booking, recurring appointments, video meetings.
