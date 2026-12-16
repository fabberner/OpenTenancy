# Phase 4 – Operations and communication (phase run)

- **Status:** Done (2026-11-19) – all items implemented and merged (pull requests #34–#38)
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase")

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `017-tasks.md` – tasks with due date and assignee, building components with maintenance intervals, tasks generated from deadlines (statement deadline, calibration, maintenance, lease end, consent deadline, subsidy binding) | leases, meters, statements | – |
| 2 | `018-tickets.md` – damage reports with status, priority, place, reporter, contractor order and history; link to bills | 1, contacts, documents | – |
| 3 | `019-letters-and-email.md` – letter templates with placeholders, letters as PDF (single and serial), email dispatch with outbox; sending statements, dunning and rent increase letters by email | documents, ADR-005 | ADR-014, ADR-015 |
| 4 | `020-handover-protocols.md` – move-in and move-out protocols with rooms, defects, meter readings, keys, signatures, PDF | 3, meters, leases | – |
| 5 | `021-dashboard.md` – start page with key figures: vacancy, open items, payments to check, tickets, tasks and deadlines | 1–4 | – |

Each item is one branch and one pull request, merged when CI is green.

## Cross-cutting design
- **Modules:** tasks, components and tickets in `tickets` (domain model), components are master data of buildings and units but live in `tickets` because only maintenance uses them; templates, letters and emails in a new module `communication`; handover protocols in `tenancy`; the dashboard in a new module `dashboard` that only reads through the other modules' query APIs (no own tables).
- **Generated tasks** come from one daily job (ADR-007) per organization; every generator is idempotent (one task per source object and occasion, recognised by `sourceKey`), so the job can run any number of times. Tasks of objects that no longer need them (e.g. statement sent) are closed automatically.
- **Letters and emails** never embed user-written HTML or template code: templates are text with whitelisted placeholders, rendered into a fixed letter layout (ADR-015). Emails go through an outbox table and a sending job with retries (ADR-014); locally Mailpit catches all mails.
- **Personal data:** email addresses, letter texts and protocol contents are never logged; sent emails are archived as documents of the recipient's lease or contact; signatures are images stored only inside the protocol PDF.
- **Permissions** (Q2): tasks for everyone except `READONLY`; tickets, components, protocols and templates `ADMIN`/`MANAGER`; letters and emails also `ACCOUNTANT`; sender settings `ADMIN`.
- **Demo data:** per item, so the dashboard of the demo organization shows realistic figures at the end (open tasks, a ticket in progress, a sent letter, a move-out protocol).

## Reference examples (used across the requirements)
- **Statement deadline task:** run for "Wohnanlage Lindenhof" 2025, deadline 31 Dec 2026 → task "Send utility statements 2025" due 30 Sep 2026 (three months before, decision 48); closed automatically when all statements of the run are sent.
- **Calibration task:** cold water meter with `calibratedUntil` 31 Dec 2026 → task "Replace or calibrate meter KW-00012" due 30 Sep 2026.
- **Maintenance task:** smoke detectors of a building, last maintenance 15 Mar 2026, interval yearly → task due 15 Mar 2027 (visible 30 days before); completing it with date 10 Mar 2027 sets the last maintenance to 10 Mar 2027 and creates the next task due 10 Mar 2028.
- **Lease end:** lease ends 31 Dec 2026 → task "Prepare move-out (protocol, meter readings, keys)" due 1 Dec 2026.

## Domain questions
**Answered on 2026-11-19: all recommendations taken** (recorded as decisions 51–69 in `domain-model.md`).

### Tasks and maintenance
- **Q1 – Generated tasks and lead times:** the daily job creates tasks for
  a) statement deadline – three months before (decision 48), closed when all statements are sent;
  b) meter calibration – three months before `calibratedUntil` (decision 50), closed when the meter is replaced or the date is changed;
  c) component maintenance – on the due date per interval, shown 30 days before;
  d) lease end – one month before the end date (move-out protocol, readings, keys);
  e) consent deadline of a declared rent increase – on the deadline (requirement 010);
  f) end of the subsidy binding of a unit – six months before `subsidyBindingUntil`.
  Lead times are fixed in Phase 4; configurable per organization later.
  *Recommendation: as proposed.*
- **Q2 – Who may do what:** tasks: everyone except `READONLY` creates, edits and completes tasks; tickets, components, handover protocols and letter templates: `ADMIN` and `MANAGER`; letters and emails: also `ACCOUNTANT` (they send statements and dunning letters); SMTP and sender settings: `ADMIN`.
  *Recommendation: as proposed.*
- **Q3 – Assignment and notification:** a task can be assigned to one user; generated tasks are unassigned ("for everybody"); a user sees "my tasks" and "unassigned". Notification only in the app (task list, badge in the navigation, dashboard); no emails about tasks in Phase 4.
  *Recommendation: as proposed* – a daily email digest can follow once email is established.
- **Q4 – Recurring tasks:** only maintenance of components recurs (next task from the completion date); manual tasks do not repeat.
  *Recommendation: as proposed.*
- **Q5 – Building components:** the component of the domain model is introduced now (type, name, location, year of installation, last maintenance, interval, warranty), attached to a building or unit, managed on the property page.
  *Recommendation: as proposed.*

### Tickets
- **Q6 – Ticket status:** NEW → IN_PROGRESS → WAITING (for contractor, tenant or approval) → DONE, or CANCELLED; every status change, comment and assignment is kept in the history.
  *Recommendation: as proposed.*
- **Q7 – Reporting:** tickets are recorded by users (phone, email of the tenant); the reporting contact is optional (tenant, caretaker, owner). Reports by tenants themselves follow with the tenant portal (Phase 6).
  *Recommendation: as proposed.*
- **Q8 – Contractor order:** a ticket gets a contractor (contact) and an order: a letter or email from the template "contractor order" with place, description, contact person on site and an optional cost limit. The contractor's invoice is recorded as bill (requirement 012) and can be linked to the ticket; repair costs are not apportionable by default.
  *Recommendation: as proposed.*

### Letters and email
- **Q9 – Templates:** text with placeholders (e.g. `{{tenant.salutation}}`, `{{lease.reference}}`, `{{property.address}}`), no conditions or loops; the program renders them into its fixed letter layout with sender, address block, date and subject. Each organization can edit the shipped templates and add its own; a preview shows the letter for a chosen lease or contact.
  *Recommendation: as proposed* (ADR-015).
- **Q10 – Shipped templates:** general letter to tenant, general letter to contact, appointment notice (e.g. meter reading, maintenance), contractor order, landlord confirmation for registration (Wohnungsgeberbestätigung, § 19 BMG), rent increase letters (index and comparative rent, decision 33), confirmation of move-in.
  *Recommendation: as proposed.*
- **Q11 – Email server:** one SMTP relay per installation, configured by the operator (environment variables); each organization sets its sender name and reply-to address. Own SMTP accounts per organization (with encrypted passwords) follow when needed.
  *Recommendation: as proposed* (ADR-014).
- **Q12 – What can be sent by email:** form letters, utility statements (text form is sufficient, § 556 (3) BGB), dunning letters, rent increase declarations (text form, § 558a BGB), handover protocols and contractor orders – as PDF attachment with a short text. Terminations and other declarations that need written form are never sent by email. Recipients are the email addresses of the contacts; leases with several tenants get one email to all tenants.
  *Recommendation: as proposed.*
- **Q13 – Archiving and proof:** every sent letter is stored as PDF document of the lease (or contact); for emails additionally the time of sending, the recipients and the delivery status of the SMTP server are recorded. No read receipts or tracking.
  *Recommendation: as proposed.*
- **Q14 – Serial letters:** one template to all current leases of a property (or a selection), as one PDF for printing or as emails; each letter is archived with its lease.
  *Recommendation: as proposed.*

### Handover protocols
- **Q15 – Content:** date, lease and units, participants (tenants, landlord's representative, witnesses), rooms with items (walls, floor, ceiling, windows, doors, fixtures) each OK / defect with note and photos, meter readings of all meters (become MOVE_IN/MOVE_OUT readings, requirement 013), keys handed over (type and number), general remarks, new address of the tenant at move-out (becomes a FORWARDING address of the contact).
  Default rooms by unit type (apartment: hallway, kitchen, bathroom, living room, bedroom, balcony, cellar), editable per protocol.
  *Recommendation: as proposed.*
- **Q16 – Signatures:** on a tablet the participants sign on screen; the signatures appear in the PDF. Alternatively the PDF is printed and signed on paper and uploaded as document. After signing the protocol cannot be changed.
  *Recommendation: as proposed.*
- **Q17 – Effects on the lease:** a move-in protocol sets `handoverOfKeysDate` and `moveInDate`, a move-out protocol `moveOutDate` and `keyReturnDate` (if empty); defects noted at move-out can be turned into tickets with one click. The deposit settlement is not part of Phase 4.
  *Recommendation: as proposed.*

### Dashboard
- **Q18 – Key figures:** vacancy today (units and area, residential and commercial separately; with the lost base rent of the last lease per month), open items (overdue total, leases in arrears, dunning drafts), payments to check, open tickets by status, my tasks and overdue tasks, deadlines of the next 60 days (tasks, statement deadlines, lease ends, consent deadlines). Each figure links to the filtered list; optional filter by property.
  *Recommendation: as proposed.*
- **Q19 – Same dashboard for all roles:** yes; figures a role cannot open are hidden (none in Phase 4, since all roles may read everything).
  *Recommendation: as proposed.*
