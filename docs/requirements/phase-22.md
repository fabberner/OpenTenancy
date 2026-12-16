# Phase 22 – One interface and global search (phase run)

- **Status:** Approved (2026-12-02, decisions 370–379, 390, 391); in progress
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase"); planned together with phases 23 and 24 and run one after another without further questions (decision 390).
- **Scope:** the frontend review of 2026-12-02 (17 proposals: unify pages and portals, usability, global search – design https://claude.ai/artifact/EX4m8ABW3uy8PZw5FzxB7Z) and the user's list of the same day. Checked in the code and the running application before writing: the undo works in principle but offers undo again on undone entries and covers only four tables; a new title is lost without the separate "Save"; photos on tickets exist; Enter in the login could not be reproduced headless; the 16 px favicon hides the key.

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `131-interface-fixes-2.md` – history line, duplicate portal notices, selection lists save at once, favicon, Enter at login, portal buttons, aligned actions, lease list buttons, payments filter | – | – |
| 2 | `132-undo-everywhere.md` – undone entries marked, true messages, undo on nine more tables | – | – |
| 3 | `133-page-building-blocks.md` – page header, info card, record links, button rules, empty states, full width with tiles | 1 | – |
| 4 | `134-consistent-navigation.md` – whole rows, accounting as tabs, one tab bar, ticket course, letters (sent by, email outbox, template filters) | 3 | – |
| 5 | `135-portal-alignment.md` – portal header, bottom bar on phones, same cards and detail pages | 3 | – |
| 6 | `136-portal-documents-and-help.md` – documents in categories, letters and house rules in the portal, "Understanding your utility statement" | 5 | – |
| 7 | `137-property-grid.md` – properties as picture tiles | 3 | – |
| 8 | `138-safer-forms.md` – assistants for new lease, property, sale; question before losing input | 3 | – |
| 9 | `139-login-page.md` – drawn houses behind the login | 1 | – |
| 10 | `140-one-tour.md` – one tour through all main pages | 3, 4, 5 | – |
| 11 | `141-global-search.md` – search in the header, portal search | 3, 5 | ADR-046 |
| 12 | `142-local-ci.md` – CI jobs locally with `act` | – | – |

- **Order:** fixes first; the building blocks (3) before everything that uses them; the tour (10) and the search (11) late, because they point at the changed pages; `act` last, so it checks the finished phase – unless a merge needs it earlier, then it moves up.
- **Each item** has its own branch and pull request, checked locally (GitHub Actions blocked).

## Stop points
None beyond the usual ones (CI red and not fixable, an open domain question, a substantial deviation).

## Cross-cutting
- **Accessibility:** every changed page keeps its axe check; new components (page header, empty state, search panel, bottom bar) get their own.
- **GDPR:** the search shows contact details only with `PERSONAL_DATA_READ`; the recent list stays in the browser; letters reach the portal only of their recipients.
- **Help and website:** every visible change updates the help in both languages, its screenshots and "What's new"; the website feature list and screenshots follow (decision 259).

## Decisions taken on 2026-12-02
| # | Item | Decision |
|---|---|---|
| 370 | 10 | One start tour walks through all main pages; the page help button opens the help directly; page tours stay on the help page only. |
| 371 | 8 | "New lease" becomes an assistant in four steps in the dialog (full screen on phones); edit forms stay single forms. |
| 372 | 9 | The login page gets a drawn illustration of houses in the app colours (light and dark), made by us. |
| 373 | 2 | Undo also for buildings, contact addresses and bank accounts, managed bank accounts, meters, ticket master data, owners' associations, cost types and allocation rules; not for bookings, payments and charges. |
| 374 | 6 | Every letter to a contact with a portal account appears in their portal; the house rules of the property are always there; an organization setting switches the letters off. |
| 375 | 7 | Property tiles: framed card with large picture, name, address, buildings and units, occupancy, open tickets; the view is remembered in the browser. |
| 376 | 11 | The search shows only what the role may see; email, phone and IBAN are searched only with `PERSONAL_DATA_READ`. |
| 377 | 11 | Portal users get a search over their own documents, requests and damage reports in the same look. |
| 378 | 11 | "Recently opened" is kept in the browser only, not on the server. |
| 379 | 11 | Searched: properties, units, contacts, leases, tickets, requests, documents (title and file name, no full text). *Changed by decision 443: documents are also found by their recognized text.* |
| 390 | – | Phases 22, 23 (notifications) and 24 (utility statement assistant) are planned together and run one after another without further questions; Minijobs first as an investigation. |
| 391 | 4 | Letters: the filter "Channel" becomes "Sent by"; the tab "Emails" becomes "Email outbox" with search, filters and a detail view. |

## Open questions
All answered on 2026-12-02 ("Ok zu allen"; favicon in the browser tab, Enter in the browser).
