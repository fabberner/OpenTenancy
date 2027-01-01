# Roadmap

Order based on dependencies and value. Each phase ends with working, tested software.

## Phase 0 – Foundation
- [x] Repo, structure, CI (build + tests)
- [x] Backend skeleton (Spring Boot, Liquibase, Testcontainers)
- [x] Frontend skeleton (Angular, routing, layout, i18n foundation)
- [x] Authentication and tenant model (organization, users, roles)
- [x] Walking skeleton: one record from UI through API to DB and back (organization settings)
- [x] Full stack as Docker images, started locally via Docker Compose (NAS deployment later)

## Phase 1 – Master data (MVP core)
- [x] Properties and buildings
- [x] Units (apartment, commercial, parking space) with areas and features
- [x] Persons/contacts (tenants, owners, service providers)
- [x] Owner assignment to properties
- [x] Document storage per property/unit/person (upload, categories)

## Phase 2 – Tenancies and payments
- [x] Leases (term, rent, utility prepayment, deposit)
- [x] Charges (generate monthly rent receivables automatically)
- [x] Record payments, bank statement import (CSV/CAMT.053), automatic matching
- [x] Open items list and dunning (drafts, manual approval)
- [x] Rent adjustments (step, index, increase to comparable rent) with deadline checks

## Phase 3 – Utility costs
- [x] Cost types and allocation keys (area, persons, consumption, units)
- [x] Recording of receipts for operating costs
- [x] Meter readings and consumption tracking
- [x] Take over heating/hot water costs per unit from metering service statements
- [x] Utility statement per lease (including mid-year move-in/move-out)
- [x] PDF generation and deadline monitoring (12 months after the billing period)

## Phase 4 – Operations and communication
Requirements and domain questions: `docs/requirements/phase-4.md` (017–021).
- [x] Tasks and follow-ups (deadlines, maintenance)
- [x] Damage reports/tickets with status and contractor assignment
- [x] Form letters and email dispatch with templates
- [x] Handover protocols (move-in/move-out)
- [x] Dashboard with key figures (vacancy, open items, upcoming deadlines)

## Phase 5 – Professional management
Requirements and domain questions: `docs/requirements/phase-5.md` (022–026).
- [x] Role and permission concept for teams (clerk, accountant, manager)
- [x] Owner statements and owner reports
- [x] DATEV/accounting export
- [x] Audit log
- [x] Bulk functions (rent increases, statements for many properties)

## Phase 6 – Portals and extensions
Requirements and domain questions: `docs/requirements/phase-6.md` (027–032).
- [x] Tenant portal (documents, damage reports)
- [x] Own heating cost calculation per HeizkostenV (consumption share 50–70 %, from meter readings)
- [x] WEG: community, budget and house money
- [x] WEG: annual statement and asset report
- [x] WEG: owners' meetings and resolution register
- [x] Owner portal

## Phase 7 – User documentation
Requirements and domain questions: `docs/requirements/phase-7.md` (033–041).
- [x] Help area in the application (ngx-markdown, German and English, generated screenshots, consistency checks, "What's new")
- [x] Documentation: master data
- [x] Documentation: leases
- [x] Documentation: payments and dunning
- [x] Documentation: utility costs and statements
- [x] Documentation: operations and communication
- [x] Documentation: professional management
- [x] Documentation: WEG administration
- [x] Documentation: portals (including help in the tenant and owner portal)

Phases 8–11 and the investigations were agreed on 2026-11-25, the self-hosting package on 2026-11-27 (now Phase 14), Phases 12 and 13 on 2026-11-28; open domain questions are collected when a phase is prepared.

## Phase 8 – Usability and quality
Requirements and domain questions: `docs/requirements/phase-8.md` (042–053).
- [x] Task badge readable in light and dark mode (fixed red with white number)
- [x] Dark mode (follows the system setting, switchable in the user menu and the portal; added 2026-11-25)
- [x] Uniform search fields in a filter bar (Material 3 style)
- [x] Sorting on all table columns and filters (chips for status, property, period, …; server-side, kept in the URL) in all lists
- [x] Lease page in tabs (overview, parties, rent and terms, account, documents, handovers, history); same pattern for property and contact pages
- [x] Contacts: filter by type (tenant active/former, owner, contractor, portal user, person/company); import and export (CSV/Excel with column mapping, preview and error list; export with its own permission and audit entry)
- [x] Document types: housing entitlement certificate (WBS, with validity), certificate (e.g. landlord confirmation, rent arrears clearance), energy certificate, insurance, protocol
- [x] Subsidized housing: WBS check for leases of subsidized apartments (warning only, plus task; exemption by the housing office with reason); after the end of the binding the status "subsidized" is removed only after confirmation by one side – the management or an owner in the owner portal ("binding ended" or "extended until …")
- [x] Pictures for properties and units with picture types (exterior, interior/room, floor plan, condition, damage, fittings, meter, other; extendable as selection list), gallery with filter, cover picture
- [x] Change history for administrators and managers (change of decision 84); other staff roles see what is relevant to them (e.g. "last changed by … on …"); never in the portals
- [x] License files: `LICENSE` (AGPL-3.0-only), generated third-party notices, license check in CI
- [x] CI split into visible jobs (backend compile / unit tests / integration tests, frontend lint / unit tests / build, Docker images, E2E in shards) and a test report job that lists passed and failed tests without reading logs
- [x] Interactive tour on first login (per role), restartable from the help (decision 125)

## Phase 9 – Templates and languages
Requirements and domain questions: `docs/requirements/phase-9.md` (054–057; the editor comes first, then layout, document templates, languages).
- [x] Letter layout (letterhead, logo and embedded pictures, footer, CSS) editable by administrators
- [x] Template editor with syntax highlighting and placeholder completion (Thymeleaf in a restricted mode, no free expressions); preview as today
- [x] All generated documents as visible, adaptable templates (dunning letter, statements, meeting invitation and minutes, …), listed in the help
- [x] Correspondence language per contact (default: organization language); templates per language (German and English first); letters and emails are generated in both languages and sent in one of them

## Phase 10 – Portal self-service and processes
- [x] Unit detail page (`/units/:id`, added 2026-11-27): overview with master data, cover picture, social housing, owner, current tenant and vacancy; tabs for leases (tenant history), meters and components, pictures, tickets and tasks, documents, history; linked from the unit table, the lease and the owner portal
- [x] Requests in the tenant portal with review by the management (common model: type, status, answer in the portal)
- [x] Meter readings by tenants with photo (mobile camera from the browser or upload), plausibility check, approval by the management
- [x] Requests: change of contact data, new co-resident (persons for allocation), sublease permission (§§ 540, 553 BGB), landlord confirmation (§ 19 BMG)
- [x] Process templates instead of a BPMN engine (agreed 2026-11-25): steps with deadlines, assignees and links to functions, progress on lease or property – new letting, termination and move-out, dunning, rent increase, utility statement, repairs, annual inspection, recording repair needs, meter reading, shut-off valves
- [x] Purchase and sale (change of owner) as process

## Phase 11 – Jurisdictions and lease contracts
Requirements and domain questions: `docs/requirements/phase-11.md` (064–065).
- [x] Jurisdiction per property (country of the building); legal rules behind one interface per country; Germany implemented, Austria and Switzerland as framework with warnings that the legal automatics do not apply
- [x] Lease contracts generated from lease, parties, managers, owners, building, unit and condition description, also for leases starting in the future; contract templates per jurisdiction (DE, AT, CH)

## Phase 12 – Reports and landlord finances
Agreed on 2026-11-28; requirements and domain decisions: `docs/requirements/phase-12.md` (066–073).
- [x] Due date per lease (default third working day), days until rent counts as missing, missing rent in the tenant portal, arrears by age
- [x] Expense groups: cost types for costs not passed on (maintenance, modernization, management, financing, legal …) with tax category
- [x] Reports with charts: vacancy, tenure and turnover, rent roll (cold/warm rent), expected and received rent, arrears, operating/heating/repair cost development, costs per let unit and per m², income and expenses; dashboard charts
- [x] Exports of reports and lists (Excel, CSV), charts as PNG
- [x] Loans with repayment plan, special repayments, interest changes, bank payment check, task before the fixed interest ends
- [x] Tax overview per property, owner and year (labels of the Anlage V), depreciation, spreading maintenance (§ 82b EStDV)
- [x] Deposit management: instalments, interest, overview, deposit settlement with retention and letter
- [x] Charts for owners in the owner portal

## Phase 13 – Statements, users and developer documentation
Agreed on 2026-11-28; requirements and domain decisions: `docs/requirements/phase-13.md` (074–079).
- [x] Statement positions (cost types grouped, default in the settings, changeable per property) and mixed allocation keys
- [x] New layout of the utility statement (result first, calculation per position, heating page, § 35a page, previous year)
- [x] Plausibility checks for utility statements (previous year, missing and duplicate bills, prepayments, consumption outliers)
- [x] "All roles" shortcut for small management companies
- [x] Developer documentation in `docs/developer/` with generated ER diagrams, sequence diagrams, API guide and `.http` files
- [x] House rules per property from a sample template, versioned, attached to lease contracts and shown in the tenant portal

## Phase 14 – Self-hosting package
Agreed on 2026-11-27 (investigation [operation](investigations/operation.md), ADR-031), approved on 2026-11-29 with decisions 249–255. Requirements and domain questions: `docs/requirements/phase-14.md` (080–084). Needs GitHub Actions for publishing the images; building and the other items are verified locally.
- [x] Published images: multi-arch builds (`linux/amd64`, `linux/arm64`) of backend and frontend in CI, versioned and pushed to the GitHub Container Registry
- [x] Installation: `infra/self-hosting/` with Compose file, Caddy (automatic TLS), `.env` template; Keycloak in production mode with its own database and a realm without demo users; `setup.sh` checks the machine, generates secrets and creates the first organization and administrator
- [x] Continuous backups: PostgreSQL image with pgBackRest (WAL archiving, weekly full and daily differential backups, encrypted repository on S3, SFTP or a share outside the machine), document copy with delayed deletions, `restore.sh` to any point in time, monthly automatic restore test, CI job setup → backup → point-in-time restore
- [x] Backup and system status in the application: Settings › Backup for administrators (last backup, WAL archive, restore test, disk space), warnings as task and email
- [ ] Updates and documentation: `update.sh` (backup, new image version, health check) and rollback by point-in-time restore; operations handbook and help chapter "Installation and operation" (de/en), tested on a Linux server and on the Synology NAS – implemented and tested locally (PR of 084); the test on the Linux VM and the NAS is open

## Phase 15 – Website, quality and usability
Agreed on 2026-11-29 (feature list of the owner, decisions 257–266). Requirements: `docs/requirements/phase-15.md` (085–091).
- [x] Product website (de/en) in `website/`, local for now: features with generated screenshots, installation, download placeholder until the open source publication, support on time and material, imprint and privacy policy; kept current with "What's new"
- [x] No application shell before the login; Keycloak login theme in the look of the application
- [x] UI language per user (portal: the correspondence language of the contact), passed to Keycloak
- [x] New design of the reports in the style of the dashboard (design draft approved first)
- [x] Security analysis (OWASP Top 10, tenant isolation, permissions, portal, uploads, self-hosting) with fixes of critical and high findings; dependency, image and secret scans in CI – [report](security/2026-11-security-analysis.md)
- [x] Extended E2E tests: gap analysis, missing flows, portal on phone size, Firefox and WebKit for core flows, accessibility checks
- [x] Release pipeline checked locally (actionlint, act, multi-arch build, smoke test); first real release when GitHub Actions works again

## Phase 16 – Communication and data
Agreed on 2026-11-29 (decisions 267–271). Requirements: `docs/requirements/phase-16.md` (092–096), approved and done on 2026-11-30 (decisions 273–284).
- [x] Documents sent to tenants or owners in the portals with a short note, tags and time stamp; email notice, read confirmation, withdrawal; list of all dispatches
- [x] Contact notes for calls, emails (also `.eml`) and conversations at property, unit, tenant, owner and lease; one communication timeline per object
- [x] Kanban board for tasks (open, in progress, waiting, done) and for tickets
- [x] Picture groups (e.g. a renovation) with title, date or period, before/after, link to ticket and bills, optionally shown to owners
- [x] Import of properties, buildings and units from CSV/Excel (column mapping, preview, error list, template)

## Phase 17 – Distribution
Agreed on 2026-11-29 (decisions 258, 272). Requirements: `docs/requirements/phase-17.md` (097–101), approved on 2026-11-30 (decisions 285–303).
- [ ] First release (alpha `2026.12.0-alpha.1`) and the test installation updated with it
- [x] Desktop app as a client for an installation (Electron; Windows, Linux, macOS)
- [x] Desktop app fully local (bundled PostgreSQL, documents on the file system, local login; no portal)
- [x] Replace Liquibase 5 (Functional Source License, not AGPL-compatible) by Liquibase 4.x or Flyway (security analysis, section 4)
- [ ] Open source publication (AGPL-3.0, CLA): `SECURITY.md` with a reporting address, license and notices, source link in the application, public images, website online with download, signed desktop builds (SignPath Foundation, Apple Developer ID), Homebrew cask in an own tap

## Phase 18 – Identity and publication
Agreed on 2026-11-30 (decisions 304–310). Requirements: `docs/requirements/phase-18.md` (102–107), approved on 2026-11-30 (decisions 311–325).
- [x] Major updates before the first release: PostgreSQL 19, TypeScript 7 (done or postponed with a reason)
- [x] Product name OpenTenancy everywhere users and contributors see it (internal names stay)
- [x] Icon and colors: app icons, favicons, website, login pages
- [x] Website: screenshots open large, always light, dark mode as a feature; demo data that show the features
- [x] GitHub ready for the public: CLA instead of DCO, CI only for changed areas, outside contributors, issues, discussions, labels, website on `opentenancy.org`
- [x] SonarQube: local baseline scan and fixes, SonarQube Cloud job switched on at the publication

## Phase 19 – Design and usability
Agreed on 2026-11-30 (decisions 308–310); requirements 108–116 and the open questions in `requirements/phase-19.md` (approved 2026-12-01, decisions 327–341).
- [x] Visual concept first (approved as a design): colors from the icon, cards that separate areas, link style (no highlighted text links on the overview and in tables), tabs with icons, the help search field like the other filter fields
- [x] Settings grouped as tabs instead of the links at the bottom
- [x] Tooltips where useful; long field hints shortened, the full text as an info tooltip
- [x] Light/dark mode in the user menu
- [x] Profile pictures for staff and portal users, visible to others (decision 310)
- [x] Automatic logout after 30 minutes of inactivity with a warning, configurable per organization, also in the portal (decision 309)
- [x] Flags next to languages, nationalities and countries in selections and lists (bundled SVG flags, no CDN)
- [x] Payment entry: choose the property first, then only its bank accounts and leases; clearer form
- [x] Desktop app: choose the installation (server or this computer) at every start and switch it from the menu

## Phase 20 – Mobile apps
Agreed on 2026-11-30 as a later phase; requirements 117–120 and the open questions in `requirements/phase-20.md` (approved 2026-12-01, decisions 344–352).
- [x] iPhone, iPad and Android as clients of a server installation: installable web app, staff area on the phone, `/device-setup` for certificates, Capacitor apps (requirements 117–120; iOS build open until Xcode or Actions)

## Phase 21 – Usability, history and operation
Agreed on 2026-12-01 from the list of fixes of that day (decisions 354–361); requirements 121–130 and the open questions in `requirements/phase-21.md`.
- [x] Interface fixes: tour out of the user menu, letters filter spacing, help search focus, country field, language flag, whole ticket rows, one search field style, favicon, cost limit
- [x] Income and expenses marked in all money tables (free bookings later)
- [x] Detail pages with five tab groups instead of up to 13 tabs
- [x] History in words, as a side panel, with undo of a change of master data
- [x] Notes card on the overviews, pinned notes
- [x] Six colour schemes, chosen per organization
- [x] Short page tours for the main pages
- [x] Logging for operation: request id, business events, no personal data (ADR-045)
- [x] Shorter and cheaper CI runs
- [x] Website: concept in two variants, then the rebuild

## Phase 22 – One interface and global search
Agreed on 2026-12-02 from the frontend review and the list of that day (decisions 370–379, 390, 391); requirements 131–142 and the decisions in `requirements/phase-22.md`.
- [x] Interface fixes: history line, portal notices, selection lists, favicon, Enter at login, portal buttons, aligned actions, payments filter
- [x] Undo understood and on more records
- [x] Common page building blocks: header, info card, links, buttons, empty states, full width
- [x] Consistent navigation: whole rows, accounting as tabs, one tab bar, ticket course, letters and email outbox
- [x] Portals like the staff app, bottom bar on phones
- [x] Portal documents in categories, letters and house rules, the utility statement explained
- [x] Properties as picture tiles
- [x] Assistants for long forms, no lost input
- [x] Login page with drawn houses
- [x] One tour through all main pages
- [x] Global search (staff and portal)
- [x] CI jobs locally with `act`

## Phase 23 – Notifications
Agreed on 2026-12-02 (decisions 380–386); requirements 143–146 and `requirements/phase-23.md`.
- [x] Notification centre: bell, preferences, daily summary
- [x] Notifications for staff: new tickets and requests, replies, due tasks, statement deadlines, rent arrears
- [x] More portal notifications
- [x] Guide for email providers (Mailgun and alternatives) and a test email

## Phase 24 – Utility statement assistant
Agreed on 2026-12-02 (decisions 387–389, 392); requirements 147–148 and `requirements/phase-24.md`.
- [x] Utility statement as a guided flow of six steps
- [x] Completeness check before calculating, readings requested from tenants
- [x] Investigation Minijobs (see below)

## Phase 25 – Login, portal access, requests and phones
Agreed on 2026-12-03 from the list of that day (decisions 393–405); requirements 149–153 and `requirements/phase-25.md`.
- [x] Login by day and night (street scene), straight back to the login, Enter in the local stack, payout selection fix
- [x] Access code letter and invitation emails per role, room for the portal search
- [x] Follow-up tasks when approving requests, readable request list
- [x] Phone layout of all main pages, search as a magnifier
- [ ] iOS app on iPhone and iPad (free Apple ID; TestFlight later) – tested on an iPhone; an iPad is still open

## Phase 26 – Setup assistant, export and import
Agreed on 2026-12-03 (decisions 406–412); requirements 154–157 and `requirements/phase-26.md`.
- [x] Setup assistant: organization, users, templates, email
- [x] Full export as ZIP (CSV, documents, JSON) and import into an empty organization
- [x] Automatic export into a folder, with an optional password (requirement 206)
- [x] Nightly jobs make up for missed runs and show their problems (requirement 208)
- [x] Undelivered emails are noticed, and their deadlines stay open (requirement 209)
- [x] Exports and imports name what is missing, and failures are noticed (requirement 210)
- [x] Failures and expiries nobody was told about (requirement 211)
- [x] A street on the loading screen and the login page of the desktop app (requirement 212)
- [x] Import a whole property from a workbook, interface description
- [x] Drop files onto the application

## Phase 27 – Mailboxes and correspondence
Agreed on 2026-12-03 (decisions 413–419); requirements 158–161 and `requirements/phase-27.md`.
- [x] Mailboxes per organization and per user (IMAP/SMTP), inbox
- [x] Correspondence: letters and emails, taking emails over
- [x] Send letters and documents by email
- [x] Microsoft 365 and Google mailboxes (OAuth)

## Phase 28 – Paperless-ngx: document inbox
Agreed on 2026-12-04 (decisions 420–431); requirements 163–164 and `requirements/phase-28.md`. Optional: without a connection nothing changes.
- [x] Paperless-ngx connection per organization (requirement 163)
- [x] Document inbox: documents tagged in Paperless filed with property, unit, contact or lease (requirement 164)

## Phase 29 – Paperless-ngx: bills
Agreed on 2026-12-04 (decisions 432–437); requirement 165 and `requirements/phase-29.md`.
- [x] Bills prefilled from Paperless documents (requirement 165)

## Phase 30 – Document full text, text recognition and export to Paperless-ngx
Agreed on 2026-12-05 (decisions 438–452); requirements 166–169 and `requirements/phase-30.md`.
- [x] Paperless inbox as a tab of "Documents", search field as in the other lists (requirement 166)
- [x] Full text of documents: text layer, full-text search with passage for staff and portal (requirement 167)
- [x] Text recognition (OCR) for scans and photos in a separate container (requirement 168)
- [x] Send documents to Paperless-ngx, bulk export (requirement 169)

## Phase 31 – Actions from documents: ticket and termination
Agreed on 2026-12-05 (decisions 453–458); requirements 170–171 and `requirements/phase-31.md`.
- [x] Ticket and bill from any document (requirement 170)
- [x] Record a tenant's notice of termination from the letter (requirement 171)

## Single features after phase 31
- [x] Overview with key figures, "To do" by urgency and deadlines by day (requirement 172, decisions 459–462)
- [x] House rules: the sample text editable, versions revised as new versions (requirement 173, decisions 463–466)

## Phase 32 – Operations: service contracts, inspection plan and keys
Agreed on 2026-12-06 (decisions 467–481); requirements 174–176 and `requirements/phase-32.md`.
- [x] Service providers with trades, service contracts with notice reminders and price history (requirement 174)
- [x] Inspection and maintenance plan with catalogue, proof and PDF (requirement 175)
- [x] Key register: locking systems, issue and return with receipt, loss (requirement 176)

## Phase 33 – Appointments and circulars
Agreed on 2026-12-06 (decisions 482–493); requirements 177–178 and `requirements/phase-33.md`.
- [x] Appointments, calendar, invitations, iCal feed and slot booking in the portal (requirement 177)
- [x] Circulars to tenants: portal, email, letter and stairwell notice (requirement 178)

## Phase 34 – On site and re-letting
Agreed on 2026-12-06 (decisions 494–506); requirements 179–180 and `requirements/phase-34.md`.
- [x] Site inspection on the phone or tablet, also offline (requirement 179)
- [x] Re-letting: listing, public application, self-disclosure in stages, viewings, selection (requirement 180)

## Phase 35 – Money and bills
Agreed on 2026-12-07 (decisions 509–521); requirements 181–182 and `requirements/phase-35.md`.
- [x] SEPA direct debit for rents and house money: mandates, pre-notification, pain.008 file, returned debits (requirement 181)
- [x] Receive e-invoices (XRechnung, ZUGFeRD) as bill proposals (requirement 182)

## Phase 36 – Consumption and contractors
Agreed on 2026-12-07 (decisions 522–530); requirements 183–184 and `requirements/phase-36.md`.
- [x] Monthly consumption information (§ 6a HeizkostenV) from the bved web service or a file (requirement 183)
- [x] Contractor link: accept, propose a date, report done, upload the invoice (requirement 184)

## Phase 37 – Confirm and report
Agreed on 2026-12-07 (decisions 531–539); requirements 185–186 and `requirements/phase-37.md`.
- [x] Confirmation by link: handover protocol, key receipt, house rules, consent to a rent increase, SEPA mandate (requirement 185)
- [x] Menu in groups; related pages combined into entries with tabs (requirement 187, decision 541; inserted on request)
- [x] Monthly owner report in the owner portal and by email (requirement 186)

## Phase 38 – Security
Agreed on 2026-12-08 (decisions 542–551); requirement 188 and `requirements/phase-38.md`; fixes of the security analysis of December 2026.
- [x] Client address behind the reverse proxies: rate limits, confirmation proofs, Keycloak administration (requirement 188, item 1)
- [x] Updates of images and dependencies; Trivy and gitleaks in the local checks (requirement 188, item 2)
- [x] Safe file responses; file types checked on import (requirement 188, item 3)
- [x] Migrations without superuser (requirement 188, item 4)
- [x] Check of outgoing addresses for Paperless-ngx and mailboxes (requirement 188, item 5)
- [x] Tokens out of the access log, notice on connected mailboxes, two-factor sign-in (requirement 188, item 6)

## Phase 39 – Fixes and foundations of the interface
Agreed on 2026-12-09 (decisions 552–560); requirements 189–191 and `requirements/phase-39.md`; from the frontend review of December 2026.
- [x] Visible faults: broken words in cards, deposit card, bills table, portal home page, page navigation of empty lists (requirement 189)
- [x] Shared measures: breakpoints, spacing, messages, section headers, dialog sizes, one field form; checked by source tests instead of stylelint (requirement 190, decision 652)
- [x] Building blocks for status, notices, empty sections; tables on the card surface (requirement 191)

## Phase 40 – One page structure
Agreed on 2026-12-09 (decisions 561–568); requirements 192–194 and `requirements/phase-40.md`.
- [x] One page header on every page with a "More" menu; one view switch; uniform data cards (requirement 192)
- [x] One order of tabs, segments and filters; accounting in four areas; filters as chips (requirement 193)
- [x] Row actions and the wording of buttons (requirement 194)

## Phase 41 – Portal, phone and interface guideline
Agreed on 2026-12-09 (decisions 569–571); requirements 195–197 and `requirements/phase-41.md`.
- [x] Portals with the navigation and building blocks of the staff app (requirement 195)
- [x] Accounting lists as cards on phones (requirement 196)
- [x] Interface guideline, building-blocks page, E2E walk over all pages (requirement 197)
- [ ] Later: one building block for KPI tiles on dashboard, reports and owner portal (review proposal C9, postponed on 2026-12-09)

## Phase 42 – Planned, not built
Agreed on 2026-12-15 (decisions 601–653); requirements 213–225 and `requirements/phase-42.md`. An audit found 87 sub-tasks of earlier requirements that were planned but not built.
- [x] Statements and taxes (requirement 213)
- [x] Payments, dunning, deposits, loans, reports (requirement 214)
- [x] Owners and WEG (requirement 215)
- [x] Appointments and key register (requirement 216)
- [x] Templates, letters and bulk runs (requirement 217)
- [x] Mailboxes, correspondence and Paperless (requirement 218)
- [x] Documents, pictures, confirmations, portal (requirement 219)
- [x] Tenant requests and meter readings (requirement 220)
- [x] Lists, filters and small interface promises (requirement 221)
- [x] Processes, setup, import, rent steps (requirement 222)
- [x] Desktop, apps, security and operation (requirement 223)
- [x] Help, screenshots and website (requirement 224)
- [x] Tests, demo data and documentation (requirement 225)

## Investigations
Result as document and ADR, no code.
- [x] Minijobs for caretaking, cleaning and gardens (`investigations/minijobs.md`): registration with the Minijob-Zentrale, payroll, records, what is possible without certified software, cost allocation; at the end of phase 24 (decision 392)
- [ ] Listings on Kleinanzeigen, ImmoScout24, Immowelt etc.: interfaces and conditions; OpenImmo export first, ImmoScout24 API later (agreed 2026-11-29; exposé and ad text come with requirement 180)
- [ ] Annual data exchange with metering companies (bved Standard 3.10: master data and costs to the company, results back; decision 526)
- [ ] Cost rent calculator with a selectable calculation basis (II. BV/NMV 1970/WoBindG, rent from the funding decision, further state rules when a source exists), check against the lease rent and increase letter; needs a real example for the hand-calculated tests (agreed 2026-11-29; replaces the two "Later" items on cost rent)
- [x] Operation: cloud (e.g. Hetzner, Scaleway, Render, Fly.io instead of Heroku), local, own server or NAS (ARM images, backups); standalone desktop app (Electron/Tauri) and what it would need – [result](investigations/operation.md): self-hosting first as Compose installation package with continuous backups, SaaS later, no desktop app (ADR-031)
- [x] Paperless-ngx full text in the global search (option F): discussed 2026-12-05 – replaced by full text and text recognition in OpenTenancy itself (phase 30, ADR-051), so OpenTenancy's permissions apply
- [x] MCP interface: read-only access for staff from Claude (custom connector, OAuth via Keycloak, same permissions and tenant isolation, switchable per organization, data processing agreement); implementation as its own feature afterwards – [result](investigations/mcp-interface.md): proposal, implementation postponed (ADR-032)

## Later
- [ ] Full text of Office files and emails (Word, Excel, ODT, EML) in the text queue of ADR-051 (agreed 2026-12-05)
- [ ] MCP interface for Claude (ADR-032), after Phase 14
- [ ] SaaS operation on an EU virtual server (operation investigation, section 6)
- [ ] Bank connection (FinTS/PSD2 provider) – postponed on 2026-11-19; CSV/CAMT import stays
- [ ] VAT for commercial leases with VAT option (decision 20, postponed in Phase 5)
- [ ] Legal rules for Austria and Switzerland (needs a domain source)
- [ ] Faster open items for large portfolios: list, totals and export run several queries per lease (13–16 s for 2,000 leases); load the leases in sets, amounts unchanged and checked by tests (agreed 2026-12-26, after the publication)
- [ ] Desktop app on Linux without a keyring: the SMTP password and the key of the backups are stored unencrypted in `settings.json` (`safeStorage` not available); warn the user or refuse to store them (agreed 2027-01-01)

## Procedure per phase
Applies from Phase 2 on. Phase 1 is finished feature by feature (see below).

1. **Prepare the phase:** Claude creates one requirements document per open item in `docs/requirements/` (template: `docs/requirements/_template.md`), each with an implementation plan, plus one list of all open domain questions of the phase.
2. **Approve once:** review the documents, answer the domain questions, approve the phase.
3. **Implement without interruption:** Claude implements the items in roadmap order, each as a vertical slice including tests and user documentation (help in both languages, screenshots), on its own branch with its own PR. When CI is green, Claude merges, ticks the roadmap item and continues with the next item.
4. **Stop conditions:** Claude stops and asks if CI stays red and cannot be fixed, a domain question arises that the approved documents do not answer, or an item has to deviate substantially from its approved plan.
5. **Phase report:** at the end, Claude reports what was built, deviations from the plans and links to all PRs.

## Procedure per feature
For single features outside a phase run:

1. Create a requirements document in `docs/requirements/` (template: `docs/requirements/_template.md`)
2. Have Claude create a plan, review it, approve it
3. Implement as a vertical slice including tests and user documentation (help, screenshots)
4. Review, merge, tick the roadmap item
