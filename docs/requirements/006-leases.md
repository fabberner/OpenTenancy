# Feature: Leases

- **Phase:** 2 – Tenancies and payments, item 1
- **Status:** Done

## Goal
A user records who rents which units from when, at which rent, with which deposit and how many persons live there. Leases are the basis for charges, payments, dunning, rent adjustments and later the utility statement.

## Users and roles
`ADMIN` and `MANAGER` create, change and delete leases (Q2); `ACCOUNTANT` and `READONLY` read. Leases of archived properties are read-only.

## Flow (main scenario)
1. "Leases" in the navigation shows a paginated list: tenants, property, units, start, end, status, current total rent; searchable (tenant name, property, unit), filterable by status, sortable by start and tenant.
2. The user creates a lease in a dialog with steps:
   1. property and units (one or more units of the same property, e.g. flat plus garage);
   2. tenants (one or more contacts, search as for owners) and optional guarantors;
   3. period: contract date, start, optional end (fixed-term lease), notice period in months, handover and move-in dates;
   4. rent: components (base rent, utility prepayment, heating prepayment, …) valid from the start;
   5. deposit: type and amount;
   6. number of persons.
   The lease is saved as draft or activated directly.
3. The lease detail page shows the sections period, parties, rent (current terms and history), deposit, occupancy, documents (link type `LEASE`, requirement 005), and placeholders for charges and payments (filled by later items).
4. The user changes parties (e.g. a tenant moves out, validTo), records a new rent term (e.g. agreed increase, reason AGREEMENT), the number of persons from a date, the received or returned deposit.
5. Termination: the user sets the end date and the move-out and key return dates.
6. The unit detail on the property page and the contact detail page show the leases with links.

## Fields
**Lease:** `propertyId` (required), `reference` (generated on activation, unique per organization, e.g. `M-000123`; tenants use it as payment reference, item 3), `usage` (RESIDENTIAL, COMMERCIAL; preset to RESIDENTIAL if one of the units is an apartment), `contractDate`, `startDate` (required), `endDate` (optional, ≥ start), `noticePeriodMonths` (0–24, default 3 for residential), `handoverOfKeysDate`, `moveInDate`, `moveOutDate`, `keyReturnDate`, `rentType` (STANDARD, INDEX, STEPPED), `description` (max 2000), `activatedAt` (null = draft).
**LeaseUnit:** `leaseId`, `unitId` (units of the lease's property, at least one).
**LeaseParty:** `leaseId`, `contactId`, `role` (TENANT, GUARANTOR), `validFrom`, `validTo` (optional; at least one TENANT valid at every day of the lease is not enforced, but warned).
**RentTerm:** `leaseId`, `validFrom` (required), `validTo` (derived from the next term), `reason` (INITIAL, AGREEMENT; INDEX, STEP, COMPARATIVE_RENT follow in item 5; MODERNIZATION recorded manually), `justification` (max 2000).
**RentComponent:** `rentTermId`, `type` (RentComponentType), `amount` (> 0, two decimals), `description` (required for OTHER). At most one component per type and term, except OTHER.
**Deposit:** `leaseId` (at most one), `type` (CASH, SAVINGS_ACCOUNT, BANK_GUARANTEE, SURETY), `amount`, `institute`, `accountIban`, `receivedDate`, `returnedDate`, `returnedAmount`.
**OccupancyPeriod:** `leaseId`, `validFrom`, `numberOfPersons` (0–20; `validTo` derived from the next period).

## Rules
- **Status** is derived, only "draft" is stored: DRAFT (not activated), FUTURE (activated, start after today), ACTIVE, TERMINATED (end date after today), ENDED (end date before today).
- A unit has at most one activated lease on any day (domain model). Overlaps are rejected with a message naming the other lease; drafts are not checked.
- Units, tenants and guarantors must belong to the own organization; units to the lease's property.
- An activated lease needs at least one tenant, one unit and an INITIAL rent term starting on the start date.
- Rent terms of a lease do not overlap; a new term ends the previous one the day before.
- Deposit above three monthly base rents of the INITIAL term for residential leases: warning (Q4).
- Deleting: drafts can be deleted; activated leases only while no charges exist (item 2), otherwise 409 `LEASE_HAS_CHARGES`. A unit with leases cannot be deleted (409 `UNIT_HAS_LEASES`); contacts in leases are protected by the existing `CONTACT_IN_USE`.
- The total rent of a term is derived from its components; "rent per m²" (base rent ÷ area of the apartment units) is shown for information.

## Implementation notes
- **Payment reference** = `M-` plus the six-digit lease ID, set on activation; drafts have none.
- **Overlap check** of activated leases runs in the service while the affected unit rows are locked (`FOR NO KEY UPDATE`), like the ownership overlap check; drafts are not checked until they are activated.
- **Start date changes** move the initial rent term and the first occupancy period; rent changes must stay after the start and not after the end (`RentTermsBeforeStart`, `RentTermsAfterEnd`).
- **Deleting** a lease is rejected with `LEASE_IN_USE` while documents (and, from requirement 007, charges) reference it; units in leases are protected by their foreign key (`UNIT_HAS_LEASES`), contacts by the existing `CONTACT_IN_USE`.
- **Lease documents** use the document storage of requirement 005 with a `lease_id` reference.
- Activating, changing the rent, period or deposit of an activated lease publishes `LeaseChanged`; requirement 007 regenerates the charges on it.
- The "unit detail" is the lease section on the property page (all leases of the property with units); the contact page has the same section.

## Implementation plan
- **Backend (`tenancy`):** changeset `lease` (tables `lease`, `lease_unit`, `lease_party`, `rent_term`, `rent_component`, `deposit`, `occupancy_period`, all with tenant, audit fields, RLS and composite foreign keys within the organization; contact references `ON DELETE RESTRICT`), dev seed changeset. Overlap check in the service under a row lock of the affected units (as for ownerships).
- **API:** `/leases` (list with `PageQuery`, create), `/leases/{id}` (get, update, delete, activate), sub-resources `/leases/{id}/parties`, `/rent-terms`, `/deposit`, `/occupancy`; `/units/{id}/leases` and `/contacts/{id}/leases` for the detail pages. `UnitService` and the property delete check the new references.
- **Frontend:** page "Leases" (`PagedList`), creation dialog with Material stepper, lease detail page with sections and dialogs, lease sections on the unit area of the property page and on the contact page; i18n en/de.
- **Tests:** integration tests for overlap, status, validation, tenant isolation (404), roles (403), delete rules; unit tests for status derivation and rent per m²; Vitest for dialog and pages; E2E: manager creates a lease for a new unit and a new contact, sees it on the contact page, ends it; reader sees no actions.
- **Demo data:** active leases for most demo units (one with two tenants, one flat plus garage, one terminated, one ended lease with successor), one draft, one vacant unit.

## Acceptance criteria
- [x] A lease with units, tenants, rent and deposit can be created in one dialog and is listed with the correct status.
- [x] A second activated lease for the same unit in an overlapping period is rejected with a clear message.
- [x] Leases and units of another organization are not visible (404) and cannot be referenced.
- [x] A rent change from a date creates a new term and keeps the history visible.
- [x] The deposit warning appears above three monthly base rents for residential leases.
- [x] Contacts and units with leases cannot be deleted; drafts can be deleted.
- [x] Read-only roles and archived properties show no edit actions.

## Not included
Charges and payments (items 2 and 3), rent adjustments with legal checks (item 5), notice period calculation and termination letters, handover protocols (Phase 4), subletting, rent cap check (§ 556d).

## Open questions
Q2, Q4, Q5 (deposit charge is created in item 2), Q16 (`rentType`) – see `phase-2.md`.
