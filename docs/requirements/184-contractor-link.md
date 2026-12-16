# Feature: Contractor link

- **Phase:** 36 – Consumption and contractors, item 2
- **Status:** Done (2026-12-07), approved 2026-12-07 (decisions 527–530)

## Goal
After an order (requirement 018) the management phones the contractor about the date, waits for the "done" and copies the invoice from an email. Afterwards the contractor gets a personal link to the order: accept or decline, propose a date, write messages, report "done" with photos and upload the invoice – without account.

## Users and roles
- Sending the order with link: as ordering (`TASK_WRITE`).
- Contractors: no account; the secret link of the order (ADR-058).
- Tenants: see the contractor's date and "done" in the portal (requirement 027).

## Flow (main scenario)
1. **Link (decision 527):** "Order" (requirement 018) sends the order email with the link `/order/{token}`; existing orders get "Send link". Valid until 30 days after the ticket is closed; "Renew link" replaces it.
2. **Contractor page (decision 529):** order text, cost limit, property address, unit, description and photos of the ticket; contact: the management, plus name and phone of the reporting tenant only if the tenant ticked "My contact details may be passed to the contractor" in the damage report or staff released them on the ticket.
3. **Actions (decision 528):** "Accept" / "Decline" (reason required); "Propose date" (one or more slots) – staff confirm one, it becomes an appointment of the ticket (requirement 177) with the contractor as contact participant and the tenants informed; messages in both directions (shown in the ticket history, staff get a notification); "Report done" with note and photos (≤ 10, 10 MB each); "Upload invoice" (PDF or e-invoice; an e-invoice is read as in requirement 182 and proposed as bill of the ticket, a PDF is filed with the ticket and a task "Record bill" appears).
4. **Done (decision 530):** sets the ticket to WAITING with the event "reported done by the contractor"; the reporting tenant gets a portal notification "The contractor reports the repair as done" and can answer "Not done" with a note; staff close the ticket.

## Edge cases and error cases
- A declined order removes the contractor from the ticket and notifies staff; the link stays readable but without actions.
- A cancelled ticket stops the link ("This order is no longer active").
- Rate limits and token handling as ADR-054; the page has no personal data of other tenants.

## Data
- `contractor_order` (ticket, contact, token hash, encrypted token, status SENT/ACCEPTED/DECLINED/DONE, decline reason, valid_until), `contractor_slot` (order, start, end, confirmed), `ticket.tenant_contact_release` (boolean), ticket events for messages; photos and invoices as ticket documents.
- Module `tickets`.

## API
- Staff: `POST /tickets/{id}/contractor-link`, `GET /tickets/{id}/contractor-order`, `POST /contractor-orders/{id}/slots/{slotId}/confirm`, message endpoints.
- Public: `GET /public/orders/{token}`, `POST …/accept`, `POST …/decline`, `POST …/slots`, `POST …/messages`, `POST …/done` (multipart photos), `POST …/invoice`.

## Acceptance criteria
- [x] The public order page shows tenant contact data only with consent or release (integration test).
- [x] Accept, decline, slot proposal and confirmation, messages, done and invoice upload work through the link; an e-invoice becomes a bill proposal (integration tests).
- [x] Done sets the ticket to WAITING and notifies the tenant; the tenant can object.
- [x] E2E: order with link, contractor proposes a date and reports done, staff close.

## User documentation
- **Help:** "Tickets" (contractor link), "Damage reports in the portal" (consent to pass contact details), new short chapter section; screenshots of the contractor page on a phone.
- **What's new**; website feature text.

## Deviations from the plan
- **Sending the link:** a separate "Send link" in the new section "Contractor link" of the ticket after ordering (the order dialog and order letter stay as they were); "Send link" again renews it (the old link stops). Without an email address the link is copied. One order per ticket (`contractor_order.ticket_id` unique); a new contractor resets the status.
- **Validity:** the link has no stored `valid_until`; it is valid while the ticket is open, readable without actions while it is done or declined, ends 30 days after the ticket is done and shows "no longer active" for a cancelled ticket.
- **Consent and release:** two flags on the ticket – `contact_consent` (tenant's tick in the damage report) and `contact_release` (staff switch "Pass the reporter's name and phone to the contractor").
- **Dates:** the contractor proposes one to three dates (replacing open proposals); confirming one creates an appointment of the ticket (`TicketAppointments`) with the confirming user and the contractor and reporter as contact participants invited by email.
- **Notifications:** every contractor action notifies the assignee or the responsible staff with the new kind `CONTRACTOR_UPDATE`; the tenant is notified through the existing status notification when the ticket waits; the portal shows "The contractor reports the repair as done", the confirmed date and the objection.
- **Invoice:** stored as ticket document (category BILL) with a task "Record the invoice of the contractor"; an e-invoice is read with "Record as bill" on the document, which now proposes the document's ticket.
- **Shared token handling:** `LinkTokens` in `shared/crypto` (the listing tokens of requirement 180 stay as they are).
- **Rate limits:** 600 reads per 10 minutes and 60 actions per hour per address.

## Not included
A contractor portal with login and all orders, price lists, framework agreements.
