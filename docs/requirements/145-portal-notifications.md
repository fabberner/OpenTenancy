# Feature: More portal notifications

- **Phase:** 23 – Notifications, item 3
- **Status:** Implemented (2026-12-03, phase 23); done

## Goal
Tenants and owners learn by email of replies, new letters and requests for meter readings, and switch each kind off in their profile.

## Users and roles
Tenants and owners with a portal account.

## Flow (main scenario)
1. **Existing (decision 95):** new shared document, status change of a damage report.
2. **New (decision 385):** reply of the management to a request or damage report; new letter in the portal (requirement 136); request for meter readings (with the due date).
3. **Profile:** the portal profile lists all five kinds with a switch each (on by default); the existing switches move into this list.
4. **Content:** as today – no content, only that something new is in the portal, with a link (decision 383).
5. **Bell in the portal:** the same bell as in the staff app (requirement 143) for portal users.

## Edge cases and error cases
- **A letter and the statement in one run:** one email "2 new documents".
- **Portal account without email confirmed:** no email; the bell still shows it.

## Data
Portal preferences in the existing portal notification settings (new kinds; changeset adds columns or rows).

## Acceptance criteria
- [x] Each new kind sends one email and can be switched off (integration tests with GreenMail).
- [x] Portal bell shows the same occasions (E2E tenant).

## User documentation
- **Help:** "Tenant portal › Notifications", "Owner portal › Notifications" with the new list and screenshot.
- **What's new:** "More notifications in the portal".

## Not included
- Notifications to contacts without a portal account (they get letters).

## Open questions
None.

## Implementation plan
- `PortalNotifications` gains the three kinds; calls in the message services, `LetterService` (requirement 136) and the meter reading request service.
- Portal profile page: list of switches; portal bell reuses `core/notifications/bell.ts`.

## Implementation notes (2026-12-03)
- **Bell:** the `notification` table of requirement 143 holds the rows of portal accounts too (`portal_account_id` instead of `user_id`, changeset 0120); the portal bell lists the latest eight, without a page of its own.
- **Kinds:** document, letter, status (damage report, request decision, subsidy binding), reply (damage report comment visible to the reporter, request message) and meter readings; each has its email switch (`notify_replies`, `notify_letters`, `notify_readings` new, on by default). Request decisions stay under the switch of damage reports and requests.
- **One email per action:** the emails of one transaction are collected and sent before the commit, one per person ("n new messages"). The reading request email does not name the due date (no content in emails, decision 383).
- **Emails** are tested through the outbox rows (`PortalNotificationIntegrationTest`) rather than GreenMail.
- **Demo data:** changeset 0121 gives the demo tenant two notifications.
