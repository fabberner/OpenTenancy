# Feature: Reviewing tenant requests and meter readings – what was planned but not built

- **Phase:** 42 – Planned, not built
- **Status:** Approved (2026-12-15); done
- **Gaps:** L28 (requirement 060, line 34), L29 (requirement 060, lines 63 and 67), L30 (requirement 061, lines 40–43), L31 (requirement 061, lines 68–72, 79 and 107), L56 (requirement 061, lines 24, 87 and 109)

## Goal
- **Today:** the review of a request shows what the tenant sent and little else. Whoever decides opens the lease, the meter and the contact in other tabs to check occupants, persons, rent, earlier permissions, readings and bank accounts; the meter photo is a small thumbnail; a corrected meter reading is stored without a second look; a replaced meter is not mentioned.
- **Afterwards:** the review shows next to each request the facts requirements 060 and 061 planned, so a request can be decided on its page.

## Users and roles
No change:
- **View requests:** all staff. The new facts come from endpoints all staff may read (`getLease`, `listLeaseOccupants`, `listMeterReadings`, `listMeters`, `getContact`).
- **Decide:** `REQUEST_DECIDE` (ADMIN, MANAGER, CLERK); sublease `REQUEST_DECIDE_LEGAL` (ADMIN, MANAGER).
- **New endpoint `checkMeterReading`:** `REQUEST_DECIDE`.
- **"Add subletting surcharge":** `MASTER_DATA_WRITE` (as every rent change).
- **Portal:** unchanged; the new facts are for staff only.

## Already done
Nothing. All gaps were checked in the code on 2026-12-15 and still exist. Data the backend already returns and that this plan uses instead of new endpoints:
- `RequestResponse` has `propertyId`, `leaseId`, `contactId`, `status`, `attachments` and the stored payload (`portal/RequestApi.java:239`).
- `getLease` (`LeaseResponse`) has `units[].areaSqm`, `rentTerms[]` with `current` and `total`, `occupancy[]` (`validFrom`, `validTo`, `numberOfPersons`) and `propertyArchived`.
- `listLeaseOccupants` (`tenancy/OccupantController.java:124`) has the occupants and all permissions of the lease.
- `listMeterReadings` (newest first, with `readerType`, `estimated`, `portalRequestId`) and `listMeters` (with `removedDate`, `replacedByMeterId`).
- `getContact` has `bankAccounts[]` (normalized IBANs).

### L28 – Meter reading review: photo to enlarge and rotate, last two readings
**Original plan (requirement 060, line 34):** "the request page and the new list 'Meter readings to approve' … show per meter: the photo (enlarge, rotate), the value, the date, the last two approved readings, the consumption per day and the factor with a traffic light."

**Today:** `frontend/src/app/pages/requests/meter-reading-review.ts:54-56` shows a 160 × 120 px thumbnail that cannot be opened; lines 64-73 show only the last reading stored at submission (`lastReadingDate`, `lastReadingValue` of the payload, `MeterReadingRequestHandler.java:122-125`).

**Change:**
1. **Photo:** the thumbnail becomes a button (`review-photo-<meterId>`, label "Enlarge photo"). It opens the new dialog `MeterPhotoDialog` (`pages/requests/meter-photo-dialog.ts`, `dialogSize('l')`): the photo in full size, fitted to the dialog, with "Rotate left" and "Rotate right" (90° steps) and "Close". Rotating only turns the view (CSS `transform`), the stored photo stays as it is.
   - The file: while the photo is an attachment of the request (its id is in `request.attachments`) through `downloadRequestAttachment`; after the approval moved it to the unit's pictures through `downloadDocument`.
2. **Last two readings:** per meter the review loads `listMeterReadings(meterId)` and shows the two newest readings **before the reported date**, leaving out the reading this request created (`portalRequestId === request.id`): "31/12/2026: 1,000.000 m³ (Staff)", "31/12/2025: 950.000 m³ (Tenant (portal))"; an estimated reading is marked "estimated". Fewer than two: those there are, or "No earlier reading". This replaces the line "Last reading … on …" (the stored snapshot stays in the payload and is used when the list cannot be loaded).
3. The value, date, factor and traffic light stay as they are (the factor is the one checked at submission, as the tenant saw it).

### L29 – A correction that becomes implausible asks; hint for a replaced meter
**Original plan (requirement 060):**
- line 67: "Change while approving: the clerk corrects the value so that it becomes implausible. The approval asks for confirmation."
- line 63: "Meter replaced: the meter is replaced between report and approval, so its reading date is now before the replacement. The approval shows the hint and is still possible, because the reading belongs to the old meter."

**Today:**
- `property/MeterReadingRequestHandler.java:135-181` (`approve`) applies a corrected value after `requirePlausibleForStorage` (line 183), which has only the hard checks (one reading a day, within the meter's period, never decreasing). An unusual corrected value is stored without a question.
- The review shows nothing about a replacement; `MeterView.removedDate` is only used to refuse dates after it.

**Change – correction:**
1. **New endpoint** `POST /api/v1/meters/{meterId}/reading-check` (`MeterController`, operationId `checkMeterReading`, `@Tag(name = "Meters")`, `@PreAuthorize(Permissions.REQUEST_DECIDE)`), body `MeterReadingCheckRequest(readingDate, value)`, answer `MeterReadingCheckResponse(level, factor, errors)`. It runs `ReadingPlausibility.check` with the meter's stored readings **before** the reading date, no lease limit and "today" = the reading date (so neither a future nor a lease date is refused here). Nothing is stored.
2. **Review:** when a corrected value is typed (valid number, 400 ms after the last key), the review checks it and shows its own traffic light below the field: "Corrected value: unusually high: 3.0 × the usual consumption".
3. **Approve:** if a corrected value of an approved meter is HIGH or LOW, "Approve" first asks: "The corrected value of meter 12345678 is about 3.0 times the usual consumption. Approve anyway?" (one dialog listing all such meters; "Approve" / "Cancel"). Confirmed meters are sent with `"confirmed": true` in their decision entry.
4. **Backend safety:** `approve` checks a corrected value (only when it differs from the reported one) the same way and refuses an unusual one without `confirmed` with `FieldValidationException("decision.readings[i].value", "UnusualConsumption")`. The reported value itself is not checked again (the tenant confirmed it at submission). "Approve all plausible" (`/requests/bulk-approval`) never corrects values and is unchanged.

**Hand-calculated example** (the reference example of `phase-10.md`, chapter `meters.md#tenant-readings`): readings 950.000 m³ on 31/12/2025 and 1,000.000 m³ on 31/12/2026 → reference 50.000 / 365 = 0.136986 m³ a day.
- The tenant reports 1,035.000 m³ on 30/06/2027 (181 days): 35.000 / 181 = 0.193370 a day, factor 0.193370 / 0.136986 = **1.412** → usual.
- The clerk reads 1,075.500 on the photo and corrects: 75.500 / 181 = 0.417127 a day, factor 0.417127 / 0.136986 = **3.045** → unusually high → the approval asks.
- A correction to 1,030.000: 30.000 / 181 = 0.165746, factor **1.210** → usual, no question.

**Change – replaced meter:** the review loads `listMeters(request.propertyId)` once. For a reported meter with `removedDate`:
- reading date on or before `removedDate`: notice (tone info) "Replaced on 15/07/2027 by meter 87654321. This reading is from before the replacement and is stored for the old meter." Approval works as today.
- reading date after `removedDate` (a replacement recorded with an earlier date): notice (tone warning) "Replaced on 15/06/2027, before this reading date – the reading cannot be stored for the old meter. Leave it out and ask for a reading of the new meter." The meter's "Approve this meter" starts unticked (approving it would fail with `WithinMeterPeriod` as today).

Both hints only while the request is open.

### L30 – Co-resident review: occupants, current period, resulting persons
**Original plan (requirement 061, lines 40–43):** "Review: the occupants of the lease and the current occupancy period; the resulting number of persons from the date; the hint 'Permission required (§ 540 BGB)' …"

**Today:** `frontend/src/app/pages/requests/request-details.ts:45-64` shows event, date, person, relationship and the permission hint. Nothing about the lease.

**Change:** while the request is open, the new staff component `RequestReviewFacts` (below `ot-request-details`) shows for `CO_RESIDENT`, from `listLeaseOccupants` and `getLease`:
- **Co-residents now:** the occupants without `movedOutOn` or moving out after today: "Mia Schulz (partner, since 01/03/2026)"; none: "No co-residents recorded".
- **Persons now:** the occupancy period valid today: "2 persons since 01/01/2025"; none: "No number of persons recorded".
- **Afterwards:** the number of persons on the effective day plus or minus one, the effective day being the date for moving in and the day after for moving out – as `OccupancyChange` and `OccupantService.moveOut` do it: "From 01/07/2027: 3 persons". When the lease ends before the effective day of a move-out, no change: "No change – the lease ends before".

**Hand-calculated example** (requirement 061, line 142): two tenants, one period from 01/01/2025 with 2 persons, no co-residents.
- Request "Moving in" of a partner on 01/07/2027 → "Persons now: 2 since 01/01/2025", "From 01/07/2027: 3 persons".
- After approval, request "Moving out" of the same partner on 31/10/2027 → periods: 2 from 01/01/2025, 3 from 01/07/2027 → "Persons now: 3 since 01/07/2027" (if today is in it), "From 01/11/2027: 2 persons".

The pure function `resultingPersons(periods, event, date, leaseEnd)` in `pages/requests/request-review.ts` mirrors `OccupancyChange.apply` for the number on the effective day; it is not used to store anything.

### L31 – Sublease review: lease facts, earlier permissions, overlap, surcharge note and "Add subletting surcharge"
**Original plan (requirement 061):**
- lines 68–72: "Review: the request; the lease (rent, area, number of persons); earlier permissions; the legal hint …"
- line 79: "Approve: with optional conditions … and an optional surcharge note. … A link 'Add sublease surcharge' opens the new rent term dialog with the component OTHER 'Sublease surcharge'; nothing is booked automatically."
- line 107: "Overlapping permissions: a sublease permission overlapping an existing one gets a hint in the review."

**Today:** `request-details.ts:65-81` and `93-111` show scope, furnished, subtenants, period, reason, the legal hint and the conditions field. The optional sublease rent of the payload (`SubleaseRequestHandler.java:70`) is not shown. `SubleaseRequestHandler.approve` (line 79) reads only `conditions`; `lease_permission` has no surcharge field. There is no link to a rent change.

**Change:**
1. **The request:** `RequestDetails` also shows the monthly sublease rent the tenant gave ("Sublease rent (for information): 350.00 €") – staff and portal, it is the tenant's own entry.
2. **Lease facts** (`RequestReviewFacts`, staff, while open), from `getLease`: "Rent: 930.00 € a month (current rent term, total)", "Area: 68.5 m²" (sum of `units[].areaSqm`; missing areas left out, none: "–"), "Persons: 2 since 01/01/2025".
3. **Earlier permissions** from `listLeaseOccupants`: every permission of kind `SUBLEASE`, newest first: "Granted 01/03/2027 – 31/08/2027: Ana Lima (part)" / "Refused …". None: "No earlier sublease permissions".
4. **Overlap:** a granted sublease permission whose period overlaps the requested one (open ends count as endless) gets the notice "Overlaps the permission for Ana Lima from 01/03/2027 to 31/08/2027." Example: granted 01/03/2027–31/08/2027; request from 01/08/2027 to 31/01/2028 → overlap (August); request from 01/09/2027 → none.
5. **Surcharge note:** next to "Conditions of the permission" a field "Surcharge note (optional, printed in the letter)", 500 characters, e.g. "Subletting surcharge of 50.00 € a month from 01/09/2027 (§ 553 (2) BGB)". Decision data `{"conditions": "…", "surchargeNote": "…"}`.
   - Stored in the new column `lease_permission.surcharge_note`, returned as `PermissionResponse.surchargeNote` and shown in the lease section "Co-residents and permissions" below the conditions (`occupant-section.ts:191`).
   - The permission letter prints it as its own paragraph through the existing placeholder `{{permission.conditions}}`: the conditions, an empty line, then "Untermietzuschlag: <note>" / "Subletting surcharge: <note>" (message `permission.surcharge` in the letter's language). The shipped templates do not change, so own copies of organizations print it too. See Q220.1.
6. **"Add subletting surcharge":** on an approved sublease request (`resultType` `PERMISSION`), for `canEditMasterData()` and a lease whose property is not archived, the button opens the existing `RentTermDialog` on the request page with: the lease, the current term as template plus a component `SUBLETTING_SURCHARGE` without amount, "valid from" = the sublease start, reason "Agreement". Nothing is stored until the user saves; the dialog checks as always. If the current term already has a subletting surcharge, the dialog opens with the term as template and no second component. The component type `SUBLETTING_SURCHARGE` exists already (`tenancy/RentComponentType.java`) and is used instead of OTHER "Sublease surcharge" (Q220.2).

### L56 – Landlord confirmation deadline; contact change hints
**Original plan (requirement 061):**
- line 87: "Review: … for a move-in, the deadline 'within two weeks after the move-in' (§ 19 (3) BMG) with the days left."
- line 24: "For a bank account, the hint 'Used to recognize payments and for refunds'."
- line 109: "IBAN already present: a bank account that already exists on the contact gives the hint 'already known' and is not added twice."

**Today:** `request-details.ts:82-90` shows event, date and persons for a landlord confirmation; lines 40-43 show the IBAN and holder. `contacts/ContactChangeRequestHandler.java:136` skips a known IBAN silently.

**Change:**
1. **Deadline** (`RequestReviewFacts`, `LANDLORD_CONFIRMATION` with event `MOVE_IN`, while open): deadline = move-in date + 14 days; days left = deadline − today (Europe/Berlin): "Due at the registration office by 24/07/2027 (two weeks after moving in, § 19 BMG) – 5 days left" / "– due today" / "– 2 days overdue" (overdue in tone warning). Example: move-in 10/07/2027 → deadline 24/07/2027; on 19/07/2027 "5 days left"; on 26/07/2027 "2 days overdue". The task `LANDLORD_CONFIRMATION_DUE` uses the same 14 days. Move-out: no deadline (Q220.3).
2. **Bank account hint:** below the IBAN (staff): "Used to recognise payments and for refunds."
3. **Already known:** `RequestReviewFacts` loads `getContact(request.contactId)`; when an IBAN of its `bankAccounts` equals the requested one (spaces removed, upper case): "Already known – it is not added a second time." The approval stays as it is (it already skips the known IBAN).

## Implementation plan
One branch `feature/request-review-gaps`, one PR.
1. **Liquibase:** `NNNN-lease-permission-surcharge-note.xml` – `addColumn` `lease_permission.surcharge_note varchar(500)` (nullable); listed in `db.changelog-master.xml`. No `<sql>`, so no rollback block needed; the audit trigger and RLS of the table stay.
2. **Backend – property (L29):**
   - `MeterService.checkReading(meterId, date, value)` (readings before the date, `ReadingPlausibility.check`), `MeterController` endpoint `checkMeterReading` with records `MeterReadingCheckRequest`, `MeterReadingCheckResponse`.
   - `MeterReadingRequestHandler.approve`: for a corrected value, the same check; `UnusualConsumption` without `confirmed`.
3. **Backend – tenancy and communication (L31):**
   - `SubleaseRequestHandler.approve` reads `surchargeNote` (`Payloads.text(decision, "surchargeNote", 500, false)`), passes it to `OccupantService.decideSublease` (new parameter; `OccupantController.decideSublease` passes `null`).
   - `LeaseOccupantRepository.insertPermission` and `Permission` with `surchargeNote`; `PermissionResponse.surchargeNote`.
   - `communication/RequestLetters.Permission` gets `surcharge`; `permission.conditions` is built by a package-private `conditionsText(conditions, surcharge, locale)`; message `permission.surcharge` in `messages.properties` (English) and `messages_de.properties`.
4. **OpenAPI:** regenerate `backend/openapi.yaml`.
5. **Frontend – meter review (L28, L29):**
   - `meter-reading-review.ts`: inputs `request` (for id, property, status, attachments); resources for `listMeterReadings` per meter and `listMeters`; photo button; previous readings; replaced-meter notices; live check of corrected values; `unusualCorrections()` and `decisionData()` with `confirmed`.
   - New `meter-photo-dialog.ts`.
   - `request-detail-page.ts` `decide()`: for `METER_READING` the confirmation dialog (`confirm`, `core/dialog/confirm-dialog`) before sending.
6. **Frontend – other types (L30, L31, L56):**
   - New `request-review.ts` (pure functions: `currentPeriod`, `resultingPersons`, `overlappingPermissions`, `registrationDeadline`, `daysLeft`, `sameIban`).
   - New `request-review-facts.ts` (`ot-request-review-facts`, input `request`), placed in `request-detail-page.html` after `ot-request-details` for `CONTACT_CHANGE`, `CO_RESIDENT`, `SUBLEASE`, `LANDLORD_CONFIRMATION` while the status is `SUBMITTED`, `IN_REVIEW` or `WAITING_FOR_REQUESTER`; uses `ot-notice` for overlap and overdue.
   - `request-details.ts`: sublease rent; bank account hint (not in the portal); surcharge note field and `decisionData()` with `surchargeNote`.
   - `request-detail-page`: "Add subletting surcharge" button (`request-sublease-surcharge`) opening `RentTermDialog`; `rent-term-dialog.ts`: `RentTermData` gets optional `validFrom` and `addComponent` (`{ type }`).
   - `occupant-section.ts`: surcharge note of a permission.
7. **i18n en + de:** `requests.readings.{enlarge,rotateLeft,rotateRight,previous,noPrevious,estimated,corrected,replacedBefore,replacedAfter,confirmUnusual.title,confirmUnusual.message}`, `requests.review.{coResidents,noCoResidents,personsNow,noPersons,personsFrom,noChange,rent,area,persons,permissions,noPermissions,overlap,deadline,dueToday,daysLeft,overdue,bankHint,ibanKnown,addSurcharge}`, `requests.details.{subleaseRent,surchargeNote,surchargeHint}`, `leases.occupants.surchargeNote`.
8. **Help and screenshots** (see User documentation).

## Tests
- **Backend:**
  - `ReadingPlausibilityTest`: unchanged rules; new case for the corrected values of the example (1.412, 3.045, 1.210).
  - `MeterIntegrationTest`: `checkMeterReading` returns HIGH 3.045 for the example and ignores a reading after the reading date; READONLY gets 403.
  - `portal/TenantMeterReadingIntegrationTest`: corrected value 1,075.500 without `confirmed` → 400 `UnusualConsumption`, with `confirmed` → stored with the note; corrected 1,030.000 → stored without confirmation; meter replaced after the report with `removedDate` after the reading date → approval stores the reading for the old meter (existing behaviour, now covered).
  - `portal/RequestTypesIntegrationTest`: sublease approved with `surchargeNote` → `listLeaseOccupants` returns it; without it → empty; longer than 500 → 400.
  - `communication/RequestLettersTest` (new, unit): `conditionsText` with conditions and surcharge, only surcharge, neither; German and English label.
  - `ChangelogCompletenessTest`, `RowLevelSecurityCoverageTest` stay green.
- **Vitest:**
  - `request-review.spec.ts` (new): `resultingPersons` with the hand example (move-in → 3 from 01/07/2027; move-out on 31/10/2027 → 2 from 01/11/2027; move-out after the lease end → no change; a period starting on the date), `currentPeriod`, `overlappingPermissions` (the two examples, open end), `registrationDeadline`/`daysLeft` (5 left, today, 2 overdue), `sameIban` with spaces and lower case.
  - `meter-reading-review.spec.ts` (new): photo button opens the dialog; two previous readings before the reported date without the request's own; replaced-meter notices and the unticked meter; corrected value shows the checked level; `decisionData` carries `confirmed`.
  - `meter-photo-dialog.spec.ts` (new): rotating turns by 90° steps and back; attachment vs. document download.
  - `request-detail-page.spec.ts`: approving with an unusual correction asks, "Cancel" sends nothing, "Approve" sends `confirmed`; review facts only while open; "Add subletting surcharge" only for an approved sublease and `MASTER_DATA_WRITE`, opening the rent term dialog with the component.
  - `request-review-facts.spec.ts` (new): co-resident, sublease (facts, permissions, overlap), landlord confirmation deadline, IBAN known.
  - `rent-term-dialog.spec.ts`: `addComponent` adds a `SUBLETTING_SURCHARGE` row unless one exists; `validFrom` is taken.
- **E2E** (requirement 060 and 061 had E2E per type):
  - `e2e/meter-readings.spec.ts`: the clerk enlarges and rotates the photo, corrects a value to an unusual one, confirms the question, and the reading is stored.
  - `e2e/request-types.spec.ts`: the co-resident review shows "From … : 3 persons"; the sublease review shows the lease facts, and after approval "Add subletting surcharge" opens the rent dialog with the component.

## Acceptance criteria
- [ ] Given a meter reading request, then each photo can be enlarged and turned, and each meter shows the two readings before the reported date.
- [ ] Given the reference example, when the clerk corrects 1,035.000 to 1,075.500, then "Approve" asks about 3.0 times the usual consumption, and the API refuses the correction without that confirmation.
- [ ] Given a meter replaced after the report, then the review says so and the reading can still be approved for the old meter.
- [ ] Given a co-resident request "moving in on 01/07/2027" for a lease with 2 persons, then the review shows the co-residents, "2 persons since …" and "From 01/07/2027: 3 persons".
- [ ] Given a sublease request, then the review shows rent, area, persons, earlier sublease permissions and a notice for an overlapping granted one; a surcharge note is printed in the permission letter and stored with the permission; after approval "Add subletting surcharge" opens the rent change with the component.
- [ ] Given a landlord confirmation request for a move-in on 10/07/2027, then on 19/07/2027 the review shows "by 24/07/2027 – 5 days left".
- [ ] Given a contact change with a bank account, then the review shows "Used to recognise payments and for refunds", and "Already known" when the contact has that IBAN.

## User documentation
- **Help (de + en):**
  - `meters.md#tenant-readings`: step 3 names the enlarged photo with turning and the two earlier readings; step 4: "If a corrected value is unusual, **Approve** asks you to confirm it." and the corrected example (1,075.500 → about 3.0 times); a sentence on a meter replaced after the report.
  - `requests.md#review`: step 2 "For co-residents, subleases, landlord confirmations and contact data the page also shows what you need to decide: …" (one sentence per type), linking to `leases.md#occupants`, `leases.md#sublease`, `leases.md#landlord-confirmation`.
  - `leases.md#sublease`: the surcharge note (printed in the letter) and **Add subletting surcharge** instead of "add a rent change if you agree one"; legal background stays "not legal advice" (§ 553 (2) BGB: the permission may depend on a reasonable rent increase).
  - `leases.md#landlord-confirmation`: the deadline with the days left in the review.
  - Hidden source comments `<!-- requirement 060 -->`, `<!-- requirement 061 -->`.
- **Screenshots:** `meters-tenant-review` (new layout with previous readings; `help-screenshots/meter-readings.spec.ts`); a new `requests-sublease` screenshot for `leases.md#sublease` from `help-screenshots/request-types.spec.ts` (sublease review with facts), both languages.
- **What's new:** one entry, e.g. "**Deciding requests on their page:** the review of a request shows the facts you need – the meter photo in full size with the earlier readings, co-residents and number of persons, rent and earlier permissions for a sublease, the deadline of a landlord confirmation – and an unusual corrected reading is confirmed before it is stored."
- **Website:** label `no-website` – no new feature for the feature list, and no website screenshot shows the request pages.

## Not included
- Saving a rotated photo; text recognition of the photo (requirement 060, "Not included").
- A side-by-side comparison of old and new contact data (requirement 061 deviation, kept).
- Booking a surcharge automatically (requirement 061, "Not included").
- A staff form for subleases without a request (requirement 061 deviation, kept).
- The facts in the portal; the facts of decided requests (they would show today's state, not the one decided on).

## Open questions
- **Q220.1 – Where does the surcharge note go?**
  - A: stored with the permission and printed in the permission letter as its own paragraph after the conditions ("Subletting surcharge: …").
  - B: only an internal note on the request, not in the letter.
  - **Recommendation: A.** The landlord may make the permission depend on a reasonable surcharge (§ 553 (2) BGB); that only binds the tenant if the letter says so. The shipped letter texts stay unchanged because the note travels in the conditions placeholder.
- **Q220.2 – Which rent component for the surcharge?** The plan named the component OTHER "Sublease surcharge"; the application has had a component **Subletting surcharge** (`SUBLETTING_SURCHARGE`) since then.
  - A: use **Subletting surcharge**.
  - B: OTHER with the description "Untermietzuschlag".
  - **Recommendation: A.** It is the same thing with its own type, shown and evaluated like the other components.
- **Q220.3 – Deadline also for a move-out?** § 19 (3) BMG requires the confirmation within the registration deadline, which for a move-out is also two weeks (§ 17 (2) BMG) but only when the tenant must deregister (moving abroad, no new dwelling in Germany).
  - A: as planned, the deadline only for a move-in.
  - B: also for a move-out, with the same 14 days.
  - **Recommendation: A.** Most move-outs need no deregistration, so a countdown would mostly be wrong; the help mentions the move-out case.

## Decisions (2026-12-15)
All open questions answered as recommended: Q220.1 → decision 630, Q220.2 → decision 631, Q220.3 → decision 632.

## Implementation notes
Deviations from the plan, chosen as the closest sensible solution:
- **Sublease rent (L31.1):** `RequestDetails` shows the rent when the payload has one, but the portal form has never asked for it (only the API accepts it). Adding a field to the portal form was not part of this plan, so today the line appears only for requests that carry a rent.
- **Reader type labels (L28):** the earlier readings use the existing labels of `meters.readerTypes` ("Management", "Tenant (portal)") instead of "Staff".
- **Factor (L29):** the factor is shown with at most one decimal as everywhere in the review (`formatDecimal(…, 1)`), so "about 3 times" instead of "3.0 times".
- **Translation keys:** the live check of a corrected value uses `requests.readings.correctedLevel` and `correctedErrors.*` (the key `requests.readings.corrected` already labels the field); the confirmation lists all meters in one message (`confirmUnusual.item`). Added: `requests.readings.photoFailed`, `requests.readings.unusualRefused` (shown when the server refuses an unconfirmed correction, code `UnusualConsumption`), `requests.review.{personsSince,personCount,afterwards,rentPerMonth,decisions,scopes}`.
- **Template of "Add subletting surcharge":** the current rent term (`current`), or the last one if none is current.
- **E2E:** the existing landlord confirmation test approved before opening had put the request in review, which conflicted under parallel load; it now waits for "In review" first, as the new tests do.
