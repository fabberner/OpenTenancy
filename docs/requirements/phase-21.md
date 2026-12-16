# Phase 21 – Usability, history and operation (phase run)

- **Status:** Approved (2026-12-01, decisions 354–369); in progress
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** the list of fixes and wishes of 2026-12-01 – small faults in the interface, clearer money tables, fewer tabs, an understandable history with undo, visible notes, colour schemes, page tours, logging, faster CI and a better website. Checked in the code and the running application before writing (screenshots in the conversation of 2026-12-01).

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `121-interface-fixes.md` – eleven small faults: tour in the user menu, letters filter spacing, help search, country field, language flag, ticket rows, search fields, favicon, cost limit | – | – |
| 2 | `122-money-direction.md` – income and expenses marked in all money tables | – | – |
| 3 | `123-grouped-tabs.md` – property, lease, unit and contact: groups with sub-tabs instead of up to 13 tabs | – | – |
| 4 | `124-understandable-history.md` – history in words, without the extra panel, and undo of a change | 3 | ADR-044 |
| 5 | `125-visible-notes.md` – notes card on the overview, pinned notes | 3 | – |
| 6 | `126-colour-schemes.md` – six tested colour schemes, chosen per organization | – | – |
| 7 | `127-page-tours.md` – short tours for the main pages | 3 | – |
| 8 | `128-logging.md` – logging concept: request id, business events, no personal data | – | ADR-045 |
| 9 | `129-ci-duration.md` – shorter and cheaper GitHub Actions runs | – | – |
| 10 | `130-website-redesign.md` – website concept in two variants, then the rebuild | 6 | – |

- **Order:** as listed. The small fixes first, because they are visible everywhere; the tab groups (3) before history, notes and tours, which hang in those tabs; the website last, so its screenshots show the finished application.
- **Each item** has its own branch and pull request, checked locally as long as GitHub Actions is blocked.

## Additions during the phase
- **Help menu titles (2026-12-01, asked during item 3):** the chapter titles of the help menu were cut off (8 in English, 11 in German, measured in the browser). The menu now uses shorter titles (e.g. "Payments", "Mahnwesen"); the chapters keep their full headings; a test limits menu titles to 24 characters.

## Answered on 2026-12-01 before items 6–10
Decisions 366–369: website variant A without a stop point; colour schemes without waiting for the review; a red nightly CI run opens an issue; text logs by default. No further stop points.

## Stop points
Beyond the usual ones (CI red and not fixable, an open domain question, a substantial deviation):
- **Website (item 10):** I publish the two concept variants as an artifact and wait for your choice before building it.
- **Colour schemes (item 6):** the six schemes are shown on one artifact page with light and dark examples before they go into the code; a short look is enough, I continue unless you object.

## Cross-cutting
- **Accessibility:** every changed page keeps its axe check; colour never carries meaning alone (money direction, schemes).
- **GDPR:** logging never writes personal data (item 8); undo restores only values the audit log holds in plain text.
- **Help and website:** every visible change updates the help in both languages, its screenshots and "What's new"; the website feature list and screenshots follow (decision 259).

## Decisions taken on 2026-12-01
| # | Item | Decision |
|---|---|---|
| 354 | 6 | Colour schemes: six predefined, tested schemes (light and dark), one per organization, chosen by administrators; no free colour. |
| 355 | 4 | History: a single change of master data can be undone field by field; deletions and bookings are not undone (bookings are cancelled). |
| 356 | 3 | Many tabs: five groups with sub-tabs (overview, letting, finances, operation, file); the history becomes a button in the header. |
| 357 | 5 | Notes stay part of the communication; a "Notes" card on the overview shows pinned and recent notes and adds new ones. |
| 358 | 10 | Website: first a concept in two variants, then the rebuild of all pages in the chosen one. |
| 359 | 7 | Tours: short page tours (3–5 steps) for the main pages, started from the page's help button and the help page; nothing pops up on its own. |
| 360 | 2 | Income and expenses: marked in all money tables now; free bookings without lease or bill are a later item. |
| 361 | 9 | CI: browser E2E (Firefox, WebKit, phones), iOS build and SonarQube run nightly and on `main` only; the iOS job only for changes under `mobile/ios`; caches; small frontend jobs merged. |

## Open questions
All answered as recommended on 2026-12-01 (decisions 362–365).

| # | Item | Question | Recommendation |
|---|---|---|---|
| Q-21.1 | 1 | The browser tab icon looks cut off – in which browser (and light or dark mode)? A screenshot helps. | Until then: the icon gets a transparent margin of 2 px at 16 px and the key is drawn slightly smaller, which fixes the usual cause (an edge-to-edge square clipped by the tab's rounding). |
| Q-21.2 | 1 | "Kostenrahmen" led to an error with the order letter – what did you enter, and what did the message say? I could not reproduce it: empty and 1.5 work; 12345678901 is refused only after "Record order" with "The value is invalid." | Fix what I found (limit and clear message in the form, "–" for an empty cost limit, the letter leaves the line out) and add your case as a test once known. |
| Q-21.3 | 4 | Who may undo a change? | Administrators only – today only they see the history (requirement 025). |
| Q-21.4 | 6 | Which six schemes? | Blue (today's, default), green, teal, violet, burgundy, graphite; each derived from one seed colour with Material's generator and checked for contrast. |
