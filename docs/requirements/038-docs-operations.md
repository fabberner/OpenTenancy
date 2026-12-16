# Feature: Documentation – operations and communication

- **Phase:** 7 – User documentation, item 6
- **Status:** Done

## Goal
A new user can work with the dashboard, tasks and tickets, order contractors and write letters and emails, also as serial letters.

## Chapters
| Chapter (id) | Sections |
|---|---|
| `dashboard` | tiles and their meaning (vacancy, open items, payments to check, tickets, tasks, deadlines), property filter, links to the lists |
| `tasks` | own and unassigned tasks, generated tasks, recurrence of maintenance tasks, completing |
| `tickets` | recording, status and history, reporter, urgent, photos, contractor order with cost limit, contractor invoice, tickets from the tenant portal |
| `letters` | templates and placeholders, shipped templates, own templates, single letter, email with PDF, serial letters, archive and delivery status |

## Good to know (special cases and decisions to document)
- Dashboard: one for all roles; vacancy counts apartments and commercial units without an activated lease today, parking spaces separately; lost base rent; deadlines of the next 60 days (decisions 68, 69; requirement 021).
- Generated tasks (statement deadline, meter calibration, maintenance, lease end, consent deadline) are created daily, without assignee; only maintenance tasks recur, from the completion date (decisions 51, 53, 54).
- Ticket status NEW, IN_PROGRESS, WAITING, DONE, CANCELLED with full history; done or cancelled tickets must be reopened before changes (decision 56).
- Contractor orders from the template with optional cost limit; contractor invoices are bills linked to the ticket (decision 58).
- Templates: plain text with allowed placeholders, fixed layout; shipped templates cannot be deleted, only deactivated or reset (decisions 59, 60).
- Email: one mail server per installation, sender name and reply-to per organization; PDF attachment, never form content in the email body; no tracking; letters without email address go by post (decisions 61–63).
- Serial letters to all or selected current leases of a property (decision 64).
- Permissions: tasks for everyone except READONLY; tickets and templates per the matrix of requirement 022 (decisions 52, 71).

## Screenshots (both languages)
Dashboard with property filter, task list "my tasks", ticket detail with history, contractor order dialog, template editor with placeholders, letter preview, serial letter selection, email delivery status.

## Context help
Dashboard, tasks, ticket list and detail, letters, template editor.

## Implementation plan
As in requirement 034: chapters from requirements 017–019, 021 and the decisions above; list of all placeholders generated from the template whitelist (so it stays complete); screenshot scenarios in `frontend/help-screenshots/operations.spec.ts`; `HelpLinkComponent` in the listed pages; glossary terms.

## Acceptance criteria
- [x] Dashboard, tasks, tickets and letters are described in both languages with screenshots.
- [x] The placeholder list matches the placeholders the program allows (checked by a test).
- [x] Every special case listed above appears under "Good to know" with its source comment.
- [x] The "?" buttons of the listed pages open the matching sections.

## Implementation notes
- Chapters `dashboard` ("Overview"), `tasks`, `tickets` and `letters` ("Letters and emails") in both languages; the Overview's "?" button now opens "Overview" › "The tiles" instead of "Getting started".
- The placeholder tables of "Letters and emails" are generated from the UI texts `letters.placeholders` (which explain the whitelist of `Placeholders.java`); `help-content.spec.ts` checks that both languages list exactly these placeholders.
- Permissions as implemented: tasks `TASK_WRITE` (all except read-only), tickets `MASTER_DATA_WRITE`, letters and emails `LETTER_WRITE` (incl. accountants), templates `TEMPLATE_WRITE` (administrators, property managers).
- **Finding:** in the letter dialogs subject and text stood squeezed side by side and the hint below the text lost its placeholder part; fixed in its own pull request (#75).
- "?" buttons on the task, ticket list, ticket and letter pages.

## Not included
Mail server setup (installation topic, not user help).
