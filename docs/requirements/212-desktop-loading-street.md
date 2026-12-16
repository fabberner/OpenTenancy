# Feature: A street instead of a list while the desktop app starts

- **Status:** Approved (2026-12-14); done

## Goal
- **Today:** while the desktop app starts its database and backend, it shows a plain list of technical steps and a bar.
- **Afterwards:** the street of the login page comes to life, with a scene that fits the time of day. The login page of the desktop app shows the same street.

## Decision
| No. | Decision |
|---|---|
| 600 | Three scenes: "The morning breaks" from one hour before sunrise until 10:00, "Moving in" until sunset, "The lights go on" until the next morning. Sunrise and sunset are computed as on the login page (decision 394), without a location or the network. The login page of the desktop app follows the sun too, no longer the colour scheme of the device. |

## Rules
- **One film, not single pictures:** a scene runs through without a break in 14 seconds. Each step of the start (programs, database, application) owns a part of it.
- **Step takes longer:** the film slows down at the end of its part and waits; clouds, stars and people keep moving.
- **Step is over earlier:** the film runs faster until it has caught up.
- **The app never waits for the film:** the login page opens as soon as the backend answers.
- **Smooth under load:** everything moves by `transform` and `opacity` only, so the browser does not repaint while the start keeps the computer busy.
- **Less motion** (setting of the operating system): the last picture of the scene, without motion. **Forced colours:** no picture.
- **Text:** title and the current step in words, announced to screen readers; German and English, also on the signs of the house.

## Implementation
- `scripts/loading-street.mjs` writes all pictures (from `scripts/login-street.mjs`) to `desktop/static/street/` and `backend/src/main/resources/desktop-login/`; a test checks that they are up to date.
- `desktop/src/daytime.ts` chooses the scene; `OT_DESKTOP_SCENE` sets it for tests and pictures.
- `desktop/static/starting.{html,css,js}`: the scenes and the speed of the film.
- Login page: `LoginPageController`, `login.css`, `daytime.js` (copy of the Keycloak theme).

## Tests
`desktop/test/daytime.spec.ts`, `desktop/test/street.spec.ts`, `desktop/e2e/starting.spec.ts` (each scene, speed, less motion, languages), `DesktopLoginIntegrationTest`.
