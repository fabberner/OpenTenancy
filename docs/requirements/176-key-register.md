# Feature: Key register

- **Phase:** 32 – Operations: service contracts, inspection plan and keys, item 3
- **Status:** Done (2026-12-06), approved 2026-12-06 (decisions 478–481)
- **Extends:** requirement 020 (handover protocols with key counts)

## Goal
Who holds which key is a question of security and liability: a lost key of a locking system can mean replacing many cylinders. Today the handover protocol only counts keys per kind. Afterwards each property can have a locking system with key types and numbered keys; issue and return are recorded with a signed key receipt, handovers book them, a loss shows the affected locks, and tenants see their keys in the portal.

## Users and roles
- Keep the register and record issue, return and loss: `MASTER_DATA_WRITE` (ADMIN, MANAGER, CLERK).
- Read: all staff roles. Tenants: their own issued keys in the portal (decision 481).

## Flow (main scenario)
1. **Locking system (decision 478):** the property gets the tab "Keys" (group "Operations"). A property can have locking systems: name, manufacturer, system number, where the security card is kept, note.
2. **Key types:** per locking system (or without system for single keys such as mailbox keys): name (e.g. "Flat 3 – group key"), kind (house door, flat, mailbox, cellar, garage, common room, master, other – as in requirement 020), list of **locks** it opens (free names, optionally linked to a unit or building, e.g. "House door Lindenweg 5", "Flat 3", "Cellar 3").
3. **Keys:** numbered keys of a type ("3-1", "3-2", …); "Add keys" creates several at once. Status: IN_STOCK, ISSUED, LOST, DESTROYED.
4. **Issue (decision 479):** "Issue" on one or several keys: holder (lease → its tenants, owner, service provider or staff user; or a free name), date, note. A **key receipt** PDF (template `KEY_RECEIPT`, de/en) lists the keys and is signed on the device (signature pad of requirement 020) or on paper; the PDF is stored with the lease or the contact (category PROTOCOL).
5. **Return:** "Return" on issued keys with date; a return receipt is optional.
6. **Handover protocols:** the keys section of a move-in protocol offers the keys of the unit's key types in stock; a move-out protocol shows the keys issued to the lease. Completing the protocol books the issue (move-in) or the return (move-out); keys missing at move-out stay ISSUED with a warning in the protocol ("2 keys not returned"). Protocols completed before this requirement keep their counts; protocols without register keys still work with counts.
7. **Loss (decision 480):** "Record loss" on a key: date, note, who pays (note only). The dialog lists the **affected locks** (all locks of the key's type; for a master key all locks of its system) and offers "Create ticket: Replace cylinder" with these locks in the description.
8. **Overview:** the tab lists key types with the number of keys in stock/issued/lost and the holders; the lease page and contact page show the keys held.
9. **Portal (decision 481):** the tenant's lease page shows "My keys" (type, number, issued on) read only.

## Edge cases and error cases
- A key can only be issued when IN_STOCK; returning needs ISSUED; a lost key can be marked found (back to IN_STOCK).
- Key numbers are unique per key type.
- Deleting a key type with issued keys is refused (`KEYS_ISSUED`).
- Lease ends while keys are issued: the lease page shows a warning; the move-out process step "Return keys" lists them.
- Personal data: holders are contacts or leases (no copies of names); free-text holders are personal data and deleted with the deletion concept like notes.

## Data
- `locking_system` (property, name, manufacturer, system_number, security_card_location, note).
- `key_type` (property, locking_system nullable, name, kind, note), `key_lock` (key_type, name, building_id, unit_id).
- `key_item` (key_type, number, status), `key_event` (key_item, kind ISSUE/RETURN/LOSS/FOUND/DESTROY, date, lease_id, contact_id, user_id, holder_name, note, document_id, handover_protocol_id).
- All tenant-scoped with RLS and audit fields. Module `property`.
- `handover_key.key_item_id` (nullable): register keys of a protocol.

## API
- `/properties/{id}/locking-systems`, `/locking-systems/{id}`, `/properties/{id}/key-types`, `/key-types/{id}`, `/key-types/{id}/keys`, `POST /keys/issue`, `POST /keys/return`, `POST /keys/{id}/loss`, `POST /keys/{id}/found`, `GET /leases/{id}/keys`, `GET /contacts/{id}/keys`, `GET /keys/receipts/{eventGroup}.pdf`; portal `GET /portal/leases/{id}/keys`.

## Acceptance criteria
- [x] Issue, return and loss change the status and are listed in the history (integration tests).
- [x] Loss of a master key lists all locks of the system (unit test).
- [x] A move-in protocol issues the chosen keys, a move-out protocol returns them; missing keys stay issued.
- [x] Key receipt PDF with signature stored with the lease.
- [x] Tenant sees own keys in the portal, not others' (isolation test); E2E: create a system, issue to a lease, record a loss with ticket.

## User documentation
- **Help:** new chapter "Keys" (`keys.md`, de/en: locking system, issue with receipt, handover, loss, good to know: liability for lost keys is a question of the lease – not legal advice); "Handover protocols" (keys from the register); portal help for tenants ("My keys"); screenshots.
- **What's new**; website feature text.

## Deviations from the plan
- **Receipt template:** the key receipt is a fixed PDF (`templates/pdf/key-receipt.html`, de/en texts in the messages), not a customizable document template `KEY_RECEIPT`.
- **Handover:** the register keys of a protocol are kept in `key_handover` (instead of `handover_key.key_item_id`); the editor shows them as check boxes beside the count rows. Keys missing at move-out are shown as warning in the editor, not in the PDF. Completing publishes `HandoverCompleted` (shared), the key register books issue/return.
- **Loss ticket:** the ticket dialog opens prefilled ("Replace cylinder: … lost", affected locks); the user saves it.
- **API:** `GET /properties/{id}/keys` returns systems and key types with keys in one call; `GET /handover-protocols/{id}/register-keys` and `PUT` for the choice; receipts are stored right away, no separate receipt download endpoint.
- **Destroyed** keys: the status exists; there is no action for it yet (delete a key that is not issued instead).

## Not included
A full locking plan matrix (decision 478), electronic locking systems, ordering keys from the manufacturer.
