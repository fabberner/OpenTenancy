# Processes

Many jobs of a property management have several steps with deadlines – a move-out, the annual utility statement, a repair. A **process** is such a job as a checklist: you start a process template on a lease, unit, property or ticket, and its steps become tasks with deadlines and an assignee. Each step has a button to the function it needs, and many steps tick themselves off when you use that function. There are no conditions or branches: a process is an ordered checklist.

## Who may do it {#permissions}

- **Administrators**, **property managers**, **clerks** and **accountants** start processes, complete and skip steps, give steps to colleagues and cancel processes.
- **Administrators** and **property managers** change process templates and schedule processes for a property.
- **Read-only users** see processes and their progress.
- The assignee of a step sees it in their tasks. Whether they may also use the function of the step – for example write the letter – depends on the permission of that function.

<!-- decisions 184, 185 -->

## Starting a process {#start}

1. Open the lease, unit, property or ticket and the tab **Processes** (on a ticket: the section **Processes** below the data). Or click **Start process** in the [processes overview](processes.md#overview) and first choose what for: a lease, property or ticket by search, a unit through its property. **Next** opens the same dialog.
2. Click **Start process** and choose the process. Only processes for this kind of object are offered.
3. Check the **reference date**. The deadlines count from it – for example from the lease end for "Termination and move-out". If you leave it empty, it is taken from the object. If the object has no such date, the field is required with the hint "Required: this object has no such date." – for the shipped processes it is named after its meaning, for example **Reading date** for the meter reading or **Day of the inspection** for the annual inspection. **Start** becomes possible once the date is entered; point at the button to see what is missing.
4. The dialog lists the steps with their deadlines. Steps that already look done – the lease is already activated, the deposit received, the handover protocol completed, the contract uploaded – are marked **Already done** and are ticked off when the process starts. Untick them if they still have to be done.
5. Click **Start**.

![Starting a process](processes-start.png)

![Starting a process from the overview: what for?](processes-start-object.png)

The tab also shows **suggestions** that start nothing by themselves: a new activated lease suggests "New letting", a lease with an end date "Termination and move-out", and a ticket with high priority "Repair".

**Record termination** on a tenant's letter starts "Termination and move-out" by itself, with the first step "Check the termination …" done (see [Recording a termination from the letter](leases.md#termination)).

<!-- requirement 062, decision 186; requirement 171 -->

## Working through the steps {#section}

The tab **Processes** shows each running process with a progress bar ("4 of 9 steps") and its steps with deadline and assignee. Overdue deadlines are red.

- **The function button** of a step – for example **Write letter**, **Handover protocol** or **Upload document** – opens the letter dialog with the right template or the page where you do the step.
- **Done** ticks the step off by hand. Every step can be ticked off by hand.
- **⋮** → **Skip** skips an optional step; you give a reason, which the step keeps.
- **⋮** → a name gives the step to a colleague, **Nobody** leaves it unassigned.

A step marked **waits for the previous step** becomes a task only when the step before it is done or skipped. When all steps are done or skipped, the process is **Done**. **Cancel process** on the page of the process ends it with a reason; its open tasks are cancelled.

Each open step is also a task in **Tasks**; completing the task there completes the step, and the task links to the process.

![Process steps on a lease](processes-section.png)

<!-- decisions 185, 187 -->

## Steps that tick themselves off {#automatic}

A step ticks itself off when the function it links to is used for the same object while the step is open. The step then shows "Completed automatically" with what did it:

| Step action                              | Ticked off when                                                            |
| ---------------------------------------- | -------------------------------------------------------------------------- |
| Write letter (template)                  | a letter with that template is written for the lease or ticket             |
| Upload document (category)               | a document of that category is uploaded to the object                      |
| Activate the lease                       | the lease is activated                                                     |
| Deposit received / returned              | the date of receipt or return is entered                                   |
| Handover protocol (move-in / move-out)   | the protocol of that kind is completed                                     |
| Return keys                              | the last key issued to the lease is returned                               |
| Landlord confirmation                    | a landlord confirmation is created for the lease                           |
| Dunning (level)                          | a dunning notice of that level is approved for the lease                   |
| Rent increase declared / effective       | the rent increase is declared, or becomes effective                        |
| Reading request                          | a reading request of the property is opened or closed                      |
| Statement run (create / finalize / send) | a run of the property is created, finalized, or its last statement is sent |
| Tickets                                  | a ticket is created for the property                                       |
| Close the ticket                         | the ticket of the process is done                                          |

Steps that open a page (for example "Check open items") and steps without an action are ticked off by hand. One action ticks off at most one step per process: the first open step with that action.

<!-- decision 187 -->

## The processes overview {#overview}

**Tasks** › **Processes** in the menu lists the running processes with their object, progress, next deadline and overdue steps. Filter by status, process, property and **Assignee** – **Me** or a user who has a step still to do (open or waiting) – or search for the process, property or lease reference. <!-- requirement 221 --> **Start process** starts a process for an object you choose here (see [Starting a process](processes.md#start)).

![Processes overview](processes-overview.png)

## Process templates {#templates}

**Settings** › **Templates** › **Process templates** lists the shipped templates, your own copies and your own templates. Open a template to edit it:

- **Name**, **description**, the **object** and the **reference date** – the object and the reference date of a shipped template stay fixed.
- The **steps** in their order – drag them by the handle to move them. Each step has a title, a checklist text, the **days** from the reference date (negative: before it; or **Days from the process start**), the **assignee** (the responsible user of the property, the person starting the process, a fixed user, or nobody), **Optional**, **Waits for the previous step**, and an **action** with its parameter.
- The **example date** shows the deadlines of the steps for that date.

The first change of a shipped template creates your own copy; **Reset** returns to the shipped version, and a hint shows when a newer shipped version exists. **New template** creates an own template; you can delete it while no process runs with it. Changes never affect running processes: a process copies its steps when it starts.

![Template editor](processes-template-editor.png)

<!-- decision 188 -->

## Scheduled processes {#schedules}

Yearly and half-yearly processes of a property – the annual inspection, the meter reading, the utility statement, the shut-off valves – are scheduled in the tab **Processes** of the property under **Scheduled processes**: choose the process, the first date and the interval (every 12 or every 6 months). The process starts by itself 30 days before each date, with the date as reference date, and only once per date. A date in the past starts it on the next night.

<!-- decision 189 -->

## The shipped templates {#shipped}

| Process                  | Object   | Reference date                   | Steps                                                                                                                                                                                                                                                             |
| ------------------------ | -------- | -------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| New letting              | lease    | lease start                      | contract, WBS check, activation, deposit, move-in protocol, landlord confirmation, metering service, portal invitation, welcome letter                                                                                                                            |
| Termination and move-out | lease    | lease end (move-out)             | check the termination, confirm it, pre-inspection, re-letting, move-out protocol, return keys, forwarding address, metering service, settle the deposit                                                                                                           |
| Dunning                  | lease    | process start                    | check open items, three reminders, termination for arrears, arrears settled                                                                                                                                                                                       |
| Rent increase            | lease    | process start                    | check, declare, consent or effective, legal action, inform the owner                                                                                                                                                                                              |
| Utility statement        | property | date                             | readings, bills, heating costs, create, finalize and send the run, prepayments                                                                                                                                                                                    |
| Repair                   | ticket   | ticket date                      | assess, quotes, owner approval, order, appointment, check the work, bill, close, insurance                                                                                                                                                                        |
| Annual inspection        | property | date                             | announcement, walk-through, maintenance, pictures, tickets for defects, report                                                                                                                                                                                    |
| Recording repair needs   | property | process start                    | collect, estimate, prioritize, owner approval, WEG proposal, tickets                                                                                                                                                                                              |
| Meter reading            | property | date                             | reading request, approve readings, read missing meters, metering service                                                                                                                                                                                          |
| Shut-off valves          | property | date                             | announcement, operate the valves, record the check, tickets for defects                                                                                                                                                                                           |
| Change of owner          | sale     | transfer of benefits and burdens | contract, pre-emption right, administrator consent, land register, tenant letters, deposits, owner statement, utility statements, house money, buyer's portal access, management contract – started by the sale, see [Change of owner](ownership.md#owner-change) |

## Good to know {#good-to-know}

- **Moving dates:** when the lease end or move-out date changes, the deadlines of the open steps and their tasks move with it; finished steps keep their dates.
- **One process per object:** the same process runs only once at a time on an object ("This process is already running"); after it is done or cancelled you can start it again.
- **Before the start:** something done before the process started – for example the lease was activated earlier – does not tick a step off by itself; the start dialog offers these steps as **Already done**.
- The steps of a process are copied in the language of the organization when it starts; the shipped templates exist in German and English.
- The property page shows the processes of its leases, units and tickets too, as one line each.
- Archived properties allow no new processes; running ones stay visible.
- Process steps are tasks: the responsible user of the property gets them unless the template says otherwise; without a responsible user they stay unassigned.
- **Deactivated user:** a step for a fixed user who has been deactivated goes to the responsible user of the property, or stays unassigned. This is checked when the process starts and again when a waiting step opens. <!-- requirement 222 -->

<!-- decisions 185, 186, 187 -->

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

The deadlines in the shipped templates are practical defaults, for example two weeks for the landlord confirmation (§ 19 BMG), twelve months for sending the utility statement (§ 556 (3) BGB) or the consent period of a rent increase (§ 558b BGB). Check the deadlines of each case yourself. This is not legal advice.

## Related chapters {#related}

- [Tasks](tasks.md)
- [Leases](leases.md)
- [Tickets](tickets.md)
- [Properties](properties.md)
- [Utility statements](utility-statements.md)
