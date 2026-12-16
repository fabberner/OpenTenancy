# Feature: House rules per property

- **Phase:** 13 – Statements, users and developer documentation, item 6
- **Status:** Approved (2026-11-28); done

## Goal
- **Creating:** managers create the house rules of a property in the application from a sample with the property's own details (quiet hours, cleaning, waste, keys, contacts).
- **Storing:** they keep them as a versioned document.
- **Using:** they attach them to lease contracts and make them visible to the tenants in the portal (decision 248).

## Users and roles
- **Creating and changing:** users with `LETTER_WRITE` and `MASTER_DATA_WRITE`.
- **Template:** administrators change it (`TEMPLATE_DESIGN`, requirement 056).
- **Tenants** of the property see the current version in the tenant portal.

## Flow (main scenario)
1. **Property page › tab "Documents" › section "House rules"**, with **Create house rules** or **New version**.
2. **Form with the property's details** (prefilled from the last version or from defaults):
   - **Quiet hours:** night (default 22:00–06:00), midday (default none; optional 13:00–15:00), Sundays and holidays;
   - **Cleaning:** stairs and common areas (cleaning service or rota), winter service (service or rota);
   - **Waste:** containers, location, separation, bulky waste;
   - **Laundry and drying:** laundry room and drying room with times, drying on balconies;
   - **Heating and ventilation:** hints against mould;
   - **Balconies and grilling:** electric grills only, or no restriction, or not allowed;
   - **Pets:** reference to the lease;
   - **Children and play areas:** times;
   - **Bicycles, prams and parking:** locations;
   - **Keys and doors:** front door closed at night or not;
   - **Contacts:** management (from the organization), the property's responsible user, caretaker (contact), emergency numbers (heating, water, locksmith, contacts of type service provider);
   - **Own additions:** free text.
3. **Preview** of the PDF (template `HOUSE_RULES`, de/en), then **Save**.
4. **Storage:**
   - the PDF is stored as a document of the property in the category "House rules" (requirement 065), with the form data;
   - the previous version stays as "earlier version";
   - the date "valid from" is set.
5. **Lease contract wizard** (requirement 065): the current version is preselected as an attachment, as today with uploaded house rules.
6. **Tenant portal:** "Documents" shows the current house rules of the property to all tenants with an active lease there. Earlier versions are not shown.
7. Uploading house rules as a PDF stays possible. An uploaded document of the category also counts as the current version.

## Rules
- **Sample text:**
  - written from common practice and case law: no general bans on visits or pets, quiet hours as recommendation and the usual local rules, and no shifting of duties that are not in the lease, such as winter service only if the lease says so;
  - marked "Sample – not legal advice. House rules bind tenants only as part of the lease or within the landlord's right to set rules of order";
  - shipped in de and en.
- **New version:** existing leases are not changed. Lease contracts made later attach the new version.
- **Language:** the PDF in the organization language. In the portal, the tenant's correspondence language if both exist (generated in both languages, like letters, requirement 057).
- **Jurisdiction:** the German sample for Germany. For Austria and Switzerland the same structure with the note of requirement 065 ("no legally checked text").

## Edge cases and error cases
- **Property without responsible user or caretaker:** the contact line is left out.
- **Portal tenants of several properties:** see the house rules of each.
- **Deleting a version:** only the newest can be deleted, and then the previous one becomes current again.

## Data
- `house_rules` (property_id, valid_from, form_data jsonb, document_id, language): one row per version.
- Document template type `HOUSE_RULES`.
- Portal document sharing for the category "House rules" (the portal documents query).

## Implementation plan
- **Backend:** `property.HouseRulesService` (form data → template data, versions, current version), controller, template `house-rules-de.html` / `-en.html` with variable descriptions, portal documents extension, lease contract attachment uses the current version.
- **Liquibase:** changeset `NNNN-house-rules.xml`; demo house rules for Lindenhof.
- **Frontend:** section and form dialog (steps by topic), preview, versions list, portal documents; Transloco de/en.
- **Tests:**
  - template data from the form;
  - versions (current, delete newest);
  - the portal shows only the current version of the own property (portal scope);
  - the contract attaches the current version;
  - Vitest;
  - E2E: a manager creates house rules for Lindenhof, and `tenant.a` sees them in the portal.

## Acceptance criteria
- [ ] Given the form for Lindenhof, when saved, then a PDF "Hausordnung" is stored in the category "House rules" with valid from today.
- [ ] Given a new version, then the old one is listed as earlier version and the portal shows only the new one.
- [ ] Given the lease contract wizard for a lease in Lindenhof, then the current house rules are preselected as an attachment.
- [ ] Given a tenant of another property, then they do not see these house rules.
- [ ] The PDF says "Sample – not legal advice" in the template and the help says so too.

## User documentation
- **Help:**
  - new section `properties.md#house-rules` (de/en, screenshots of the form and the PDF);
  - `portal-tenant.md#documents`;
  - `leases.md#contract` (attachment);
  - `templates.md` (new template).
- "What's new".

## Not included
- Tenants confirming that they read the house rules; notices to tenants about a new version (may come later as a portal notification).

## Implementation notes
- **Backend:** `property.HouseRulesService` (form → sections → PDF with the template `HOUSE_RULES`, versions, sharing), `HouseRulesController` under `/api/v1/properties/{id}/house-rules` (GET versions and form, POST `/preview` as PDF, POST a new version, DELETE the newest; writing needs `MASTER_DATA_WRITE` and `LETTER_WRITE`), `HouseRulesRepository`, `HouseRulesForm` (times, duties, grilling, places, contacts, additions). Changeset `0099`: table `house_rules` (one row per version with form data, document and language). `DocumentArchive` can now share, withdraw and delete generated documents.
- **Versions and portal:** a new version is stored as a property document of the category HOUSE_RULES shared with the tenants (`PortalAudience.TENANTS`); the documents of earlier versions are withdrawn from the portal (they stay documents of the property). Deleting the newest version deletes its document and shares the previous one again. A new version cannot start before the current one.
- **Lease contract:** the wizard preselects the newest document of the category HOUSE_RULES (generated or uploaded) as attachment.
- **Texts:** the sample sentences are messages (`houseRules.*`, de/en): no general bans, quiet hours as a recommendation with the local rules, cleaning or winter service by the tenants only "as far as the lease provides it", the front door kept closed but not locked (escape route). Outside Germany the document adds "no legally checked text for …".
- **Tests:** `HouseRulesDataTest` (sentences from the form, framework note), `HouseRulesIntegrationTest` (preview text, version as shared document, portal shows only the current version, another organization sees nothing, accountant 403, delete newest only, contract attachment, date before the current version), Vitest `house-rules.spec.ts` and `lease-contracts.spec.ts` (preselection), E2E `house-rules.spec.ts` (manager creates, `tenant.a` sees it in the portal; deleted again).
- **Help pictures:** the form by `help-screenshots/house-rules.spec.ts`; the PDF page by `HouseRulesIntegrationTest` with `-DhouseRulesImages=../frontend/public/help-content/images`.
- **Deviations:**
  - The PDF is generated in the organization's language only, not in both languages; tenants with another correspondence language see the same PDF.
  - No demo house rules in the dev seed: a PDF cannot be generated by a changeset. The E2E test and the help pictures create them through the application.
  - The contacts of the form are free text (caretaker, emergency services); the management and the responsible user of the property are added automatically.
