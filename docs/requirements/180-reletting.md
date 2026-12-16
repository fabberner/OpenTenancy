# Feature: Re-letting – listing, applicants and selection

- **Phase:** 34 – On site and re-letting, item 2
- **Status:** Done (2026-12-07), approved 2026-12-06 (decisions 500–506)
- **Replaces in part:** the investigation "listings" (exposé and ad text; portal exports stay an investigation)

## Goal
When a flat becomes vacant or a tenant gives notice, the management writes an ad, answers dozens of enquiries, arranges viewings, collects self-disclosures and finally writes the lease – today in email folders and spreadsheets, with personal data of applicants that are never deleted. Afterwards a listing is prepared from the unit's data, published as exposé, ad text and public listing page, applicants apply through a form, book viewings and give the self-disclosure in stages allowed by data protection; the chosen applicant becomes a draft lease, the others get a rejection, and applicant data is deleted automatically.

## Users and roles (decision 506)
- Listings and applicants: ADMIN, MANAGER, CLERK (`MASTER_DATA_WRITE`); applicant details (income, documents) only with `PERSONAL_DATA_READ`.
- Applicants: no account; they use the secret links of their application.

## Flow (main scenario)
1. **Listing (decision 500):** on a unit that is vacant or whose lease has an end date: "Prepare listing" (also "Operations → Re-letting"): title, available from (default the day after the lease end), base rent, prepayments, deposit (defaults from the last lease or the unit), description, features (checkboxes from the unit + free text), pictures (from the unit's picture groups, order selectable), viewing note. **Energy certificate (§ 87 GEG):** kind (demand/consumption), energy value kWh/(m²·a), main energy source, year of construction, efficiency class (for residential buildings) – taken from the property's energy certificate document when its details are set, otherwise entered; a missing value gives the warning "Ads must contain these details (§ 87 GEG) – not legal advice".
2. **Publication (decision 501):**
   - **Exposé** PDF (template `EXPOSE`, pictures, data, energy details, contact of the management);
   - **Ad text** to copy (plain text, ≤ 4000 characters, with the mandatory energy details);
   - **Public listing page** "Publish online": a link `/listing/{token}` shows the listing without login (pictures, data, energy details, organization contact, privacy notice) with the application form; "Stop" makes the link answer "This flat is no longer available". The help explains that the page is reachable only when the installation is reachable from the internet (e.g. not on a LAN-only NAS).
   - No OpenImmo/ImmoScout export (stays an investigation).
3. **Stage 1 – enquiry (decision 502):** the form asks name, email, phone (optional), preferred viewing time (text), message, and the consent to the privacy notice (required). Honeypot field and rate limit (per IP 5 per hour, per listing 200 per day); no captcha. The applicant gets an email with a personal link `/application/{token}`. Staff can also enter applicants by hand.
4. **Applicants list:** per listing with status NEW, INVITED, VIEWED, DISCLOSED, SHORTLISTED, SELECTED, REJECTED, WITHDRAWN; notes; actions by status.
5. **Viewings (decision 503):** "Offer viewings" creates slots of requirement 177 for the listing (individual or **group viewing** with capacity); invited applicants get an email; on their personal page they pick a slot (group slots until full) or cancel. The viewing appointments appear in the calendar.
6. **Stage 2 – self-disclosure after the viewing:** "Request self-disclosure" (only for applicants with status VIEWED); the personal page shows the form: persons moving in (adults, children), net household income per month (ranges are not used – an amount), kind of employment (employed, self-employed, civil servant, student, retired, other), pets (none / small / dog / cat / other), WBS (only for subsidized units, requirement 048: yes/no, valid until). Nothing else (no questions on religion, origin, health, pregnancy, membership in tenant associations, marital status – DSK guidance).
7. **Stage 3 – proofs for the selected applicant only:** "Request documents" on one applicant (status SHORTLISTED): uploads of proof of income (last three months), credit report (e.g. SCHUFA BonitätsCheck), landlord's certificate (*Mietschuldenfreiheitsbescheinigung*); the files are stored like documents and visible only with `PERSONAL_DATA_READ`.
8. **Selection (decision 504):** "Select" on an applicant: creates contact(s) (name, email, phone; further tenants entered in the dialog) and a **draft lease** for the unit with start = available from, rents and deposit of the listing; the applicant's proofs are moved to the new contact (category PROOF/CREDIT_CHECK). The listing becomes LET; "Send rejections" sends the template `APPLICATION_REJECTED` to all other open applicants (no reasons).
9. **Deletion (decision 505):** applicant data of rejected/withdrawn applicants (all fields, self-disclosure, uploads, personal page) is deleted automatically 6 months after the draft lease of the listing was activated; a listing withdrawn without letting deletes 6 months after withdrawal. Applicants can withdraw on their page at any time; then their data is deleted after 30 days. The job runs nightly and is recorded in the audit log without personal data.

## Edge cases and error cases
- Public endpoints identify the organization only through the token (ADR-054); no other data than the listing is reachable; the application form answers the same for every token kind to avoid enumeration.
- An applicant applying twice with the same email to the same listing: the existing application is updated, an email with the link is sent again.
- Uploads: PDF, JPEG, PNG, ≤ 10 MB each, ≤ 10 files.
- A listing for a unit with a running lease without end date is refused (`UNIT_NOT_AVAILABLE`).
- Activation of the draft lease is the normal lease flow (requirement 006).

## Data
- `listing` (unit, status DRAFT/PUBLISHED/LET/WITHDRAWN, public_token_hash, title, available_from, base_rent, prepayments, deposit, description, features jsonb, picture ids, energy fields, lease_id, let_at, withdrawn_at).
- `applicant` (listing, token_hash, status, names, email, phone, message, consent_at, preferred_time, self-disclosure fields, notes, delete_after, contact_id).
- `applicant_document` (applicant, document_id). Documents of applicants use a new document category `APPLICATION` (not listed in the normal document lists).
- Module `tenancy` (listings, applicants); public controller under `/api/v1/public/…`.

## API
- Staff: `/listings` (CRUD, publish, stop, exposé.pdf, ad-text), `/listings/{id}/applicants` (list, create), `/applicants/{id}` (get, update status, request-disclosure, request-documents, select, reject), `POST /listings/{id}/rejections`.
- Public: `GET /public/listings/{token}`, `GET /public/listings/{token}/pictures/{id}`, `POST /public/listings/{token}/applications`, `GET/PUT /public/applications/{token}` (stage 2), `POST /public/applications/{token}/documents`, `POST /public/applications/{token}/withdraw`, slot booking `POST /public/applications/{token}/viewings/{slotId}`.

## Acceptance criteria
- [x] Public listing page and form work without login; stopped listing answers "no longer available"; honeypot and rate limit (integration tests).
- [x] Stage 2 and 3 only after the staff action; fields as listed, nothing else (integration + Vitest).
- [x] Selection creates contacts and a draft lease with the listing's amounts; rejections sent.
- [x] Deletion job removes rejected applicants' data and files after the period (integration test with a fixed clock).
- [x] § 87 GEG warning when energy details are missing.
- [x] E2E: prepare a listing, apply through the public page, offer a viewing, book it, select the applicant → draft lease.

## User documentation
- **Help:** new chapter "Re-letting" (`reletting.md`, de/en: listing, publication, enquiries, viewings, self-disclosure stages and data protection – DSK guidance, AGG, § 87 GEG, "not legal advice", deletion); "Units" (prepare listing), "Calendar" (viewings); screenshots of listing, public page, applicants.
- **What's new**; website feature text.

## Deviations from the plan
- **Energy details:** documents have no energy certificate fields yet, so the details are entered on the listing; the newest listing of the same building is proposed.
- **Uploads of applicants:** kept in their own table (`applicant_document`) with the file in the document storage, not as documents of category `APPLICATION` – so they never appear in document lists; on selection they become documents of the new contact (PROOF, credit reports CERTIFICATE).
- **Links:** besides the SHA-256 hash, the listing link and the applicant link are stored encrypted with the secret key of the installation (`SecretBox`), so staff can copy them again ("Copy link", "Copy personal link"). The change history excludes the links and all personal columns of applicants (`audit_column_rule`).
- **Viewings:** viewing slots are appointments of the unit (`ViewingAppointments`) with capacity in `listing_viewing`, not slots of requirement 177 (those belong to a lease); applicants book through `PUT /public/applications/{token}/viewing` (also to move or cancel).
- **Stage 2:** "Request self-disclosure" needs status VIEWED, which staff set with "Viewed" after the viewing; stage 3 needs SHORTLISTED.
- **API names:** publication as `POST/DELETE /listings/{id}/publication`, `GET /listings/{id}/link`, `/listings/{id}/invitations`, `/applicants/{id}/selection`, `/applicants/{id}/link`; status and notes as separate PUTs.
- **Rate limits:** additionally 600 reads per address in 10 minutes on the public pages; refused requests answer 429 `TOO_MANY_REQUESTS`.
- **Language:** the public pages use the browser language for their labels; texts of the listing (key data, energy labels) are in the language of the organization.
- **Templates:** `EXPOSE`, `EMAIL_APPLICANT` (confirmation, viewings, self-disclosure, documents) and `EMAIL_APPLICATION_REJECTED`.

## Not included
Portal exports (OpenImmo, ImmoScout24 – investigation stays), credit checks through a provider, digital lease signing, automatic scoring of applicants.
