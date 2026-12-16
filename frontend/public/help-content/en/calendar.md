# Calendar and appointments

Handovers, repair visits, viewings and meter readings are appointments with people inside and outside the management. OpenTenancy keeps them with participants and invitations, shows them in the **Calendar** together with due tasks and inspections, and passes them to your calendar app if you like. Tenants choose offered appointments in the portal.

![Calendar](calendar-month.png)

## Who may do this? {#permissions}

Everyone except read-only creates, changes and cancels appointments and offers appointments to tenants. Read-only sees the calendar. Every staff member can subscribe to their own calendar.

## The calendar {#calendar}

**Calendar** in the main menu shows a month or a week. **Mine** shows only the appointments you take part in, **All** everybody's; your due [tasks](tasks.md) and the due [inspections](inspection-plan.md) are added. The filter **Property** limits to one property. On a phone the days with entries are shown as a list.

![The calendar in the week view](calendar-week.png)

A click on an appointment opens it; tasks and inspections lead to their list.

## Creating an appointment {#create}

![A new appointment](calendar-dialog.png)

1. **New appointment** in the calendar – or **Plan appointment** on a [lease](leases.md#detail), [unit](units.md#unit-page), [property](properties.md#detail), [inspection](inspection-plan.md#plan), [handover protocol](handover-protocols.md#fill-in) or [ticket](tickets.md) – title, place and participants are filled in: the address of the property, the current tenants of a lease or handover, the contractor of a ticket or inspection.
2. Enter **Title**, **Date**, **From** and **To** (or **All day**) and the **Place**.
3. Choose the **Staff** and **Contacts** taking part.
4. **Invite contacts by email with a calendar file** sends the contacts an invitation with an `.ics` file their calendar takes over. Contacts without an email address are named after saving – call them. When you open the appointment again, they are marked "not invited (no email)".

If a staff member or contact taking part already has another appointment at that time, the dialog shows a hint such as "Overlaps: 10:00–11:00 Heating maintenance (Max Muster)". You can still save – overlaps are allowed.

Staff taking part get a notification. When you change the time or place, invited contacts get an update; **Cancel appointment** sends them a cancellation.

To tell all tenants of the house about an appointment – a meter reading, for example – open it and choose **Inform tenants**: a [circular](circulars.md#create) is prepared with date, times and place.

<!-- decisions 482, 483, 493; requirement 216, decision 615 -->

## Offering appointments {#offer}

![Offering appointments](calendar-offer.png)

Instead of agreeing on a time, offer the tenants several time slots:

1. **Offer appointments** on a ticket, on an open [request](requests.md#review) of a tenant, on a draft [handover protocol](handover-protocols.md#fill-in) (menu **More actions**) or in the lease (tab **Meters**, section **Offers of appointments**). An offer from a request or handover protocol stays linked to it.
2. Choose the **Lease** (on a ticket), title and place, and add up to 10 **Time slots**.
3. **Send offer**: the tenants get a notification in the portal and choose one. The appointment then appears in the calendar, you are notified, and the tenants get a confirmation with a calendar file.

Up to 24 hours before, tenants can cancel the appointment in the portal; the offer is open again then. **Withdraw** ends an open offer.

<!-- decision 486 -->

Viewing dates of [re-letting](reletting.md#viewings) appear as appointments of the unit; applicants book them through their personal link. <!-- requirement 180 -->

## Subscribing to the calendar {#subscribe}

In the user menu › **Subscribe to calendar** › **Create address** you get a secret address. Add it in Outlook ("Add calendar › From Internet"), Google Calendar ("From URL") or Apple Calendar ("Calendar Subscription"). Your calendar then shows your appointments, your due tasks, the owners' meetings and the inspections you are responsible for – three months back and twelve months ahead.

- The address is shown only once. **Renew address** creates a new one and the old one stops working; **Remove subscription** ends it.
- The subscription is read only; changes in your calendar app do not come back.
- Calendar apps refresh subscriptions on their own schedule, Google sometimes only once a day.

<!-- decisions 484, 487; ADR-052 -->

## Good to know {#good-to-know}

- The entries of the subscription name occasion and object, no names of tenants. You write the title of an appointment yourself – better leave names out there.
- Times are German time (Europe/Berlin), also across the change of summer time.
- Appointments without participants appear under **All** only.
- Deleting a property, unit, lease, inspection or draft handover protocol cancels its upcoming appointments: the confirmation names how many, invited contacts get a cancellation and staff taking part a notification. Past appointments stay as history. Open offers of a deleted handover protocol are withdrawn.

<!-- decision 485, requirement 177 -->
<!-- requirement 216, decision 614 -->

## Legal background {#legal}

The address of the subscription is access to appointments with addresses of the properties. Do not pass it on; whoever knows it needs no password. Personal data of tenants is therefore not part of the subscription (Art. 5 (1) (c) GDPR, data minimisation). This is not legal advice.

## Related chapters {#related}

- [Tickets](tickets.md)
- [Tasks](tasks.md)
- [Inspection plan](inspection-plan.md)
- [Notifications](notifications.md)
- [Circulars](circulars.md)
