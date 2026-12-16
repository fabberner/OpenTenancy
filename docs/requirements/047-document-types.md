# Feature: New document types, validity date and WBS details

- **Phase:** 8 – Usability and quality, item 6
- **Status:** Done

## Goal
Documents have seven categories (bill, picture, plan, contract, letter, statement, other). A housing entitlement certificate (Wohnberechtigungsschein, WBS), certificates such as the landlord confirmation, energy certificates, insurance policies and protocols end up under "other" and cannot be found or checked. Afterwards these types exist, documents can have a validity date with reminders, and a WBS carries the details needed for the check of subsidized housing (requirement 048).

## Users and roles
- Upload and edit: as today (`MASTER_DATA_WRITE`).
- WBS details: visible and editable only with `PERSONAL_DATA_READ` (ADMIN, MANAGER, CLERK); without it the WBS appears as "Housing entitlement certificate" without details and without download.

## Flow (main scenario)
1. Uploading a document offers the new categories (Q8): **Housing entitlement certificate (WBS)**, **Certificate**, **Energy certificate**, **Insurance policy**, **Protocol**.
2. Every document can get a **Valid until** date (Q9); for energy certificate, insurance policy and WBS the field is shown directly in the upload dialog.
3. A WBS is uploaded on a contact (or on a lease, then stored for the contact who is party of the lease) and asks for (Q10): issuing authority, issue date, valid until, household size, permitted rooms and/or m², type/income limit (free text).
4. Document lists show the validity ("valid until 14/01/2028", red when expired) and can be filtered by category (requirement 043).
5. 60 days before the end of validity of an energy certificate or insurance policy a task "Renew energy certificate – Lindenhof" is created for the property's responsible user.

## Edge cases and error cases
- Valid until before issue date: validation error.
- WBS uploaded on a property or unit: not allowed (a WBS belongs to a person).
- Existing documents: handover protocol PDFs (category contract, created by the handover) and meeting minutes / resolution registers are moved to "protocol" once by a changeset; uploads by users are not touched.
- Portal: documents shared with the portal show the new category names; WBS details are never shown in the portal (the document itself only if shared).

## Data
**Document:** categories `HOUSING_ENTITLEMENT`, `CERTIFICATE`, `ENERGY_CERTIFICATE`, `INSURANCE`, `PROTOCOL`; new `validUntil` (date).
**HousingEntitlement** (1:1 to a document of category `HOUSING_ENTITLEMENT`): `contactId`, `issuingAuthority` (200), `issuedOn`, `validUntil`, `householdSize` (1–20), `maxRooms` (decimal 0.5 steps, optional), `maxAreaSqm` (decimal, optional), `type` (100, optional).

## Implementation plan
- **Database:** changeset extending `document_category_check`, adding `document.valid_until`; table `housing_entitlement` (tenant-scoped with RLS, audit fields and audit trigger; FK to `document` with `ON DELETE CASCADE`, to `contact`); sensitive columns masked in the audit log (`audit_column_rule`: household size, permitted size and type MASK); data changeset moving handover protocol and meeting minutes documents to `PROTOCOL`.
- **Backend (`documents`):** enum values, `validUntil` in upload/update requests; `HousingEntitlementService` and endpoints `GET/PUT /documents/{id}/housing-entitlement` (`PERSONAL_DATA_READ`); query `HousingEntitlementQuery.validFor(contactIds, date)` for requirement 048; task kinds `DOCUMENT_EXPIRY` in the task generator (energy certificate, insurance; 60 days before).
- **Frontend:** upload/edit dialog with validity and WBS fields, category labels, validity column, i18n.
- **Tests:** constraint and migration of existing documents, WBS CRUD with permission (clerk yes, accountant no), masking in the audit log, task generation 60 days before (and not for WBS), portal shows no WBS details; Vitest for the dialog; E2E: upload a WBS on a contact with details, see it in the list with validity.

## Implementation notes
- Changeset `0064`: categories, `document.valid_until`, table `housing_entitlement` (RLS, audit trigger, masked household size, rooms, area and type, parent contact for the history), task kind `DOCUMENT_EXPIRY`, handover protocols and meeting minutes moved to `PROTOCOL` (new ones are stored as protocols).
- WBS details: `GET/PUT /documents/{id}/housing-entitlement` with `PERSONAL_DATA_READ`; only for documents of category WBS on contacts (uploading a WBS on a property, unit, lease or ticket is rejected); the validity of the details is written to the document.
- `DocumentValidity` (public, read-only) gives the task generator the renewals and requirement 048 the WBS of contacts.
- Renewal task: due 60 days before the end of validity, visible 30 days earlier like other generated tasks.
- Deviation: a WBS uploaded on a lease is not moved to the contact – the category is offered only for contact documents.

## Acceptance criteria
- [x] The five new categories can be chosen; existing protocol PDFs are listed as "protocol".
- [x] Documents can have a validity date; expired ones are marked; energy certificates and insurance policies create a renewal task 60 days before.
- [x] A WBS carries authority, dates, household size, permitted size and type; only users with access to sensitive personal data see them.

## User documentation
Documents chapter: categories table, "Validity and reminders" `{#validity}`, "Housing entitlement certificate (WBS)" `{#wbs}`; tasks chapter: new generated task; legal background (WBS: § 5 WoBindG / state laws; energy certificate: § 80 GEG, 10 years) with "not legal advice"; "What's new" entry.

## Not included
Reading data from the scanned WBS (OCR); checks of the WBS (requirement 048); ID card copies as a type (deliberately not offered – GDPR, data minimisation).

## Open questions
Q8–Q10 – see `phase-8.md`.
