# Feature: Automatic logout after inactivity

- **Phase:** 19 – Design and usability, item 6
- **Status:** Implemented (2026-12-01); done

## Goal
- **Today:** the frontend renews its tokens silently as long as a tab is open (refresh token, `silentRenew`). A forgotten tab therefore stays logged in until Keycloak's maximum session of 10 hours. Keycloak's idle timeout of 30 minutes only applies when no tab is open.
- **Afterwards:** after 30 minutes without activity the user is logged out (decision 309), with a warning shortly before. The time is configurable per organization and applies to staff and the portal.

## Users and roles
- **ADMIN:** sets the time in the organization settings (tab "Organization" of item 2), with the existing permission for organization settings.
- **All users:** are logged out after the time; they can stay logged in from the warning.

## Flow
1. **Activity:**
   - Activity means keyboard input, mouse clicks, touch or scrolling in any tab of the application in this browser.
   - Mouse moves alone don't count (Q-L1); the time does not run down while the user is typing in a long form.
   - The tabs share the last activity (`BroadcastChannel`, fallback `localStorage` event), so working in one tab keeps the others alive.
2. **Warning:**
   - 60 seconds before the end, a dialog shows "You will be logged out in 0:59 because of inactivity" with a countdown and the buttons "Stay logged in" (default) and "Log out now".
   - The countdown is announced to screen readers once, not every second (`aria-live` only at the start and at 10 seconds).
3. **Logout:**
   - At the end the frontend logs out at Keycloak (end session), so the session is gone on the server too.
   - It shows the login page with the message "You were logged out after N minutes of inactivity."
   - After logging in again, the user returns to the page they were on (existing return URL handling).
4. **Setting:**
   - Organization settings › "Automatic logout after … minutes": 5–480, default 30.
   - The value comes with the current user (`/api/v1/me`) and with the portal context.

## Edge cases and error cases
- **Unsaved input:**
  - It is lost at the logout. The warning says so ("Unsaved changes will be lost").
  - No automatic saving of drafts (Q-L2).
- **Several organizations in the portal:** a portal login with accesses to several organizations uses the shortest time of them.
- **Desktop app:**
  - **Server installation:** same as the browser.
  - **Local installation on this computer** (requirement 100): the same timer and the local login page; the setting is in the same place.
- **Sleep and closed laptop:** after waking, the time since the last activity counts. If it has passed, the user is logged out immediately, without a warning.
- **Keycloak:**
  - The realm's SSO idle time (today 30 minutes) is set to the maximum of 480 minutes, so it does not end sessions before the organization's setting does. The frontend's timer decides.
  - The realm's maximum session (10 hours) stays.
  - `update.sh` sets the value on existing installations (like the realm `displayName` in requirement 103).
- **Several browser windows:** a logout in one tab logs out all tabs (the library's session check plus the broadcast).

## Data
- **`organization.session_timeout_minutes`:** `integer NOT NULL DEFAULT 30`, check 5–480.
- **API:** the field in the organization settings request and response; `sessionTimeoutMinutes` in the current user response and the portal context.

## Acceptance criteria
- [ ] Without activity, the warning appears 60 s before the set time, and the logout follows at the set time; with activity, nothing happens.
- [ ] "Stay logged in" resets the time; activity in another tab resets it too.
- [ ] After the logout the server session is ended (a token refresh fails).
- [ ] ADMIN changes the time (5–480); other roles cannot (403); invalid values are rejected.
- [ ] The portal behaves the same with the organization's time.
- [ ] Unit tests with fake timers (warning, logout, reset, multiple tabs, waking from sleep); backend test for the setting; E2E with a short time (test profile allows 1 minute).

## User documentation
- **Help:**
  - "Getting started › Logging in and out" (automatic logout, warning);
  - "Organization settings" (setting);
  - portal chapter;
  - both languages, screenshot of the warning.
- **What's new:** "Automatic logout".
- **Website:** feature list (security area).

## Not included
- A per-user setting.
- Locking the screen instead of logging out.

## Open questions
Q-L1, Q-L2, see `phase-19.md`.

## Implementation plan
- **Backend:**
  - changeset `addColumn` plus the check;
  - organization settings DTO and validation;
  - `MeController` and the portal context return the value;
  - a test profile property to allow 1 minute for E2E.
- **Frontend:**
  - `core/auth/idle.service.ts` (activity listeners outside change detection, broadcast, timers based on `Date.now()` so sleep is handled);
  - `IdleWarningDialog`;
  - logout via `AuthService.logout` with a reason that the login page shows.
- **Keycloak:**
  - `realm-property-management.json` `ssoSessionIdleTimeout: 28800`;
  - `update.sh` and `update-test.sh`.
- **Tests:** as in the acceptance criteria.

## Implementation notes (2026-12-01)
- **Keycloak unchanged (deviation):** the plan raised the realm's SSO idle time to 480 minutes. That is not needed: while a tab is open the frontend renews its token every few minutes, so Keycloak's idle time never ends a session that the organization's setting would keep. Raising it would have let a closed tab's login come back without a password for 8 hours. Keycloak stays at 30 minutes, `update.sh` is not changed.
- **Portal:** a portal login belongs to one organization, so the case "several organizations" does not occur.
- **Page after every logout:** `/signed-out` ("You are logged out"), also after the logout button, with **Log in again** back to the page the user was on (the login guard stores it). Keycloak and the local desktop login (`LocalAuthorizationServerConfig`) allow it as post-logout address.
- **Help:** text in "Logging in and out", the settings and the portal chapters; the warning has no screenshot of its own (it appears only after 29 minutes; the text describes it), the settings screenshot shows the new field.
- **Tests:** `idle.service.spec.ts` (fake timers: warning, logout, activity, mouse moves, other tab, sleep), `signed-out-page.spec.ts`, organization settings; backend `OrganizationIntegrationTest`, portal `me`; E2E `automatic-logout.spec.ts` with Playwright's clock and the adapted logout test in `shell.spec.ts`.
