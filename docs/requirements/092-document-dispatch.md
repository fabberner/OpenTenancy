# Feature: Document dispatch to the portals

- **Phase:** 16 – Communication and data, item 1
- **Status:** Done (2026-11-30)

## Goal
- **Today:** the management shares a document with the portal by a flag at the property, unit, lease or contact (requirement 027/032). The tenant or owner sees it among many others, without a note. The management does not know whether it was read.
- **Afterwards:** the management sends one or several documents to chosen tenants or owners as a **dispatch**:
  - with a short note, tags and a time stamp;
  - the recipients get an email notice, and the management sees per recipient whether and when the dispatch was opened;
  - a dispatch can be withdrawn;
  - one list shows all dispatches (decision 267).

## Users and roles
- **Send and withdraw:** `LETTER_WRITE` (ADMIN, MANAGER, CLERK); a new permission is not needed, because a dispatch is correspondence.
- **List of dispatches:** all staff users. Recipient names and read times need `PERSONAL_DATA_READ`, as in the letter list; otherwise only the number of recipients and of readers is shown.
- **Recipients:** tenants and owners with a portal account. Each sees only the dispatches addressed to their own contact.

## Flow (main scenario)
1. **Start:**
   - "Send to portal" on a document, a selection of documents (document list, property, unit, lease, contact), or the button "New dispatch" on the page "Dispatches";
   - with no document chosen yet, the dialog offers an upload.
2. **Recipients** (one dialog, several kinds can be combined):
   - single contacts (search; only tenants and owners are offered);
   - "all tenants of a property" (optionally only some units);
   - "all owners of a property" (rental property: the current owners; WEG: the owners of all units);
   - the tenants of a lease.

   The dialog lists the resulting contacts. Contacts without a portal account are marked "no portal access" (Q-D2).
3. **Note and tags:**
   - subject (required, 200 characters);
   - short note (optional, 2,000 characters, plain text);
   - tags from the selection list `DISPATCH_TAG` (multiple, Q-D3).
4. **Send:**
   - one dispatch is stored with its documents and one recipient row per contact;
   - each recipient with an account gets the email notice "New document in your portal", without the document, the subject or the note (decision 95);
   - the notice follows the existing notification switch "Documents" of the account.
5. **Portal:**
   - the tenant or owner sees the dispatch under "Documents" › "From your management", newest first: subject, note, tags, date and the documents;
   - an unread dispatch is marked as new, and the portal navigation shows the number of unread dispatches;
   - opening the dispatch, or downloading one of its documents, stores the read time of this recipient.
6. **Management:**
   - the page "Dispatches" (navigation "Communication", next to "Letters") lists all dispatches: date, subject, tags, sent by, recipients, read (e.g. "3 of 5"), status;
   - filters: property, tag, status, period, "not read by everyone";
   - the detail shows each recipient with the read time, or "not read".
7. **Withdraw:**
   - "Withdraw" asks for confirmation;
   - the dispatch disappears from the portal at once;
   - it stays in the list as "withdrawn" with the time and the user;
   - read times stay as they were. No email about the withdrawal.

## Rules
- **Documents of a dispatch:**
  - existing documents keep their place (property, unit, lease, contact) and their own portal flag;
  - uploaded documents are stored at the contact for a single recipient, otherwise at the property;
  - in both cases they are **not** visible in the portal through the flag, only through the dispatch.
  - So a document sent to one tenant is never seen by the other tenants of the house.
- **Recipients are fixed at sending:**
  - "all tenants of a property" means the tenants of the leases that are active on the day of sending;
  - a tenant who moves in later does not see the dispatch;
  - a tenant who moves out keeps access as long as their portal account exists (former tenants keep read access to their documents, requirement 027).
- **Read confirmation:**
  - the first opening per recipient is stored with the time (UTC);
  - it shows that the document was **opened in the portal**. It is not proof of legal receipt (Zugang, § 130 BGB); the help says so.
  - Staff users who look at the portal by "view as" (if any) do not set it.
- **Time stamp:** the sending time is shown to the recipients and in the list, in Europe/Berlin.
- **No reply:** the portal shows "Questions? Send a request" with a link to portal requests (requirement 059), no reply in the dispatch.
- **Audit:** sending and withdrawing are entries of the audit log, with the number of recipients and no names.
- **Timeline:** each dispatch appears in the communication timeline of its recipients, their leases and the property (requirement 093).

## Edge cases and error cases
- **No recipient with portal access:** sending is still possible (the dispatch waits until an account exists); the dialog warns before sending.
- **Contact without email address:** no notice; the read status shows "no email".
- **Document deleted later:** the dispatch shows "document deleted"; deleting a document of a dispatch that is not withdrawn asks for confirmation.
- **Contact deleted:** its recipient row is deleted with it (decision 268, deletion concept); the dispatch keeps its other recipients.
- **Withdrawn twice, or by two users at the same time:** the `version` check stops the second (409).
- **50 documents and 500 recipients per dispatch** at most (one large WEG fits).

## Data
- **`document_dispatch`:** `id`, `tenant_id`, `property_id` (optional, for the filter), `subject` (200), `note` (2,000), `tags` (`text[]`, values of `DISPATCH_TAG`), `sent_at`, `sent_by`, `withdrawn_at`, `withdrawn_by`, audit fields.
- **`document_dispatch_document`:** `dispatch_id`, `document_id` (`ON DELETE CASCADE` on the dispatch side; on the document side `ON DELETE CASCADE` as well, the dispatch then shows "document deleted" because it keeps the number of documents sent).
- **`document_dispatch_recipient`:** `dispatch_id`, `contact_id` (`ON DELETE CASCADE`), `lease_id` (optional, how they were chosen), `notified_at`, `read_at`.
- **Selection list `DISPATCH_TAG`:** defaults (German, editable): Information, Abrechnung, Vertrag, Hausordnung, Einladung, Wartung, Sonstiges.
- **Document:** new flag `dispatch_only` (boolean), so uploads of a dispatch are never shared by the portal flag.

## Implementation plan
- **Database:**
  - changeset `0103-document-dispatch.xml` with the three tables (RLS, audit fields, constraints as by convention), `document.dispatch_only`;
  - the selection list in `SelectionList`.
- **Backend (`documents`, new classes `DocumentDispatchService`, `DocumentDispatchController`, `DocumentDispatchRepository`):**
  - `POST /api/v1/dispatches` (documents, recipients, subject, note, tags), `GET /api/v1/dispatches` (`PageQuery`, filters), `GET /api/v1/dispatches/{id}`, `POST /api/v1/dispatches/{id}/withdraw`;
  - `POST /api/v1/dispatches/recipients` resolves a recipient choice into contacts with the flag "portal access" (preview of the dialog);
  - recipient resolution through the existing queries of `tenancy` (`PortalLeaseQuery`) and `property` (`PortalOwnershipQuery`);
  - event `DocumentDispatched` → `PortalNotifications` sends the notices (outbox, ADR-014);
  - portal: `GET /api/v1/portal/dispatches`, `POST /api/v1/portal/dispatches/{id}/read`; the existing portal download of a document also accepts documents of a dispatch addressed to the login and stores the read time;
  - `PortalScopeCoverageTest` gets the new portal endpoints (isolation tests).
- **Frontend:**
  - dialog `DispatchDialog` (stepper: documents, recipients, note and tags, summary);
  - page `communication/dispatches` with `PagedList`, chip filters, detail with recipients;
  - actions "Send to portal" in the document lists;
  - portal: section "From your management" in `portal/documents`, unread count in the navigation;
  - Transloco keys de/en.
- **Tests:**
  - backend integration: recipients of all four kinds (tenants of a property on the sending day, owners of a WEG), isolation (a tenant sees only their own dispatch, not the one to the neighbour of the same house), `dispatch_only` documents not visible by flag, read time only once, withdrawal, permissions, notice email in the outbox without subject;
  - Vitest for the dialog and the list;
  - E2E: `manager.a` sends a document with a note to Jonas Schulz; `tenant.a` sees it as new, opens it; the manager sees the read time; withdrawal hides it.
- **Demo data:** two dispatches in organization A (one read, one unread).

## Acceptance criteria
- [ ] Given a document, when the manager sends it to all tenants of Lindenhof, then each current tenant with a portal account sees it with subject, note, tags and date, and gets an email notice without content.
- [ ] Given a dispatch to one tenant, then no other tenant of the same property sees it.
- [ ] When the tenant opens the dispatch, then the management sees the read time for this tenant; opening it again does not change it.
- [ ] When the dispatch is withdrawn, then it disappears from the portal and stays in the list as "withdrawn".
- [ ] The list filters by property, tag, status and "not read by everyone".
- [ ] Users without `PERSONAL_DATA_READ` see the numbers but not the names of recipients.

## User documentation
- New help chapter section "Documents" › "Sending documents to the portal" `{#dispatch}` with screenshots (dialog, list, detail); "Letters and email": link to dispatches.
- "Portal tenant", "Portal owner": section "Documents from your management" (mobile screenshot).
- Legal background: opening in the portal is not proof of receipt.
- "What's new" entry; website feature list (de/en) and screenshots.

## Not included
Replies in the portal (portal requests exist); dispatch by post or as email attachment; signatures or confirmations by the recipient ("I agree"); scheduled sending; dispatches to service providers.

## Open questions
Q-D1 to Q-D4, see `phase-16.md` (answered as recommended, decisions 273–276).

## Implementation notes (2026-11-30)
- **Module:** the dispatch lives in the `portal` package (`DispatchService`, `DispatchRepository`, `DispatchController`, `PortalDispatchController`), next to the portal accounts and `PortalNotifications`, which it needs. Changeset `0103-document-dispatch.xml`; the note is masked in the audit log.
- **Permission (deviation):** sending and withdrawing need `PORTAL_INVITE` instead of `LETTER_WRITE`. Both cover ADMIN, MANAGER and CLERK. `LETTER_WRITE` also includes ACCOUNTANT, who may not see recipient names, and `PORTAL_INVITE` already governs sharing with the portal.
- **No `dispatch_only` flag (deviation, same effect):** files uploaded in the dispatch dialog are stored with the portal audience "nobody" at the lease, the property or the single recipient, so the portal flag never shows them. The portal reaches them only through `GET /portal/dispatches/{id}/documents/{documentId}/content`, which checks that the dispatch is addressed to the login and not withdrawn.
- **Dialog:** one scrolling form (recipients, documents, message) instead of a stepper. The recipients are resolved while choosing (`POST /dispatches/recipients`); the contact search offers tenants, former tenants and owners.
- **Starting points:** "New dispatch" on the page **Dispatches**, and "Send to portal" in the document lists of property, unit, lease and contact after ticking documents. The lease list proposes "the tenants of this lease", the property list the property, the contact list the contact.
- **Navigation:** "Dispatches" follows "Letters" in the main navigation (the navigation has no groups).
- **Notice:** the existing document notice of `PortalNotifications` (switch "documents" in the portal profile); `notified_at` is stored for the recipients that got it.
- **Deleting a document of a dispatch:** the normal delete confirmation; the dispatch then shows "n document(s) deleted since" (`document_count` keeps the number sent).
- **Demo data (deviation):** none, because the demo has no stored files. The E2E test and the help screenshots create their own dispatch and withdraw it.
