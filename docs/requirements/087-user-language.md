# Feature: UI language per user

- **Phase:** 15 – Website, quality and usability, item 3
- **Status:** Done (2026-11-29)

## Goal
- **Same language everywhere:** a user gets their UI language on every device and browser, not only in the browser where they chose it.
- **Defaults:** new users start in the language of the organization (decision 261).

## Users and roles
- **Staff:** choose their language in the user menu (as today) or in their profile; it is stored at their user.
- **Tenants and owners:**
  - The language menu of the portal changes the **correspondence language of their contact** (requirement 057).
  - So portal, letters and emails use one setting.
- **Administrators** see the language of each user in the user list. They do not change it; each user does.

## Flow (main scenario)
1. **Staff login:**
   - `GET /api/v1/me` returns `language`: the stored value, otherwise the organization language;
   - the frontend switches Transloco to it;
   - the local value (`pm.language`) is only used until the session is known.
2. **Changing the language:**
   - staff: `PUT /api/v1/me/language`;
   - portal users: `PUT /api/v1/portal/me/language`, which changes the correspondence language of the contact or contacts of the login. With one login for tenant and owner, both contacts change.
3. **Keycloak:**
   - the frontend passes the language as `ui_locales` on the login redirect, so the login page is in the user's language;
   - Keycloak stores it as the user's `locale`, so its own emails (password reset, verification) follow it;
   - the realms enable internationalization (de, en).

## Edge cases and error cases
- **Unsupported value:** a language that is not `de`/`en` is refused (400, problem code).
- **Organization language changes later:** users without their own choice follow it.
- **Logged out:** the login page uses the last language of the browser.

## Data
- `app_user.language varchar(2)`, nullable (null = organization language), check `de`/`en`.
- Portal: the existing `contact.correspondence_language`.

## Acceptance criteria
- [ ] A staff user chooses English in one browser and gets English after logging in in another browser.
- [ ] A new user of a German organization sees German.
- [ ] A tenant who switches the portal to English gets the next letter in English (correspondence language changed).
- [ ] The Keycloak login page is shown in the user's language after a logout.
- [ ] Backend integration tests for both endpoints including the 400 case; frontend unit tests for the switch.

## User documentation
- "Users and roles" and "Getting started": the language setting.
- "Portal tenant", "Portal owner": the language also changes the letters.
- "What's new" entry.

## Not included
Further languages; a language per organization unit.

## Implementation notes (2026-11-29)
- **Without a choice of their own** (`app_user.language` / `contact.correspondence_language` empty), a login sees the language last chosen in this browser, otherwise the organization's. The API returns the choice and the organization language separately; the frontend decides. So nobody who chose a language before this requirement suddenly sees another one after the update (e.g. English in a German organization), which matches decision 261 for new users on a new device.
- **Keycloak** gets the language as `ui_locales`: its pages (login, registration, password reset) are shown in it, and Keycloak uses it for the emails of that login unless the user picks a language on its page. `kc_locale` on the authorization request does not store a locale in Keycloak 26 (checked), so it is not sent; the backend has no Keycloak administration access to store it (ADR-003).
- **E2E:** the browser state of the tests has English as its last language (the demo organizations are German); tests that switch the language intercept the storing request, so the shared demo users keep no choice.
- Fixed on the way: the E2E test "a tenant changes the language of letters in the portal profile" reloaded before the profile was stored (failed on `main` too).
