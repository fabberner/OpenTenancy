# Phase 33 – Appointments and circulars (phase run)

- **Status:** Approved 2026-12-06 (decisions 482–493); part of the phase run 32–34.
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** Appointments become records with participants, invitations and a calendar; staff see their appointments, tasks and inspections in their own calendar app through a read-only feed; tenants book offered time slots in the portal. Notices to all tenants of a building (water shut-off, reading date, construction work) go out in one step through the portal, email, letter and as a notice for the stairwell.

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `177-appointments-and-calendar.md` – appointments, calendar page, invitations with .ics, personal iCal feed, slot booking in the portal | phase 32 (inspections in the feed) | ADR-052 |
| 2 | `178-circulars.md` – circulars to the tenants of a property: portal, email, letter, stairwell notice, templates, display period, read status | 1 ("Inform tenants" from an appointment) | – |

## Stop points
- None expected.

## Decisions taken on 2026-12-06
| # | Item | Decision |
|---|---|---|
| 482 | 1 | Appointments with date and time, duration, place, participants (staff and contacts) and an optional object (ticket, lease, unit, property, inspection, handover); page "Calendar" (Operations) with month and week view. |
| 483 | 1 | External participants get an invitation by email with an .ics attachment; changes and cancellations send an update. |
| 484 | 1 | A personal iCal feed under a secret, revocable address contains my appointments, my due tasks, the owners' meetings and the inspections I am responsible for. |
| 485 | 1 | Feed entries carry no tenant names, only object and occasion ("Handover flat 3, Lindenweg 5"), and a link into OpenTenancy. |
| 486 | 1 | Staff offer time slots on a ticket, a request or a handover; the tenant picks one in the portal and gets a confirmation with .ics. |
| 487 | 1 | No two-way synchronisation with Outlook or Google; the feed is read only. |
| 488 | 2 | Recipients: the current tenants of the chosen property, buildings or units on the date; owners optionally. |
| 489 | 2 | Channels to choose: portal notice with notification, email, letter as one PDF for everybody without email and portal, stairwell notice PDF (A4, large print, no names). |
| 490 | 2 | A circular has a display period and is shown on the portal start page during it. |
| 491 | 2 | "Read" is shown for the portal only; emails are "sent", no tracking pixel. |
| 492 | 2 | Shipped templates (de/en): water shut-off, heating failure/maintenance, meter reading date, construction work, chimney sweep, stairwell cleaning, general; editable in the template editor; each tenant gets the circular in the correspondence language. |
| 493 | 2 | "Inform tenants" on an appointment or an inspection prefills a circular. |

## Open questions
All answered on 2026-12-06.
