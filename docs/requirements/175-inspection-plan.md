# Feature: Inspection and maintenance plan

- **Phase:** 32 – Operations: service contracts, inspection plan and keys, item 2
- **Status:** Done (2026-12-06), approved 2026-12-06 (decisions 467–472)
- **Extends:** requirement 017 (components with one maintenance interval)

## Goal
A landlord has to keep a building safe (*Verkehrssicherungspflicht*): smoke alarms, heating, elevator, playground, trees and more are inspected at fixed intervals, and in a claim the landlord has to prove it. Requirement 017 gives each component one maintenance interval. Afterwards every component can have several inspections, inspections can belong to the property itself, a shipped catalogue suggests the usual ones, completing records result and proof, and one page shows what is due, overdue or without proof – also as PDF per property.

## Users and roles
- Plan inspections (create, change, delete): `MASTER_DATA_WRITE` (ADMIN, MANAGER, CLERK), the same permission as components.
- Complete an inspection and order it: `TASK_WRITE` (everyone except READONLY).
- Read: all staff roles. Owners: no inspection plan in the portal (decision 472); proof documents can be shared like every document.

## Flow (main scenario)
1. **Inspections (decision 467):** on the property tab "Components" each component lists its inspections; "Add inspection" opens a dialog with:
   - kind (from the catalogue or free), name, interval (months, or one of the intervals of requirement 017), lead time (days, default 30), legal basis (text, e.g. "DIN 14676"), last inspection date, responsible: a user, a service provider or a service contract (requirement 174; the contract's provider is the contractor);
   - inspections **without component** are added on the tab "Inspection plan" of the property, for the property or a building (tree check, playground, roof and gutter).
2. **Catalogue (decision 468):** "From catalogue" offers the shipped suggestions (table below) with interval and legal basis; the user picks and adjusts. The dialog shows "Suggestion – not legal advice. Check the rules that apply to your building."
3. **Due:** next due date = last inspection date + interval (without last date: today, shown as "never inspected"). The task generator creates the task "Inspection: <name>" (kind `INSPECTION`, type MAINTENANCE) *lead time* days before the due date, assigned to the responsible user if one is set.
4. **Complete (decision 469):** "Complete" on the inspection (also from its task) asks for date (default today), result **in order / defects found**, note, proof document (upload or pick a document of the property; optional). With defects the dialog offers "Create ticket" (title "Defect: <name>", property/unit of the inspection, contractor = responsible provider). The completion is stored in the history of the inspection; the next due date follows; the task is closed.
5. **Inspection plan page (decision 470):** "Operations → Inspection plan" lists all inspections of all properties: name, place (property, building, unit, component), responsible, last inspection with result, next due date, proof; overdue rows red, due within the lead time amber; filters property, kind, status (overdue, due, planned, without proof), responsible; search. The property tab "Inspection plan" shows the same for one property.
6. **PDF per property:** "Print plan" on the property tab writes "Inspection plan <property>" (all inspections with interval, legal basis, last date, result, proof yes/no, next due date) as PDF; stored on demand only (download).
7. **Order (decision 471):** "Order" on an inspection writes the contractor order (template "contractor order" of requirement 019, new placeholders `inspection.name`, `inspection.dueDate`, `inspection.legalBasis`) to the responsible service provider as PDF or email; the order is recorded in the inspection history ("Ordered on … by …").
8. **Existing maintenance (requirement 017):** each component with a maintenance interval other than NONE becomes one inspection "Maintenance" with that interval and its last maintenance date (changeset); the component dialog no longer has the interval fields; the existing maintenance tasks are taken over (same key) so no duplicate appears.

## Catalogue (suggestions, Germany)
| Kind | Interval | Legal basis (text) | Typical component |
|---|---|---|---|
| Smoke alarm inspection | 12 months | DIN 14676, state building codes | SMOKE_DETECTOR |
| Heating maintenance | 12 months | manufacturer, GEG § 60b/§ 60c (heat pump/heating check) | HEATING_SYSTEM |
| Chimney sweep / fire place inspection | 12 months (per notice of the chimney sweep) | KÜO, Feuerstättenbescheid | HEATING_SYSTEM |
| Elevator main inspection | 24 months | BetrSichV Anhang 2 Abschnitt 2 | ELEVATOR |
| Elevator intermediate inspection | 24 months, offset by 12 | BetrSichV | ELEVATOR |
| Elevator maintenance | 1 month | manufacturer | ELEVATOR |
| Playground visual check | weekly → 1 month in the catalogue (adjustable) | DIN EN 1176-7 | property |
| Playground main inspection | 12 months | DIN EN 1176-7 | property |
| Tree check | 12 months | FLL tree control guideline | property |
| Legionella test (large systems) | 36 months | TrinkwV § 31 | property / building |
| Fire extinguisher | 24 months | DIN 14406-4 | OTHER |
| Backflow preventer | 6 months | DIN EN 13564 | OTHER |
| Roof and gutter | 12 months | – (good practice) | building |
| Lightning protection | 48 months | DIN EN 62305-3 | building |
| Gas pipes (gas check) | 144 months | DVGW TRGI (recommendation) | building |
- The catalogue is code (`InspectionCatalogue`), translated in the UI, not editable; inspections made from it are ordinary inspections.

## Edge cases and error cases
- An interval of 0 is not allowed; intervals up to 240 months.
- "Intermediate inspection offset by 12": the user sets the last date accordingly; no special rule.
- Deleting a component deletes its inspections and their history after confirmation (proof documents stay with the property).
- A responsible service provider who is no longer a service provider: shown with a warning, order disabled.
- Completing with a date in the future is refused; completing twice on the same day is allowed (two history rows).

## Data
- `inspection` (RLS, audit): `property_id`, `building_id`, `unit_id`, `component_id` (nullable), `kind` (catalogue key or null), `name`, `interval_months`, `lead_days`, `legal_basis`, `last_date`, `responsible_user_id`, `responsible_contact_id`, `service_contract_id`, `notes`.
- `inspection_event` (RLS, audit): `inspection_id`, `kind` (DONE, ORDERED), `date`, `result` (OK, DEFECTS), `note`, `document_id`, `ticket_id`, `letter_id`.
- Changeset moves component maintenance into inspections and drops `component.maintenance_interval`, `custom_interval_months`, `last_maintenance_date` (rollback restores them from the inspections).
- Task kind `INSPECTION` replaces `MAINTENANCE` for generated tasks (existing open tasks are moved to the new key).
- Module `tickets` (tasks, components and inspections).

## API
- `GET /inspections` (paged, filters), `POST /inspections`, `PUT/DELETE /inspections/{id}`, `POST /inspections/{id}/complete`, `POST /inspections/{id}/order`, `GET /inspections/{id}/events`, `GET /inspections/catalogue`, `GET /properties/{id}/inspection-plan.pdf`.

## Acceptance criteria
- [x] Due dates and task creation by lead time (generator unit tests); completing moves the next due date and closes the task.
- [x] Migration: a component with yearly maintenance becomes one inspection with the same last date; no duplicate task.
- [x] Inspection plan page with filters and colors; PDF per property.
- [x] Completing with defects creates a ticket; order writes the letter and records it.
- [x] E2E: add an inspection from the catalogue, complete it with proof; plan shows "in order".

## User documentation
- **Help:** new chapter "Inspection plan" (`inspection-plan.md`, de/en; legal background: duty to maintain safety, proof in a claim, "not legal advice"); "Properties" (components, inspections), "Tasks" (inspection tasks); screenshots of the plan page, the dialog and the PDF.
- **What's new**; website feature text.

## Deviations from the plan
- **Order (decision 471):** "Order" creates a ticket with the responsible service provider as contractor and opens it; the contractor order letter of requirement 019 is written from the ticket as before, so no inspection placeholders are needed. The order and its ticket are recorded on the inspection.
- **Migration:** the base date of a component without last maintenance becomes 1 January of its year of installation (as the task generator computed it). Open maintenance tasks are moved to the new key, so no second task appears.
- **Completing through the task** records "in order" without proof; result, note, proof and defects are recorded on the plan.
- **API names:** `POST /inspections/{id}/completion`, `GET /inspections/catalogue`; the PDF takes `language` (de/en).
- **Task link:** inspection tasks open the inspection plan page.

## Not included
Inspection plan in the owner portal (decision 472), automatic import of chimney sweep notices, maintenance cost planning.
