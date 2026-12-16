# Notifications

The bell at the top right tells you what needs your attention: new damage reports and requests from the portal, replies, due tasks, statement deadlines and rent arrears. You choose for each occasion whether you also get an email right away, a daily summary or no email.

## Who may do it {#permissions}

Every staff member sees their own notifications – and only those about records their role may work on: a reader gets none for tickets, for example. Administrators set the organization's defaults for the emails.

<!-- requirement 143, decisions 382–384 -->

## The bell {#bell}

![The bell with its panel](notifications-bell.png)

1. The number on the bell is the number of unread notifications. It is updated every minute while the page is open.
2. Click the bell to see the latest notifications, newest first; unread ones are in bold.
3. Click a notification to open the record – the ticket, the request, the tasks. It is then read.
4. **Mark all as read** in the panel or on the page clears the number.
5. **All notifications** opens the page **Notifications** with all of them; **Show** › **Unread only** and **Occasion** filter the list.

## Emails {#emails}

![The choice per occasion](notifications-preferences.png)

1. Open your menu at the top right (your name) › **Notifications**, or **Notifications** on the page of the same name.
2. Choose per occasion: **Immediately** – an email within a few minutes; **Daily summary** – one email at 7:00 with everything since the last summary; **Off** – the bell only.
3. Click **Save**.

Occasions that come together within a few minutes are sent in one email, e.g. "3 new tickets".

## Defaults of the organization {#defaults}

Administrators open **Settings** › **Organization** › **Default notifications** and choose the same way. The defaults apply to every user who has not chosen otherwise; a user's own choice always wins.

## Occasions {#occasions}

| Occasion                                            | Who gets it                                                                      | Email by default |
| --------------------------------------------------- | -------------------------------------------------------------------------------- | ---------------- |
| New tickets from the portal                         | the responsible user of the property; none set: everyone who works on tasks      | immediately      |
| Replies in tickets                                  | the assignee of the ticket; none: as above                                       | immediately      |
| New requests from the portal                        | the responsible user of the property; none set: everyone who decides requests    | immediately      |
| Replies in requests                                 | as new requests                                                                  | immediately      |
| Tasks due tomorrow                                  | the assignee; none: the responsible user of the task's property                  | daily summary    |
| Overdue tasks (once, the day after the due date)    | as above                                                                         | daily summary    |
| Utility statement deadlines (four weeks ahead)      | the responsible user of the property; none set: everyone who prepares statements | daily summary    |
| Rent arrears after the dunning run                  | the responsible user of the property; none set: everyone who works on accounting | daily summary    |
| New documents in the document inbox (Paperless-ngx) | everyone who may see the document inbox (only with a Paperless-ngx connection)   | immediately      |
| Automatic export failed                             | all administrators                                                               | immediately      |
| Technical problems                                  | all administrators                                                               | immediately      |
| Email not delivered                                 | who sent the email, otherwise the responsible user of the property               | immediately      |
| Invitation not delivered                            | all administrators                                                               | immediately      |
| Export or import failed                             | who started it                                                                   | immediately      |
| Online confirmation expired                         | who sent it                                                                      | immediately      |
| Owner reports by post                               | everybody who edits master data                                                  | daily summary    |
| Consumption information by post                     | everybody who edits master data                                                  | daily summary    |

The author of a reply is never notified, and only users whose role may work on the record get a notification. The daily occasions are checked at 6:00, once per day.

## Good to know {#good-to-know}

- **Without names:** the emails name only the occasion, the number (e.g. T-000012) and the link – no titles, texts or names of tenants. You see the details after logging in.
- **Your own actions** never notify you.
- **Deactivated users** get no notifications.
- **Deletion:** read notifications are deleted after 90 days, unread ones after 180 days.
- Emails go through the outbox of the organization like letters; if sending fails, it is tried again. See [If an email is not delivered](letters.md#undelivered).

<!-- decision 383 -->

## Legal background {#legal}

The emails leave the application, so they contain no personal data of tenants or owners (Art. 5(1)(c) GDPR, data minimisation); notifications are deleted after the periods above. This is not legal advice.

## Related chapters {#related}

- [Tickets](tickets.md)
- [Organization](organization-settings.md)
- [Users and roles](users-and-roles.md)
