# Re-letting

When a flat becomes vacant or the tenant has given notice, OpenTenancy takes you from the ad to the lease: a listing with exposé and ad text, a public page where people apply, viewing dates they book themselves, the self-disclosure in stages allowed by data protection, and finally the selected applicant as draft lease. Data of applicants not selected is deleted automatically.

![A listing with viewings and applicants](reletting-listing.png)

## Who may do this? {#permissions}

Administrators, managers and clerks prepare listings and handle applicants. The self-disclosure and the proofs of applicants are visible only to roles with access to personal data (administrators, managers, clerks). Applicants need no account: they use the personal link of their application.

## Preparing a listing {#listing}

![Preparing a listing](reletting-dialog.png)

1. Open the unit and choose **Prepare listing**. A unit with a running lease without end date cannot be listed; for a terminated lease the listing is proposed from the day after the lease end.
2. Check the **Title**, **Available from**, **Base rent**, the prepayments and the **Deposit** – they are taken from the last lease of the unit.
3. Write a **Description** and the **Features**, one per line.
4. Under **Pictures** choose the pictures of the unit or property in the order the listing shows them.
5. Enter the **Energy certificate** details. Ads must contain them; while one is missing, OpenTenancy shows a warning. The details of the newest listing in the same building are proposed.
6. **Save** opens the listing. All listings are under **Leases** › **Re-letting** in the navigation.

<!-- decision 500 -->

## Publishing {#publish}

- **Exposé** creates a PDF with pictures, key data, description, features, energy details and your contact.
- **Ad text** (under **More actions**) shows a plain text with the mandatory energy details and the link to copy into ad portals.
- **Publish online** creates a public page with the listing and an enquiry form; the link is copied. Under **More actions**, **Copy link** copies it again, **Stop** ends it – the link then answers "This flat is no longer available".

The public page can only be reached when your installation can be reached from the internet. An installation only in your home or office network (e.g. on a NAS without internet access) can still use exposé and ad text.

<!-- decision 501, ADR-054 -->

## Enquiries {#enquiries}

![The public listing page](reletting-public.png)

On the public page people enter name, email, optionally phone, a preferred viewing time and a message, and agree to the privacy notice. They get an email with their personal link. After a second enquiry with the same email the personal link is sent again; the first enquiry stays as it is. A hidden field and a limit per connection keep automatic spam out, without external services.

Applicants who call or write to you are entered with **Add applicant**; they get the link by email, or you pass it on with **Copy personal link**.

<!-- decision 502 -->

## Viewings {#viewings}

**Offer viewing** creates a date for one applicant or a group viewing with several places. Select applicants and choose **Invite to viewing**: they get an email and choose a date on their page – group dates until they are full. The dates appear in your [calendar](calendar.md). After the viewing mark the applicant as **Viewed**.

<!-- decision 503 -->

## Self-disclosure in stages {#stages}

![The applicant's page](reletting-application.png)

Only what is needed at each stage is asked:

1. **Enquiry:** name, contact, preferred viewing time.
2. **After the viewing:** **Request self-disclosure** asks persons moving in, net household income per month, kind of employment, pets and – for subsidized flats only – the housing entitlement certificate (WBS).
3. **Selected applicant only:** after **Shortlist**, **Request documents** asks for proof of income, a credit report and a landlord's certificate as uploads (PDF, JPEG, PNG, at most 10 MB each).

Questions on origin, religion, health, pregnancy, family planning, membership in a tenants' association or marital status are not asked.

<!-- decision 502 -->

## Selection and rejections {#select}

**Select** in the menu of an applicant creates a contact for the applicant (and for further tenants you add) and a **draft lease** for the unit starting when the flat is available, with the rents and deposit of the listing. The proofs move to the new contact. The listing is then **Let**. Check the draft lease and activate it as usual ([Leases](leases.md)).

**Send rejections** sends the template **Rejection of an applicant** to all other open applicants – without reasons. You can change the template under [Templates](templates.md).

<!-- decision 504 -->

## Deletion {#deletion}

Data of applicants who were not selected – details, self-disclosure, uploads and their emails – is deleted automatically six months after the draft lease was activated, or six months after a listing was withdrawn without letting. Applicants who withdraw on their page are deleted after 30 days. The change history keeps no names or details of applicants.

<!-- decision 505 -->

## Good to know {#good-to-know}

- A listing that is let or withdrawn cannot be changed anymore.
- The link of the public page and the personal links are secret; whoever has a link sees only this listing or this application.
- Without the secret key of the installation, links cannot be shown again; publish again for a new one.
- Portal exports (OpenImmo, ImmoScout24) and credit checks through a provider are not included.

<!-- requirement 180 -->

## Legal background {#legal}

The following rules apply to properties in Germany; for other countries see [Jurisdiction](jurisdictions.md#framework).

Ads for flats must state the kind of energy certificate, the energy demand or consumption, the main energy source, the year of construction and the efficiency class (§ 87 GEG). Self-disclosures may only ask what is needed for the letting decision; the data protection supervisory authorities (DSK guidance on self-disclosures) recommend asking in stages as described above. The General Equal Treatment Act (AGG) forbids discrimination when choosing tenants. This is not legal advice.

## Related chapters {#related}

- [Units](units.md)
- [Leases](leases.md)
- [Calendar and appointments](calendar.md)
- [Templates](templates.md)
