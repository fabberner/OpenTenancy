# Feature: Portals like the staff app

- **Phase:** 22 – One interface and global search, item 5
- **Status:** Approved (2026-12-02, phase 22); done

## Goal
Tenant and owner portals look and work like the staff app – same header, same cards and lists, same detail pages – and are easy to use on phones.

## Users and roles
Tenants, owners, members of an advisory board; staff see the same pages in the portal preview.

## Flow (main scenario)
1. **Header:** logo of the organization (or OpenTenancy), portal name, then – like the staff app – search (requirement 141), language button with flag and name, user menu with profile and sign-out.
2. **Phone navigation:** a bottom bar with four labelled destinations (tenant: Home, Documents, Damage reports, Requests; owner: Home, Documents, My properties, Requests) and "More" (meter readings, profile, help, sign-out) instead of the scrolling icon bar. Tablets and desktops keep the top tabs, with labels.
3. **Way back:** "← <parent page>" with its name, as in the staff app (requirement 133).
4. **Cards and lists:** the portal pages use `pm-info-card`, `pm-empty-state` and the list rows of the staff app; the owner page "My properties" shows each unit and each association as a card in one grid; "Development" becomes a button in the header of that page.
5. **One detail page for requests and damage reports:** the portal and the staff app show the same parts (data card, request text, messages with the same bubbles, attachments) from a shared component; only the actions differ.

## Edge cases and error cases
- **Owner who is also a tenant:** the bottom bar shows the tenant set plus "My properties" under "More".
- **Very small phones (< 360 px):** labels shrink to 11 px; nothing scrolls sideways.

## Data
None.

## Acceptance criteria
- [ ] Portal header matches the staff header (screenshot test, both portals, light and dark).
- [ ] Phones: bottom bar with labels and "More"; all destinations reachable (E2E `@mobile`).
- [ ] Request and damage report detail use the shared component in both apps (unit test of the component, E2E in both).
- [ ] Owner "My properties": cards in one grid; axe green.

## User documentation
- **Help:** "Tenant portal" and "Owner portal" (navigation on phones, header), all portal screenshots incl. `.mobile.png`; "Portals for staff" (same detail page).
- **What's new:** "Portals in the look of the app, with a bar at the bottom on phones".

## Not included
- New portal functions beyond those of items 6 and 10.

## Open questions
None.

## Implementation plan
- `pages/portal/portal.ts`: header from the staff shell parts (`language-button`, `user-menu`); `portal-bottom-nav.ts` below 600 px.
- Shared `core/conversation/request-thread.ts` (data, text, messages, attachments) used by `portal-request-page`, `portal-ticket-page`, `requests/request-detail-page`, ticket detail.
- Owner pages on `pm-info-card` grid.

## Implementation notes (2026-12-03)
- **Header:** logo and portal name, then language, user menu and sign-out in the order of the staff app.
- **Phones:** below 600 px the portal renders a bar at the bottom instead of the tabs (one of the two, so the `portal-nav-…` test ids stay unique): tenants Home, Documents, Damage reports, Requests; owners Home, Documents, My properties, Requests; the rest under "More" (a menu above the bar).
- **Way back:** the portal pages use `pm-page-header` ("← Requests", "← Damage reports", "← Home", "← My properties").
- **My properties:** `pm-info-card` per unit, association and the statements in one `.tiles` grid; "Development" as header action; `pm-empty-state` without ownership.
- **One thread:** `core/conversation/message-thread.ts` shows the messages of a request in both apps (own messages on the right). Deviation: tickets keep their own lists – the staff ticket shows the whole course of events, the portal only the comments for the reporter – so only requests share the component.
- **E2E:** two tests clicked a row before the search had reached the address, and the search navigation undid the click; they now wait for the address.
