# Feature: Portal access and tenant portal

- **Phase:** 6 – Portals and extensions, item 1
- **Status:** Done

## Goal
Tenants look up their lease, rent account, utility statements and letters themselves and report damage with photos, instead of calling or emailing the management. The management saves calls and paper; damage reports arrive complete and land directly in the ticket list (requirement 018).

## Users and roles
- **Tenants** (contacts with a lease party role TENANT) with a portal account: see only their own leases and what belongs to them.
- **Staff:** ADMIN, MANAGER, CLERK invite and create access codes and share documents (`PORTAL_INVITE`); ADMIN and MANAGER deactivate portal accounts (`PORTAL_ADMIN`); every role sees the portal status of a contact.

## Flow (main scenario)
1. **Invitation by email:** on the contact page (or the lease page per tenant) the user clicks "Invite to portal"; the contact gets an email with a link (valid 30 days). Alternatively **access code**: "Create access code" gives a code like `PM-7K4Q-9XWD` (valid 90 days) that can be put into any letter via the placeholder `{{portal.accessCode}}` (e.g. a welcome letter or the utility statement letter); a code is created on demand when such a letter is written.
2. The tenant opens the link (or the portal start page and enters the code), registers in Keycloak with email verification or logs in, and confirms; the portal account is linked to the contact.
3. **Portal home:** the current lease(s) with property, unit, rent components and deposit; the balance of the rent account with the open charges; the latest documents; open damage reports; a button "Report damage".
4. **Rent account:** charges and payments of the lease with running balance (as the staff view, without internal fields like import details).
5. **Documents:** documents shared with the portal (lease contract, utility statements, letters, handover protocols, rent increase declarations …), newest first, downloadable.
6. **Damage report:** title, description, place (own unit or a common area of the building of the lease), up to 5 photos, "urgent"; the ticket appears for staff with source PORTAL and status NEW; the tenant sees status changes and comments marked "visible to reporter", can add comments and photos while the ticket is open.
7. **Profile:** phone numbers and notification email can be changed; other changes (name, address, bank account) are sent as a message and create a task for the property's responsible user.
8. **Notifications:** an email with a link (no content) when a document is shared or a ticket's status changes; switchable in the profile.

## Rules
- A portal account belongs to exactly one contact of one organization; the same login can be tenant and owner (item 6). A login cannot have a portal account and an `app_user` at the same time (staff do not use the portal with their staff login).
- Access is evaluated on every request from the contact's current relations: the tenant sees leases where the contact is TENANT (any time); guarantors get no portal access.
- The account is deactivated automatically 6 months after the last lease and ownership of the contact ended; staff can deactivate it at any time; reactivation needs a new invitation or code.
- **Sharing:** documents carry `portalVisible`; it is set automatically for documents generated for the tenant when they are sent or written for the lease (letters, utility statements, handover protocols, rent increase declarations, dunning letters); uploaded documents are shared only by setting the flag. Changing the flag is recorded in the audit log.
- Ticket comments get `visibleToReporter` (default off for staff comments, on for comments of the reporter); the ticket's internal fields (assignee, vendor, cost limit, bills, order letters) are never shown in the portal.
- Rate limits: at most 10 damage reports per day and contact; access codes are random (10 characters, no ambiguous letters), stored as hash, at most 5 wrong attempts per login per hour.

## Edge cases and error cases
- Invitation to a contact without email → only the access code is offered.
- Code or link expired or already used → message "Please ask your management for a new access code"; nothing about the contact is revealed.
- A contact with leases in the past only → portal shows the ended leases until deactivation.
- Tenant of several leases (flat and garage separately) → all are shown; damage reports ask for the lease/unit.
- Lease of an archived property → still visible (read-only anyway).
- Photo too large or not an image → rejected with message; images are re-encoded (EXIF and location data removed) before storing.

## Data
- **PortalAccount:** `contactId`, `subject` (Keycloak), `status` (ACTIVE, DEACTIVATED), `activatedAt`, `deactivatedAt`, `notifyDocuments`, `notifyTickets`, `lastLoginAt`.
- **PortalAccess:** invitation or code: `contactId`, `kind` (EMAIL, CODE), `tokenHash`, `expiresAt`, `usedAt`, `createdBy`.
- **Document:** new `portalVisible` (boolean), `sharedAt`.
- **Ticket:** new `source` (STAFF, PORTAL); **TicketEvent:** new `visibleToReporter`; photos are documents of the ticket (category PHOTO).
- **AuditEntry:** new `portalAccountId` (actor of portal actions).

## Implementation plan
- **ADR-019** "Portal accounts separate from staff users": portal logins resolve to a `PortalAuthentication` (role `PORTAL`, no permissions); `SecurityConfig` allows `/api/v1/portal/**` only for `PORTAL` and `/api/**` only for staff roles; `PortalScope` computes the contact's lease and ownership IDs once per request; every portal repository query takes these IDs. The tenant is bound in `TenantContext` like for staff; the audit trigger records `portal_account_id` from a new session setting.
- **Backend (module `portal`):** changesets `portal_account`, `portal_access`, columns on `document`, `ticket`, `ticket_event`, `audit_entry`; `PortalAccessService` (invite, code, redeem; email via `EmailDispatch`, code placeholder in `communication`); `PortalController` (`/portal/me`, `/portal/leases`, `/portal/leases/{id}/account`, `/portal/documents`, `/portal/documents/{id}/content`, `/portal/tickets` GET/POST, `/portal/tickets/{id}/comments`, `/portal/profile`); query interfaces in `tenancy`, `accounting`, `documents`, `tickets` (`TenantPortalQuery` etc.) so the portal module does not read other modules' tables; staff endpoints `/contacts/{id}/portal` (status, invite, code, deactivate) and `/documents/{id}/portal-visibility`; job for automatic deactivation and the notifications.
- **Keycloak:** dev realm gets `tenant.a` and `owner.a`; self-registration as in Phase 5.
- **Frontend:** portal area `/portal` with its own shell (no staff navigation; mobile-first), pages home, rent account, documents, damage reports (list, new with photo upload, detail with comments), profile; the app decides by `/me` (staff) vs `/portal/me` (portal) which shell to show; staff: portal box on contact page (status, invite, code, deactivate), "visible in portal" toggle on document lists, "visible to reporter" on ticket comments, source badge on tickets; i18n en/de.
- **Tests:** access isolation (a portal user sees nothing of other contacts, leases, documents, tickets – for every portal endpoint, like the RLS coverage test: `PortalScopeCoverageTest` checks that every portal endpoint is covered by an isolation test), staff endpoints closed to portal logins and vice versa, invitation and code flows (expiry, reuse, wrong attempts), automatic sharing, photo re-encoding, audit actor; Vitest; E2E: staff invites by code, tenant registers, sees the statement, reports damage with photo, staff sees the ticket and answers, tenant sees the answer.

## Implementation notes
- **Database** (changeset `0049`): `portal_account` (one per contact, Keycloak subject unique, status, deactivation STAFF/AUTOMATIC, login email for notifications, notification flags) and `portal_access` (invitation or code, SHA-256 hash only, status OPEN/USED/WITHDRAWN); both with RLS and in the audit log (subject and login email masked). Lookups before the organization is known go through the SECURITY DEFINER functions `resolve_portal_account` and `find_portal_access`. `document.portal_visible`/`shared_at`, `ticket.source`, `ticket_event.visible_to_reporter`/`portal_account_id`, task kind `PORTAL_REQUEST`, email source `PORTAL`. The audit trigger records `app.portal_account_id` (new `TenantContext.callAsPortalAccount`, set by `TenantAwareDataSource`) in `audit_entry.portal_account_id`; staff see "Portal (contact #…)" as actor.
- **Security (ADR-019):** `UserAuthenticationConverter` asks the portal module (`shared.security.PortalLogins`) for logins that are no application user; active portal accounts get `PortalAuthentication` with role `PORTAL` only. `SecurityConfig` opens `/api/v1/portal/**` to `PORTAL` only and keeps `/api/**` for staff roles; `/api/v1/portal-access/lookup` and `/redemption` are open to every login. Staff logins cannot redeem portal access, portal logins cannot accept staff invitations (`PORTAL_LOGIN_IS_STAFF`).
- **Module `portal`:** `PortalScope` computes the contact's leases (and for documents their properties, units and the reported tickets) on every request; IDs outside the scope answer 404. It reads only through public query components of the other modules: `tenancy.PortalLeaseQuery`, `accounting.PortalRentAccountQuery`, `documents.PortalDocuments`, `tickets.PortalTickets`, `contacts.PortalContactQuery`, `property.PortalOwnershipQuery`, `organization.OrganizationNames`/`StaffLogins`.
- **Access codes:** `PM-XXXX-XXXX` with eight characters from an alphabet without 0/O/1/I/L, typed in any case, with or without dashes and prefix; a new invitation or code withdraws the open ones of the contact. Wrong tokens or codes are counted per login in memory (one backend instance, ADR-009); the sixth within an hour is rejected with `PORTAL_TOO_MANY_ATTEMPTS`. The letter placeholder `{{portal.accessCode}}` (templates for tenants, contacts and rent increases) creates codes when the letter is written – for a lease one per current tenant without active account – and shows `PM-XXXX-XXXX` in the preview.
- **Sharing:** documents are shared automatically when written for the tenant: letters to a lease or contact, sent utility statements (drafts printed before sending are not shared), approved dunning letters, completed handover protocols; staff toggle the flag on every document list (`PORTAL_INVITE`). Property documents (whole property or a unit of the lease) shared with the portal are visible to the tenants of the property.
- **Damage reports:** a unit of the lease or a building of its property (common area) is required; photos are re-encoded as JPEG (EXIF and location removed, at most 60 megapixels) and stored as shared ticket documents; JPEG, PNG and GIF only (HEIC/WebP cannot be decoded without native libraries – phones convert to JPEG on upload). Limits: 10 reports per contact and day, 5 photos per report.
- **Notifications:** emails through the outbox with a link only (no document names, no ticket text) when a document is shared with the contact or its lease's tenants, and when the status of a reported ticket changes; not to the portal user who acted. The address is the contact's email, otherwise the email of the login.
- **Automatic deactivation:** `PortalJob` (nightly, ShedLock) deactivates accounts whose contact has had no lease as tenant and no ownership for six months.
- **Frontend:** `SessionService` decides by `/me` and `/portal/me` whether the staff shell or the portal shell (toolbar, tab navigation, mobile-first) is shown; `sessionGuard` keeps portal users under `/portal` and staff out of it. Pages: home, rent account, documents, damage reports (list, new with photos, detail with history and comments), profile (channels, notifications, requests), join (link or code). Staff: portal box on the contact page, share toggle on document lists, "visible to reporter" on ticket comments, portal badge on tickets.
- **Not done as planned:** invitations from the lease page per tenant (the contact page is one click away from the lease); the owner side of the portal follows with item 6.

## Acceptance criteria
- [x] A tenant invited by email or code reaches the portal after registration and sees only their own leases, account, shared documents and tickets.
- [x] No portal endpoint returns data of another contact; staff endpoints reject portal logins (403).
- [x] Documents sent to the tenant are shared automatically; uploaded documents only by flag.
- [x] A damage report with photos becomes a ticket; the tenant sees status changes and visible comments only.
- [x] Portal actions appear in the audit log with the portal account as actor.

## Not included
Chat or messaging beyond ticket comments, online payment or SEPA mandates from the portal, document upload by tenants except ticket photos, tenant self-disclosure forms, push notifications/app, portal for guarantors, interested parties (applicants), marketing pages.

## Open questions
Q1–Q7 – see `phase-6.md`.
