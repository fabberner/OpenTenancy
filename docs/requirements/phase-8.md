# Phase 8 – Usability and quality (phase run)

- **Status:** Done (2026-11-26); answers recorded as decisions 131–151 in `domain-model.md`; pull requests #93–#107 (implementation notes and deviations in requirements 042–053). The full CI workflow runs for the first time when GitHub Actions is available again at the beginning of December 2026.
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase")
- **Scope decided on 2026-11-25:** the items of Phase 8 in the roadmap; WBS check gives a warning only, the end of a subsidy binding is confirmed by one side (management or an owner in the owner portal), the maximum rent check and the cost rent calculator stay under "Later"; the change history is for administrators and managers, never for tenants or owners.

## Items and order
| # | Requirement | Depends on | New ADRs |
|---|---|---|---|
| 1 | `042-task-badge.md` – readable task badge in light and dark mode | – | – |
| 1a | `053-dark-mode.md` – dark mode following the system setting, switchable (System, Light, Dark) in the user and portal menu; added on 2026-11-25 | – | – |
| 2 | `043-list-toolbar.md` – one filter bar for all lists: search field, filter chips, sorting on all columns, state in the URL | – | ADR-025 |
| 3 | `044-detail-tabs.md` – lease, property and contact pages in tabs | – | – |
| 4 | `045-contact-filter-import-export.md` – contact types as filter, import and export of contacts | 2 | – |
| 5 | `046-change-history-roles.md` – change history for managers, "last changed" for the other staff roles | 3 | – |
| 6 | `047-document-types.md` – new document types, validity date with reminder, WBS details | – | – |
| 7 | `048-subsidized-housing.md` – WBS check of leases of subsidized apartments, exemption, end of the binding with confirmation (also in the owner portal) | 6 | – |
| 8 | `049-pictures.md` – pictures of properties and units with picture types, gallery, cover picture, thumbnails | 6 | – |
| 9 | `050-license-files.md` – license file, third-party notices, license check | – | – |
| 10 | `051-ci-jobs-and-test-report.md` – CI split into visible jobs, test report with passed and failed tests | 9 (license check job) | ADR-026 |
| 11 | `052-interactive-tour.md` – tour on first login, restartable from the help | 1–8 (tour shows the final UI) | – |

Each item is one branch and one pull request. Item 2 may be split into two pull requests (component and backend filters first, then the remaining lists) if it gets too large to review; the requirement stays one.

**CI while GitHub Actions is unavailable:** as in the last pull requests, each item is verified locally (backend build, frontend lint/format/unit tests/build, the affected E2E tests on a fresh database) and merged with administrator rights. Item 10 changes the workflow itself and can only be verified fully once Actions runs again (Q19).

## Cross-cutting design
- **Lists (ADR-025):** one standalone component `pm-list-toolbar` (search field, filter chips with menus, "reset filters") and a small extension of `PagedList` (filters as signals, synchronized with the query string). Backend list endpoints keep `PageQuery`/`SortOptions` and get typed filter parameters per endpoint (e.g. `status`, `propertyId`, `from`, `to`) – no generic filter language.
- **Detail pages:** Angular Material tabs (`mat-tab-group` with `mat-tab-nav-bar`-like URL fragment `?tab=`); sections load their data only when their tab is opened (existing sections are reused unchanged inside the tabs).
- **Permissions (ADR-016):** new `CONTACT_EXPORT` (ADMIN, MANAGER), `CONTACT_IMPORT` (ADMIN, MANAGER, CLERK), `SUBSIDY_CONFIRM` (ADMIN, MANAGER); `AUDIT_READ` also for MANAGER. Portal confirmation of a binding end is a portal action of an owner of the unit (`PortalScope`).
- **Personal data:** the export contains personal data – own permission, audit event, sensitive fields only with `PERSONAL_DATA_READ`; imported files are not stored; WBS details are sensitive personal data (income-based) and visible only with `PERSONAL_DATA_READ`.
- **Documents:** new categories need the check constraint `document_category_check` extended (changeset), the enum, the i18n keys and the help; picture types and validity dates are new nullable columns of `document`.
- **Help and "What's new":** every item updates the help in both languages with screenshots in the same pull request (CLAUDE.md); item 9 and 10 have no user-visible change except the license page (Q17) and get `no-docs` otherwise.
- **Demo data:** a valid WBS for the tenant of the subsidized demo apartment, a second subsidized apartment whose binding ended last month (confirmation pending), pictures of Lindenhof (exterior, floor plan, damage), a few contractors with tickets.

## Reference example: WBS check
Demo unit "Wohnanlage Lindenhof, WE 02" is subsidized (binding until 31.12.2031), 2.5 rooms, 58.25 m². Lease with contract date 15.03.2027, start 01.04.2027, two persons.

| Case | WBS of a party | Result |
|---|---|---|
| A | valid 15.01.2027–14.01.2028, household 2, up to 3 rooms / 60 m² | no warning |
| B | valid 15.01.2026–14.01.2027 (expired before the contract date) | warning "WBS not valid on the contract date" + task |
| C | valid, household 1, up to 2 rooms / 50 m² | warnings "household of the WBS (1) smaller than the persons of the lease (2)" and "unit (2.5 rooms, 58.25 m²) larger than the WBS allows (2 rooms, 50 m²)" |
| D | none, exemption by the housing office recorded with reason | no warning, exemption shown |
| E | none | warning "no WBS of a lease party" + task |

Binding end (new demo apartment "WE 07" with binding until 31.10.2026): from 01.11.2026 the unit shows "Binding ended – confirmation pending" and the task "Confirm end of the subsidy binding"; WBS checks still run. A manager confirms "binding ended" on 05.11.2026 → the unit is no longer subsidized, "Binding ended on 31.10.2026, confirmed by … on 05.11.2026" stays visible, the task is done. Alternative: an owner confirms "extended until 31.10.2036" in the owner portal → the unit stays subsidized with the new date, a new reminder task is planned six months before.

## Domain questions
Please answer or confirm the recommendations; they are recorded as decisions 131 ff. in `domain-model.md`.

### Lists and pages
- **Q1 – Filters per list:** the filters listed in requirement 043 (e.g. leases: status, property; payments: status, bank account, period; tasks: status, type, assignee, due period).
  *Recommendation: as listed; further filters on request later.*
- **Q2 – Keeping filters:** filters, sorting, search and page are kept in the URL (bookmarks, browser back, sharing a link with a colleague); no saved filter presets per user.
  *Recommendation: as proposed.*
- **Q3 – Tabs:** lease: Overview, Parties, Rent and terms, Account, Meters and handovers, Documents, Tasks, History; property: Overview (buildings, units), Owners and accounting, Costs and heating, Meters and components, Tickets and tasks, Leases, Documents and pictures, History (WEG: Community); contact: Overview (addresses, bank accounts), Leases and ownerships, Portal, Tasks, Documents, History. The open tab is part of the URL; warnings stay above the tabs.
  *Recommendation: as proposed.*

### Contacts
- **Q4 – Contact types:** derived from the data, no extra field to maintain: **tenant** (party of a current or future lease), **former tenant** (only ended leases), **owner** (current ownership or WEG unit), **service provider** (vendor of a bill or contractor of a ticket – or marked by hand, see below), **portal user** (active portal account); plus person/company. Because a new service provider has no bill or ticket yet, the contact form gets a checkbox "Service provider" with an optional trade (e.g. plumber; selection list).
  *Recommendation: as proposed.*
- **Q5 – Import:** CSV (UTF-8, separator `;` or `,`) and Excel (.xlsx), up to 5,000 rows; columns are mapped in a dialog (mapping remembered per organization); same validation as the form (phone numbers normalized); duplicates (same email, or same name and date of birth, or same company name) are shown and skipped unless "import anyway" is chosen; valid rows are imported, invalid rows are listed with reason and can be downloaded. Imported: name, salutation, title, company, email, phones, current address, date of birth, nationality, description, service provider/trade – no bank accounts (IBANs need checking and SEPA mandates).
  *Recommendation: as proposed.*
- **Q6 – Export:** CSV and Excel of the current filtered list; permission `CONTACT_EXPORT` (ADMIN, MANAGER); sensitive fields (date and place of birth, nationality, ID card) only if the user may read them and "include sensitive data" is ticked; every export is an audit event with the number of contacts; no bank accounts.
  *Recommendation: as proposed.*

### Change history
- **Q7 – Who sees what:** ADMIN and MANAGER: audit log page and history tabs with old and new values (masking unchanged, decision 85). CLERK, ACCOUNTANT, READONLY: "Created by … on …, last changed by … on …" on every detail page, no history. Tenants and owners: nothing.
  *Recommendation: as proposed.*

### Documents
- **Q8 – New document types:** housing entitlement certificate (WBS), certificate (e.g. landlord confirmation § 19 BMG, rent arrears clearance), energy certificate, insurance policy, protocol (handover protocols, meeting minutes). Existing handover protocol PDFs (today "contract") and meeting minutes are moved to "protocol" once.
  *Recommendation: as proposed.*
- **Q9 – Validity date:** every document can have a "valid until" date; for WBS, energy certificate and insurance it is offered prominently. A task is created 60 days before expiry for energy certificates and insurance policies (renewal) – for WBS no task (a WBS only has to be valid when the lease is concluded).
  *Recommendation: as proposed.*
- **Q10 – WBS details:** holder (contact), issuing authority, issue date, valid until, household size, permitted size (rooms and/or m²), type/income limit (free text, e.g. "WBS 140"); visible only with `PERSONAL_DATA_READ` (ADMIN, MANAGER, CLERK); kept as long as the contact's other personal data (deletion concept).
  *Recommendation: as proposed.*

### Subsidized housing
- **Q11 – Date of the check:** the WBS must be valid on the contract date of the lease, or on the lease start if no contract date is recorded.
  *Recommendation: as proposed (the WBS is presented when the lease is concluded).*
- **Q12 – What is checked:** a WBS of at least one lease party exists and is valid at that date; its household size is at least the number of persons of the lease; the unit is not larger than the WBS allows (rooms or m², whichever is stated). Each failed check is a warning on the lease and the unit list marks the lease; one task per lease "Check WBS" for the property's responsible user. Only leases that start while the unit is subsidized are checked.
  *Recommendation: as proposed.*
- **Q13 – Exemption:** an exemption (Freistellung) by the housing office is recorded on the lease with date, reason and optional document; it removes the warnings of that lease.
  *Recommendation: as proposed.*
- **Q14 – Confirming the end:** staff with `SUBSIDY_CONFIRM` (ADMIN, MANAGER) or any current owner of the unit in the owner portal (rental owner of the property or WEG owner of the unit) confirms either "binding ended" or "binding extended until …" (with optional note); one confirmation is enough. Before the date nobody can confirm the end; an extension can be entered at any time on the unit form as today.
  *Recommendation: as proposed.*
- **Q15 – Notifying the other side:** when an owner confirms in the portal, a task "Subsidy binding confirmed by owner – please check" goes to the responsible user; when staff confirms, owners with portal access get an email notification (only a link, as decision 95).
  *Recommendation: as proposed.*

### Pictures
- **Q16 – Picture types and storage:** pictures are documents of category "picture" with a picture type: exterior, interior/room, floor plan, condition, damage, fittings, meter, other (default codes, translated); organizations can add own types via the selection lists (shown as entered). JPEG, PNG, WebP and HEIC (converted to JPEG) up to 20 MB; a thumbnail (max. 480 px) is created on upload. Each property and unit can have one cover picture. The unit gallery also shows the photos of its handover protocols (type "condition") and of its tickets (type "damage") read-only.
  *Recommendation: as proposed.*

### License, CI, tour
- **Q17 – License:** `LICENSE` with the AGPL-3.0 (answered 2026-11-25, decision 258). Third-party licenses as `THIRD-PARTY-NOTICES.md` (generated) and in the application on a page "Licenses" (reachable from the help), because some licenses require showing the notice to users.
  *Recommendation: as proposed.*
- **Q18 – Forbidden licenses:** the license check fails for GPL (without classpath/linking exception), AGPL, SSPL, BUSL/Commons Clause and unknown licenses; LGPL, MPL, EPL, CDDL are allowed (used as libraries, unmodified) and listed.
  *Recommendation: as proposed.*
- **Q19 – CI without Actions:** the new workflow is written and its parts verified locally (JUnit reports of Gradle, Vitest and Playwright; the summary script); the full workflow runs when Actions is available again – at the beginning of December 2026 (answered 2026-11-25). More jobs mean slightly more Actions minutes (about 2–4 minutes of setup per job, reduced by caches).
  *Recommendation: as proposed; the item comes late in the phase.*
- **Q20 – Tour:** with driver.js (MIT): one staff tour (about 8 steps: navigation, dashboard, search and filters, a detail page with tabs, tasks badge, help, settings for administrators) and one short portal tour (about 4 steps) for tenants and owners. Shown once after the first login per user (remembered on the server, so it does not reappear on another device), skippable, restartable from the help and the user menu; **every start adapts to the current display – desktop, tablet or phone – with its own steps and placement** (answered 2026-11-25); texts in both languages. E2E tests and screenshots switch it off.
  *Recommendation: as proposed.*
