# Feature: Meter readings by tenants

- **Phase:** 10 – Portal self-service and processes, item 3
- **Status:** Done (2026-11-27)

## Goal
Tenants report the readings of the meters in their unit from the portal, with a photo taken by the phone camera or uploaded. The portal checks the value right away and catches typing errors before the management sees them. The management approves the readings, alone or many at once, and they become normal meter readings for the utility and heating statements. For the annual reading, the management asks all tenants of a property at once and follows the progress.

## Users and roles
- **Tenants** of current leases: report readings of the meters of their leased units (Q14).
- **Staff:**
  - ADMIN, MANAGER and CLERK approve and reject readings and open reading requests (`REQUEST_DECIDE`);
  - every staff role sees the readings and requests;
  - meter master data stays with `MASTER_DATA_WRITE`.

## Flow (main scenario)
1. **Reading request (optional, Q18):** a clerk opens "Request readings" on the property page (meters tab) or the unit page. They choose:
   - the property or one building;
   - the reading date (e.g. 31.12.2027);
   - the deadline (e.g. 15.01.2028);
   - the reason (regular reading or interim reading).

   All current tenants with a portal account get an email (link only). The portal home shows "Please report your meter readings by 15.01.2028".
2. The tenant opens "Meter readings" in the portal. They see the meters of their unit with:
   - type, meter number and place;
   - the last approved reading with its date;
   - a field for the new value.
3. Per meter, the tenant enters the value and the reading date (default: the date of the reading request, otherwise today) and adds a photo. "Take photo" opens the camera on phones (`capture="environment"`); otherwise the file is chosen.
4. The portal checks the value at once (Q16):
   - hard errors block sending: future date, date before the lease start or the last reading, value lower than the last reading, too many decimals;
   - an unusual consumption shows a warning with the factor, which the tenant must confirm.
5. Sending creates one request of type `METER_READING` per submission, containing all meters reported together. The plausibility result is stored per meter.
6. **Staff review:**
   - the request page and the new list "Meter readings to approve" (filter on the requests list) show per meter: the photo (enlarge, rotate), the value, the date, the last two approved readings, the consumption per day and the factor with a traffic light;
   - the clerk can correct a value, with a note the tenant sees (Q17);
   - they approve or reject each meter, or use "Approve all plausible" on the list.
7. The approval stores a `MeterReading`:
   - reader "Tenant (portal)" and reason REGULAR (or the reason of the reading request);
   - the photo as the reading's document and the request reference.

   The tenant sees the approved value, or the rejection with its reason, and can report a rejected meter again.
8. **Progress:** the reading request page shows each unit with the states reported, approved, rejected or missing. After the deadline:
   - "Remind missing" sends one reminder email per tenant (once);
   - the clerk records missing readings themselves with the existing reading dialog;
   - "Close" ends the request.

## Plausibility (Q16)
Consumption per day is measured between two readings:
- `reference = (last approved value − second-to-last approved value) / days between them`;
- `current = (reported value − last approved value) / days since the last approved reading`;
- `factor = current / reference`.

The factor is "unusually high" above 2.0 and "unusually low" below 0.5. With fewer than two approved readings, or a reference of 0, there is no factor ("not enough history"). Days are calendar days; the values are compared with 3 decimals (decision: consumption scale 3). After a meter replacement, only the readings of the new meter count. The reference example of `phase-10.md` is the unit test.

Hard checks:
- the reading date is not after today, not before the lease start (or the move-in date), and not before the last approved reading of the meter;
- the value is not lower than the last approved reading;
- the value has at most the decimals of the measurement unit (m³ and kWh: 3; units of heat cost allocators: 0, if such a meter is not excluded);
- the meter belongs to a unit of the lease and is not marked "Read by the metering service" (Q14).

## Edge cases and error cases
- **Second report:** a tenant reports a meter that already has an open, unapproved report. The new one replaces the open one, so only one open report exists per meter. The old one is withdrawn with "replaced".
- **Meter replaced:** the meter is replaced between report and approval, so its reading date is now before the replacement. The approval shows the hint and is still possible, because the reading belongs to the old meter.
- **Interim reading:** for the move-out, the handover protocol readings (requirement 020) stay the main way; a tenant report with reason "interim" is shown next to them.
- **Lease ends:** the lease ends while a reading request is open. The tenant can still report until the end of the lease.
- **Photo errors:** a photo that cannot be decoded is refused ("Please use JPEG or PNG; your phone converts photos when you choose them", as for damage reports).
- **Change while approving:** the clerk corrects the value so that it becomes implausible. The approval asks for confirmation.
- **Same date already read:** a reading with the same date is already stored (e.g. by staff). The approval asks whether to replace it or reject the report.

## Data
- **Meter:** new `readByService` (boolean, default false).
- **MeterReading:** new `readerType` (STAFF, TENANT_PORTAL, HANDOVER, IMPORT; existing readings: STAFF, or HANDOVER where they came from a protocol) and `portalRequestId`. `reader` stays the free-text name.
- **ReadingRequest** (new, tenant-scoped):
  - `propertyId`, optional `buildingId`;
  - `readingDate`, `deadline`, `reason`;
  - `status` (OPEN, CLOSED), `remindedAt`;
  - audit fields.
- **Payload of `METER_READING`:**
  - `readingRequestId?`;
  - per meter `meterId`, `readingDate`, `value`, `photoDocumentId`, `plausibility` (`factor`, `level` OK/HIGH/LOW/NO_HISTORY), `confirmedByTenant`;
  - per meter the decision (`approvedValue`, `note`, `status`).

## Implementation plan
- **Database:** changeset `0076-tenant-meter-readings.xml`:
  - `meter.read_by_service`;
  - `meter_reading.reader_type`, set for the existing rows, and `meter_reading.portal_request_id`;
  - table `reading_request` with RLS and audit.
- **Backend:**
  - `property.ReadingPlausibility` (pure), with unit tests: the reference example, low, no history, a zero reference, after a replacement, the decimals;
  - `property.MeterReadingRequestHandler` implements `RequestTypeHandler` (requirement 059): validate, review, approve per meter;
  - `property.ReadingRequestService` and `ReadingRequestController` (`/reading-requests` paged, create, get with progress, remind, close);
  - portal endpoints `/portal/meters` (meters of the leased units with the last reading), `/portal/meters/check` (plausibility before sending, no storing) and the open `/portal/reading-requests`;
  - photos through the existing image re-encoding of damage reports (`documents`);
  - `/requests/bulk-approval` approves the selected plausible meter reports;
  - emails "Reading request" and "Reminder" as email templates in German and English (requirement 056).
- **Frontend:**
  - portal page `portal-meter-readings-page` (mobile-first, one card per meter, camera input, live check, confirmation dialog for warnings);
  - a notice on the portal home;
  - staff: the review panel of the type (photo viewer with zoom and rotate, readings table, factor);
  - the requests list gets the filter "Meter readings" and the bulk action;
  - the reading request dialog and page with progress;
  - the meter dialog gets the checkbox "Read by the metering service";
  - the reader type appears in the reading list.
- **Tests:**
  - plausibility (pure, hand-calculated);
  - handler integration (approve, approve with a correction, reject, replace an open report, same date, replaced meter);
  - portal isolation (meters of other units are 404);
  - the reading request progress and reminder (once only);
  - Vitest for the live check;
  - E2E: a clerk opens a reading request, `tenant.a` reports two meters with photos (one implausible, confirmed), the clerk approves both (one with a correction), the readings show up in the meter section with reader type "Tenant (portal)".

## Implementation notes
- **Database** (changeset `0077`): `meter.read_by_service`; `meter_reading.reader_type` (STAFF, TENANT_PORTAL, HANDOVER, IMPORT; existing move-in and move-out readings became HANDOVER) and `portal_request_id`; table `reading_request`.
- **Pure logic:** `property.ReadingPlausibility` with the reference example as unit test (factor 3.045).
- **Request type:** `property.MeterReadingRequestHandler` stores per meter a snapshot: value, date, level, factor, last reading and photo.
  - Approving stores `meter_reading` rows with reader type TENANT_PORTAL, using the same checks as staff readings.
  - The photo moves from the request to the unit's gallery as picture type "METER".
  - A corrected value needs a note; meters can be left out one by one.
- **Portal (`PortalMeterController`):**
  - `GET /portal/meters`, `POST /portal/meters/check` and `GET /portal/reading-requests`, through `property.TenantMeters`;
  - `POST /portal/meter-readings` (multipart: lease, JSON data, one photo per reading) creates the request, stores the photos as its attachments and links them.
- **Staff:**
  - `/properties/{id}/reading-requests` (list, create), `/reading-requests/{id}` (with progress per unit), `/reminder` and `/closing`;
  - `/requests/bulk-approval` ("Approve all plausible");
  - the meter form has "Read by the metering service";
  - the readings list shows the reader type.
- **Notifications:** emails with link only when a reading request is opened and when it is reminded (kinds READING and READING_REMINDER of the portal notification), following the switch for damage reports and requests.
- **Frontend:**
  - portal: the tab "Meter readings" for tenants, with one card per meter, the datepicker, the camera, the live check and the confirmation, and a notice on the home page;
  - staff: the review panel `pm-meter-reading-review` on the request page, the bulk button on the requests list and the section "Reading requests" in the meters tab of the property.
- **Deviations:**
  - one open meter reading request per lease (like co-residents), instead of a new report replacing the open one;
  - a reading on the same date as an existing one is refused when approving, instead of asking whether to replace it;
  - the reminder goes to the tenants of the whole property even when the request is for one building (recipients are the tenants of the units missing);
  - no demo data with photos, because the documents live in the file storage; the help screenshots create a report through the portal.

## Acceptance criteria
- [x] Given the reference example, when the tenant enters 1,075.500 m³, then the portal warns "about 3.0 times the usual consumption" and staff see the factor 3.0.
- [x] Given a value lower than the last approved reading, when the tenant sends it, then it is refused with the last reading and its date.
- [x] Given an approved report, then a meter reading with reader type TENANT_PORTAL, the photo and the request exists and is used by the utility statement like any other reading.
- [x] Given a meter "Read by the metering service", then the portal does not offer it.
- [x] Given a reading request, when the deadline has passed, then "Remind missing" emails only the tenants without a report, and only once.
- [x] Photos are stored without EXIF or location data.

## User documentation
- Chapter `meters`: sections "Readings by tenants" `{#tenant-readings}` (review, plausibility with the example, correction, bulk approval) and "Reading requests" `{#reading-requests}`.
- Chapter `portal-tenant`: section "Report meter readings" `{#meter-readings}` with mobile screenshots `portal-tenant-meter-readings` and `portal-tenant-meter-warning`.
- Chapter `requests`: the type "Meter reading".
- Screenshots: `meters-tenant-review`, `meters-reading-request`.
- "What's new": "Tenants report meter readings with a photo".

## Not included
- Text recognition of the photo (OCR).
- Readings by owners of WEG units: the community's meters are read by staff or the metering service.
- Radio or remote readings.
- Monthly consumption information (§ 6a HeizkostenV, decision 102).
- Push notifications.

## Open questions
Q14–Q18 – see `phase-10.md`.
