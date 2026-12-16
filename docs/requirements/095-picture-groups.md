# Feature: Picture groups

- **Phase:** 16 – Communication and data, item 4
- **Status:** Done (2026-11-30)

## Goal
- **Today:** pictures of a property or unit have a type and can be filtered and grouped by it (requirement 049). Pictures that belong to one event, e.g. a renovation of the bathroom, cannot be kept together, dated or compared before and after.
- **Afterwards (decision 270):**
  - pictures are put into **groups** with title, date or period and description;
  - optionally marked before, during or after;
  - linked to a ticket and to bills;
  - optionally shown to the owners in the portal.

## Users and roles
- **View:** all staff users.
- **Create, change and delete groups, assign pictures:** `MASTER_DATA_WRITE` (as pictures).
- **Owners:** see groups shown to the portal for their property or unit (owner portal, requirement 032).
- **Tenants:** do not see groups (Q-P1).

## Flow (main scenario)
1. **Tab "Pictures"** of a property and of a unit:
   - a third view "By group" next to "Grid" and "By type";
   - one section per group, newest first: title, date or period, description, number of pictures, links (ticket, bills), badge "Owner portal";
   - pictures without a group follow under "Without group".
2. **New group:**
   - "New group" opens a dialog: title (required, 120 characters), date or period (from, optional to), description (2,000), ticket (search among the tickets of the property), bills (search among the bills of the property), "Show to owners";
   - the group belongs to the property or to one unit.
3. **Assign pictures:**
   - select pictures in the grid (selection mode) › "Add to group"; or upload directly into a group (upload dialog has the group field);
   - a picture belongs to at most one group; moving it to another group removes it from the old one.
4. **Phase:** in a group, each picture can be marked "before", "during", "after" (or nothing). The section sorts by phase, then by date taken or upload.
5. **Comparison:** a group with "before" and "after" pictures offers "Compare": two pictures side by side (phone: one above the other), choosable from each phase.
6. **Ticket and bills:**
   - the ticket page lists the groups linked to it; the bill detail likewise;
   - a link to a ticket or bill of another property is refused.
7. **Owner portal:**
   - "Show to owners" shows the group with its pictures on the property or unit page of the owner portal, as a gallery with title, date and description;
   - links to tickets and bills are not shown in the portal.

## Rules
- **Group place:** a group of a property can contain pictures of the property and of its units; a group of a unit only pictures of that unit.
- **Photos of handovers and damage reports** (shown read-only in the gallery) cannot be assigned; they keep their place at the protocol or ticket. The ticket link of a group shows the ticket's photos in the group section as "From the ticket" (read-only).
- **Owner portal:**
  - which owners: for a property group the current owners of the property (rental) or all unit owners of the WEG; for a unit group the current owners of the unit;
  - pictures of the group are visible to them through the group even if the single picture is not shared;
  - only the group, not further pictures, and no EXIF data (pictures are stored without it, requirement 049).
- **Deleting a group:** the pictures stay, without group and phase.
- **Deleting a picture:** it leaves its group; an empty group stays until deleted.
- **Archive:** groups of an archived property are read-only like the property.

## Edge cases and error cases
- **Period with "to" before "from":** refused at the field.
- **Bill or ticket deleted later:** the link disappears (`ON DELETE SET NULL` / cascade on the link table).
- **Unit pictures moved to a property group, then the unit deleted:** the pictures go with the unit (as today); the group remains.
- **Concurrent changes:** `version` check, 409.

## Data
- **`picture_group`:** `id`, `tenant_id`, `property_id` (required), `unit_id` (optional), `title` (120), `date_from` (required), `date_to` (optional, check `date_to >= date_from`), `description` (2,000), `ticket_id` (optional, `ON DELETE SET NULL (ticket_id)`), `portal_visible` (boolean, default false), audit fields.
- **`picture_group_bill`:** `group_id`, `bill_id` (both `ON DELETE CASCADE`).
- **Document (picture):** `picture_group_id` (optional, `ON DELETE SET NULL (picture_group_id)`), `picture_phase` (`BEFORE`, `DURING`, `AFTER`, null; cleared with the group by trigger or in the service).

## Implementation plan
- **Database:** changeset `0106-picture-groups.xml` (tables, columns, RLS, constraints).
- **Backend (`documents`, classes `PictureGroupService`, `PictureGroupController`, `PictureGroupRepository`):**
  - `GET/POST /api/v1/properties/{id}/picture-groups`, `PUT/DELETE /api/v1/picture-groups/{id}`, `PUT /api/v1/picture-groups/{id}/pictures` (assign, with phase), `PUT /api/v1/pictures/{id}/group`;
  - the gallery endpoint returns `groupId` and `phase` per picture;
  - ticket and bill: `GET /api/v1/tickets/{id}/picture-groups`, `GET /api/v1/bills/{id}/picture-groups` through a query API of `documents`;
  - owner portal: `GET /api/v1/portal/properties/{id}/picture-groups`, `…/units/{id}/picture-groups`, thumbnails and pictures through the existing portal download with the group as permission; `PortalScopeCoverageTest` extended.
- **Frontend:**
  - gallery: view "By group", selection mode, "Add to group", phase menu, group dialog, comparison dialog;
  - ticket page and bill detail: section "Picture groups";
  - owner portal: groups on the property and unit pages (mobile layout);
  - Transloco keys de/en.
- **Tests:**
  - integration: picture of another property or unit refused, one group per picture, deletion of a group keeps the pictures, ticket/bill of another property refused, owner sees only portal-visible groups of their property and unit (and nothing of another owner's unit), tenant gets nothing;
  - Vitest for the grouping and the comparison;
  - E2E: create a group "Badsanierung WE 01" with a before and an after picture, link a bill, show to owners; `owner.a` sees it on the portal.
- **Demo data:** one group with before/after pictures at Ahornweg 5, shown to owners.

## Acceptance criteria
- [ ] Given pictures of a property, when a manager creates a group with a period and adds three pictures, then the view "By group" shows them under the group title and date.
- [ ] A picture moved to a second group is no longer in the first.
- [ ] A group with before and after pictures can be compared side by side.
- [ ] A group linked to a ticket appears on the ticket page; one linked to a bill appears on the bill.
- [ ] When "Show to owners" is on, the owners of the property or unit see the group in the portal; tenants never do.

## User documentation
- "Properties" and "Units" help, section "Pictures": groups `{#picture-groups}`, comparison; screenshots.
- "Tickets" and "Bills": linked groups. "Portal owner": picture groups (mobile screenshot).
- "What's new" entry; website feature list and screenshots.

## Not included
Groups in the tenant portal; a picture in several groups; albums across properties; image editing; time-lapse or slideshow.

## Open questions
Q-P1, see `phase-16.md` (answered as recommended, decision 281).

## Implementation notes (2026-11-30)
- **Backend:** changeset `0107-picture-groups.xml` with `picture_group`, `picture_group_bill` and the columns `document.picture_group_id` and `picture_phase`. In `documents`: `PictureGroupService`, `PictureGroupRepository`, `PictureGroupController`, `PortalPictureGroups`; in `portal`: `PortalPictureGroupController`. The gallery returns `groupId` and `phase` per picture.
- **Owner portal:** only current ownerships count. Pictures of a group are reached only through the group (`/portal/picture-groups/{id}/pictures/{documentId}/thumbnail|content`); they need no portal flag of their own. The groups appear on the page **My properties**.
- **Choosing pictures (deviation):** each group has "Add pictures", a dialog with the candidates as checkboxes and one phase for all chosen, instead of a selection mode in the grid. The menu ⋮ of a picture in the group sets its phase or takes it out of the group.
- **Upload into a group (deviation):** not built. Pictures are uploaded as before and then added; this saves a second group field in the upload dialog.
- **Comparison:** the thumbnails (480 px) side by side, one picture per side chosen from the before and after pictures; on phones one above the other. The owner portal has no comparison and shows the pictures of the group with their phase.
- **Ticket and bill:** the ticket page and the bill dialog list the linked groups (`pm-linked-picture-groups`) with a link to the pictures of the property or unit.
- **Demo data (deviation):** none, because the demo has no stored files. The E2E test and the help screenshots create pictures and a group of "Ahornweg 5" and delete them again.
