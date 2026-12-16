# Feature: Interface fixes 3

- **Phase:** 39 – Fixes and foundations of the interface, item 1
- **Status:** Approved 2026-12-09 (frontend review of December 2026, proposals A2, A3, A5, A6, A7); done

## Goal
Fix the visible faults the review found: broken words in data cards, the deposit card, the bills table that is wider than the page, missing space on the portal home page and the page navigation of empty lists.

## Users and roles
All staff; tenants and owners (portal home page).

## Flow (main scenario)
1. **Data cards (A2):** the label column takes at most 40 % of the card; in a card narrower than about 420 px label and value stand below one another (container query, not screen width). Words break only at syllables (`hyphens: auto`, `lang` set), never in the middle of a word.
2. **Deposit card (A3):** one block of facts in the shared grid; "Received" (date) and "Amount received" are named apart; the status is one row of the same grid.
3. **Bills (A5):** bill number below the date stays; supplier and property share a column (property as second line), the service period moves below the cost type. At 1,440 px no column is cut off.
4. **Portal home page (A6):** the notices, the lease card and "Latest documents" keep the usual space between them.
5. **Empty lists (A7):** the page navigation ("Items per page", "0 of 0") is shown only when there is more than one page (decision 559, see requirement 191) – here first for the shared paged list.

## Edge cases and error cases
- **Very long values without break points** (IBAN, email): they wrap at any character (`overflow-wrap: anywhere`) inside the value column.

## Data
None.

## Acceptance criteria
- [ ] Property "Ahornweg 5": description and bank account wrap at word or syllable boundaries in the three-column layout (screenshot test).
- [ ] Lease M-000003: the deposit card shows each label once, values aligned.
- [ ] Bills at 1,440 px: the table is not wider than its card (E2E).
- [ ] Processes without hits: no page navigation (unit test of the paged list).

## User documentation
- **Help:** screenshots of the changed pages (`npm run help:screenshots`).
- **What's new:** "Tidier cards and lists".

## Not included
- The other proposals of the review (requirements 190–197).

## Open questions
None.

## Implementation plan
- `styles.scss` `.facts`: `grid-template-columns: minmax(0, min(13rem, 40%)) minmax(0, 1fr)`, container query on cards.
- `lease-detail-page` deposit card; `bills-page` columns; `portal-home-page` spacing; `core/list/paged-list.ts` paginator visibility.

## Implementation notes (2026-12-09)
- **Data cards:** `.facts` in `styles.scss` – labels `min(13rem, 40%)`, values with `hyphens: auto`; below 20 rem of card width label and value stand below one another (container query on the list itself). `deposit-account` lost its own grid.
- **Deposit:** the date label is "Received on" / "Erhalten am"; the amount keeps "Received".
- **Page navigation:** `core/list/paginator-visibility.ts` with the selector `mat-paginator`, imported by the 26 components with lists; hidden while all items fit on the first page and on no later page.
- **Also fixed:**
  - Page tours dropped steps whose element appeared after the first one (e.g. "History"); the tour now waits up to 2 s for them.
  - The help screenshots of master data decided about the upload while the modal dialog hid the list, and the settings page showed the progress of the text job; both were races.
- **E2E:** the full Chromium run against a fresh database (`bootTestRun` on another port) shows no failure that is not also on `main`; the failing tests there (owner help, deposit settlement, letters and users mails, accessibility of the colour schemes and others in the full run) fail on `main` too or pass alone.
