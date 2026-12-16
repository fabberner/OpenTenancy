# Phase 25 – Login, portal access, requests and phones (phase run)

- **Status:** Done (2026-12-04, except an iPad for item 153), approved 2026-12-03 (decisions 393–405); the phases 25, 26 and 27 run one after another without further questions.
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** the fixes and wishes of 2026-12-03: a new drawing and day/night on the login page, no "logged out" page, the access code letter and separate invitation emails for tenants and owners, follow-up tasks for approved requests, the phone layout of all main pages, the iOS app on the user's devices.

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `149-login-day-night.md` – street scene, day or night by the sun, straight back to the login, Enter in the local stack, payout selection fix | – | – |
| 2 | `150-portal-access-letter.md` – access code letter as PDF in the correspondence, invitation emails per role, room for the portal search | – | – |
| 3 | `151-request-follow-up.md` – the request list readable, approving creates follow-up tasks, status "in progress" | – | – |
| 4 | `152-phone-layout.md` – every main page and dialog at 390 px, search as a magnifier | 1–3 | – |
| 5 | `153-ios-devices.md` – the iOS app on iPhone and iPad with a free Apple ID; TestFlight later | – | – |

- **Order:** the small fixes first; the phone review after them, so it checks the new pages too. Item 5 waits for the user (Apple ID in Xcode, device connected) and runs whenever that is ready; it does not block the run.

## Stop points
- Item 5 needs the user once (Apple ID, device, trust the developer on the device).

## Decisions taken on 2026-12-03
| # | Item | Decision |
|---|---|---|
| 393 | 1 | The login drawing becomes the street scene (draft D): saddle roofs of one pitch, chimneys, dormers, trees; sun and clouds by day, moon and stars at night. |
| 394 | 1 | Light picture by day, dark picture at night, by sunrise and sunset in the centre of Germany (computed in the browser from the date, no location query); the colour scheme of the device no longer decides. |
| 395 | 1 | No "You are logged out" page: logging out leads straight back to the login. |
| 396 | 1 | Enter in the password field fails only before deployment (local stack), on the NAS it works: find the cause in the local stack and fix it there. |
| 397 | 2 | "Access code by letter" creates the letter (PDF) from a new template right away and files it in the correspondence of the contact. |
| 398 | 2 | Two invitation emails: one for tenants, one for owners, each with its own template. |
| 399 | 2 | The search in the portal header gets room (spacing like the staff app). |
| 400 | 3 | Approving a request opens a dialog with follow-up tasks proposed per kind of request (e.g. order a craftsman, check documents, ask for proof), with responsible person and due date; own tasks can be added. The request is "in progress" until its tasks are done, then "done". |
| 401 | 3 | The list of other requests shows the message itself prominently (first lines), the meta data smaller. |
| 402 | 4 | All main pages and dialogs of staff app and portals are checked at 390 px; the search is a magnifier in the header on phones (portrait); findings fixed; phone E2E tests added. |
| 403 | 5 | iOS: first a free Apple ID (installed by cable from Xcode, runs 7 days), the Apple Developer Program and TestFlight later. |
| 404 | – | The drop-down "Outgoing payment" in property › payouts to owners cannot be chosen: a bug, fixed in item 1. |
| 405 | – | "Letters" becomes "Correspondence" in phase 27 (letters and emails, incoming and outgoing); phase 25 keeps the name. |

**Amendment to decision 396 (2026-12-16, requirement 223, decision 645):** not reproducible; covered by E2E in all browsers (`frontend/e2e/login-enter.spec.ts` in Chromium, Firefox and WebKit, the desktop E2E logs in with Enter). The matrix is recorded in requirement 149, "Implementation notes".

## Open questions
All answered on 2026-12-03.
