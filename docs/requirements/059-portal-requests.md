# Feature: Requests in the portal

- **Phase:** 10 – Portal self-service and processes, item 2
- **Status:** Done (2026-11-27)

## Goal
Tenants and owners send structured requests from the portal instead of emails and phone calls. The management reviews each one, asks questions if needed, and decides. The requester sees the status and the answer in the portal. All request types (items 3 and 4) share one model, one list for the management and one review page; each type adds only its own form, its review data and its effect on approval.

## Users and roles
- **Tenants and owners** with a portal account: submit, follow, answer questions about and withdraw their own requests (Q3).
- **Staff:**
  - all roles read requests;
  - ADMIN, MANAGER and CLERK decide them (`REQUEST_DECIDE`, Q6);
  - types with legal declarations (sublease permission) are decided only by ADMIN and MANAGER;
  - the review task goes to the user responsible for the property.

## Flow (main scenario)
1. In the portal, the requester opens "Requests" (new tab next to "Damage reports"), clicks "New request" and chooses a type from the types allowed for them (Q3). With several leases or units, they choose which one the request is about.
2. They fill in the form of the type, optionally attach files (photos or PDFs, at most 5, Q7) and send. The request is "Submitted".
3. The management sees the request:
   - in the new list "Requests" (menu under "Tickets", with a badge for open requests);
   - in a section on the lease or contact page;
   - as a task of the responsible user.
4. A staff member opens the request page with:
   - the requester;
   - the object (lease, unit, property);
   - the type's review panel, e.g. old and new values side by side;
   - the attachments;
   - the messages.

   Opening the page sets the request to "In review".
5. Staff can write a message to the requester. With "Ask the requester", the status becomes "Waiting for you" and the requester gets an email (link only). The requester's answer sets it back to "In review". Internal notes are visible only to staff.
6. Staff approve or reject, with an answer (required for rejection, Q5). Approval runs the type's effect, e.g. it changes the contact or generates the document, and links the result. The task closes, and the requester gets an email and sees the decision and the answer.
7. The requester can withdraw an open request. The task then closes with "withdrawn by the requester".
8. The existing free-text "Message to the management" in the profile becomes the request type **"Other request"**:
   - free text plus attachments;
   - approval means "done" and has no effect beyond the answer.

   Tasks created by the old message stay as they are.

## Status
`SUBMITTED` → `IN_REVIEW` ⇄ `WAITING_FOR_REQUESTER` → `APPROVED` / `REJECTED`; `WITHDRAWN` from any open status. Decided and withdrawn requests are final (Q4).

## Rules
- A request always belongs to the requester's own scope:
  - tenants: a lease where the contact is a TENANT, current or future (a past lease only for "Other request" and the forwarding address);
  - owners: an ownership, current or ended at most six months ago.
- Limits (Q7):
  - at most 10 requests per contact and day;
  - for co-resident, sublease and landlord confirmation, one open request per type and lease, otherwise "You have an open request of this kind".
- Attachments: PDF, JPEG, PNG and GIF up to 20 MB; images are re-encoded (EXIF and location removed). They are stored as documents of the request (category per type, not shared with other portal users). On approval they move to the result's object, e.g. a name change proof to the contact.
- The payload is checked against the type's rules when it is submitted and again when it is approved, because the data may have changed in between (e.g. the lease ended). The effect of approval runs in one transaction with the status change. If the effect fails, the request stays open with the error.
- A request whose lease or ownership has meanwhile ended stays decidable. Staff see the hint "Lease ended on …".
- Notifications: only to the requester, link only, on "Waiting for you", approval and rejection, and on staff messages. They follow the portal switch "Damage reports and requests".
- Audit: requests and messages are in the audit log with the portal account or user as actor; the payload is masked.

## Edge cases and error cases
- **Concurrent decisions:** two staff members decide at the same time. The second gets "changed meanwhile" (`version`).
- **Account deactivated:** the portal account is deactivated while a request is open. The request stays open for staff, and no email is sent.
- **Contact merged or deleted:** a contact cannot be deleted while it has requests. They are deleted together by the deletion concept.
- **Type no longer allowed:** e.g. a former tenant with only "Other request" left; the portal shows only the allowed types.

## Data
- **PortalRequest** (tenant-scoped):
  - `type` (CONTACT_CHANGE, CO_RESIDENT, SUBLEASE, LANDLORD_CONFIRMATION, METER_READING, OTHER);
  - `status`, `contactId`, `portalAccountId`, `leaseId` / `unitId` / `propertyId` (the object);
  - `payload` (jsonb), `submittedAt`;
  - `decidedBy`, `decidedAt`, `answer`;
  - `resultType`, `resultId`, `taskId`;
  - audit fields.
- **PortalRequestMessage:** `requestId`, `text`, `internal`, `portalAccountId` or `createdBy`, `createdAt`.
- **Document:** new link `portalRequestId`.
- **Task:** kind `PORTAL_REQUEST` (exists) gets the request as its object.

## Implementation plan
- **ADR-029** "Portal requests: one model with typed payloads and handlers".
- **Database:** changeset `0075-portal-request.xml`:
  - `portal_request` and `portal_request_message`, with RLS, audit trigger and checks on type and status;
  - the foreign keys to lease, unit, property, contact, task and document within the organization;
  - `document.portal_request_id`.
- **Backend (module `portal`):**
  - `PortalRequestService`: submit, withdraw, message, decide, with the status rules in a pure `RequestStatus` (unit-tested);
  - `RequestTypeHandler` (interface in `shared`, implemented in the owning modules): `allowedFor(scope)`, `validate(payload)`, `review(request)` (data for the panel), `approve(request, decision)` (the effect, returns the result reference);
  - the handler of "Other request" lives in `portal`;
  - staff `RequestController` (`/requests` paged with filters type, status, property, assignee; `/requests/{id}`; `/requests/{id}/messages`; `/requests/{id}/decision`);
  - portal endpoints `/portal/requests` (list, create, get, withdraw, messages, attachments);
  - `/portal/profile/requests` is redirected to the new type and later removed;
  - `PortalNotifications` sends the new emails (email template types `PORTAL_REQUEST_NOTIFICATION` in German and English, requirement 056).
- **Permissions:** `Permissions.REQUEST_DECIDE` in `RolePermissions`; the handler can require more (sublease: `REQUEST_DECIDE_LEGAL`, i.e. ADMIN and MANAGER).
- **Frontend:**
  - staff: page `pages/requests` (list with `pm-list-toolbar`, badge in the navigation);
  - request detail page with a type panel slot, messages, notes and a decision dialog;
  - sections on the lease and contact pages;
  - portal: pages `portal-requests-page`, `portal-request-new-page` (type choice, then the type's form component) and `portal-request-page` (status, messages, answer, withdraw);
  - the profile's message box becomes a link "New request";
  - Transloco keys in both languages.
- **Tests:**
  - status flow (pure);
  - service integration tests (submit, ask, answer, approve with effect, failing effect stays open, withdraw, limits, concurrent decision);
  - portal isolation for every new endpoint;
  - permissions per role;
  - notification without content;
  - audit masking;
  - Vitest;
  - E2E: `tenant.a` sends "Other request" with a photo, `clerk.a` asks a question, the tenant answers, the clerk approves with an answer, the tenant sees it.

## Implementation notes
- **Database:**
  - changeset `0075`: `portal_request` (payload jsonb, masked in the audit log), `portal_request_message` (`internal`, `question`, portal account or user), `document.portal_request_id` (one more owner in `document_one_owner`) and `task.portal_request_id`;
  - changeset `0076`: demo data, one open and one approved request of `tenant.a`.
- **Contract (ADR-029):** `shared.request` holds `RequestType`, `RequestTypeHandler`, `Requester`, `RequestObject`, `Approval` and `RequestResult`. The `portal` module has `RequestStatus` (pure), `PortalRequestRepository`, `PortalRequestService`, the portal controller `PortalRequestController` and the staff controller `RequestController`. The handler `OtherRequestHandler` is in `portal`; the other types follow with requirements 060 and 061.
- **Other modules:**
  - `documents.RequestAttachments` stores attachments: PDF, JPEG, PNG or WebP, at most five per request; pictures are re-encoded;
  - `tickets.RequestTasks` opens and closes the review task, which has the `PORTAL_REQUEST` kind and a link to the request;
  - attachments are left out of the organization's document list.
- **Endpoints:**
  - portal: `/portal/request-types`, `/portal/requests` (list, create), `/portal/requests/{id}` with `withdrawal`, `messages`, `attachments` and `attachments/{documentId}`;
  - staff: `/requests` (paged; filters open, status, type, property, lease, contact), `/requests/count`, `/requests/{id}` with `review`, `messages`, `decision` and `attachments/{documentId}`.
- **Permissions:** `REQUEST_DECIDE` (ADMIN, MANAGER, CLERK) and `REQUEST_DECIDE_LEGAL` (ADMIN, MANAGER), added to the permission matrix of the help.
- **Notifications:** the existing portal notification template with the new kind `REQUEST` (no new template type) and the switch for damage reports, now labelled "damage reports and requests".
- **Former profile message:** `POST /portal/profile/requests` creates an "other request" and is marked deprecated. The free-text task of requirement 027 is gone.
- **Frontend:**
  - staff: the menu entry "Requests" with a badge of open requests, the list page, the request page (opening it as a decider sets "in review") and request sections on the lease and contact pages (tasks tab);
  - portal: the tab "Requests" with list, new request (type, subject, text, attachments) and detail (status, answer, messages, reply, withdraw);
  - tasks link to their request.
- **OpenAPI:** free JSON (`JsonNode`) is published as a plain object (`OpenApiConfig`), not as Jackson's node API.
- **Deviations:**
  - the review state is set by an explicit `POST /requests/{id}/review` that the page calls, not by the GET;
  - no new email template type, the existing portal notification is reused.

## Acceptance criteria
- [x] Given a tenant, when they submit a request, then it appears in the staff list and as a task of the property's responsible user.
- [x] Given an open request, when staff ask a question, then the portal shows "Waiting for you" and the requester can answer.
- [x] Given a rejection without an answer, when it is saved, then it is refused.
- [x] Given an approval whose effect fails, then the request stays open and shows the error.
- [x] Internal notes never appear in a portal response.
- [x] No portal endpoint returns requests of another contact.
- [x] The former profile message is sent as "Other request".

## User documentation
- New chapter `requests` (staff): what it is for, who may decide, step by step (list, review, ask, decide), the request types (filled in by items 3 and 4), "Good to know" (limits, ended leases, internal notes).
- Portal chapters `portal-tenant` and `portal-owner`, and `portals-staff`: section "Requests" `{#requests}`.
- Screenshots: `requests-list`, `requests-detail`, `portal-tenant-requests` (mobile).
- "What's new": "Requests from the portal".

## Not included
- Requests by email or letter that staff enter themselves; they keep using tasks or notes.
- Request types defined by the organization.
- Free chat outside a request.

## Open questions
Q3–Q7 – see `phase-10.md`.
