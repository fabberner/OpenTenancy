# Feature: Profile pictures

- **Phase:** 19 – Design and usability, item 5
- **Status:** Implemented (2026-12-01); done

## Goal
- **Today:** users are shown by name only; the toolbar shows a generic `account_circle` icon.
- **Afterwards:** staff and portal users can upload a picture of themselves (decision 310). It appears in the user menu and wherever their name appears next to their work. Without a picture, a circle with the initials is shown.

## Users and roles
- **Own picture:** every logged-in user (staff and portal) sets, changes or removes it.
- **Others' pictures, staff:** see the pictures of the staff of their organization and of the portal users of the contacts they may see (`PERSONAL_DATA_READ` is not required: a picture the person chose to show is not a sensitive contact detail; Q-P1).
- **Others' pictures, portal users:** see the pictures of the staff who answer them (messages of requests and tickets).
- **ADMIN:** removes another user's picture, for example when it is inappropriate (Q-P2).

## Flow
1. **Upload:** user menu › "Profile picture" opens a dialog.
   - Choose an image (JPEG, PNG or WebP, at most 5 MB).
   - Choose the square crop in the dialog.
   - Save. The backend scales it to 256 × 256 pixels, saves it as JPEG and drops all metadata (EXIF, including location).
2. **Shown in:**
   - the user menu;
   - users administration (list);
   - messages of requests and tickets (portal and staff);
   - notes, tasks and ticket assignees;
   - the audit log (who);
   - the portal access list of a contact.
   The final list is part of the concept page (item 1).
3. **Remove:** the user (or an ADMIN) removes the picture; the initials are shown again.

## Edge cases and error cases
- **Wrong file:**
  - A file that is not an image or is too large is rejected with a message (`ProblemCodes`).
  - Images are decoded and re-encoded by the backend, so nothing but pixels is stored.
- **Deletion concept (GDPR):**
  - The picture is deleted with the user account, when a user is deactivated, and when a portal access is deactivated or deleted (Q-P3); it never appears in the audit log as content.
  - Export of personal data (if requested) includes it.
- **Caching:**
  - Pictures are served with `Cache-Control: private` and an ETag (the version).
  - A changed picture shows after the next load; the user's own picture changes immediately.
- **Tenants:** users and portal accesses belong to one organization each, so their pictures do too (row-level security as usual).
- **Desktop local operation:** works the same (database storage, see Data).

## Data
- **New table `user_picture`:**
  - columns: `id`, `tenant_id`, `user_id` (unique, FK `app_user` ON DELETE CASCADE), `content` (`bytea`, JPEG 256 px, about 20–40 KB), `content_type`, audit fields;
  - RLS as usual.
- **New table `portal_picture`:**
  - columns: `id`, `tenant_id`, `portal_access_id` (unique, FK ON DELETE CASCADE), `content`, `content_type`, audit fields;
  - RLS as usual.
- **Storage in the database instead of the document storage (S3):** small, deleted with the row, no orphaned files, and the same for the desktop app's local storage (Q-P4).
- **API:**
  - own picture: `PUT` and `DELETE /api/v1/me/picture` (multipart);
  - other pictures: `GET /api/v1/users/{id}/picture` and `GET /api/v1/portal-accesses/{id}/picture` (image, 404 without picture);
  - portal: `PUT`, `GET` and `DELETE /api/v1/portal/me/picture`; `GET /api/v1/portal/staff/{id}/picture` for the staff who answered a request.
  - Responses that list users get `hasPicture` and `pictureVersion`.

## Acceptance criteria
- [ ] A user uploads, crops, changes and removes their picture; it shows in the user menu immediately.
- [ ] Other users see it in the places listed; without a picture they see the initials (deterministic background color from the name, contrast ≥ 4.5:1 for the initials).
- [ ] Metadata are removed (test with a JPEG with GPS EXIF).
- [ ] Portal users see only pictures of staff who answered them; staff of another organization see nothing (RLS test).
- [ ] Deleting a user or portal access deletes the picture.
- [ ] ADMIN can remove another user's picture; other roles cannot (403).

## User documentation
- **Help:**
  - "Getting started › Profile picture" (new section);
  - "Users and roles" (ADMIN removes pictures);
  - portal chapter "Your account" (portal users);
  - both languages, screenshots.
- **What's new:** "Profile pictures".
- **Website:** feature list (collaboration area) mentions pictures.

## Not included
- Pictures for contacts without a login (tenants, owners, craftsmen); the contact has the document storage for that.
- Pictures synchronized from Keycloak or Gravatar (no outside requests).

## Open questions
Q-P1 to Q-P4, see `phase-19.md`.

## Implementation plan
- **Backend:**
  - Liquibase changesets for both tables.
  - `organization/UserPictureService` (decode with `ImageIO`, square crop by the given rectangle, scale, JPEG without metadata) and `portal/PortalPictureService`, with controllers.
  - The picture fields in the user and message responses.
  - `toString()` redacted (personal data).
- **Frontend:**
  - `pm-avatar` component (picture or initials, size input);
  - `ProfilePictureDialog` with a simple crop (drag and zoom on a canvas, no new dependency);
  - avatars in the places listed.
- **Tests:**
  - backend integration tests: upload, metadata stripped, size limit, RLS, deletion cascade, 403;
  - frontend unit tests for avatar and dialog;
  - E2E: upload and display for staff and the portal.

## Implementation notes (2026-12-01)
- **Portal (decision 342, answered during the phase):** portal users see no staff pictures – the portal hides staff names already, a picture would undo that. Request messages carry `authorUserId` for staff only.
- **Tables:** `user_picture` per user, `portal_picture` per portal account (the login of a contact, not the access invitation), each with RLS, audit fields and the audit log without the content (`audit_column_rule` EXCLUDE). A trigger deletes the picture when the user or portal account is deactivated (decision 334), so every way of deactivating (staff, the automatic portal job) is covered.
- **Images:** `documents/ProfilePictureImage` (shared `PictureProcessor`): EXIF orientation applied, square cut by the given rectangle (clamped), 256 px JPEG without metadata; JPEG, PNG, GIF, WebP up to 5 MB.
- **API:** `PUT/DELETE /me/picture`, `GET /users/pictures` (who has one, with version), `GET /users/{id}/picture`, `DELETE /users/{id}/picture` (USER_ADMIN); portal `PUT/DELETE/GET /portal/me/picture`, `GET /portal/me/picture/version`; staff `GET /portal-pictures`, `GET /contacts/{id}/portal-picture`. Pictures are private-cached and fetched by version.
- **Frontend:** `Avatars` (index and object URLs per version), `pm-avatar` (picture or initials, colors with ≥ 4.5:1), `ProfilePictureDialog` (drag, slider, arrow keys and +/-). Shown in the toolbar (staff and portal), the users list (with "Remove picture" for administrators), task assignees, request messages (staff author and requester) and the portal status of a contact. Notes and ticket events have only author names today, so they show no picture yet.
- **Tests:** `ProfilePictureIntegrationTest` (square JPEG, accountant sees it, RLS, 403 for non-admins, file type and size, portal, deactivation), `PictureProcessorTest` (orientation, metadata, clamping), `PortalRequestIntegrationTest` (`authorUserId` only for staff); unit tests for initials, colors, avatar, crop math; E2E `profile-picture.spec.ts`.
