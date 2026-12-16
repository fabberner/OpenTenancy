# Inspection plan

As a landlord you have to keep your building safe: smoke alarms, heating, elevator, playground, trees and much more are inspected at fixed intervals – and in a claim you have to prove it. The inspection plan keeps all recurring inspections and maintenance of your properties with due date, result and proof.

![The inspection plan](inspection-plan-list.png)

## Who may do this? {#permissions}

**Administrators**, **property managers** and **clerks** plan inspections. Everyone except read-only records completed inspections and orders service providers. Read-only sees the plan. The owner portal does not show the plan; single proof documents can be shared like every document.

<!-- decisions 467, 472 -->

## The plan {#plan}

**Maintenance** › **Inspection plan** in the main menu shows the inspections of all properties, the tab **Inspection plan** of a property only its own – sorted by due date. Each row shows place, interval and legal basis, who is responsible, the last inspection with its result and the next due date:

- **Overdue** (red, with a warning sign): the due date has passed.
- **Due soon** (with a clock): the inspection is within its lead time.
- **Planned:** due later.
- **without proof:** the last inspection was recorded without a document; the filter **Status** › **Without proof** lists these inspections.

Filter also by **Kind** – the kinds of the catalogue, **Maintenance** (moved over from the components) and **Own inspection** – and by **Responsible** (**Me** or a user). <!-- requirement 221 -->

**Print inspection plan** in the tab of a property creates the plan as PDF, for example for the insurance or the owners.

![The printed inspection plan](inspection-plan-pdf.png)

**Plan appointment** in the menu of a row opens a new appointment for the inspection with the address and its service provider, see [Creating an appointment](calendar.md#create).

## Planning an inspection {#create}

![Inspection from the catalogue](inspection-plan-dialog.png)

1. Click **Plan inspection**.
2. Under **From the catalogue** choose a suggested inspection, for example "Smoke alarm inspection". Name, interval and legal basis are taken over and can be changed. For an own inspection leave **Own inspection**.
3. Choose the **Place**: the whole property, a building, a unit or a [component](units.md#components).
4. Check **Interval** and **Lead time of the task** (30 days by default) and enter the **Last inspection** if you know it. Without a last inspection the inspection is due right away.
5. Choose who is **Responsible**: a user, a [service provider](contacts.md#service-providers) or a [contract](service-contracts.md) – then its service provider. **Save**.

The catalogue contains among others smoke alarms (yearly, DIN 14676), heating maintenance, chimney sweep inspection, elevator (main and intermediate inspection, BetrSichV), playground (DIN EN 1176-7), tree check, legionella test (every 3 years, TrinkwV), fire extinguishers, backflow preventer, roof and gutter, lightning protection and gas pipes.

<!-- decision 468 -->

## Recording an inspection {#complete}

**Record inspection** (tick in the row) asks for the date, the result **In order** or **Defects found**, a note and the **Proof**: a document of the property or **Upload proof** – the file is stored as certificate of the property. With defects, **New ticket for the defects** creates a [ticket](tickets.md) and opens it.

The next due date follows from the date plus the interval. **History** in the menu **⋮** shows all completions with proof and ticket.

A step quicker: the [task](tasks.md#generated) "Inspection: …" appears within the lead time before the due date for the responsible person. **Done** on the task records the inspection as "In order", without proof.

<!-- decision 469 -->

## Ordering {#order}

When a service provider or contract is responsible, **Order** in the menu **⋮** creates a ticket with this service provider as contractor and opens it. There you write the [contractor order](tickets.md#order) as usual and record the invoice later. The order appears in the history of the inspection.

**Inform tenants** in the same menu prepares a [circular](circulars.md#create) with the due date and place – for the chimney sweep or the heating maintenance with its own template.

<!-- decisions 471, 493 -->

## Site inspection {#site-inspection}

The catalogue contains **Site inspection** (suggested every 6 months): your own walk through the building. **Start site inspection** in its menu **⋮** starts the walk-through on the phone or tablet; completing it records the inspection with the result and the protocol as proof. See [Site inspection](site-inspection.md).

<!-- decision 498 -->

## Good to know {#good-to-know}

- The maintenance intervals components had before became inspections "Wartung" of the component; their open tasks were kept.
- An overdue inspection stays due until it is recorded – its task closes only then.
- Deleting a component deletes its inspections with their history; proof documents stay with the property.
- An inspection cannot be recorded in the future.

<!-- requirement 175 -->

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

The duty to maintain safety (_Verkehrssicherungspflicht_) follows from § 823 BGB: whoever provides a building has to take reasonable precautions against dangers and prove them in a dispute. Which inspections are needed at which intervals depends on the federal state, the installation and the manufacturer. The intervals and legal bases of the catalogue are suggestions and **not legal advice**.

## Related chapters {#related}

- [Components](units.md#components)
- [Tasks](tasks.md#generated)
- [Contracts](service-contracts.md)
- [Tickets](tickets.md)
- [Circulars](circulars.md)
- [Site inspection](site-inspection.md)
