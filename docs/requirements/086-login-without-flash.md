# Feature: Login without flash and a Keycloak theme

- **Phase:** 15 – Website, quality and usability, item 2
- **Status:** Done (2026-11-29)

## Goal
- **No flash:** opening the application without a session goes straight to the login page; the staff interface must not appear first.
- **One look:** the login page looks like the application (decision 260).

## Users and roles
Everyone who logs in: staff, tenants, owners.

## Cause
- `app.html` shows the staff shell in its `@default` branch, which also covers the session kind `none`.
- When nobody is logged in, `SessionService` ends with `none`, so the shell (toolbar, navigation) is drawn.
- Only then does `autoLoginPartialRoutesGuard` redirect to Keycloak.

## Flow (main scenario)
1. **Not logged in:**
   - the page shows only the loading bar on an empty background, in the chosen appearance;
   - the redirect to Keycloak follows without drawing the shell.
2. **Keycloak login theme** `propertymanager` (theme folder `infra/keycloak/themes/propertymanager`, based on `keycloak.v2`):
   - colours, shape and font of the application (Roboto self-hosted in the theme), light and dark following the system;
   - the name "PropertyManager" and the logo of the application;
   - German and English messages;
   - the same theme for login, registration, password reset and email verification.
3. **The theme is used:**
   - by the dev realm and the self-hosting realm;
   - mounted into Keycloak in `infra/docker-compose.yml` and `infra/self-hosting/compose.yml`; the installer image contains it.

## Edge cases and error cases
- **Login without organization or portal account** (`none` after a successful login, e.g. the invitation page): the pages without organization work as today. The shell is hidden only while there is no login.
- **Expired session:** same behaviour as the first visit.
- **Existing installations:** an update brings the theme along (`update.sh` copies the package files), and the realm import sets `loginTheme`. For a realm that already exists, `setup.sh`/`update.sh` set it with `kcadm`.

## Data
None.

## Acceptance criteria
- [ ] An E2E test records the DOM until the Keycloak page and finds no toolbar or navigation of the application.
- [ ] The login, registration and password reset pages use the theme in German and English, light and dark.
- [ ] The theme makes no external request.
- [ ] The install and update tests of the self-hosting package find the theme active.

## User documentation
- "Getting started" (de/en): the screenshot of the login page.
- "What's new" entry.

## Not included
Custom themes per organization; the Keycloak account console theme.

## Implementation notes (2026-11-29)
- The theme lives in `infra/self-hosting/keycloak-themes/propertymanager` (part of the installer image); the development Compose stack mounts the same folder.
- `update.sh` sets `loginTheme` with `kcadm` after a successful update, so installations from before this requirement get the theme too.
- keycloak.v2 colours the realm name white with `!important` for its dark background picture; the theme overrides it.
- Found on the way: in modes `caddy` and `external`, Caddy refused to start since the SNI fix of PR #159 (an empty `PM_LAN_ADDRESS` defeats Caddy's own default). Caddy now gets `PM_DEFAULT_SNI` from Compose (`${PM_LAN_ADDRESS:-localhost}`).
