# Phase 19 – Design and usability (phase run)

- **Status:** Approved (2026-12-01, all questions as recommended; decisions 327–341 in `domain-model.md`).
- **Result (2026-12-01):**

  | Item | Status | Pull requests |
  |---|---|---|
  | 1 New look | done (concept approved, decision 343); clickable rows only hover | #211 |
  | 2 Settings as tabs | done; addresses kept instead of new paths | #212 |
  | 3 Hints and tooltips | done for field hints and icon buttons; status chips, truncated texts and disabled buttons open | #214 |
  | 4 Appearance in the user menu | done | #213 |
  | 5 Profile pictures | done; portal without staff pictures (decision 342) | #210 |
  | 6 Automatic logout | done; Keycloak idle time unchanged | #205 |
  | 7 Flags | done | #208 |
  | 8 Payment entry by property | done; demo data unchanged | #206 |
  | 9 Desktop: choose at start | done | #207 |
  | Screenshots | help and website taken again once | (this pull request) |
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase").
- **Scope:** decisions 308–310 and the wishes of 2026-11-30: a friendlier look in the colors of the icon (decision 326), settings in tabs, short hints and tooltips, the appearance in the user menu, profile pictures, automatic logout, flags, payment entry by property, the choice of the installation at the desktop app's start.

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `108-visual-concept.md` – concept as a design (stop point), then theme from `#2f4db3`, cards, calm links, tabs with icons, one shape for filter fields | – | – |
| 2 | `109-settings-tabs.md` – settings as tabs with icons and own addresses; old addresses redirect | 1 (look of the tabs) | – |
| 3 | `110-hints-tooltips.md` – hints ≤ 80 characters, the full text behind an info button; tooltips on icon buttons | 1 | – |
| 4 | `111-theme-in-user-menu.md` – appearance in the user menu | 5 (menu with picture) | – |
| 5 | `112-profile-pictures.md` – pictures for staff and portal users, initials otherwise | – | – |
| 6 | `113-automatic-logout.md` – logout after 30 minutes without activity (configurable 5–480), warning 60 s before, also in the portal | – | – |
| 7 | `114-flags.md` – bundled SVG flags next to languages, nationalities and countries | – | – |
| 8 | `115-payment-entry.md` – property first, only its accounts and leases; allocation to another property rejected | – | – |
| 9 | `116-desktop-start-choice.md` – start page at every start, option to open the last installation directly | – | – |

- **Order of work:**
  - First the concept page for item 1 (stop point).
  - While it waits, the items without a visual dependency: 6, 5, 8, 9, 7. They use the current look; item 1 restyles them afterwards with the rest.
  - After the approval: 1, 2, 3, 4.
- **Each item** has its own branch and pull request, checked locally as long as GitHub Actions is blocked.
- **Screenshots:** help and website screenshots are taken once after items 1–4, not per item. Items 5–9 take only the screenshots of their own new sections.

## Stop points
Beyond the usual ones (CI red and not fixable, an open domain question, a substantial deviation):
- **Visual concept (item 1):**
  - I show it as a page with before and after, light and dark. You approve it or ask for changes.
  - Without approval, items 1–4 wait, and items 5–9 continue.

## Cross-cutting
- **Help, "What's new", website:**
  - Every item changes what users see. Each has its help sections in both languages.
  - "What's new" entries: one "New look" entry for items 1, 3, 4 and 7; own entries for 2, 5, 6, 8 and 9.
  - The website gets new screenshots after item 1 and feature list lines for 5 and 6.
- **Accessibility (requirement 090):** the axe tests stay green in light and dark after every item; new components (avatar, info button, warning dialog, flags) get keyboard and screen reader tests.
- **GDPR:**
  - profile pictures without metadata and deleted with the account;
  - flags bundled, no outside request;
  - no personal data in the logout message.
- **Existing installations:** `update.sh` sets Keycloak's SSO idle time (item 6); everything else comes with the images and changesets.

## Open domain questions
All questions were answered as recommended on 2026-12-01 (decisions 327–341).

| # | Item | Question | Recommendation |
|---|---|---|---|
| Q-D1 | Concept | Keep Angular Material and restyle it, or a new component library? | Keep Material 3 and change the theme, shared styles and a few own components; no new library. |
| Q-D2 | Concept | How should links in tables look? | The name stays a real link (keyboard, screen reader), in the text color without underline. The whole row reacts to hover and is clickable. Links in running text keep their underline (WCAG). |
| Q-S1 | Settings | Grouping of the tabs? | Organization · Users & access · Templates (letter layout, documents, processes) · Lists (selection lists, cost types) · Operation (backup, audit log). DATEV stays under Accounting. |
| Q-T1 | Tooltips | Where besides icon buttons and long hints? | Truncated texts in tables, status chips (meaning of the status), disabled buttons with a known reason. Not on every text link. |
| Q-U1 | User menu | Do the language button and the logout button stay in the toolbar? | Yes. The language must be findable without reading the current one, and logging out stays one click. Only the appearance moves into the menu. |
| Q-P1 | Pictures | May staff without `PERSONAL_DATA_READ` (accountant, read-only) see pictures? | Yes. The person chose to show the picture to others (decision 310); it is not a sensitive contact detail. |
| Q-P2 | Pictures | May an ADMIN remove another user's picture? | Yes, for inappropriate pictures; ADMIN cannot upload one for someone else. |
| Q-P3 | Pictures | When is a portal user's picture deleted? | When the portal access is deactivated (for example after moving out) or deleted; the same for a deactivated staff user. Data minimisation. |
| Q-P4 | Pictures | Store them in the database or the document storage (S3)? | Database (256 px JPEG, about 30 KB): deleted with the row, no orphaned files, the same in the local desktop app. |
| Q-L1 | Logout | Does moving the mouse count as activity? | No. Keys, clicks, touch and scrolling count; a mouse resting on a moving page or a nudged desk would keep the session alive. |
| Q-L2 | Logout | Save unsaved form input before the logout? | No. The warning says unsaved changes will be lost; drafts are a feature of their own. |
| Q-F1 | Flags | Which flag stands for a language? | German → Germany, English → United Kingdom. A future language gets a country in the language list. |
| Q-Z1 | Payments | Reject an allocation to a property the account is not linked to, or only warn? | Reject it, in the backend too (`PAYMENT_PROPERTY_MISMATCH`). Accounts without any linked property stay usable for all properties, so organizations that never linked accounts are not blocked. |
| Q-Z2 | Payments | Import as a card at the top (today) or in a dialog? | A dialog behind a button "Import bank statement": the page starts with the list, its property filter and the open payments. |
| Q-A1 | Desktop | Option to skip the start page? | Yes, "Open this installation directly next time", unchecked by default; the menu always leads back to the start page. |
