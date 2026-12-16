# Feature: One tour through all main pages

- **Phase:** 22 – One interface and global search, item 10
- **Status:** Approved (2026-12-02, phase 22); done

## Goal
New users get one tour at the start that walks through all main pages, instead of a short general tour plus page tours hidden in the help buttons.

## Users and roles
All staff; portal users keep the portal tour, which gets the new header and bottom bar (item 5).

## Flow (main scenario)
1. **Start tour (decision 370):** offered at the first login as today and started from the help page and the user menu's help entry. It goes through the main pages in the order of the navigation: dashboard → properties (list, a property with its groups and notes) → contacts → leases (a lease with finances) → accounting (tabs) → utility statements → tickets → letters → tasks → search (item 11) → help → settings (administrators). Each page has 2–4 steps; the steps of the seven page tours are reused.
2. **Progress and chapters:** the popover shows "Properties · 3 of 28"; the user can skip to the next page ("Next page") or end the tour; the tour remembers where it was ended and offers to continue.
3. **Help buttons:** the "?" of a page opens the help again directly (no menu); the help page lists "Tour from the start" and – for those who want one page only – the page tours.

## Edge cases and error cases
- **No data** (new organization): steps that need a record are skipped; the page is still shown with its empty state.
- **Missing permission:** pages and steps the user cannot use are left out.
- **Phones:** the tour uses the bottom sheet and opens the navigation drawer where needed (as today).

## Data
`app_user.tour_progress` (text, nullable): the id of the last step shown, to continue (changeset).

## Acceptance criteria
- [ ] The tour visits all listed pages for an administrator; a READONLY user gets no settings and no write steps (E2E).
- [ ] Ending and starting again offers "Continue at Leases" (E2E).
- [ ] `pm-help-link` is a plain link again; page tours start from the help page only.

## User documentation
- **Help:** "Getting started › Tour" rewritten, screenshots; the seven chapters lose the "Tour of this page" line.
- **What's new:** "One tour through the whole application".

## Not included
- Videos; tours for the portals beyond the existing one.

## Open questions
None.

## Implementation plan
- `tour-steps.ts`: `STAFF` becomes a list of chapters, built from the page tour definitions; `TourService` navigates between pages, keeps progress, "Next page".
- `help-link.ts`: back to a link; help page keeps the page tour menu.
- Changeset `NNNN-tour-progress.xml`; `/me/tour` endpoint extended.

## Implementation notes (2026-12-03)
- **Steps:** `tour-steps.ts` builds the staff tour from chapters (start, dashboard, properties, a property, contacts, a lease, accounting, utility statements, tickets, letters, tasks, help, settings for administrators, done); page chapters reuse the page tour steps with `entry`, so the tour opens the page itself (a detail page with the first record). Deviation: no search chapter yet – it follows with item 11.
- **Service:** steps of a page that are not shown (no data, no permission) are passed over; the popover shows "<chapter> · n of m"; "Next page" (`tour-next-page`) jumps to the next chapter; ending before the last step stores the step (`app_user.tour_progress`, changeset `0117-tour-progress`, `progress` in `PUT /me/tour`, `tourProgress` in `GET /me`) and the help offers "Continue the tour at …".
- **Help button:** `pm-help-link` is a plain link again; the page tours start from the help page only.
- **Tests:** unit tests of the chapters; E2E of the start tour (chapters, next page, continue), the page tours from the help page and a READONLY user; `TourIntegrationTest` for the progress.
