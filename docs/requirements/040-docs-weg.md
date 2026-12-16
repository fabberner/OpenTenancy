# Feature: Documentation – WEG administration

- **Phase:** 7 – User documentation, item 8
- **Status:** Done

## Goal
A new user can manage an owners' association (WEG): community and shares, budget and house money, special levies, annual statement and asset report, owners' meetings and the resolution register.

## Chapters
| Chapter (id) | Sections |
|---|---|
| `weg-community` | mark a property as WEG, community data and bank accounts, co-ownership shares (MEA), allocation keys with validity and resolution, advisory board |
| `weg-house-money` | budget (Wirtschaftsplan), house money per unit, unit accounts, payments and dunning, special levies, owner change |
| `weg-annual-statement` | annual statement, individual statements, settlement amount, reserves, asset report, owner change in the statement |
| `weg-meetings` | invitation and agenda, attendance and proxies, votes with majority and voting principle, minutes, written resolutions, resolution register |

## Good to know (special cases and decisions to document)
- Community with own bank accounts (§ 9a WEG), total shares and MEA per unit; rental management of single units continues (decision 103).
- Allocation keys per cost type: MEA (default, § 16 (2) WEG), units, area, consumption, direct; changes valid from a date with their resolution (decision 104).
- Budget per calendar year; house money due on the 3rd working day; it continues after the year only as resolved (decision 105).
- House money, special levies and settlements are charges on a unit account per unit and owner period (decision 106, ADR-020 in user terms); special levies split by key and charged to the current owners (decision 107).
- Annual statement on cash basis; owners resolve only on the settlement amounts (§ 28 (2) WEG); unpaid advances stay open claims and appear in the asset report; the owner at the time of the resolution owes the settlement (decisions 108–110) – with the reference example "Ahornweg 5" of `phase-6.md`.
- Reserves: contributions as due, withdrawals by resolution (decision 109).
- Meetings: invitation at least three weeks before (warning otherwise, § 24 (4) WEG); simple, qualified or unanimous majority; head or share principle with the reference example (decision 111).
- Minutes signed outside the program and uploaded; register numbers per community, entries annotated but never deleted (decision 112).
- Written resolutions: all owners consent, or a majority if a resolution allows it (decision 113; § 23 (3) WEG).
- Advisory board members see the community's bills in the portal (decision 114).

## Screenshots (both languages)
Community settings with MEA, allocation keys, budget with house money per unit, unit account, special levy, annual statement overview and individual statement, asset report, meeting with agenda and votes, resolution register.

## Context help
Community, budget, unit account, annual statement, meeting, resolution register.

## Implementation plan
As in requirement 034: chapters from requirements 029–031 and the decisions above, using the demo WEG "Ahornweg 5" and the reference examples of `phase-6.md`; screenshot scenarios in `frontend/help-screenshots/weg.spec.ts`; `HelpLinkComponent` in the listed pages; glossary terms (Wirtschaftsplan, Hausgeld, Abrechnungsspitze, Vermögensbericht, Beschlusssammlung …).

## Acceptance criteria
- [x] The WEG year from budget to annual statement and the meeting flow are described in both languages with screenshots.
- [x] The reference examples (budget, annual statement, vote) appear with their figures.
- [x] Every special case listed above appears under "Good to know" with its source comment.
- [x] The "?" buttons of the listed pages open the matching sections.

## Implementation notes
- Chapters `weg-community`, `weg-house-money` ("Budget and house money"), `weg-annual-statement` and `weg-meetings` ("Meetings and resolutions") in both languages with the reference examples of `phase-6.md` (budget and annual statement "Ahornweg 5", reserve, head and share principle).
- Permissions as implemented: `CONDOMINIUM_WRITE` (administrators, property managers, clerks) for community, budgets, meetings and resolutions; activating budgets, special levies, finalizing statements and applying resolutions also `ACCOUNTING_APPROVE`/`ACCOUNTING_WRITE`.
- "?" buttons on the WEG section of the property, the community, budget, unit account, annual statement and meeting pages.
- The demo data have no annual statement; the screenshot scenario prepares one of the current year (draft).
- Verified locally (GitHub Actions unavailable): frontend lint, format, unit tests and build; E2E help and condominium against a fresh demo database.

## Not included
Explanations of WEG law beyond the rules the program applies.
