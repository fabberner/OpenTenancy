# Phase 23 – Notifications (phase run)

- **Status:** Approved (2026-12-02, decisions 380–386); starts after phase 22 without further questions (decision 390).
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** emails and an in-app bell when new tickets, requests, replies or due dates need attention – configurable per user – for staff and portal users; a guide for sending services (Mailgun and alternatives) with a test email. Today only portal users get two kinds of email (decision 95); staff get none.

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `143-notification-centre.md` – notifications as rows, bell, preferences, daily summary | phase 22 | ADR-047 |
| 2 | `144-staff-notifications.md` – five occasions and their recipients | 1 | – |
| 3 | `145-portal-notifications.md` – three new portal occasions, portal bell | 1 | – |
| 4 | `146-email-providers.md` – provider guide, test email, installer presets | – | – |

- **Order:** the centre first, because the occasions write into it; the guide last, it is independent.

## Stop points
None beyond the usual ones.

## Cross-cutting
- **GDPR:** emails carry kind, number and link only; notifications store ids, not texts; read notifications are deleted after 90 days, unread after 180.
- **Operation:** the jobs log through `LogContext.job`; sending errors as WARN without addresses.

## Decisions taken on 2026-12-02
| # | Item | Decision |
|---|---|---|
| 380 | 2 | Staff occasions: new ticket or request from the portal, new reply, task due tomorrow or overdue, statement deadline in 4 weeks, rent arrears after a dunning run. |
| 381 | 2 | Recipients: the responsible person of the ticket, property or task; none set: all users with the matching permission. |
| 382 | 1 | Delivery per user and occasion: immediately, daily summary at 7:00 or off; the administrator sets the defaults, default "daily summary". |
| 383 | 1, 3 | Emails name kind, number and link only – no titles or texts. |
| 384 | 1 | A bell in the header lists the notifications with "read" state, also without email. |
| 385 | 3 | Portal occasions added: reply to a request or damage report, new letter, request for meter readings; each can be switched off in the profile. |
| 386 | 4 | No provider-specific code: Mailgun, Brevo, Mailjet, Amazon SES and Postmark are connected through SMTP; a guide with EU regions and a test email instead. |

## Open questions
All answered on 2026-12-02.
