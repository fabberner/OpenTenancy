# Feature: Request types – contact data, co-residents, sublease, landlord confirmation

- **Phase:** 10 – Portal self-service and processes, item 4
- **Status:** Done (2026-11-27)

## Goal
The four most frequent concerns of tenants (and, for contact data, of owners) become request types of the common model (requirement 059). Each type has a form in the portal, a review panel for the management and an effect on approval. So that the effects have somewhere to go, the lease gets co-residents and sublease permissions. The landlord confirmation under § 19 BMG becomes a legally complete document.

## Users and roles
- **Contact data:** tenants and owners request; ADMIN, MANAGER and CLERK decide (`REQUEST_DECIDE`).
- **Co-resident and landlord confirmation:** tenants request; ADMIN, MANAGER and CLERK decide.
- **Sublease permission:** tenants request; only ADMIN and MANAGER decide (Q6).
- **Staff without a request:** they record co-residents and sublease permissions and create landlord confirmations directly on the lease page (`MASTER_DATA_WRITE` for co-residents and permissions, `LETTER_WRITE` for the confirmation).

## Type "Change of contact data" (Q8)
**Form:** what changes:
- **name:** salutation, title, first name, last name, company name; an optional proof (marriage certificate …);
- **postal address:** street, number, supplement, ZIP, city, country, valid from; offered to owners and to tenants of commercial leases;
- **forwarding address:** offered to tenants whose lease has ended or ends within 3 months;
- **bank account:** IBAN, BIC (optional), account holder.

Each part is checked with the rules of the contact form (decision 129): name rules, IBAN check digit, country list.

**Review:** old and new values side by side, with the changed fields highlighted. For a bank account, the hint "Used to recognize payments and for refunds".

**Approval:** applies the change to the contact, as the contact form would:
- the name is updated, and the old name stays in the audit log;
- the address becomes a new `ContactAddress` (CURRENT or FORWARDING) from its date, and an earlier CURRENT one gets `validTo` and becomes PREVIOUS;
- the bank account is added, and existing ones are kept.

The proof document moves to the contact (category "Proof").

## Type "Co-resident" (Q9, Q10)
**Form:** "Moving in" or "Moving out":
- moving in: first name, last name, relationship (spouse or registered partner, partner, child, other relative, other) and date;
- moving out: one of the recorded occupants and the date.

The current number of persons is shown for information.

**Review:**
- the occupants of the lease and the current occupancy period;
- the resulting number of persons from the date;
- the hint "Permission required (§ 540 BGB)" for the relationships partner, other relative and other: the tenant usually has a claim to it (§ 553 BGB), and the help explains this.

**Approval:**
- records or ends the `LeaseOccupant`;
- adds an `OccupancyPeriod` from the date with the new number of persons (tenants plus current occupants), or changes the number of an existing period starting on the same date;
- for relationships that need permission, the approval also writes the letter "Permission to take in a person" (new shipped letter template `CO_RESIDENT_PERMISSION`), archives it and shares it.

The answer tells the tenant that the number of persons changes the allocation of utilities from that date.

**Rules:**
- the date may not be before the lease start;
- for moving out, the date may not be before the person's move-in;
- the number of persons stays between 0 and 20 (as for occupancy).

Occupants are persons, not contacts: they have no address, no portal and no other relations (data minimization).

## Type "Sublease permission" (Q11)
**Form:**
- scope: part of the dwelling (rooms) or the whole dwelling;
- the subtenant's first and last name (or several);
- from, optional to;
- the reason (free text: the legitimate interest, e.g. a job abroad or a reduced income);
- furnished yes or no;
- an optional monthly sublease rent (for information).

**Review:**
- the request;
- the lease (rent, area, number of persons);
- earlier permissions;
- the legal hint:
  - a part of the dwelling, with a legitimate interest arising after the contract, gives a claim (§ 553 (1) BGB), unless there is an important reason in the subtenant's person, an overcrowding, or the landlord cannot otherwise reasonably be expected to agree;
  - for the whole dwelling there is no claim (§ 540 BGB), but if the landlord refuses without an important reason in the person of the third party, the tenant may terminate with the statutory notice period (§ 540 (1) sentence 2 BGB).

  The hint is not legal advice.

**Decision** (ADMIN, MANAGER only):
- **Approve:** with optional conditions (free text, e.g. "limited to the room facing the courtyard") and an optional surcharge note. Creates a `LeasePermission` (kind SUBLEASE) with persons, period, conditions and the letter from the new shipped template `SUBLEASE_PERMISSION`. A task reminds 30 days before the end, if an end date is set. A link "Add sublease surcharge" opens the new rent term dialog with the component OTHER "Sublease surcharge"; nothing is booked automatically.
- **Reject:** a reason is required; it creates the letter from `SUBLEASE_REFUSAL`. Both letters are archived on the lease and shared with the tenant.

## Type "Landlord confirmation (§ 19 BMG)" (Q12, Q13)
**Form:**
- move-in or move-out, with the date (default: the move-in date of the lease, or its move-out date);
- the persons subject to registration, as checkboxes of the tenants of the lease and the recorded occupants. A person not yet recorded is added as a co-resident first, with the hint "Please report the co-resident first".

**Review:** the preview of the confirmation PDF; for a move-in, the deadline "within two weeks after the move-in" (§ 19 (3) BMG) with the days left.

**Approval:** generates the PDF from the new document template type `LANDLORD_CONFIRMATION` (requirement 056, required content Q12), in the correspondence language of the lease with the German copy as default, because the registration office needs German. It is archived on the lease (category "Confirmation") and shared. There is nothing to reject in substance: a refusal needs a reason, e.g. "the person does not live in the unit".

**Content of the template** (§ 19 (3) BMG):
1. name and address of the landlord: the owner(s) of the unit (Q13), "represented by" the organization with its address;
2. move-in or move-out, with its date;
3. the address of the dwelling (property address, unit name, floor);
4. the names of the persons subject to registration;
5. if the landlord is not the owner: the owner's name and address. With the owner named as landlord, this is the same person; for a main tenant subletting, the main tenant is the landlord, which is not supported (see "Not included").

It also contains the hint of § 19 (6) BMG (fake addresses are forbidden), a date and a signature line.

**From the lease:** "Create landlord confirmation" on the lease page shows the same form for staff, without a request. The old letter template `LANDLORD_CONFIRMATION` is removed from the shipped list. Own copies stay as normal letter templates (renamed "… (old)").

**Task:** when a lease with a move-in date is activated and has no confirmation, a task "Landlord confirmation" is due 14 days after the move-in date, and it closes when a confirmation is created.

## Edge cases and error cases
- **Several tenants:** a co-resident or landlord confirmation request by one of several tenants is visible to the other tenants of the lease in their portal (it concerns the shared dwelling). A contact change request is visible only to the requester.
- **Lease ended:** a co-resident request for a lease that has meanwhile ended is decidable only up to the end date.
- **Overlapping permissions:** a sublease permission overlapping an existing one gets a hint in the review.
- **Owner unknown:** the landlord confirmation cannot be created and refers to the ownership section ("No owner recorded – the confirmation needs the landlord's name and address").
- **IBAN already present:** a bank account that already exists on the contact gives the hint "already known" and is not added twice.

## Data
- **LeaseOccupant** (new, tenant-scoped): `leaseId`, `firstName`, `lastName`, `relationship`, `movedInOn`, `movedOutOn`, `portalRequestId`, audit fields. It is personal data: `toString()` is redacted, and it is deleted with the lease's personal data.
- **LeasePermission** (new, tenant-scoped):
  - `leaseId`, `kind` (SUBLEASE, CO_RESIDENT);
  - `persons` (names), `scope` (PART, WHOLE);
  - `validFrom`, `validTo`, `conditions`;
  - `decision` (GRANTED, REFUSED), `reason`;
  - `letterId`, `portalRequestId`, audit fields.
- **Document categories:** "Proof" and "Confirmation" (selection list of requirement 047).
- **Templates:**
  - document type `LANDLORD_CONFIRMATION` in German and English;
  - letter templates `SUBLEASE_PERMISSION`, `SUBLEASE_REFUSAL` and `CO_RESIDENT_PERMISSION` in German and English;
  - the variables `occupants`, `landlord`, `owners`, `confirmation.event`, `confirmation.date` and `permission.*`.
- **Task kinds:** `LANDLORD_CONFIRMATION_DUE`, `SUBLEASE_PERMISSION_END`.

## Implementation plan
- **Database:** changeset `0077-occupants-and-permissions.xml`, with tables `lease_occupant` and `lease_permission` (RLS, audit, checks, `letter` foreign key).
- **Backend:**
  - `contacts.ContactChangeRequestHandler` (applies through `ContactService`);
  - `tenancy.CoResidentRequestHandler` and `tenancy.OccupantService`, with the occupancy update in `LeaseService`;
  - `tenancy.SubleaseRequestHandler` and `LeasePermissionService`;
  - `communication.LandlordConfirmationService` (generation through `DocumentTemplates`, also used by the lease action) and `LandlordConfirmationRequestHandler`;
  - the shipped letter texts in `ShippedTemplates`, in German and English;
  - `TaskGenerator` gets the two new task kinds;
  - endpoints `/leases/{id}/occupants`, `/leases/{id}/permissions` and `/leases/{id}/landlord-confirmation` (preview, create).
- **Frontend:**
  - portal form components per type;
  - staff review panels per type (the diff view for contact data, the occupancy preview, the sublease hint, the PDF preview);
  - the lease page gets a section "Occupants and permissions" (Parties tab) and the action "Create landlord confirmation".
- **Tests:**
  - handler integration tests per type: approve, reject, rules, edge cases;
  - occupancy: a hand-calculated example. Lease with 2 tenants; a partner moves in on 01.07.2027, so from that date 3 persons; in the statement 2027 the lease has 2 persons × 181 days + 3 persons × 184 days = 914 person-days instead of 730. The other leases of the property have 1,270 person-days, so the total is 2,184 instead of 2,000. With 2,000.00 € of water costs, the share is 2,000.00 × 914 / 2,184 = 837.00 € (836.996, rounded) instead of 2,000.00 × 730 / 2,000 = 730.00 €. This is checked against the existing statement calculator;
  - the required content of the landlord confirmation (template check, decision 157);
  - the generated PDF contains landlord, owner, date, address and all chosen names;
  - portal isolation;
  - E2E per type with `tenant.a` and `manager.a`.

## Implementation notes
- **Database** (changeset `0078`):
  - tables `lease_occupant` and `lease_permission` (names masked in the audit log);
  - document categories PROOF and CONFIRMATION;
  - letter category PERMISSION;
  - task kinds LANDLORD_CONFIRMATION_DUE and SUBLEASE_PERMISSION_END;
  - the old letter template `LANDLORD_CONFIRMATION` becomes an own template named "… (alt)/(old)".
- **Handlers** (ADR-029):
  - `contacts.ContactChangeRequestHandler`: checks like the contact form; owners send a new postal address, tenants a forwarding address; attachments move to the contact as PROOF;
  - `tenancy.CoResidentRequestHandler` and `tenancy.SubleaseRequestHandler` (legal declaration), through `OccupantService`. A move-out lowers the number of persons from the day after;
  - `communication.LandlordConfirmationRequestHandler`, through `LandlordConfirmations`.
- **Rejection hook:** `RequestTypeHandler.reject` was added for effects of a rejection (the sublease refusal letter). The answer is passed as the reason.
- **Pure logic:** `OccupancyChange` (unit test with the example of the plan) changes the occupancy periods from the date.
- **Letters:**
  - `communication.RequestLetters` writes the permission letters (shipped templates `CO_RESIDENT_PERMISSION`, `SUBLEASE_PERMISSION`, `SUBLEASE_REFUSAL` in German and English, placeholders `permission.*` formatted in the tenants' language);
  - the letters are archived with the lease and shared.
- **Landlord confirmation:**
  - document template type `LANDLORD_CONFIRMATION` (template `pdf/landlord-confirmation.html`), with the required content landlords, event, date, address and persons;
  - the owners are the landlord, "represented by" the organization's sender line;
  - an English confirmation also archives the German one;
  - without an owner the code is NO_OWNER;
  - staff endpoints `/leases/{id}/landlord-confirmation` (+ `/persons`).
- **Staff endpoints:** `/leases/{id}/occupants` (list, move in, move out) and `/leases/{id}/permissions` (sublease directly).
- **Portal endpoints:** `/portal/leases/{id}/occupants` and `/portal/leases/{id}/confirmation-persons`.
- **Frontend:**
  - portal: type forms (`pm-portal-request-form`) on the new request page; the meter readings type links to its page;
  - the details of a request (`pm-request-details`) on the staff and portal request pages, with the conditions field for a sublease;
  - lease page section "Co-residents and permissions" with adding and moving out co-residents and the landlord confirmation.
- **Deviations:**
  - the review of a contact change shows the new values with a link to the contact, not a side-by-side comparison;
  - commercial tenants cannot send a new postal address (only owners); tenants send a forwarding address at any time, not only around the end of the lease;
  - staff grant a sublease through the API only; there is no form on the lease page yet;
  - the landlord confirmation has no preview before approval;
  - requests about the shared dwelling are visible to all tenants of the lease (as planned), but a co-tenant cannot withdraw them;
  - meter readings (requirement 060) and the new types share the one-open-request-per-lease rule.

## Acceptance criteria
- [x] Given an approved name change, then the contact shows the new name and the audit log the old one.
- [x] Given an approved move-in of a partner on 01.07.2027, then the lease has a new occupancy period with one more person from that date, a permission letter is archived and shared, and the statement uses the new number from that date.
- [x] Given a sublease request, when a CLERK opens it, then they can write messages but not decide.
- [x] Given an approved landlord confirmation, then the PDF names the owner as landlord "represented by" the organization, and contains the move-in date, the address and the chosen persons. It is archived on the lease and visible in the portal.
- [x] Given a lease activated with a move-in date and no confirmation, then a task is due 14 days after the move-in.

## User documentation
- Chapter `requests`: one section per type, with the review and the effect.
- Chapter `leases`: sections "Occupants" `{#occupants}`, "Sublease permissions" `{#sublease}` (legal background §§ 540, 553 BGB, not legal advice) and "Landlord confirmation" `{#landlord-confirmation}` (§ 19 BMG).
- Chapter `portal-tenant`: section "Requests" with the four forms.
- Chapter `templates`: the new types and letter templates.
- Screenshots: `requests-contact-change`, `requests-sublease`, `leases-occupants`, `portal-tenant-request-new` (mobile).
- "What's new": "Contact changes, co-residents, sublease and landlord confirmation from the portal".

## Not included
- Main tenants as landlords of subtenants (confirmations for subtenants).
- Electronic transmission to the registration office.
- Checking the subtenant (credit check, self-disclosure).
- Keeping animals and other permission types (they can be "Other request").
- Automatic sublease surcharge.

## Open questions
Q8–Q13 – see `phase-10.md`.
