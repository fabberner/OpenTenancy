# Tickets

A ticket follows a damage or a repair from the report to the contractor's invoice: who reported what, which status it has, who works on it, which contractor was ordered with which cost limit and what it cost.

## Who may do it {#permissions}

**Administrators**, **property managers** and **clerks** record and change tickets and order contractors; everybody else reads them.

<!-- decision 52, requirement 022 -->

## The ticket list {#list}

**Issues** › **Tickets** in the menu lists the tickets – open ones first, by priority and age. Filter by status, priority, property and **Responsible** (**Me**, **Unassigned** or a user) – the list starts with the open tickets; search by number, title or description; sort by number, priority or reporting date. Click a row to open the ticket. The responsible user is shown with their profile picture, in the list and on the ticket page. <!-- requirement 221 -->

![Tickets](tickets-list.png)

## The board {#board}

**Board** at the top right shows the tickets in the columns **New**, **In progress**, **Waiting** and **Done (30 days)**; cancelled tickets are not on it. Move a card by dragging it or with its menu **⋮** › **Move to …**:

- A ticket never goes back to **New**, and a done ticket can only be moved to **In progress** (reopened); the other columns are not offered.
- A move is a status change as on the ticket page: the reporting tenant is informed in the portal.
- Priority, property, **Responsible** and search apply to the board; a click on the title opens the ticket.

![The ticket board](tickets-board.png)

<!-- requirement 094, decision 269 -->

## Reporting a damage {#create}

**Report damage**: choose the property and optionally the building, unit or component; enter title, description, **Priority** (low, normal, high, urgent), who reported it and when. Photos are added as documents of the ticket. The ticket gets a number such as T-000001.

Tenants can also report damage in the tenant portal; such tickets start with status **New** and are marked "Reported in the portal".

<!-- decisions 57, 93 -->

## From a letter {#from-document}

A defect report or quote that arrived as a letter, scan or email attachment becomes a ticket with **New ticket** in the menu of the document (or in the Paperless-ngx inbox). Title, property, reporter and description are filled in from the document; the document is listed with the ticket. See [Tickets and bills from documents](documents.md#actions).

![A ticket made from a document](tickets-from-document.png)

## Working on a ticket {#detail}

![Ticket](tickets-detail.png)

- **Change status:** **Start work** (in progress), **Wait** (for the contractor, the tenant or an approval), **Mark as done**, **Cancel ticket**. Done and cancelled tickets can be reopened.
- **Add comment** adds a note to the **Course** of the ticket, newest first. For tickets from the portal, a comment can be made **Visible to the reporter in the portal**.
- Assign a **Responsible** colleague and a **Contractor**. **Contractor's trade** limits the suggestions to service providers of that trade; the trades are shown next to each name.
- The **Course** records every step with author and time; **History** under the title shows the changes of the ticket data.
- Follow-ups are [tasks](tasks.md) of the ticket.
- **Processes** below the data runs a checklist such as "Repair" on the ticket, see [Processes](processes.md).
- **Picture groups** of the property or unit linked to the ticket – for example the before and after pictures of the repair – are listed on the ticket page; see [Picture groups](properties.md#picture-groups).
- **Documents** at the end of the page holds the photos and files of the ticket, for example the photo of the damage taken by the tenant.

  ![The photo of the damage in the documents of a ticket](tickets-photo.png)

<!-- decision 56 -->

## Ordering a contractor {#order}

**Order contractor** records the order with the access details and the contact person on site and an optional **Cost limit** (at most 10 digits before the decimal point). The order letter is created from the template "contractor order" and can be printed or sent by email; without a cost limit it leaves that line out.

Behind the three dots (**More actions**) you find **Order letter**, **Plan appointment** and **Offer appointments**: **Plan appointment** creates an [appointment](calendar.md#create) with the contractor, **Offer appointments** lets the tenant choose one of several in the portal ([Offering appointments](calendar.md#offer)).

## Contractor link {#contractor-link}

Instead of phoning, the contractor gets a personal link to the order and works through it without an account.

1. Order the contractor (see above), then choose **Send link** in **Contractor link** on the ticket. The order with its link goes to the contractor by email; without an email address **Copy link** lets you send it yourself.
2. On the page of the link the contractor sees address, unit, description, photos, the note and the cost limit and can **Accept order** or **Decline** with a reason.
3. The contractor proposes up to three dates. **Confirm** one: it becomes an [appointment](calendar.md#create) of the ticket, and contractor and reporting tenant get an invitation by email.
4. Messages go both ways: the contractor's appear under **Messages** and in the history; yours go to the contractor by email.
5. **Report done** with a note and up to ten photos sets the ticket to **Waiting**; the reporting tenant sees it in the portal and can answer **Not done**, which puts the ticket back in progress. You close the ticket.
6. **Upload invoice** stores the invoice (PDF or e-invoice) with the ticket and creates a task to record it. An e-invoice is read with **Record as bill** in the menu of the document, see [E-invoices](bills.md#e-invoices).

![The contractor's page on a phone](tickets-contractor-page.png)

Every action of the contractor notifies you (assignee, otherwise the responsible staff). **Renew link** replaces the link – the old one stops working.

**Contact details of the tenant:** the contractor sees name and phone of the reporting tenant only if the tenant ticked "My name and phone number may be passed to the contractor" in the damage report, or if you switch on **Pass the reporter's name and phone to the contractor**. Otherwise the management is the contact.

<!-- requirement 184, decisions 527–530 -->

## Contractor invoice {#bill}

Record the contractor's invoice as a bill and link it to the ticket (**Record bill** on the ticket). The ticket shows the linked bills and their total.

<!-- decision 58 -->

## Good to know {#good-to-know}

- Tickets of archived properties cannot be changed.
- Descriptions and comments may contain personal data; they never appear in log files.
- The defects of a move-out protocol can become tickets with one click.
- A contractor link is valid until 30 days after the ticket is done; a cancelled ticket stops it at once. A forwarded link gives access to this one order until then. If you order another contractor, the link of the previous one stops working.

<!-- requirement 018, requirement 020 -->

- **Notifications:** a new damage report from the portal reaches the responsible user of the property (else everyone who works on tasks); replies reach the assignee of the ticket. See [Notifications](notifications.md#occasions).

## Related chapters {#related}

- [Tours of the pages](getting-started.md#page-tours) – in the help under **Tours of the pages**: this page in a few steps
- [Bills](bills.md)
- [Letters and emails](letters.md)
