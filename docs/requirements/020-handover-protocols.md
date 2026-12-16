# Feature: Handover protocols (move-in and move-out)

- **Phase:** 4 – Operations and communication, item 4
- **Status:** Done

## Goal
Move-in and move-out are documented completely and legally usable on site (tablet): condition of the rooms with photos, meter readings, keys, signatures – as PDF for both sides.

## Users and roles
`ADMIN` and `MANAGER` create and sign protocols; `ACCOUNTANT` and `READONLY` read (Q2).

## Flow (main scenario)
1. On the lease page "Handover protocol" → move-in or move-out (move-out is offered once the lease has an end date); date defaults to the start or end of the lease.
2. Participants: the tenants of the lease (pre-filled), the landlord's representative (current user), optional witnesses.
3. Rooms (Q15): default list by unit type, rooms can be added, renamed, removed; per room the items walls, floor, ceiling, windows, doors, fixtures with OK / defect, note and photos (taken with the tablet camera via file input).
4. Meter readings: all meters of the leased units with the last reading; the entered readings become MOVE_IN/MOVE_OUT readings when the protocol is completed (requirement 013).
5. Keys: type (house door, apartment, mailbox, cellar, garage, other) and number; general remarks; at move-out the new address of the tenant.
6. Signatures (Q16): each participant signs on screen; "Complete" locks the protocol, writes the PDF (document of the lease, category CONTRACT) and applies the effects (Q17). Alternatively "Complete without signatures" and upload the signed paper copy.
7. The PDF can be emailed to the tenants (requirement 019); defects of a move-out protocol can become tickets.

## Data
**HandoverProtocol:** `leaseId`, `kind` (MOVE_IN, MOVE_OUT), `date`, `status` (DRAFT, COMPLETED), `remarks`, `forwardingAddress` (move-out), `documentId` (PDF), `completedAt`.
**HandoverParticipant:** `protocolId`, `contactId` or `name`, `role` (TENANT, LANDLORD, WITNESS), `signature` (PNG, only until the PDF is written; then deleted).
**HandoverRoom:** `protocolId`, `name`, `sortOrder`; **HandoverItem:** `roomId`, `name`, `condition` (OK, DEFECT, NOT_CHECKED), `note`, photo document IDs.
**HandoverMeterReading:** `protocolId`, `meterId`, `value`, resulting `meterReadingId`.
**HandoverKey:** `protocolId`, `type`, `count`, `note`.

## Rules
- One completed protocol per lease and kind; drafts can be deleted.
- Completing requires all meters of the leased units to have a reading or an explicit "not readable" note (domain rule "move-in and move-out require meter readings").
- Readings must satisfy the rules of requirement 013 (no decrease, unique per day); conflicts are shown before completing.
- Effects (Q17): MOVE_IN sets `handoverOfKeysDate` and `moveInDate`, MOVE_OUT `moveOutDate` and `keyReturnDate` of the lease if empty; the forwarding address becomes a FORWARDING address of the tenants.
- Signatures are only stored until the PDF is written; afterwards the protocol is read-only.

## Implementation plan
- **Backend (`tenancy`):** changesets for the protocol tables; `HandoverService` (draft editing, completion with readings via `property` API, lease dates, forwarding address via `contacts` API), PDF template `handover-protocol.html` with photos (thumbnails) and signatures.
- **API:** `/leases/{id}/handover-protocols` (list, create), `/handover-protocols/{id}` (get, save draft, delete, complete), `/handover-protocols/{id}/photos`, `/handover-protocols/{id}/pdf`, `/handover-protocols/{id}/defects-to-tickets`.
- **Frontend:** protocol editor (tablet-friendly, large touch targets, sections rooms / meters / keys / signatures), signature pad (canvas, no external library), protocol list on the lease page.
- **Tests:** completion with readings and lease dates, meter conflicts, read-only after completion, PDF content, isolation, roles; Vitest (editor, signature pad); E2E: move-out protocol with one defect, readings and signature for a demo lease.
- **Demo data:** a completed move-in protocol of a demo lease.

## Acceptance criteria
- [x] Move-in and move-out protocols with rooms, defects, photos, meter readings and keys can be recorded on a tablet.
- [x] Completion writes the readings and lease dates and creates a signed PDF.
- [x] Defects of a move-out protocol can become tickets.

## Implementation notes
- **Draft:** `POST /leases/{id}/handover-protocols` creates the draft with the current tenants, the current user as landlord's representative, the default rooms of the leased units' types (`HandoverDefaults`) with the six items each, and all meters of the leased units. `PUT /handover-protocols/{id}` saves the whole draft (all parts are replaced); the editor saves on demand and after each photo.
- **Photos** are picture documents of the lease (`POST …/photos`), referenced by the item (`photo_ids`); the PDF embeds them as JPEG thumbnails (480 px). The PDF renderer now accepts embedded `data:image/` URIs; nothing is loaded from outside.
- **Signatures** are PNG data URLs (at most 300 KB, PNG checked), drawn on a canvas without external libraries; they are deleted when the PDF is written (decision 66). "Complete and sign on paper" writes the PDF without signatures (`signedOnPaper`).
- **Check before completion** (`GET …/problems`): every meter needs a reading or a "not readable" note; readings are checked with the rules of requirement 013 (`MeterService.conflict`: no decrease, one reading per day, within the meter's period); missing signatures. Completion with problems fails with `HANDOVER_INCOMPLETE`; one completed protocol per lease and kind (`HANDOVER_EXISTS`, unique index).
- **Effects** (decision 67): readings via `property.LeaseMeterReadings` as MOVE_IN/MOVE_OUT readings (linked to the protocol), empty lease dates set, the forwarding address added to every tenant via `contacts.ContactForwarding` (valid from the day after the move-out), PDF stored as CONTRACT document of the lease.
- **Email** of the PDF (`POST …/email`) through `EmailDispatch` (requirement 019); **tickets** from move-out defects (`POST /handover-protocols/{id}/tickets`, module `tickets`): one per defect, at the lease's first unit, never twice (`ticket.handover_item_id`).
- **Demo data:** a completed move-in protocol of M-000002, signed on paper and without PDF (demo data cannot write documents).

## Not included
Offline use, deposit settlement, damage cost estimation, digital signatures with legal identification.

## Open questions
Q2, Q15–Q17 – see `phase-4.md`.
