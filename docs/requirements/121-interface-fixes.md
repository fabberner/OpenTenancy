# Feature: Interface fixes

- **Phase:** 21 – Usability, history and operation, item 1
- **Status:** Approved (2026-12-01, phase 21); done

## Goal
Eleven small faults found on 2026-12-01 are gone; the interface looks and behaves the same everywhere.

## Users and roles
All users; no change of permissions.

## Flow (main scenario)
1. **Tour in the user menu:** "Start tour" is removed from the user menu (staff and portal). It stays on the help page, and the first-login offer stays.
2. **Letters:** the search field and filters keep the usual distance (16 px) to the tabs above them, as on the other tabbed lists.
3. **Help search:** the focus ring of the search field on the help page is no longer cut off at the sides (the side column clips it today).
4. **Country field:** the selected country shows flag and name on one line, also for long names ("Deutschland", "Vereinigtes Königreich"); a name that does not fit is shortened with "…" and shown in full as tooltip. Same for nationality and language selections.
5. **Language in the toolbar:** the language button shows the flag of the current language (decision 338) instead of the globe, in the staff area and the portal; the globe stays in the phone layout's menu entry.
6. **Ticket list:** the whole row opens the ticket (like properties, contacts and leases), with the link on the number kept for keyboard and screen readers.
7. **Search fields:** every list search uses the rounded search field of the list toolbar. Today the communication timeline (property, unit, contact, lease) uses a filled, square field; all search inputs are checked and aligned.
8. **Favicon:** the tab icon gets a small transparent margin and a slightly smaller key, so browsers do not clip it (Q-21.1).
9. **Cost limit when ordering a contractor:**
   - the form checks the limit as the server does (0 to 9,999,999,999.99, two decimals) and names it: "At most 10 digits before the decimal point.";
   - an empty cost limit is shown as "–" on the ticket instead of an empty line;
   - the order letter leaves the line "Cost limit" out when there is none: a general rule of the letter templates – a line whose placeholders are all empty is left out (today it prints "Cost limit:" with nothing behind and lists the placeholder as missing);
   - the case of Q-21.2 becomes a test once known.

## Edge cases and error cases
- **Country names:** the tooltip shows the full name only when it was shortened.
- **Portal:** items 1, 5 and 7 apply there too.
- **Empty lines in letters:** the new rule applies to all letter templates; a line with text and at least one filled placeholder stays as it is. A placeholder that is empty in such a line is still reported as missing.

## Data
None.

## Acceptance criteria
- [ ] The user menu has no "Start tour"; the help page and the first-login offer still start it.
- [ ] Letters, emails and templates tabs: 16 px between tabs and filter row (visual check, screenshot test).
- [ ] The help search field shows its full focus ring in Chromium, Firefox and WebKit.
- [ ] Country "Deutschland" in the property dialog: flag and name on one line at the dialog's width (E2E measures the height of the trigger).
- [ ] The toolbar language button shows the flag of the current language in staff area and portal.
- [ ] A click anywhere in a ticket row opens the ticket; the number stays a link.
- [ ] All list search fields use the list toolbar's search field (a unit test lists the exceptions: none).
- [ ] The favicon (ICO, SVG) has a margin; checked in Chrome, Firefox and Safari.
- [ ] Cost limit 12345678901 is refused in the form with the message above; empty shows "–"; the order letter without limit has no "Cost limit" line; backend test for the template.

## User documentation
- **Help:** "Getting started" (user menu without tour, tour from the help page), "Tickets" (whole row, cost limit), "Letters" (a line whose placeholders are all empty is left out), screenshots of changed pages.
- **What's new:** "Small improvements" with the visible items.

## Not included
- A new design of the toolbar or the lists (Phase 19 stays).

## Open questions
Q-21.1 (favicon), Q-21.2 (cost limit error), see `phase-21.md`.

## Implementation plan
- `app.html`: remove the menu entry; `language-menu` button with `<pm-flag>`.
- `letters-page`, `help-page`, `flag-option`/country select styles; `ticket-list` row click via `pmRowLink` (as in other lists).
- `communication-timeline.ts`: use `pm-list-toolbar`'s search; a spec that finds `matInput` search fields outside the toolbar.
- `scripts/brand-assets.mjs`: margin in the favicon renders; regenerate icons.
- `ticket-order-dialog.ts`: `Validators.max(9_999_999_999.99)` and message key; `ticket-detail` "–".
- `TemplateRenderer` (letters, ADR-015): drop a line whose placeholders are all without value; those are not reported as missing. Unit tests with the order template, with and without cost limit.
- Tests: unit tests per change, E2E for ticket rows and cost limit, screenshots.
