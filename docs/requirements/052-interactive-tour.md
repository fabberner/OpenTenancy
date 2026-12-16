# Feature: Interactive tour

- **Phase:** 8 – Usability and quality, item 11
- **Status:** Approved; done

## Goal
New users see many menu items and do not know where to start. A short interactive tour on the first login points at the important places of the application; it can be skipped and started again later from the help (decision 125 noted it for later).

## Users and roles
- Staff tour: all staff users; steps for settings only for administrators.
- Portal tour: tenants and owners.

## Flow (main scenario)
1. After the first login a dialog asks "Take a short tour?" – **Start tour** / **Not now** / **Don't show again**.
2. **Staff tour** (Q20), about 8 steps, each highlighting an element with a short text and "Next", "Back", "Skip": navigation; dashboard key figures; search and filter bar of a list; a detail page with tabs; tasks badge; help button (`pm-help-link`); user menu (language, logout); settings (administrators).
3. **Portal tour**, about 4 steps: my lease/units; documents; report damage (tenants) / statements (owners); profile and notifications.
4. Finishing or skipping marks the tour as seen; "Not now" asks again at the next login.
5. The help start page and the user menu have **Start tour**.
6. **Every start adapts to the current display** (answered 2026-11-25): the layout is determined when the tour starts – **phone** (< 600 px), **tablet** (600–1,239 px), **desktop** (≥ 1,240 px). Each layout has its own step list and placement: on phones the steps are bottom sheets and the navigation drawer is opened for its step; on tablets the popovers are placed below/above the element and the navigation drawer is opened as on phones if it is collapsed; on desktops popovers sit beside the element. Rotating or resizing during the tour recomputes the layout and continues at the same step.

## Edge cases and error cases
- A step's element is not visible (permission, narrow screen with collapsed navigation): the step is skipped or shown centred without highlight.
- The language is switched during the tour: the tour restarts in the new language at the current step.
- E2E tests and help screenshots: the tour is disabled (users marked as "seen" in the demo data, and a URL/config flag for the test runs).

## Data
**User (`app_user`) and portal account:** `tourSeenAt` (timestamp, null = not seen), `tourPostponed` (boolean).

## Implementation plan
- **Library:** driver.js (MIT, ~5 kB gzip), loaded lazily when the tour starts; added to the license check (item 9).
- **Backend:** columns on `app_user` and `portal_account`; `PUT /me/tour` and `PUT /portal/me/tour` (`{ state: SEEN|POSTPONED }`); returned in `/me`.
- **Frontend:** `core/tour/tour.service.ts` (steps per audience and per layout with `data-tour` attributes on the target elements, layout from the CDK `BreakpointObserver` at start and on change, texts via Transloco `tour.*`), start dialog after login, menu and help entries; styling with the theme tokens (light and dark).
- **Tests:** Vitest for step filtering by permission, visibility and layout (phone/tablet/desktop step lists); backend: state per user and per portal account; E2E: first login shows the dialog (a fresh demo user without "seen"), skip marks as seen, "Start tour" from the help shows step 1; the tour started at phone and at desktop viewport size shows the respective first steps and placement.

## Implementation notes
- Changeset `0068`: `tour_seen_at`, `tour_postponed` on `app_user` and `portal_account`; `GET /me` and `GET /portal/me` return `tour` (NEW, POSTPONED, SEEN); `PUT /me/tour` and `PUT /portal/me/tour` set it – `NEW` offers the tour again (added for tests and support).
- driver.js 1.10.2 (MIT; newer versions were less than two weeks old), loaded on start; its CSS is part of the global styles with overrides in the theme tokens (light and dark). Users with "reduced motion" get no animation.
- `core/tour/tour-steps.ts` holds the step lists per audience and layout (phone < 600 px, tablet < 1,240 px, desktop) – pure and unit-tested; `TourService` navigates to the page of a step, opens the drawer on phones (`NavigationDrawer`), waits for the element and shows it centred if it is missing; resizing across a layout or switching the language restarts at the same step.
- The offer comes after the session is known; "Not now" is remembered on the server (asked again at the next login, not on a reload of the same browser session).
- User menu: the user's name in the toolbar is now a menu with **Start tour** (staff and portal); the help has **Start tour** above the search. The staff navigation lies over the page on phones (from requirement 049).
- Deviation: the demo users are not marked as "seen" – otherwise the tour could not be tried with them; tests and help screenshots switch the offer off with the browser storage (`pm.tour = off`, Playwright storage state), the tour E2E test runs without it.
- Fixed during the implementation: Transloco looped when the progress text was translated with the driver.js placeholders as parameters.

## Acceptance criteria
- [x] The first login of a staff user or portal user offers the tour; skipping or finishing hides it on all devices.
- [x] The tour can be started again from the help and the user menu.
- [x] Every start from the help or the user menu uses the steps and placement of the current display (desktop, tablet, phone); steps adapt to permissions; texts in German and English.

## User documentation
Getting started: "Tour" `{#tour}`; portal chapters: one sentence each; "What's new" entry.

## Not included
Tours per feature (e.g. a utility statement walkthrough), videos, tracking which steps users read.

## Open questions
Q20 – see `phase-8.md`.
