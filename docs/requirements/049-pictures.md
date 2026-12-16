# Feature: Pictures of properties and units

- **Phase:** 8 – Usability and quality, item 8
- **Status:** Approved; done

## Goal
Pictures can be uploaded today only as documents of category "picture" without further distinction and without preview. Afterwards properties and units have a picture gallery: pictures with a type (exterior, floor plan, condition, damage …), thumbnails, filter by type, a cover picture shown in lists and headers; photos from handovers and damage reports appear in the gallery of their unit.

## Users and roles
- View: all staff users.
- Upload, change type, set cover, delete: `MASTER_DATA_WRITE`.
- Portal: pictures shared with the portal are visible to tenants/owners as today's documents (no gallery in the portal in this item).

## Flow (main scenario)
1. Tab "Documents and pictures" of a property (requirement 044) / section "Pictures" of a unit: a grid of thumbnails with type chip; filter chips by type (Q16).
2. **Add pictures:** several files at once by upload or – on phones and tablets – directly with the camera (`capture="environment"`); type for all (default "other"), changeable per picture; optional caption.
3. Clicking a thumbnail opens a viewer (full size, previous/next, caption, type, date, uploaded by, download).
4. **Set as cover picture** (one per property and unit) → shown in the property list, the unit list and the page header.
5. The unit gallery also lists the photos of its handover protocols (type "condition", with link to the protocol) and of its tickets (type "damage", with link to the ticket); these are read-only here.

## Rules (Q16)
- Picture types: `EXTERIOR`, `INTERIOR`, `FLOOR_PLAN`, `CONDITION`, `DAMAGE`, `FITTINGS`, `METER`, `OTHER` (translated); organizations add own types in Settings › Selection lists (`PICTURE_TYPE`, shown as entered).
- Formats JPEG, PNG, WebP, HEIC/HEIF (converted to JPEG on upload); max. 20 MB per file; 50 files per upload.
- Thumbnails (longest side 480 px, JPEG) are created on upload and stored next to the original; EXIF orientation applied; GPS and other EXIF metadata removed from the stored original (location data of photos is personal data).
- Plans as PDF stay documents of category "plan" (not pictures).

## Edge cases and error cases
- Unsupported or broken image: rejected with message, other files of the upload continue.
- Deleting the cover picture: no cover.
- Existing documents of category "picture": shown in the gallery with type "other".

## Data
**Document:** `pictureType` (varchar(50), only for category `PICTURE`), `caption` (200), `thumbnailKey` (storage key).
**Property, Unit:** `coverDocumentId` (FK document, `ON DELETE SET NULL`).

## Implementation plan
- **Database:** changeset adding the columns; selection list `PICTURE_TYPE`.
- **Backend (`documents`):** `ImageProcessor` (ImageIO + TwelveMonkeys ImageIO plugins for WebP/HEIC reading if license fits, otherwise HEIC conversion in the browser – decided during implementation, both BSD/MIT-licensed options are checked by item 9): thumbnail, orientation, metadata removal; `GET /documents/{id}/thumbnail`; gallery endpoints `GET /properties/{id}/pictures`, `GET /units/{id}/pictures?type=` (own pictures + handover and ticket photos of the unit); cover endpoints; jobs: thumbnails for existing pictures created once in the background.
- **Frontend:** `pm-picture-gallery` (grid, filter chips, upload with camera, viewer dialog with keyboard navigation), cover in list rows and headers (lazy `<img loading="lazy">` with thumbnail URL); i18n.
- **Tests:** image processing (orientation, thumbnail size, EXIF/GPS removed, HEIC converted, broken file rejected), gallery contents incl. handover/ticket photos, cover with `ON DELETE SET NULL`, permissions; Vitest; E2E: upload two pictures with types, filter, set cover, cover visible in the property list.

## Implementation notes
- Changeset `0067`: `document.picture_type` and `caption` (only for pictures; existing pictures get "OTHER"), `property.cover_document_id` and `unit.cover_document_id` (`ON DELETE SET NULL (cover_document_id)`), selection list `PICTURE_TYPE` (defaults: the eight built-in types).
- `PictureProcessor` (ImageIO, TwelveMonkeys WebP reader, metadata-extractor for the EXIF orientation): every upload of category PICTURE is re-encoded as upright JPEG without metadata, with a thumbnail (480 px) at storage key + `.thumb`; it replaces the former `ImageSanitizer` of portal photos (those are processed by the same upload now; WebP instead of GIF in the portal).
- Deviation (decided during implementation, as the plan allowed): HEIC cannot be decoded on the server with a BSD/MIT library, so pictures accept JPEG, PNG and WebP; the picture inputs accept only these types, so iOS converts HEIC photos to JPEG when they are chosen or taken. HEIC files stay possible as documents of other categories.
- Deviation: thumbnails of pictures stored before this item are created on their first request instead of by a background job (no job state, same result).
- Endpoints: `GET /properties/{id}/pictures?unitId=&type=` (own pictures, handover photos – picture documents of a lease named in a protocol item, type CONDITION – and ticket photos, type DAMAGE), `GET /documents/{id}/thumbnail` (private cache for one day), `PUT /properties/{id}/cover-picture` (`MASTER_DATA_WRITE`; own pictures of the property only).
- Frontend: gallery at the top of the tab "Documents" of a property with unit filter (the unit "section" of the plan is this filter: units have no page of their own), type chips, upload dialog for up to 50 files, camera button, viewer with arrow keys, cover in header, property list and unit list. The staff navigation lies over the page on narrow screens (needed for taking photos on phones and for item 11).

### Addition (2026-11-27): filter and grouping by type
- The gallery of a property moves from the tab "Documents" to a tab "Pictures" of its own (before "Documents"), as on the unit page (requirement 058).
- The type chips show as soon as there are pictures: "All types" plus one chip per type present, each with its number of pictures; a click on the chosen chip shows all types again.
- The types are ordered like the selection list `PICTURE_TYPE`; types no longer in the list (older pictures) follow by name.
- View switch "Grid" / "By type": "By type" shows one section per type with heading and number, in the same order; with a type chosen only its section. The browser remembers the view (`localStorage`, a convenience; the grid without storage).
- The viewer's previous/next follows the order shown. Frontend only (`groupByType` in `picture-types.ts`); single choice of one type kept.

## Acceptance criteria
- [x] Properties and units show a gallery with thumbnails, filter by type and a viewer.
- [x] Pictures can be taken with the camera on phones/tablets or uploaded; type and caption can be set.
- [x] A cover picture appears in lists and page headers.
- [x] Handover and ticket photos appear in the gallery of their unit.
- [x] Stored pictures contain no GPS metadata.

## User documentation
Properties and units chapters: section "Pictures" `{#pictures}` with screenshots (including mobile screenshot of taking a photo); documents chapter: relation to pictures; organization settings: selection list "Picture types"; "What's new" entry.

## Not included
Gallery in the portals; image editing (crop, annotate); videos; 360° pictures.

## Open questions
Q16 – see `phase-8.md`.
