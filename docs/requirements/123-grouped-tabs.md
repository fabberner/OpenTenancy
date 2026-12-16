# Feature: Grouped tabs on detail pages

- **Phase:** 21 – Usability, history and operation, item 3
- **Status:** Approved (2026-12-01, phase 21); done

## Goal
A property shows 13 tabs today, a lease 10, a unit 9, a contact 7; on a normal screen one has to scroll the tab bar sideways. Afterwards each page has at most five groups, all visible, and the details sit in sub-tabs.

## Users and roles
All staff; tabs the user may not see stay hidden as today.

## Flow (main scenario)
1. **Property:**
   - **Overview** – data, bank accounts, buildings and units, notes (item 5);
   - **Letting** – leases;
   - **Finances** – owners and accounting, costs and heating, financing, WEG (when it is a community);
   - **Operation** – meters and components, tickets and tasks, processes;
   - **File** – pictures, documents, communication.
2. **Lease, unit, contact:** the same five groups where they have content; a group with only one entry shows no sub-tabs. The exact mapping is in the implementation plan below.
3. **History** leaves the tabs: a "History" button in the page header (administrators) opens it in a side panel (item 4).
4. **Addresses:** each sub-tab keeps its own URL (`?tab=finances&sub=financing`); old links with the former tab names (`?tab=financing`) lead to the right place, so bookmarks, help links and tours keep working.
5. **Phone layout:** the groups are a horizontal row as today; sub-tabs below as chips.

## Edge cases and error cases
- **Empty groups** (e.g. no WEG, no financing) are left out, never shown empty.
- **Counters** (e.g. open tickets) move to the group and the sub-tab.
- **Help anchors and E2E tests** that open tabs by test id keep working (`openTab` learns the groups).

## Data
None.

## Acceptance criteria
- [ ] At 1280 px width no detail page needs a scrolling tab bar.
- [ ] Old tab URLs redirect to group and sub-tab (unit tests for the mapping).
- [ ] History is a header button for administrators and no longer a tab.
- [ ] Existing E2E tests pass with the new `openTab`; axe passes.

## User documentation
- **Help:** "Properties and buildings", "Units", "Leases", "Contacts" – the tab lists become group lists; all screenshots of these pages.
- **What's new:** "Clearer detail pages".

## Not included
- New content in the tabs.

## Open questions
None.

## Implementation plan
- `core/layout/tab-groups.ts`: a group/sub-tab component with URL state and the alias table for old names.
- Mapping – lease: Overview (data, contract, parties) · Account (charges and payments, deposit, rent adjustments) · Operation (meters, handover, tickets) · File (documents, letters/communication) · Processes; unit: Overview · Letting (leases, occupants) · Operation (meters, components, tickets) · File; contact: Overview · Relations (leases, ownerships, properties) · File (documents, communication) · Portal. The final split follows the actual tab lists while building and is shown in the PR.
- `e2e/support/tabs.ts` `openTab` knows the group of every sub-tab.
