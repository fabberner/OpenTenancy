# Phase 10 – Portal self-service and processes (phase run)

- **Status:** Approved (2026-11-27); all recommendations confirmed, recorded as decisions 166–194 in `domain-model.md`, ADR-029 and ADR-030 in `decisions.md`
- **Procedure:** phase run, see `docs/roadmap.md` ("Procedure per phase")
- **Scope:** the six items of Phase 10 in the roadmap, including the unit detail page added on 2026-11-27. Requirements 058–063 hold one implementation plan each. The answers to the domain questions below are recorded as decisions 166 ff. in `domain-model.md`.

## Items and order
| # | Requirement | Roadmap item | Depends on | New ADRs |
|---|---|---|---|---|
| 1 | `058-unit-detail-page.md` – a page per unit (`/units/:id`) with overview, leases (tenant history), meters and components, pictures, tickets and tasks, documents and history; a reduced unit page in the owner portal | 1 | – | – |
| 2 | `059-portal-requests.md` – one request model for tenants and owners: type, status, messages, answer in the portal, review by the management with a task; the existing free-text "message to the management" becomes the request type "Other request" | 2 | – | ADR-029 |
| 3 | `060-tenant-meter-readings.md` – tenants report readings of the meters of their unit with a photo (camera or upload); plausibility check; approval by the management; reading requests ("please read your meters by …") per property | 3 | 2 | – |
| 4 | `061-request-types.md` – change of contact data, new or departed co-resident (persons for allocation and registration), sublease permission (§§ 540, 553 BGB), landlord confirmation (§ 19 BMG) as a legally complete document | 4 | 2 | – |
| 5 | `062-process-templates.md` – process templates with steps (deadline, assignee, link to a function, automatic completion), running processes with progress on lease, unit, property or ticket; ten shipped templates | 5 | 1–4 (steps link to the unit page, requests and reading requests) | ADR-030 |
| 6 | `063-owner-change.md` – purchase and sale (change of owner) as a guided process: change wizard for ownerships, tenant notice of the new landlord, deposit, statements and WEG unit accounts | 6 | 5 | – |

Each item has its own branch and pull request. Item 5 may be split into two pull requests (engine, templates editor and lease processes first; property, unit and ticket processes with the yearly schedule second) if it gets too large to review; the requirement stays one.

**CI while GitHub Actions is unavailable:** each item is verified locally as in Phases 8 and 9: backend build, frontend lint, format, unit tests and build, license check, and the affected E2E tests on a fresh database. Then it is merged with administrator rights. The first full CI run follows at the beginning of December 2026.

## Cross-cutting design
- **Portal requests (ADR-029):** one table `portal_request` for all types instead of one table per type.
  - Common fields: `type`, `status`, the requesting contact and portal account, the object (lease, unit, property), `payload` (JSON, schema per type, checked by the backend), the decision (`decidedBy`, `decidedAt`, `answer`) and the result (`resultType`, `resultId`, e.g. the stored meter reading or the generated document).
  - Messages between requester and management in `portal_request_message`, with internal notes that the portal never shows. Attachments (photos, proof documents) are documents of the request.
  - One Java handler per type: it checks the payload, shows the review data and carries out the effect on approval in the owning module (contact change in `contacts`, co-resident in `tenancy`, reading in `property`, confirmation in `communication`). The `portal` module only holds the request and calls the handlers through an interface.
  - Each submitted request creates one task (kind `PORTAL_REQUEST`) for the user responsible for the property, as today. Deciding the request closes the task.
- **Processes (ADR-030):** no BPMN engine.
  - A **process template** is an ordered list of steps. Each step has a title, a description, a deadline relative to the start or to a date of the object, an assignee rule, an optional link to a function and an optional automatic completion event.
  - Starting a process copies the steps, so later template changes do not change running processes. Every step becomes a task (kind `PROCESS_STEP`) and appears in the task list, the badge and the object's task section. Completing the task completes the step and the other way round.
  - Automatic completion listens to Spring application events that the modules publish (letter written, handover protocol completed, meter readings recorded, statements sent, dunning notice approved, rent increase declared, ticket done, request decided, document uploaded). Today only some of these events exist; the others are added.
  - No conditions, branches or loops. A step can be marked optional (skippable) and can wait for the previous step.
- **Permissions (ADR-016):**
  - `REQUEST_DECIDE` (ADMIN, MANAGER, CLERK) decides requests and approves readings. Every staff role can read requests.
  - `PROCESS_RUN` (ADMIN, MANAGER, CLERK, ACCOUNTANT) starts, completes and cancels processes.
  - `PROCESS_TEMPLATE_WRITE` (ADMIN, MANAGER) edits process templates.
  - The owner change wizard needs `MASTER_DATA_WRITE`, like ownerships today.
  - Portal side: a request is a portal action on the contact's own scope (`PortalScope`); every new portal endpoint is listed in `PortalIsolationIntegrationTest.COVERED`.
- **Personal data:** request payloads contain personal data (names of co-residents and subtenants, bank accounts, addresses). Their records override `toString()`, payloads are never logged, and the audit log masks the payload like other sensitive fields. Requests are deleted with the lease data by the deletion concept; photos of readings follow the meter readings.
- **Notifications:** emails with a link only (no content), through the outbox, when a request is answered or decided and when a reading request is opened. The portal switch "Damage reports" becomes "Damage reports and requests".
- **Help:**
  - new chapter `requests` (staff: reviewing requests and readings);
  - new chapter `processes` (templates, running processes, the shipped templates);
  - updated chapters: `units` (unit page), `portal-tenant`, `portal-owner` and `portals-staff` (requests, readings), `meters`, `leases` (co-residents, sublease permissions, landlord confirmation), `ownership` (owner change), `tasks`.

  Every item updates the help, its screenshots and "What's new" in the same pull request.
- **Demo data (organization A):**
  - one open request of each type from `tenant.a` (Jonas Schulz);
  - one approved and one implausible meter reading with demo photos;
  - an open reading request for Lindenhof;
  - one running move-out process and one running annual inspection;
  - process templates as shipped, plus one changed template.

  Organization B keeps the defaults.

## Reference example: a tenant's water reading
Cold water meter `KW-0815` of the unit Lindenhof W3. Approved readings: 950.000 m³ on 31.12.2025 and 1,000.000 m³ on 31.12.2026 (manual, the photo was missing). The tenant reports 1,075.500 m³ on 30.06.2027 with a photo.

| Step | Calculation | Result |
|---|---|---|
| Consumption of the reference period | (1,000.000 − 950.000) / 365 days = 0.13699 m³ per day | 0.137 m³/day |
| Consumption since the last reading | (1,075.500 − 1,000.000) / 181 days (31.12.2026 to 30.06.2027) = 0.41713 m³ per day | 0.417 m³/day |
| Ratio | 0.41713 / 0.13699 = 3.045 | above 2.0 → "unusually high" |
| Portal | before sending: "This value means about three times the usual consumption. Please check the value." The tenant confirms. | request submitted with the hint |
| Staff | review shows both readings, the photo and "3.0 × usual consumption"; the clerk compares the photo and approves | reading 1,075.500 m³ on 30.06.2027, reader "Tenant (portal)", reason REGULAR, photo attached |

A value below 1,000.000 m³ is refused in the portal ("lower than the last reading of 1,000.000 m³ on 31.12.2026"), unless the meter has been replaced since then.

## Domain questions
Please answer or confirm the recommendations. They are recorded as decisions 166 ff. in `domain-model.md`.

### Unit page (item 1)
- **Q1 – Content of the unit page:** an overview with:
  - master data and cover picture;
  - the subsidy binding;
  - the allocation values (for example the co-ownership share);
  - the current owners (own owners of the unit, otherwise those of the property);
  - the current lease with tenants, rent and rent per m²;
  - "vacant since" and, for WEG units, the unit account.

  Tabs: leases (current, future and former leases, i.e. the tenant history), meters and components, pictures, tickets and tasks, documents, processes, history (ADMIN and MANAGER).

  *Recommendation: as proposed.*
- **Q2 – Unit page in the owner portal:** owners of a unit see:
  - master data, cover picture and shared pictures;
  - whether the unit is let or vacant, and since when;
  - their own share;
  - open and recent tickets (status only);
  - shared documents.

  Rental owners do not see tenant names in the portal. They already get them in the owner statement, but the portal stays without personal data of tenants. WEG owners see only their own units.

  *Recommendation: as proposed.*

### Requests (items 2 and 4)
- **Q3 – Request types and who may use them:**
  - tenants: change of contact data, new or departed co-resident, sublease permission, landlord confirmation, meter readings, other request;
  - owners: change of contact data and other request.

  Guarantors have no portal (decision 89).

  *Recommendation: as proposed.*
- **Q4 – Status flow:**
  - "Submitted", then "In review", then "Approved" or "Rejected";
  - "Question to the requester" sets the status to "Waiting for you" until the requester answers;
  - the requester can withdraw an open request;
  - decided requests cannot be reopened, the requester submits a new one.

  *Recommendation: as proposed.*
- **Q5 – Messages:** both sides can write messages on an open request. Staff can additionally write internal notes, which the portal never shows. The answer to a decision is mandatory for rejections and optional for approvals.
  *Recommendation: as proposed.*
- **Q6 – Who decides:**
  - requests and readings: ADMIN, MANAGER and CLERK (new permission `REQUEST_DECIDE`);
  - the review task goes to the user responsible for the property, as today;
  - sublease permissions only ADMIN and MANAGER, because they are declarations of the landlord with legal effect.

  *Recommendation: as proposed.*
- **Q7 – Limits:** at most 10 requests per contact and day (like damage reports), at most 5 attachments per request, and one open request per type and lease for co-resident, sublease and landlord confirmation.
  *Recommendation: as proposed.*
- **Q8 – Change of contact data:**
  - name change (with an optional proof document);
  - new postal address, for owners and for tenants who do not live in the unit (commercial tenants);
  - forwarding address after move-out;
  - new bank account (for refunds and the payment match).

  Approval applies the change to the contact: a name change keeps the old name in the audit log, an address becomes a new address entry with its date, and a bank account is added to the contact. Phone, email and correspondence language stay direct changes without review (decision 94).

  *Recommendation: as proposed.*
- **Q9 – Co-residents:**
  - the tenant reports a person moving in or out with first name, last name, date and relationship (spouse or registered partner, partner, child, other relative, other);
  - approval records the person as an occupant of the lease and starts a new occupancy period with the changed number of persons from the date (allocation key "persons");
  - approval does not change the lease parties;
  - persons other than spouse, registered partner or children need the landlord's permission (§ 540 BGB, with a claim under § 553 BGB), so for them the review shows the hint "Permission required" and the approval letter states the permission.

  *Recommendation: as proposed. Not legal advice; the help explains the difference.*
- **Q10 – Date of birth of co-residents:** the landlord confirmation (§ 19 BMG) needs only the names, not the date of birth. So no date of birth is asked for (data minimization).
  *Recommendation: no date of birth.*
- **Q11 – Sublease permission:** the request holds:
  - part of the dwelling or the whole dwelling;
  - the subtenant's name;
  - the period (from, optional to);
  - the reason (legitimate interest);
  - whether it is furnished.

  The decision is a letter from new shipped letter templates, "Permission to sublet" or "Refusal to sublet" (with a reason), archived and shared with the tenant. The permission is stored on the lease with person, period, conditions and the letter, and a task reminds before it ends.

  A sublease surcharge (§ 553 (2) BGB) is not booked automatically: the review offers a link to add a rent term.

  *Recommendation: as proposed.*
- **Q12 – Landlord confirmation (§ 19 BMG):**
  - it becomes a document template with required content: name and address of the landlord, move-in or move-out with date, address of the dwelling, names of all persons subject to registration, and the owner's name and address if the landlord is not the owner;
  - the tenant requests it in the portal and chooses the persons (tenants and recorded co-residents);
  - staff can also create it from the lease without a request;
  - the PDF is archived on the lease and shared;
  - a task with the deadline of two weeks after the move-in reminds of open requests.

  The existing letter template "Landlord confirmation" is replaced, and an own copy of it stays usable as a letter.

  *Recommendation: as proposed.*
- **Q13 – Who the landlord is in the confirmation:**
  - the landlord is the owner of the unit (or of the property), represented by the management ("vertreten durch <organization>");
  - if the organization is itself the owner, because private landlords manage their own property, it is landlord and owner at once;
  - several owners are all named.

  *Recommendation: as proposed.*

### Meter readings (item 3)
- **Q14 – Which meters:** tenants report readings of the meters of their leased units (not building meters), for current leases only. A meter can be excluded with "Read by the metering service" (new flag, e.g. for radio heat cost allocators).
  *Recommendation: as proposed.*
- **Q15 – Photo:** one photo per reading is required. It is taken with the phone camera from the browser or uploaded; EXIF and location data are removed, as for damage reports.
  *Recommendation: required, because the photo is the proof in the utility statement.*
- **Q16 – Plausibility:** these are the checks, as in the reference example:
  - **refused in the portal:**
    - the date is in the future, before the lease start or before the last approved reading;
    - the value is lower than the last approved reading (unless the meter was replaced since then);
    - the value has more decimals than the measurement unit allows;
  - **warned (the tenant must confirm, staff see the hint):** the consumption per day is more than 2.0 times or less than 0.5 times the consumption per day between the last two approved readings. Without two readings there is no consumption check.

  *Recommendation: as proposed, with the factors 2.0 and 0.5 fixed for now.*
- **Q17 – Approval:**
  - staff approve or reject each reading; "Approve all plausible" approves the selected readings without warnings at once;
  - staff may correct the value when approving (for example a misread digit, with a note that the tenant sees);
  - the approved reading is stored with reader "Tenant (portal)", the photo and the request;
  - a rejected reading must be explained.

  *Recommendation: as proposed.*
- **Q18 – Reading requests:**
  - staff open a reading request for a property or building with reading date, deadline and reason (regular annual reading or interim reading);
  - tenants get an email (link only) and a notice in the portal;
  - the request page shows the progress per unit (reported, approved, missing);
  - after the deadline, the missing ones can be reminded once by email, or read by staff.

  *Recommendation: as proposed.*

### Processes (item 5)
- **Q19 – Shipped templates:** the ten processes of the roadmap ship with the steps listed in requirement 062:
  - new letting;
  - termination and move-out;
  - dunning;
  - rent increase;
  - utility statement;
  - repair;
  - annual inspection;
  - recording repair needs;
  - meter reading;
  - shut-off valves.

  ADMIN and MANAGER can change the steps or add their own templates; "Reset" restores the shipped version.

  *Recommendation: please check the step lists in requirement 062; I wrote them from common practice, not from a legal source.*
- **Q20 – Starting processes:**
  - processes are started by hand from the lease, unit, property or ticket page;
  - the application suggests a matching process without starting it, as a hint on the page:
    - "Start new letting" for a new lease;
    - "Start termination and move-out" when an end date is entered;
    - "Start repair" for a new ticket with priority high;
  - yearly processes (annual inspection, meter reading, shut-off valves, utility statement) can be scheduled per property with a date and are then started automatically 30 days before.

  *Recommendation: as proposed.*
- **Q21 – Steps:**
  - steps run in order, but every step can be done at any time, unless it is marked "waits for the previous step";
  - optional steps can be skipped with a reason;
  - the deadline is counted in calendar days from the start or from a date of the object (lease end, move-out date, end of the statement period, ticket date);
  - the assignee is the responsible user of the property, the person who started the process, a fixed user, or nobody.

  *Recommendation: as proposed. No conditions or branches.*
- **Q22 – Automatic completion:** a step with a linked function is completed automatically when the function is used for the process's object, for example:
  - a letter with the named template is written for the lease;
  - the move-out handover protocol is completed;
  - the statements of the run are sent;
  - the ticket is done.

  It can always be completed by hand too. A process is done when all steps are done or skipped, and it can be cancelled with a reason.

  *Recommendation: as proposed.*
- **Q23 – Shut-off valves:** the template "Shut-off valves" schedules operating the main and floor shut-off valves of the drinking water installation every six months (DIN EN 806-5 recommends regular operation; please confirm the interval). Defective valves become tickets.
  *Recommendation: six months, adjustable per property.*

### Change of owner (item 6)
- **Q24 – Dates of a sale:** the wizard asks for:
  - the date of the purchase contract;
  - the transfer of benefits and burdens ("Übergang von Nutzen und Lasten");
  - later, the date of the entry in the land register.

  The ownerships change at the transfer of benefits and burdens: the seller's ends the day before, the buyer's starts on the day. The owner statements and the WEG unit accounts split at that date, as today (decision 106).

  The land register date is recorded and starts the step "Inform the tenants": by law the buyer becomes landlord with the entry (§ 566 BGB).

  *Recommendation: as proposed.*
- **Q25 – Tenants:**
  - the tenants of the sold units get the letter "Change of landlord" from a new shipped template, by default after the land register entry: the new owner, the unchanged management and bank account, deposit;
  - the deposit is passed on to the buyer (§ 566a BGB); this is recorded as a step with a note, the deposit data of the lease stays;
  - leases, rent accounts and payment references do not change.

  *Recommendation: as proposed.*
- **Q26 – Utility statements around the sale:**
  - statement periods that ended before the transfer are settled by the seller's side;
  - the period running at the transfer is settled as a whole for the buyer's side;
  - the program does not split a statement by owner, it only shows the hint in the process.

  *Recommendation: as proposed (common practice following BGH VIII ZR 168/03; not legal advice).*
- **Q27 – WEG specifics:**
  - for a WEG unit the process adds the steps "Administrator consent (§ 12 WEG)", with a new letter template, and only if the declaration of division requires it (a checkbox on the community), plus "Buyer gets portal access and documents";
  - house money arrears stay with the seller's unit account (decision 106);
  - a settlement resolved after the transfer is owed by the buyer (decision 110).

  *Recommendation: as proposed.*
- **Q28 – Partial sales:** the wizard supports:
  - selling one co-owner's share;
  - selling several units at once;
  - selling the whole property, where all ownerships of the property are changed and all leases are informed.

  The seller may be the organization itself.

  *Recommendation: as proposed.*
- **Q29 – Tenant's pre-emption right (§ 577 BGB):** when a let flat is sold for the first time after the building was divided into condominiums, the tenant has a pre-emption right. The wizard asks "First sale after division?" for let units, and if yes, the process gets the step "Inform the tenant about the pre-emption right" before the transfer. The program does not check whether the right applies; the help explains it.
  *Recommendation: as proposed (question and step only, no legal check).*

## Not included
- Online signature of permissions and confirmations.
- Electronic transmission of the landlord confirmation to the registration office (§ 19 (4) BMG).
- Automatic meter reading by radio or a metering service interface.
- Tenant self-disclosure (applicant forms) and interested parties.
- BPMN, conditions and branches in processes.
- Payment of a purchase price or real estate transfer tax.
- Splitting a utility statement by owner.
- Chat beyond request messages.
