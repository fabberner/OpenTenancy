# E2E test coverage

Requirement 090 (decision 265). Every route of `frontend/src/app/app.routes.ts` and every main flow of the
application is listed with the E2E suite (`frontend/e2e/*.spec.ts`) that covers it. A detail page reached by a click
counts as covered by the suite that clicks it. Keep this list current when a route or a flow is added.

## Browsers and devices

| Project | What runs | Where |
|---|---|---|
| `chromium` | every suite | CI "E2E · shard n/3" |
| `firefox`, `webkit` | the core flows, tag `@core`: login and shell, list filters, appearance, properties, documents, leases, boards | CI "E2E · browsers" |
| `mobile-android` (Pixel 7), `mobile-ios` (iPhone 14) | the portal on a phone, tag `@mobile`: layout, owner portal, rent account, appearance | CI "E2E · browsers" |
| desktop app (Electron, `desktop/e2e`) | add, log in, properties, a download, next start; list and remove; external links; trusted and changed self-signed certificate (requirement 099) | CI "E2E · browsers" (`xvfb-run`) |
| local desktop app (`desktop/e2e/local.spec.ts`) | first start, password change, restart with the data, update copy, backup, restore with wrong and right password, email settings (requirement 100) | CI "Desktop · local app" (`xvfb-run`) |

The browser projects run one after another, because the suites change shared demo data, e.g. the lease of WE 03.
Local WebKit on macOS 26 cannot click (Playwright 1.65); run WebKit in the Linux image of Playwright, as CI does.

## Accessibility

`accessibility.spec.ts` checks with axe-core (WCAG 2.0–2.2, levels A and AA):
- the staff main pages, all report tabs, a property, a lease and the property dialog;
- the tenant portal and the login page;
- the dark mode;
- at phone size (Pixel 7 viewport, touch, in the Chromium project), light and dark: the staff start page, properties,
  a property, leases, tickets, tasks, requests, the open navigation drawer, the full-screen search panel and a list
  filtered to nothing, and the portal pages with the open portal menu (requirement 225).

Fixed by requirement 090:
- the names of the language and user menus contain their visible text (2.5.3);
- the focused field label has enough contrast (1.4.3);
- the unit links of the dashboard are at least 24 px (2.5.8);
- the status dots of the rent matrix have the role `img` (4.1.2);
- the progress bars of processes have a name (4.1.2).

Fixed by requirement 225:
- the close buttons of the search panel and of the history panel have their name again (4.1.2): `mat-dialog-close`
  removed an `[attr.aria-label]` binding (`interface-rules.spec.ts` refuses it);
- the units of a property are cards on phones instead of a table that scrolled in a frame without focus (2.1.1).

No rule is switched off.

## Routes

| Route | Suite |
|---|---|
| `/` (dashboard) | dashboard, accessibility |
| `properties`, `properties/:id` | properties, property-import, unit-page, ownerships, pictures, picture-groups, house-rules, handover |
| `units/:id` | unit-page |
| `communities/:id`, `budgets/:id`, `community-statements/:id`, `unit-accounts/:id` | condominium |
| `meetings/:id` | meetings |
| `contacts`, `contacts/:id` | contacts, contact-import, list-toolbar, ownerships |
| `leases`, `leases/:id` | leases, lease-contracts, list-toolbar, charges, payments |
| `leases/adjustments` | rent-adjustments, bulk-runs |
| `accounting` | payments, bills, deposits, dunning, statements |
| `accounting/dunning` | dunning, dashboard |
| `accounting/bills` | bills, e-invoices |
| `accounting/statements`, `accounting/statements/:id` | statements, statement-positions, statement-sending |
| `accounting/statements/deadlines` | statement-sending, dashboard |
| `accounting/owner-statements`, `accounting/owner-statements/:id` | owner-statements |
| `accounting/datev` | datev |
| `accounting/direct-debits` | direct-debit |
| `accounting/loans`, `accounting/loans/:id` | loans |
| `accounting/deposits` | deposits |
| `accounting/tax-overview` | tax-overview |
| `reports`, `reports/:tab` | reports, accessibility |
| `documents` | documents, document-types |
| `tasks` | tasks, boards |
| `tickets`, `tickets/:id` | tickets, portal, boards |
| `service-contracts`, `service-contracts/:id` | service-contracts |
| `inspections` | inspections |
| `calendar`, `portal/appointments` | calendar |
| `requests`, `requests/:id` | requests, request-types, meter-readings |
| `processes`, `processes/:id` | processes |
| `sales/:id` | sales |
| `handover-protocols/:id` | handover |
| `letters` | letters, correspondence-language |
| `dispatches` | dispatches, accessibility |
| Tab "Communication" of `properties/:id`, `units/:id`, `contacts/:id`, `leases/:id` | notes, accessibility |
| `bulk-runs`, `bulk-runs/:id` | bulk-runs |
| `settings` | organization-settings, jurisdictions |
| `settings/metering` | consumption-information |
| `settings/users` | users |
| `settings/cost-types` | cost-types, statement-positions |
| `settings/selection-lists` | selection-lists |
| `settings/templates`, `settings/templates/:type/:language` | document-templates |
| `settings/process-templates`, `settings/process-templates/:code` | processes |
| `settings/letter-layout` | letter-layout |
| `settings/audit-log` | audit |
| `settings/backup` | backup-status |
| `invitation` | users |
| `help` | help, tour |
| `search` | search |
| `notifications` | notifications |
| `portal` | portal, portal-layout, theme, tour |
| `portal/join` | portal |
| `portal/documents` | portal, request-types, dispatches |
| `portal/tickets`, `portal/tickets/new`, `portal/tickets/:id` | portal |
| `portal/requests`, `portal/requests/new`, `portal/requests/:id` | requests, request-types, meter-readings |
| `portal/consumption` | consumption-information |
| `order/:token` (public) | contractor-link |
| `confirm/:token` (public), `portal/confirmations` | confirmation-link |
| `portal/meter-readings` | meter-readings |
| `portal/leases/:id/account` | portal-layout (added by requirement 090) |
| `portal/ownership`, `portal/units/:id`, `portal/communities/:id`, `portal/unit-accounts/:id` | owner-portal, portal-layout, unit-page, picture-groups |
| `portal/development` | owner-development |
| `portal/profile` | correspondence-language |
| `portal/help` | help |

## Main flows

| Flow | Suite |
|---|---|
| Login, return to the requested page, language, appearance, logout | shell, theme |
| Login page without flash, CSP without violations | shell |
| Properties, buildings, units, archive and delete | properties, unit-page |
| Import of properties, buildings and units (template, check, invalid rows) | property-import |
| Contacts with import and export | contacts, contact-import |
| Ownership and change of owner | ownerships, sales |
| Documents, document types, pictures, picture groups with comparison and owner portal | documents, document-types, pictures, picture-groups |
| New lease: draft, activation, rent change, contract document; a lease of last month activated later lists its charges since the start (requirement 007) | leases, lease-contracts |
| Monthly charges, payments, bank import and matching; a CAMT.053 file (`support/camt.ts`) with one payment allocated by its lease reference and one assigned by hand (requirement 008) | charges, payments |
| Missing rent, dunning with approval, the letters PDF and the cancellation of a notice (requirement 009) | missing-rent, dunning |
| Rent increases, also in bulk | rent-adjustments, bulk-runs |
| Deposits and settlement | deposits |
| SEPA direct debit: mandates, runs, pre-notification, file | direct-debit |
| E-invoices: read an XRechnung, check the proposal, save the bill with its PDF view, duplicate; a file that is no e-invoice | e-invoices |
| Consumption information: import a file of a metering company with its saved columns, create the information, the tenant sees the month in the portal | consumption-information |
| Contractor link: send the link, the contractor accepts, proposes a date and writes, staff confirm the date, done, staff close | contractor-link |
| Monthly owner report: preview of an owner, create the reports of the month, the owner sees the report in the portal | owner-report |
| Confirmation by link: send a completed handover protocol, the tenant confirms with name and signature on a phone, staff see the confirmed PDF; a document in the tenant's portal | confirmation-link |
| Two-factor sign-in: the user menu opens the Keycloak account page where an authenticator app is set up | two-factor |
| Cost types, bills, meters, utility statement, plausibility, sending | cost-types, bills, meters, statements, statement-positions, statement-sending |
| Owner statements, DATEV export, tax overview, loans; an imported outgoing payment linked as payout to an owner (requirement 149) | owner-statements, datev, tax-overview, loans |
| WEG: community, budget, house money, annual statement, meetings and resolutions; an own community (`support/community-data.ts`): budget activated, house money from January (33.40/33.30/33.30), a CAMT payment allocated by its `W-` reference, the annual statement finalized with its settlements on the unit accounts, and a budget activated by an applied resolution (requirements 029–031) | condominium, meetings |
| Tasks, tickets, processes, handover protocols | tasks, tickets, processes, handover |
| Service providers and service contracts: price change, notice | service-contracts |
| Inspection plan: catalogue, completion through the task, defects with proof as ticket | inspections |
| Key register: key type with locks, issue with receipt, loss with ticket, keys in the portal | keys |
| Calendar: appointment planned and cancelled, feed subscribed, offered slot booked and cancelled in the portal | calendar |
| Boards for tasks and tickets (drag and drop, menu, transitions) | boards |
| Letters, templates, letter layout, correspondence language | letters, document-templates, letter-layout, correspondence-language |
| Documents sent to the portal: dispatch, read confirmation, a request about it (requirement 219), withdrawal | dispatches |
| Notes of calls and emails (also `.eml`), communication timeline | notes |
| Portal: access code, registration, damage report with photo, answer from the management; a letter by post under "Letters", not with "Show letters in the portal" off (requirement 136); on a phone the photo of a damage report and the camera input of a meter reading (requirement 090, tag `@mobile`); logout straight to the login (requirement 149) | portal, portal-layout |
| Portal requests and meter readings with review by the management; the message preview in the staff list (requirement 151) | requests, request-types, meter-readings |
| Owner portal, development, subsidized housing confirmation | owner-portal, owner-development, subsidized-housing |
| Reports with filters and exports | reports |
| Users and roles, invitations | users |
| Organization settings, selection lists, audit log, backup status, jurisdictions; leaving the settings with a change asks once (requirement 138) | organization-settings, selection-lists, audit, backup-status, jurisdictions |
| Help, interactive tour: an administrator walks the whole start tour, a reader gets no settings chapter and no write step (requirement 140) | help, tour |
| Notifications: bell, panel, page, preferences, organization defaults, portal bell | notifications |
| Test email of the organization settings | email-test |
| Inbox against GreenMail (`infra/docker-compose.yml`, IMAP 3143, SMTP 3025): connect a mailbox, reply, forward with an attachment, move to a folder, take over two emails at once (requirement 218) | inbox |
| Paperless-ngx connection (stand-in `infra/paperless-stand-in`, organization A connected, B not), document inbox: file with the suggested property, ignore, who sees it; bills prefilled from Paperless (hand example, other currency, the hint for a missing custom field); a document sent to Paperless links back (requirement 169) | paperless |
| Actions from documents: a defect report becomes a ticket and is listed with it (requirement 170); a document recorded as bill leads to its bill (requirement 219); the end of a lease suggested for a tenant's notice (requirement 171) | document-actions |
| Full text of documents: a scan found by a word of its text with the passage, the recognized text at the document, the document list by text (requirement 167); a photographed letter recognized by the OCR container (requirement 168) | full-text |
| Global search: "/", keyboard, filters, actions, recently opened, all results, phone, portal search | search |
| Installable web app: manifest and shortcuts per area and language; service worker cache without data, "No connection", new version (service worker only against the stack: `npm run e2e:stack`) | pwa |
| Accessibility of the main pages | accessibility |
| Interface promises (requirements 121, 134): "Deutschland" on one line in the country field, "Vereinigtes Königreich" shortened with a tooltip; a click on a ticket row opens it, a cost limit over ten digits is refused, an order without limit shows "–"; every accounting page opened directly shows one tab bar; the email outbox searched, filtered and opened; templates searched and filtered by language and category | properties, tickets, accounting-tabs, letters |

## Scenarios (requirement 162)

Whole business processes across several users, each user in a browser context of their own
(`frontend/e2e/scenarios/`, project `scenarios`, tag `@scenario`). They run separately from the suites: `npm run
e2e:scenarios` (starts backend and frontend) or `npm run e2e:scenarios:stack` (Docker stack), in CI as "E2E ·
scenarios" on main and in `scripts/ci-local.sh --all`. All five take about one minute. Run them on a fresh stack, or reset it afterwards: the leases of the archived scenario properties stay in the lists, and after many runs they push demo leases off the first page that other suites click.

Each scenario works in a property of its own (`E2E-Szenario <n> <time>`, created through the API); new portal users
register with an access code. Afterwards the portal access ends, the Keycloak users are deleted
(`support/keycloak-admin.ts`) and the property is archived. Every hand-over is a `test.step`, so a failure names it.

| Scenario | Hand-overs |
|---|---|
| S1 new letting (`s1-new-letting.spec.ts`) | manager: tenant, lease, access letter → new tenant: registers, sees 900.00 open → accountant: payment → tenant: settled after a reload → reader: no actions → organization B: nothing (UI and API 404) |
| S2 damage to owner statement (`s2-damage-to-owner-statement.spec.ts`) | accountant: management fee, rent → new tenant: damage report → manager: bell, contractor, visible reply → tenant: status and reply → accountant: contractor bill on the ticket → manager: done → accountant: owner statement 394.25, final → new owner: statement in the portal |
| S3 utility statement (`s3-utility-statement.spec.ts`) | manager: two leases → accountant: property tax 250.00, assistant, 50.00 / 0.00, final, sent → new tenant: statement document, 50.00 in the account, question → manager: answer, approval → tenant: answer → reader: runs and deadline |
| S4 condominium (`s4-condominium.spec.ts`) | manager: meeting, agenda, invitation → new owner (board chair): invitation in the portal → manager: attendance, head-principle vote 2:1, minutes → owner: resolution in the register → accountant: community bill → board member: bill in the audit |
| S5 rights along the process (`s5-rights-along-the-process.spec.ts`) | clerk: lease and access letter, no booking → accountant: booking, no master data (UI and API 403) → reader: no actions (API 403) → admin: history names the clerk → organization B: 404 |

## Stability (requirement 090)

The following tests depended on timing or on data of earlier runs and were fixed:

| Suite | Cause | Fix |
|---|---|---|
| `users` | the name in the toolbar showed before the acceptance was stored | waits for the acceptance response |
| `meter-readings` | opened the first request of the list; an open request of an aborted run caused a conflict | opens its own request, withdraws open ones first, chooses a meter not read today |
| `tour` | expected users that never saw the tour (fresh database) | resets the tour state through the API |
| `correspondence-language` | reloaded before the profile was stored | waits for the save response |
| `leases` | clicked a row while the list rendered again after the search | clicks until the detail page opens |
| all, via `support/login.ts` | a click could be undone by the post-login navigation of the OIDC library | waits for the requested page |
| `request-types` | as `meter-readings` | opens its own request, withdraws open ones first (`support/portal-requests.ts`) |
| `bills` | the searched bill moved to the second page with more demo bills | searches it |
| `backup-status` | wrote the status file to the temporary folder of the machine, which the backend container of the Docker stack (CI) cannot read | writes to `e2e/runtime`, which `infra/docker-compose.yml` mounts |

**Known:** a few suites change the same demo data and can interfere when they run at the same time:
- `charges`, `statement-positions`, `statement-sending` and `pictures` failed once each in one of three parallel runs;
- each passes alone and on retry, and CI retries twice.

Suites that need a fresh database when run twice locally reset their state themselves (tour, meter readings, requests); the others assume the fresh database of CI. Reset the local one with `docker compose -f infra/docker-compose.yml --profile app down` and removing the volume `infra_db-data`.
