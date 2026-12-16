# Feature: Notification centre and preferences

- **Phase:** 23 – Notifications, item 1
- **Status:** Implemented (2026-12-03, phase 23); done

## Goal

Staff see what needs their attention in one place – a bell in the header – and decide per occasion whether they also get an email at once, a daily summary or nothing.

## Users and roles

- All staff: their own notifications and preferences.
- Administrators: the organization's defaults for new users.

## Flow (main scenario)

1. **Bell (decision 384):** in the header next to the user menu, with the number of unread notifications; a panel lists them newest first (icon, one line "New reply to ticket T-000002", time, link); "Mark all as read"; a click opens the record and marks it read. Page `/notifications` with all, filter unread/kind.
2. **Preferences (decision 382):** user menu › "Notifications": a table of occasions (requirement 144) × "Email": immediately / daily summary at 7:00 / off; the bell always shows them. Administrators set the defaults in the organization settings; a user's own choice wins.
3. **Daily summary:** one email per user at 7:00 Europe/Berlin with the unread notifications of the last 24 hours, grouped by kind, each with number and link; none if there are none.
4. **Content (decision 383):** emails name only the kind, the number and the link – no titles, texts or names (personal data); the bell inside the app shows the record label as the pages do.

## Edge cases and error cases

- **User deactivated:** no notifications, existing ones kept until deletion of the account.
- **Many notifications at once** (e.g. a dunning run): "immediately" bundles occasions of the same kind within 5 minutes into one email.
- **Email fails:** the outbox retries (ADR-014); the bell is not affected.
- **Retention:** read notifications are deleted after 90 days, unread after 180 (deletion concept).

## Data

- `notification` (tenant-scoped, RLS): `user_id`, `kind`, `record_table`, `record_id`, `label_key`, `params` (jsonb, ids and numbers only), `read_at`, `emailed_at`; audit fields.
- `notification_preference` (tenant-scoped): `user_id` nullable (null = organization default), `kind`, `delivery` (`IMMEDIATE`, `DAILY`, `OFF`).
- Jobs: `NotificationEmailJob` (immediate bundles every minute), `NotificationDigestJob` (07:00), `NotificationCleanupJob` (nightly) – with `LogContext.job`.
- ADR-047: notifications as rows written in the same transaction as the event (outbox pattern like emails), delivered by jobs.

## Acceptance criteria

- [x] Bell count and panel; mark read; page with filter (E2E).
- [x] Preferences per user and organization defaults; the user's choice wins (integration test).
- [x] Immediate bundling, daily summary at 07:00 Berlin time with fixed clock (integration tests with GreenMail); no personal data in the mails (test with `PersonalDataLogGuard`-like check on the mail body).
- [x] RLS coverage for both tables.

## User documentation

- **Help:** new chapter "Notifications" (bell, preferences, summary, what the emails contain), "Organization settings › Notifications".
- **What's new:** "Notifications in the app and by email".
- **Website:** feature list.

## Not included

- Push notifications to phones (apps); SMS.

## Open questions

None.

## Implementation plan

- Module `notifications` (`NotificationService.notify(kind, record, recipients)`), REST `/api/v1/notifications`, `/api/v1/me/notification-preferences`, `/api/v1/organization/notification-defaults`.
- Changesets for both tables; email templates (de/en) through the existing `EmailSender`.
- Frontend: `core/notifications/bell.ts` (polls every 60 s while the tab is visible), page and preferences dialog.

## Implementation notes (2026-12-03)

- **Data:** no `label_key` column – the kind names the text (`notifications.kinds.<KIND>`), the parameters fill it in; the table has no audit log (delivery state, ADR-047), the preferences have.
- **Built-in defaults:** new tickets, requests and replies right away; tasks, statement deadlines and arrears in the daily summary.
- **Bundling:** an immediate email waits until no new notification of the user came for a minute, at most five minutes after the first.
- **Emails:** tested through the outbox rows (`NotificationIntegrationTest`) rather than GreenMail; the outbox delivery itself is covered by the email tests.
- **First occasion:** new damage reports from the portal (`TICKET_NEW`), so the bell is useful from this item on; the other occasions follow with requirement 144.

## Change 2026-12-07 (decision 508)

- **Number at the bell:** on the user's request the number of unread notifications lies in front of the bell (above the icon and its state layer) with a ring in the colour of the header, instead of partly behind the bell.
