# Overview

The **Overview** is the start page. It greets you, shows the key figures in one band and lists under **To do** what is waiting for you – sorted by urgency. Below are the deadlines of the next 60 days by day, and on the right the charts and the vacant units. Every figure and every row leads to the list behind it.

## Who may see it {#permissions}

Every colleague sees the key figures, the deadlines and the charts. **To do** only lists what you may work on: tickets need the right to change master data, tasks the right to edit tasks, dunning drafts and payments the right to post, portal requests the right to decide them, and the Paperless inbox its own right. Colleagues who may only read see no **To do**.

<!-- decisions 69, 461 -->

## The key figures {#figures}

![Overview](dashboard-page.png)

| Figure            | Shows                                                                            |
| ----------------- | -------------------------------------------------------------------------------- |
| **Vacancy today** | the vacancy rate by area and how many apartments and commercial units are vacant |
| **Open items**    | the overdue total and the leases in arrears; opens dunning                       |
| **Open tickets**  | all tickets that are not done, and how many of them are urgent                   |
| **Tasks**         | the overdue tasks of everyone                                                    |

## To do {#todo}

**To do** puts together what needs doing, most urgent first. The symbol in front of each row shows how soon:

| Symbol          | Means          | Rows                                                                         |
| --------------- | -------------- | ---------------------------------------------------------------------------- |
| red exclamation | **Urgent**     | your tasks due today or overdue, urgent tickets, overdue tasks               |
| orange clock    | **Soon**       | dunning drafts to release, payments to assign, open requests from the portal |
| grey eye        | **To look at** | new documents in the Paperless inbox, new tickets, tasks without an assignee |

Rows with nothing open are left out. The line under the heading counts the urgent and the soon rows. When nothing is open, **To do** says **All done**.

<!-- requirement 172, decisions 459, 460 -->

## Deadlines of the next 60 days {#deadlines}

Tasks with a due date, statement deadlines, lease ends and consent deadlines of rent increases, grouped by day. Several utility statements of the same year on the same day appear as one row, for example **4 utility statements 2025 due**; click it to see the properties. The same applies to leases ending on the same day.

<!-- decision 462 -->

## How the figures are counted {#rules}

- **Vacant** is an apartment or commercial unit without an activated lease covering today; drafts do not count. Parking spaces, garages and cellars are listed separately under **Vacant units**.
- The **vacancy rate** is the vacant area divided by the area of all apartments and commercial units.
- The **lost base rent** is the base rent of the last lease of each vacant unit; units never let count with nothing.
- **Overdue** are charges due before today that are not fully paid – the same rule as for dunning.

<!-- decision 68, requirement 021 -->

## Charts and vacant units {#charts}

On the right, two charts show the development of the last 12 months: the **Vacancy** and the **Income and expenses** – or, without access to financing data, the **Expected and received rent**. The title opens the [report](reports.md). Below them, **Vacant units** lists the vacant units with the vacancy by type, the vacant area and the lost base rent per month.

<!-- requirement 068 -->

## Filtering by property {#filter}

Choose a **Property** at the top right to restrict the figures, **To do** and the deadlines to it; your browser remembers the choice. Payments to assign, portal requests and the Paperless inbox always count for all properties, because they belong to no property before they are handled.

## Good to know {#good-to-know}

- Administrators see the box **Technical problems** at the top when a nightly job keeps failing. See [Nightly jobs and technical problems](installation-and-operation.md#operating-problems). <!-- requirement 208 -->
- On a phone, the figures stand two by two, followed by **To do**, the deadlines and the charts.
- The greeting uses the first name of your login. The time of day is that of Berlin.

## Related chapters {#related}

- [Tasks](tasks.md)
- [Tickets](tickets.md)
- [Open items and dunning](dunning.md)
- [Requests from the portal](requests.md)
