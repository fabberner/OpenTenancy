# Feature: Jurisdiction per property

- **Phase:** 11 – Jurisdictions and lease contracts, item 1
- **Status:** Done (2026-11-28)

## Goal
The legal rules of the application are German law: rent increases, deposit limits, deadlines of utility statements, heating cost rules, dunning, WEG and more. Properties in Austria or Switzerland can already be entered, but the application treats them as German – it calculates German deadlines and writes German legal references.

Afterwards every property has a **jurisdiction** derived from its country. Germany works as today. For Austria, Switzerland and other countries the application works as a framework: every function stays usable, the German legal automatics are switched off, and the pages say clearly what is not checked. The legal rules sit behind one interface per legal area, so a later Austrian or Swiss implementation is added without touching the functions.

## Users and roles
- Everybody sees the jurisdiction of a property and the warnings.
- The country is changed with the property address (`MASTER_DATA_WRITE`), with a confirmation if leases exist (Q3).

## Flow (main scenario)
1. A manager creates a property "Wohnhaus Wien, Mariahilfer Straße 1, 1060 Wien, Austria".
2. The property header shows the chip "Austria – framework" with a help link; a hint line explains: "Legal rules for Austria are not implemented. The functions work, but deadlines, limits and legal texts are not checked."
3. The manager adds units and a lease. Deposit: no warning above three rents. Rent due date: the first of the month.
4. On the lease, "Rent increase" is not offered; the hint names why. Rent changes are added as rent terms.
5. The utility statement is calculated as usual; the statement page shows "Deadline not checked (Austria)", the letter has no § 35a section, the statement deadline is missing on the dashboard.
6. Writing a letter from a template with German legal references shows "This template refers to German law" before sending.
7. A German property shows no change.

## Rules
- **Jurisdiction** = `DE` | `AT` | `CH` | `OTHER`, from `property.country_code` (Q1, Q2). Units, leases, communities, statements, sales follow their property.
- **Coverage:** each legal area interface returns a result or `NotCovered(jurisdiction, area)`. Functions handle "not covered" explicitly; there is no silent German fallback. A test checks that every interface has an implementation for every jurisdiction.
- **Framework behavior** per area: see the inventory table in `phase-11.md` (Q4–Q11).
- **Warnings** name the area and the country and link to the help chapter `jurisdictions`.
- **Changing the country** of a property with leases: the confirmation lists the functions that change (Q3); data already created (rent terms, statements, letters) stays as it is.

## Edge cases and error cases
- **Building in another country than its property:** refused with "A building must lie in the country of its property."
- **Bulk runs across properties** (statements, dunning, rent increases): German properties are processed as today; AT/CH properties are listed as "skipped – not covered in Austria" where the function is not offered (rent increase), or processed with the warning where it works (dunning).
- **Process templates:** steps whose action is not offered (rent increase, landlord confirmation) are skipped automatically with the reason "not covered in <country>", like conditional steps today (ADR-030).
- **Portal:** the request type "landlord confirmation" is not offered to tenants of AT/CH properties (Q10).
- **Dashboard and deadlines:** legal deadlines (statement deadline, rent increase dates) appear only for covered properties.
- **Existing data:** the migration needs no data change; all properties get their jurisdiction from the existing country. A check in the migration reports how many non-German properties exist (log only, no personal data).

## Data
- No new column for the jurisdiction (derived from `property.country_code`).
- `property.capping_limit_percent` stays; it is ignored and hidden outside Germany.
- API: `PropertyResponse.jurisdiction` (`DE`, `AT`, `CH`, `OTHER`); lease, unit and statement responses get `jurisdiction` and, where relevant, `legalChecks` (list of areas not covered) so the frontend shows the warnings without own rules.

## Implementation plan
- **Backend:**
  - new module `jurisdiction`: enum `Jurisdiction` (`of(countryCode)`), `Jurisdictions` (resolution by property ID, cached per request), `NotCovered` result type, `LegalArea` enum (RENT_DUE, DEPOSIT, RENT_INCREASE, UTILITY_STATEMENT, HEATING_COSTS, DUNNING, SUBLEASE, REGISTRATION, SALE, SUBSIDY, CONDOMINIUM);
  - interfaces in the owning modules with a German implementation that delegates to today's code (`RentIncreaseRules`, `WorkingDays`, deposit check, statement deadline, `HeatingCostCalculator` limits, `DunningRules`, `LandlordConfirmations`, `SaleLetters`, `SubsidyChecks`, `MeetingService` period) and one `UncoveredLaw` implementation per interface for AT, CH, OTHER;
  - callers ask the interface for the property's jurisdiction instead of calling the German rules directly; ArchUnit test: German rule classes are only used by their German implementation;
  - building validation (same country), country change confirmation endpoint (`GET /properties/{id}/jurisdiction-change?country=AT` lists the effects);
  - template check: shipped templates and letter templates are marked with the legal references they contain (`legalReferences: [DE]`), used for the warning of Q8.
- **Frontend:** jurisdiction chip in the property header, hint lines on unit and lease pages of non-German properties, warnings at the functions (rent increase button hidden with hint, statement page, heating settings, letter dialog, bulk runs), confirmation dialog when the country changes; all texts via Transloco.
- **Tests:** per legal area: German result unchanged (existing tests stay green), AT/CH/OTHER give "not covered"; coverage test over all interfaces × jurisdictions; integration tests for an Austrian property (lease without deposit warning, statement without deadline, rent increase refused with `LEGAL_AREA_NOT_COVERED`, landlord confirmation not offered); E2E: create an Austrian property, see the chip and the hidden rent increase; Vitest for the warnings.
- **Demo data:** properties in Vienna and Zurich with leases (organization A).

## Acceptance criteria
- [ ] Given a property in Germany, when any function is used, then the results are the same as before this feature (all existing tests unchanged).
- [ ] Given a property in Austria, when a lease with a deposit of four base rents is saved, then no deposit warning appears.
- [ ] Given a property in Switzerland, when the lease page is opened, then "Rent increase" is not offered and the hint explains why.
- [ ] Given an Austrian property, when a utility statement is prepared, then no legal deadline is shown and the letter has no § 35a section.
- [ ] Given a property in the Netherlands, then its jurisdiction is "other" and it behaves like the framework.
- [ ] Given a building form with an address in another country than the property, when saved, then it is refused.
- [ ] Every legal area interface has an implementation for DE, AT, CH and OTHER (test).

## User documentation
- New chapter `jurisdictions` (de/en): what a jurisdiction is, the table of functions per country, what "framework" means, changing the country, "not legal advice".
- `properties`: country and jurisdiction, the chip (screenshot of an Austrian property header).
- Chapters with legal background (`leases`, `rent-adjustments`, `utility-statements`, `heating-costs`, `dunning`, `weg-*`, `ownership`): one sentence "applies to properties in Germany; see Jurisdictions".
- "What's new" entry.

## Implementation notes
- Module `jurisdiction`: `Jurisdiction` (`of(countryCode)`, `covers`, `uncovered`, `require`), `LegalArea`, `LegalAreaNotCoveredException` (409 `LEGAL_AREA_NOT_COVERED` with `jurisdiction` and `area`), `Jurisdictions` (by property, unit, lease).
- Rules with a computed result have an interface with a German and a framework implementation, chosen by `of(Jurisdiction)`: `RentDueLaw` (third working day / first of the month), `UtilityStatementLaw` (deadline, § 35a section), `HeatingCostLaw` (50–70 % / 0–100 %, estimate rule and CO₂ split). `JurisdictionTest` checks every interface for every jurisdiction.
- Gates on `Jurisdiction.covers(area)`: deposit warning, rent increases (overview skips, creation and proposals refused), the one-year rule of manual steps, the dunning termination hint, the landlord confirmation (staff, portal request type and task), the WBS check and subsidy tasks, the WEG invitation period, the sale's tenant and consent letters and the consent and pre-emption steps, statement deadlines on the dashboard and in tasks.
- Process steps whose action needs an uncovered area (`StepLaw`: rent increase, landlord confirmation, change-of-landlord and consent letters, subsidy page) are skipped at the start with "Not covered by the application in …".
- Changeset `0081`: the database check of the consumption shares is 0–100 %; the German limit is checked by `HeatingCostLaw`. Changeset `0082` (dev): "Wohnhaus Mariahilf" in Vienna and "Wohnung Seefeld" in Zurich with one lease each.
- API: `jurisdiction` on property, unit page, lease and statement run responses; the statement run's `deadline` is empty outside Germany.
- Frontend: `pm-jurisdiction` (chip in the property header, hint line on property, unit and lease pages), hints on the rent tab, the heating section, the WEG tab and the statement run; capping limit and subsidy fields only for Germany; heating shares 0–100 % outside Germany; confirmation when the country moves into or out of Germany; pre-emption question of the sale wizard only for Germany; warning in the letter dialog of a lease outside Germany when the text contains "§".
- **Deviations:**
  - Areas without a computed result use `covers(area)` checks instead of an interface each; ADR-033 updated.
  - No ArchUnit test (no new dependency); the coverage test covers the three rule interfaces.
  - The API returns `jurisdiction` only, no list of uncovered areas: outside Germany all areas are uncovered.
  - No endpoint for the effects of a country change; the confirmation names them in a fixed text.
  - The WEG hint is on the WEG tab, not on each statement; the letter warning covers letters to a lease's tenants (other letters have no property).
  - ~~Bulk runs show no extra warning: rent increase runs skip properties outside Germany, other runs work as single letters do.~~ Built in phase 42 (requirement 217): statement letter and sending runs, serial letters and circulars warn about German legal texts outside Germany (decision 202).

## Not included
- Austrian or Swiss legal rules (roadmap "Later", needs a domain source).
- State-specific German rules beyond today (state holidays, state capping regulations as data).
- Currency other than EUR (Swiss properties use EUR amounts; CHF is a later step, ADR-006 keeps the currency field).
- A jurisdiction for organizations.

## Open questions
See `phase-11.md`, Q1–Q13.
