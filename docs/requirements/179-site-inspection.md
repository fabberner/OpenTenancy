# Feature: Site inspection on the phone or tablet

- **Phase:** 34 – On site and re-letting, item 1
- **Status:** Done (2026-12-07), approved 2026-12-06 (decisions 494–499)

## Goal
A regular walk-through of the building (*Objektbegehung*) finds defects before they become damage and documents the duty to maintain safety. It happens in cellars and backyards, often without network. Afterwards the walk-through runs on the phone or tablet from a checklist, also offline, with photos per point; at the end every defect becomes a ticket and the protocol is filed with the property.

## Users and roles
- Carry out and complete walk-throughs: ADMIN, MANAGER, CLERK (`TASK_WRITE` and `MASTER_DATA_WRITE`; decision 499, no caretaker role).
- Edit checklist templates: ADMIN (`TEMPLATE_DESIGN`).
- Read protocols: all staff roles.

## Flow (main scenario)
1. **Templates (decision 494):** "Settings → Checklists": templates with sections and points (text, optional hint); shipped template "General inspection" (de/en) with the sections stairwell, lighting, doors and locks, cellar, roof and gutter, outdoor area, playground, waste area, fire protection and escape routes (37 points). Administrators copy and change templates; the shipped one can be reset.
2. **Start:** on the property (tab "Inspection plan", or from the inspection plan when an inspection of kind "Site inspection" is due, decision 498) "Start site inspection": template, buildings (default all). The walk-through is created on the server with the checklist copied (later template changes do not affect it) and **assigned to this device** (decision 495).
3. **On site:** a full-screen, touch-friendly page (large buttons, one section at a time, progress): per point **In order / Defect / Not checked**, note, photos (camera of the phone through the file input/Capacitor camera, resized to 1600 px, JPEG). For a defect: place (building, unit or free text) and priority. Extra defects without a point can be added.
4. **Offline (decision 495, ADR-053):** while the walk-through is open the page works without network: the walk-through, its checklist and all entered results and photos are stored in the device's IndexedDB; a banner shows "Offline – saved on this device" and the number of photos waiting. When the network is back the results are sent (one request per point change, photos one by one, idempotent by client-generated IDs); "Synchronised" confirms. The app shell is cached by the service worker (installed web app) or bundled (iOS/Android app), so the page also opens offline once it was loaded.
5. **One device:** another device (or browser) sees "In progress on another device (iPad of …) since …" and can "Take over" after confirmation; the original device then gets "Taken over on another device" on its next sync and keeps its unsynchronised changes as a download (JSON + photos) only.
6. **Complete (decision 496):** needs network; shows the list of all defects: per defect "Create ticket" (default; title from the point, description from the note, photos attached, place, priority) or "Add to ticket …" (search open tickets of the property) or "No ticket". Then the protocol PDF is written.
7. **Protocol (decision 497):** "Site inspection <property> <date>" with participants, weather (optional text), every point and result, notes, defect photos (thumbnails), ticket numbers; stored with the property as category PROTOCOL; sharing with owners by hand as for every document.
8. **Inspection plan (decision 498):** the catalogue of requirement 175 gets the kind "Site inspection" (interval 6 months suggested); completing a walk-through completes the due inspection of that kind of the property with result OK/DEFECTS and the protocol as proof.

## Edge cases and error cases
- Storage full on the device: the photo is refused with a message; results are still saved.
- Closing the app during the walk-through: everything stays on the device; reopening continues.
- Server changes while offline (e.g. property deleted): sync fails with a clear message; the data can be downloaded.
- Desktop app: walk-throughs work online only (not needed on site).
- Photos are personal data when people are visible – the help says to avoid it.

## Data
- `checklist_template` (organization, name, language, shipped key, sections as jsonb), `site_inspection` (property, template name, buildings, status IN_PROGRESS/COMPLETED/CANCELLED, device_id, device_name, started_by, completed_at, document_id, inspection_id), `site_inspection_item` (site_inspection, client_id unique, section, text, result, note, place, unit_id, building_id, priority, ticket_id), `site_inspection_photo` (item, client_id unique, document_id).
- Module `tickets`.

## API
- `/checklist-templates` (CRUD, reset), `POST /properties/{id}/site-inspections` (start), `GET /site-inspections/{id}`, `PUT /site-inspections/{id}/items/{clientId}` (upsert), `PUT /site-inspections/{id}/items/{clientId}/photos/{photoClientId}` (upload), `POST /site-inspections/{id}/take-over`, `POST /site-inspections/{id}/complete`, `POST /site-inspections/{id}/cancel`, `GET /properties/{id}/site-inspections`.

## Acceptance criteria
- [x] Upserts are idempotent by client ID; a second device is refused unless it takes over (integration tests).
- [x] Offline: results and photos are kept in IndexedDB and sent after reconnect (Vitest with fake IndexedDB; Playwright with `context.setOffline(true)`).
- [x] Completing creates tickets with photos and the protocol PDF; a due "Site inspection" is completed.
- [x] Phone layout (`@mobile` E2E): one section at a time, buttons ≥ 48 px.

## User documentation
- **Help:** new chapter "Site inspection" (`site-inspection.md`, de/en, mobile screenshots), "Inspection plan" (kind), "Settings" (checklists); screenshots on a phone.
- **What's new**; website feature text (mobile).

## Deviations from the plan
- **Start offline:** when the installation cannot be reached at start, `main.ts` starts only the walk-through page (no login, no configuration) if the address is a walk-through kept on this device; entries wait until the page is reloaded with a connection. Every other address still shows "No connection".
- **Photos:** a photo is stored as picture of the property when it arrives; on completion the photos of a defect with a ticket move to the ticket (copied there, the property copy deleted), so they are not shown twice. Cancelling deletes the photos.
- **Extra defects:** an extra defect is sent once it has a text; its photos wait for it. Extra defects are shown in the last section "Further defects".
- **Device:** the device ID is passed as query parameter `deviceId`; the user of the device is stored as `device_user_id` (start and take-over). Only one walk-through per property runs at a time (`SITE_INSPECTION_RUNNING`).
- **Download:** the entries of a device that was taken over (or refused) are saved as one JSON file with the photos as data URIs.
- **API:** additionally `DELETE …/items/{clientId}` (extra defects) and `DELETE …/photos/{photoClientId}`; `GET /checklist-templates/{id}`.
- **Checklist:** the shipped checklist has 37 points.
- **Search on phones:** the magnifier change of the user's request (decision 507) is a separate PR before this one.

## Not included
Caretaker role and rights per property (decision 499), offline for other functions, voice notes, floor plans with marks.
