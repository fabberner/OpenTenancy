# Tasks

Nothing with a deadline should be forgotten. You keep your own to-dos as tasks, and the application creates tasks for the deadlines it knows: utility statements, meter calibration, maintenance, lease ends, consent deadlines and the end of subsidy bindings.

## Who may do it {#permissions}

Everybody except **read-only** users creates, edits, assigns and completes tasks.

<!-- decision 52 -->

## The task list {#list}

**Tasks** in the menu shows the open tasks by due date; the tab **Processes** next to it lists the running processes. The number next to the menu entry counts your tasks that are due today or overdue.

![Tasks](tasks-list.png)

- **Show:** my tasks, unassigned or all tasks.
- Filter by assignee (**My tasks**, **Unassigned**), due date (**Overdue**, **Due within 14 days**) and type; search by title, subject or description; sort by due date or title.
- The tab **Done and cancelled** lists the closed tasks.

## The board {#board}

**Board** at the top right shows the tasks in four columns: **Open**, **In progress**, **Waiting** and **Done (30 days)** – the tasks done in the last 30 days. **List** switches back; your browser remembers the choice.

- Drag a card to another column, or use the menu **⋮** › **Move to …** of the card (on phones and with the keyboard).
- **In progress** and **Waiting** are still open tasks: they keep their due date, are listed under **Open** and count for the number next to the menu entry.
- Moving to **Done (30 days)** completes the task; an inspection task asks for the date of the inspection first. Moving a done task to another column reopens it.
- The filters above apply to the board too. Each column shows at most 100 cards; use the list for more.
- A click on the title opens the task. Read-only users see the board without moving cards.

![The task board](tasks-board.png)

<!-- requirement 094, decisions 269, 280 -->

## Creating a task {#create}

**New task**: title, type (call, reminder, send invoice, maintenance, deadline), due date, description and who is **Assigned to**. Optionally choose what the task **Concerns** – a property, unit, lease, contact or ticket; the task then also appears on that page.

A task has at most one assignee. You are notified only in the application, not by email.

<!-- decision 53 -->

## Completing tasks {#complete}

- **Done** closes a task; **Cancel task** discards it; **Reopen** brings it back.
- Closed tasks cannot be changed until they are reopened.
- An inspection task asks for the date of the inspection (default today) and records it as "In order"; the next inspection is planned from it. Record defects and proof in the [inspection plan](inspection-plan.md#complete).

## Tasks the application creates {#generated}

Every night the application checks the deadlines it knows and creates tasks without assignee – or with the responsible user of the property:

| Task                                            | Due                                                                                                           |
| ----------------------------------------------- | ------------------------------------------------------------------------------------------------------------- |
| Send utility statements                         | three months before the statement deadline                                                                    |
| Replace or calibrate meter                      | three months before the calibration ends                                                                      |
| [Inspection](inspection-plan.md) or maintenance | on the due date, listed from the lead time of the inspection (30 days by default), for the responsible person |
| Prepare move-out                                | one month before the end of a lease                                                                           |
| Consent deadline of a rent increase             | on the deadline                                                                                               |
| Subsidy binding ends                            | six months before the end                                                                                     |
| Energy certificate or insurance policy expires  | 60 days before the end of validity                                                                            |
| Confirm the end of the subsidy binding          | the day after the binding ended                                                                               |
| Check the WBS of a lease                        | on the contract date                                                                                          |
| Budget for next year missing                    | 31 December, listed from 1 December, if the [budget](weg-house-money.md#activate) does not continue           |

Generated tasks are marked **automatic**. They close themselves when the reason is gone – the statements are sent, the meter is replaced, the lease is extended, the tenant consented – and they move when the date changes.

<!-- decisions 51, 54, 74 -->

## Process steps {#process-steps}

Each open step of a [process](processes.md) is a task with the step title, the deadline of the step and its assignee. Completing the task completes the step; the task links to its process. Skipping a step or cancelling the process cancels the task, and when a deadline moves, the task moves with it.

<!-- requirement 062 -->

## Good to know {#good-to-know}

- **Follow-up tasks of requests:** tasks created when approving a request are ordinary tasks; the request stays **In progress** until they are done. See [Follow-up tasks](requests.md#follow-up). <!-- requirement 151 -->
- **Notifications:** the assignee is notified the day before a task is due and once when it becomes overdue; tasks without assignee notify the responsible user of their property. See [Notifications](notifications.md#occasions).

## Related chapters {#related}

- [Units and components](units.md#components)
- [Overview](dashboard.md)
- [Processes](processes.md)
