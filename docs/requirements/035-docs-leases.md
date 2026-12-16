# Feature: Documentation – leases

- **Phase:** 7 – User documentation, item 3
- **Status:** Done

## Goal
A new user can create and activate a lease, understands how charges arise, can raise the rent and can carry out move-in and move-out with a handover protocol.

## Chapters
| Chapter (id) | Sections |
|---|---|
| `leases` | draft and activation, parties, units of a lease, rent terms and components (base rent, prepayments, flat rates), deposit, termination and end, lease history |
| `charges` | monthly charges, due date, partial months, corrections after retroactive changes, one-off charges |
| `rent-adjustments` | stepped rent, index rent (index values), comparative rent, letter, consent and its deadline, effective date |
| `handover-protocols` | move-in and move-out, rooms and items, photos, meter readings, keys, signatures on screen or paper, effects on the lease |

## Good to know (special cases and decisions to document)
- A unit has at most one active lease at a time; drafts do not count (domain rules).
- Deposit above three monthly base rents of a residential lease: warning, not an error; the deposit becomes a charge of type deposit (decisions 21, 22; § 551 BGB).
- Rent is due on the third working day (Monday to Friday without nationwide public holidays) (decision 23; § 556b BGB).
- Partial months: monthly amount × days covered ÷ days of the month per component, rounded to cents (decision 24).
- Retroactive changes never change existing charges; the difference becomes a correction charge (decision 25).
- Rent adjustments: stepped, index and comparative rent only; no modernization increase, cost rent or rent cap (decision 32); approvals by permission (decision 71).
- Handover protocols: meter readings of all meters are required; completed protocols are read-only; the protocol sets the lease dates and creates move-in/move-out readings and forwarding address (decisions 65–67).
- Permissions: leases and rent increases are master data (ADMIN, MANAGER, CLERK prepares, approval by MANAGER/ADMIN) (decisions 19, 71).

## Screenshots (both languages)
Lease list, lease form with rent terms, lease detail with charges, deposit warning, rent adjustment proposal (index rent), consent deadline, handover protocol (rooms, meters, signature).

## Context help
Lease list and detail, rent adjustments, charges tab, handover protocol.

## Implementation plan
As in requirement 034: chapters from requirements 006, 007, 010, 020 and the decisions above, checked against the demo data; screenshot scenarios in `frontend/help-screenshots/leases.spec.ts`; `HelpLinkComponent` in the listed pages; glossary terms.

## Acceptance criteria
- [x] Every function of the lease pages is described in both languages with screenshots.
- [x] Every special case listed above appears under "Good to know" with its source comment, with a calculated example for partial months and an index rent increase.
- [x] The "?" buttons of the listed pages open the matching sections.

## Implementation notes
- Chapters `leases`, `charges` ("Account and charges"), `rent-adjustments` and `handover-protocols` in both languages with the worked examples of requirements 007 and 010 (due date January 2027, partial month February 2027, corrections, index rent 829.98 €, comparative rent dates, capping limit).
- Permissions as implemented since Phase 5: clerks prepare leases, increases and protocols; declaring an increase and recording consent or refusal need `LEASE_APPROVE` (administrators, property managers); manual charges `ACCOUNTING_WRITE` (administrators, property managers, accountants).
- "?" buttons on the lease list and page, the account, rent increases and handover sections, the rent adjustments page and the protocol editor.
- **Finding:** the screenshots showed form dialogs cut off at the right edge (Material 3 limits dialogs to 560px, the forms need 40rem); fixed in its own pull request (#70).
- Screenshot tooling: area screenshots are clipped from the viewport after scrolling the element to the top (long sections show their first rows; element screenshots of tall sections inside the scrolling sidenav content were garbled), dialogs are shot after their opening animation.

## Not included
Lease law beyond the rules the program applies (no model contracts, no termination advice).
