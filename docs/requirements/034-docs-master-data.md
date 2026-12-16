# Feature: Documentation – master data

- **Phase:** 7 – User documentation, item 2
- **Status:** Done

## Goal
A new user can set up their organization and portfolio: settings, properties with buildings and units, components, contacts, owners and documents.

## Chapters
Every chapter follows the structure of `phase-7.md` (What it is for – Who may do it – Step by step – Good to know – Legal background – Related chapters).

| Chapter (id) | Sections |
|---|---|
| `organization-settings` | organization data, bank accounts, accounting start, email sender, dunning settings (link to chapter `dunning`) |
| `properties` | create a property (first building is created automatically), buildings, responsible user, archive and restore, delete |
| `units` | unit types, areas (living, heated), rooms, subsidized housing, components with maintenance interval and warranty |
| `contacts` | persons and companies, addresses, bank accounts, sensitive fields, roles of a contact (tenant, owner, vendor), deleting and anonymizing |
| `ownership` | owners of the whole property and of single units, shares, periods, owner change |
| `documents` | upload, categories (incl. photos and floor plans), assignment to property, unit, lease, contact or ticket, search, portal visibility (link to `portals-staff`) |

## Good to know (special cases and decisions to document)
- A new property creates a first building with the same address; small landlords never need to look at buildings (decision 12).
- A property with units cannot be deleted, only archived; archived properties are read-only until restored; a building can only be deleted if it has no units and is not the last one (requirement 001).
- Ownership shares that do not add up to 1/1 are a warning, not an error; owners of the whole property and of single units can coexist (decisions 13, 17).
- Postal code check only for Germany, country default DE (decision 14).
- Sensitive contact fields (date and place of birth, nationality, ID card number) are visible only to ADMIN and MANAGER; contacts can only be deleted while unused, otherwise they are anonymized after the retention period (decisions 10, 11; GDPR).
- Write permissions on master data: ADMIN and MANAGER; ACCOUNTANT and READONLY read only (decision 16, matrix of requirement 022).
- Accounting start: charges are generated only from the chosen month (decision 34).
- Concurrent changes: "Changed by someone else in the meantime" and how to reload (ADR-013).
- Responsible user per property: used for "my properties" and generated tasks, no access restriction (decision 74).

## Screenshots (both languages)
Property list with filter, property detail with buildings and units, unit form, contact detail (with sensitive fields hidden for CLERK), ownership with share warning, document upload dialog, organization settings with bank accounts.

## Context help
Property list and detail, unit detail, contact list and detail, document list, organization settings.

## Implementation plan
Write the chapters in German and English from requirements 001–005 and 022 and the decisions listed above, checked against the running application with the demo data; add the screenshot scenarios to `frontend/help-screenshots/master-data.spec.ts`; place `HelpLinkComponent` in the listed pages; extend the glossary with new terms. Tests: the consistency test of requirement 033 covers files, anchors, images and links.

## Acceptance criteria
- [x] Every function of the master data pages is described in both languages with at least one screenshot per chapter.
- [x] Every special case listed above appears under "Good to know" with its source comment.
- [x] The "?" buttons of the listed pages open the matching sections.

## Implementation notes
- Chapters `properties`, `units`, `ownership`, `contacts`, `documents`, `organization-settings` in both languages with 12 screenshots each; "?" buttons on the property list and page, the units, components, owners and documents sections, the contact list and page, the document list and the organization settings (`.pm-title` keeps title and button together).
- **Finding:** the menu entry "Documents" led to a placeholder; a document list was added in its own pull request (#68, requirement 005). While checking the permission texts it turned out that clerks read sensitive contact data since Phase 5 (decision 71) but texts said "administrators and managers only"; corrected in the same pull request.
- **Screenshot tooling:** screenshots are now collected in `help-screenshots/output/` and copied into `public/help-content/images/` by a global teardown – files written into `public/` made the dev server reload the page in the middle of a scenario. `openDialog` and the area screenshots retry while sections re-render; the mouse is moved away so no tooltip is captured. The scenario uploads a demo PDF (the demo data have no files) and deletes it again.

## Not included
Technical details (tables, APIs, row-level security).
