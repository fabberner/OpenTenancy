# Units and components

Units (German: _Mietobjekte_ or _Einheiten_) are what you let or what owners own: apartments, commercial units, parking spaces, garages and cellars. Leases, owners, meters and utility statements refer to them. Components are the parts of a building or unit that need maintenance, such as smoke detectors or the heating system.

## Who may do it {#permissions}

**Administrators**, **property managers** and **clerks** create, change and delete units and components; **accountants** and **read-only** users see them. Units and components of an archived property cannot be changed.

<!-- decisions 16, 52; requirement 002 -->

## Adding a unit {#create}

1. Open the property and click **Add unit** in the section **Units**.
2. Choose the **Type** and enter the **Name**, for example "WE 01" or "1. OG links".
3. Choose the **Building** (preselected if the property has only one) and enter the **Floor** (free text, for example "EG", "1. OG", "DG").
4. Enter the **Area** and the other data, then **Save**.

![New unit](units-form.png)

The form adapts to the type: rooms, bathrooms, balconies, levels, garden, kitchen and the last renovation are asked for apartments and commercial units only; parking spaces, garages, cellars and other units only need name, building, floor, area and description.

## Unit types and areas {#types}

| Type                                                 | Area     | Counted as                                  |
| ---------------------------------------------------- | -------- | ------------------------------------------- |
| **Apartment**                                        | required | residential; counts for vacancy             |
| **Commercial unit**                                  | required | commercial; counts for vacancy              |
| **Parking space**, **Garage**, **Cellar**, **Other** | optional | counted separately, not in the vacancy rate |

- The **Area** is the basis of the allocation by area in the utility statement.
- The **Heated area** is needed only if it differs from the area, for example without an unheated conservatory; the heating cost calculation uses it.
- **Rooms** from 0.5 to 99.5 in half steps.

<!-- requirement 002, decision 97, requirement 021 -->

## Subsidized housing {#subsidized}

For apartments with a public subsidy, tick **Subsidized housing** and enter the end of the binding (**Subsidy binding until**). The units list marks them as subsidized, and the application creates a task six months before the binding ends.

After the end of the binding the unit shows **Binding ended – confirmation pending** and the application creates the task "Confirm the end of the subsidy binding". The binding does not end by itself: an administrator or property manager clicks **Confirm end** in the units list, or an owner of the unit confirms it in the owner portal – one confirmation is enough. Choose

- **The binding ended – the apartment is no longer subsidized**: the unit loses the mark; the list shows "Subsidy binding ended on …, confirmed by …".
- **The binding was extended**: enter the new end (**Extended until**); the unit stays subsidized.

![Confirming the end of a subsidy binding](units-subsidy-end.png)

When an owner confirmed in the portal, the responsible user of the property gets a task to check it. When the management confirmed, the owners with portal access are informed by email. Leases of subsidized apartments are checked for a housing entitlement certificate, see [WBS check](leases.md#wbs-check).

<!-- decision 51, open question 1 of the domain model; requirement 048, decisions 143, 144 -->

## The unit page {#unit-page}

Every unit has its own page with everything that belongs to it, also across changes of tenants and while it is vacant. Open it with the name of the unit in the units table of the property, from the units of a lease, from a task of the unit or from the vacancy list of the dashboard.

The page has the areas **Overview**, **Letting** (**Leases**), **Operation** (**Meters and components**, **Tickets and tasks**, **Processes**) and **File** (**Pictures**, **Documents**, **Communication**); administrators and property managers open the history with **History** below the title.

![Unit page](units-unit-page.png)

- **Header:** property and building as links, type, cover picture and the status – **Let**, **Vacant since …** (the day after the last lease ended) or **No lease** if no lease was ever recorded (vacant, or used by the owner, for example in a WEG); with a future lease also **Let from …**. A pending subsidy confirmation and an archived property are marked too. **Edit** opens the form of the unit.
- **Overview:** master data and fittings, the subsidy binding, the allocation values valid today (for example the co-ownership share), the current owners with their share – the owners of the unit, or those of the whole property marked "via property" – and the current lease with tenants, period, rent, base rent per m² and deposit. A WEG unit also links its house money account. "No owner recorded for this unit" points to a missing ownership.
- **Leases:** see [Leases and vacancy](units.md#unit-leases).
- **Meters and components:** the meters and components of the unit and of its building, with readings, replacement and maintenance as on the property page.
- **Pictures:** the gallery of the unit, including the photos of handover protocols and tickets. Pictures of the unit can be kept in groups with before and after; see [Picture groups](properties.md#picture-groups).
- **Tickets and tasks:** the open tickets of the unit and the tasks of the unit and its leases; new tickets and tasks are created for the unit.
- **Documents:** the documents of the unit (new uploads belong to it) and below them the documents of each of its leases.
- **Processes:** checklists started on the unit, see [Processes](processes.md).
- **History:** the changes of the unit, for administrators and property managers; the other roles see who created and last changed the unit below the title.

**More actions** › **Plan appointment** opens a new appointment for the unit with the address of the property, see [Creating an appointment](calendar.md#create).

<!-- requirement 058, decision 166; requirement 216 -->

## Leases and vacancy {#unit-leases}

The tab **Leases** lists all leases of the unit, newest first, with tenants, period, status and rent, and between them the vacancy periods with their days, for example "Vacant – 59 days" for 01/01/2027 – 28/02/2027. A vacancy that has not ended yet shows the days so far.

![Leases and vacancy of a unit](units-unit-leases.png)

- Only activated leases occupy the unit; drafts are listed but leave it vacant.
- Before the first recorded lease nothing is shown, because the time before is unknown to the program.
- A lease covering several units (for example a flat with a garage) appears on each of them; the units are named below the tenants, and rent and rent per m² are those of the whole lease.

<!-- requirement 058 -->

## Changing, moving and deleting units {#edit}

- Click the pencil (**Edit**) in the row of the unit to change it; the bin (**Delete**) deletes it. You can move a unit to another building of the same property, but not to another property.
- The name of a unit is unique within its building.
- A unit can only be deleted as long as it has no owners, no leases and no documents. A unit that is no longer let stays simply vacant.

## Components and maintenance {#components}

The section **Components and maintenance** of the property lists the components of its buildings and units with the number of their inspections and the **Next inspection**.

![Components and maintenance](units-components.png)

1. Click **Add component** and choose the **Type** (smoke detectors, heating system, elevator, …), a name and the **Building or unit** it belongs to.
2. Optionally enter the year it was installed, the end of the warranty and a description.

Plan the maintenance and inspections of a component in the [inspection plan](inspection-plan.md#create) – a component can have several, for example an elevator maintenance, main and intermediate inspection.

<!-- decisions 51, 55, 467; requirements 017, 175 -->

## Re-letting {#reletting}

**Prepare listing** on a vacant unit or one whose lease has an end date starts the listing with exposé, ad text and a public page for applicants. See [Re-letting](reletting.md#listing). <!-- requirement 180 -->

## Good to know {#good-to-know}

- A next inspection that is overdue is shown in red.
- Deleting a component also deletes its inspections and their open tasks.
- Smoke detector maintenance is a cost that can be passed on to tenants; the rental of smoke detectors is not by default (see the cost types in the utility statements).

<!-- decision 7, requirement 017 -->

## Related chapters {#related}

- [Properties and buildings](properties.md)
- [Pictures of properties and units](properties.md#pictures)
- [Owners](ownership.md)
