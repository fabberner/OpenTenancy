# Feature: Staff area on the phone

- **Phase:** 20 – Mobile apps, item 2
- **Status:** Implemented (2026-12-01, decisions 344–352); done

## Goal
- **Today:**
  - The portal is designed for phones and tested there (`@mobile`).
  - The staff area works on a phone but is made for the desk: wide tables scroll sideways, dialogs are cramped, and some toolbars wrap untidily.
- **Afterwards:** the tasks staff do on the way work well on a phone:
  - see the overview, tasks, tickets and requests;
  - look up a property, unit, lease or contact and call or email them;
  - take photos for a ticket, a handover or a property;
  - record a meter reading.

## Users and roles
Staff on phones (all roles, with their permissions); the portal stays as it is.

## Flow
1. **Lists on narrow screens (below 600 px):**
   - Tables of the main lists show each row as a compact card: name as title, two or three facts, status. This applies to properties, contacts, leases, tasks, tickets, requests and documents.
   - Other tables scroll sideways inside their card, as today.
2. **Dialogs on phones** fill the screen, with the actions at the bottom in reach of the thumb.
3. **Detail pages:**
   - The header actions collapse into a "more" menu.
   - Tabs scroll; facts are listed one below the other.
4. **Phone numbers and email addresses** of contacts are links (`tel:`, `mailto:`); addresses open in the map app of the device (`geo:` or Apple Maps) – only for users who may see them.
5. **Photos:**
   - Uploads of pictures (ticket, handover, property, documents) offer the camera directly (`accept="image/*"` with `capture`), besides the gallery.
   - They upload one after the other with a progress bar.
6. **Touch targets:** at least 44 × 44 px for the actions on phones (WCAG 2.5.5 level AAA, as in the portal).

## Edge cases and error cases
- **Tablets (iPad) in landscape** use the desktop layout; portrait below 600 px uses the phone layout.
- **Personal data:** phone and map links appear only where the contact detail is shown today (`PERSONAL_DATA_READ`).
- **Large tables** (statement runs, DATEV, reports): they stay tables with sideways scrolling. They are desk work and get no card view.

## Data
None.

## Acceptance criteria
- [x] At 390 × 844 px no page of the staff area scrolls the whole page sideways (E2E over the main pages, phone viewport).
- [x] The main lists show cards on phones and tables on wider screens.
- [x] Dialogs fill the screen on phones.
- [x] Phone, email and map links on the contact page; camera offered for pictures.
- [x] axe checks of the main pages on a phone viewport pass; touch targets ≥ 44 px (test over the action buttons).
- [x] `@mobile` E2E tests in Chromium (Pixel) and WebKit (iPhone) for the staff flows: overview, task done, ticket with photo, meter reading.

## User documentation
- **Help:** chapter "On phone and tablet" (item 1) with a section on working in the staff area; phone screenshots (`mobile: true`) for the overview, a list, a ticket with a photo.
- **What's new:** together with item 1.

## Not included
- A separate mobile navigation (bottom bar) – the side menu stays, as in the portal.
- Offline work.

## Open questions
Q-L1, see `phase-20.md`.

## Implementation plan
- **Shared pieces:**
  - a `pm-list-cards` view of a `PagedList` for narrow screens (template per list: title, facts, status);
  - a phone breakpoint signal in `core/layout`;
  - global dialog styles for phones (full screen, sticky actions);
  - a "more" menu component for header actions;
  - `ContactLinks` for tel/mailto/maps.
- **Pages:** the seven main lists, the detail pages of property, unit, lease, contact, ticket and task, and the upload dialogs.
- **Tests:** E2E with phone viewports (no horizontal scroll, cards, dialogs, axe), unit tests for the shared pieces.

## Implementation notes (2026-12-01)
- **Toolbar:** below 600 px the staff toolbar shows only symbols (menu, logo with name, language, picture, logout), as the portal does; the user's name and the current language stay in the buttons' accessible names. This was the cause of sideways scrolling on every page.
- **Cards:** the directive `pmPhoneCards` (`core/layout/phone-cards.ts`) on the seven main tables copies each column's header into its cells (`data-label`), marks the title column and the columns left out on phones; the global styles turn rows into cards below 600 px. Explicit `role` attributes keep the table semantics for screen readers. Wider screens keep the table unchanged. Instead of a separate `pm-list-cards` component, so sorting, paging and the row templates stay one.
- **Other tables** scroll sideways inside their card.
- **Dialogs** fill the screen below 600 px; content scrolls, the actions stay at the bottom; buttons are at least 44 px high.
- **Contacts:** phone numbers are `tel:` links; addresses get a map button on iPhone/iPad (Apple Maps) and Android (`geo:`), none at the desk, so no address goes to a map service from a computer.
- **Camera:** already offered before this item – the picture gallery has "Take photo" (`capture`), handover protocols capture per room, and the phones' file pickers offer the camera for image inputs; nothing changed.
- **Deviation:** the header actions of detail pages wrap below the title instead of collapsing into a "more" menu; after the toolbar fix all actions fit and stay one tap away.
- **Tests:** `e2e/staff-phone.spec.ts` (@mobile): no sideways scrolling over the main and detail pages, cards, axe on a phone, a task in a full-screen dialog, a meter reading, a ticket comment and a photo with the camera input, the call link; unit tests for the cards and the contact links.
