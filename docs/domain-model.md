# Domain model (v2)

Merges the first draft with the project owner's earlier entity design (YAML files).
Status: **approved** (2026-11-16). Refined with each phase; remaining open points are listed at the end.

## Cross-cutting rules
- Every tenant-scoped entity carries `organizationId` (column `tenant_id`, ADR-002).
- Technical fields on every entity: `id`, `createdAt`, `createdBy`, `updatedAt`, `updatedBy` (`Instant`, UTC).
- Business dates (lease start, reading date, invoice date) are `LocalDate`.
- Money: `BigDecimal`, scale 2, EUR (ADR-006). Consumption values: `BigDecimal`, scale 3.
- Optional references use nullable types (`Long`, not `long`).
- Enums are stored as stable code constants (`HOT_WATER`), display texts come from i18n.

## Modules and entities

### `organization` – account and access
- **Organization** – landlord or property management company (the multi-tenancy "tenant"); `accountingStartDate`: charges are generated from this month on (requirement 007).
- **User** – login of an organization; **UserRole**: `ADMIN`, `MANAGER`, `CLERK`, `ACCOUNTANT`, `READONLY` (permissions per role: requirement 022, ADR-016); **Invitation** – email invitation with roles (requirement 022).

### `portal` – tenant and owner portal (ADR-019)
- **PortalAccount** – login of a tenant or owner, never a User: `contactId` (one account per contact), `subject` (Keycloak), `status` (ACTIVE, DEACTIVATED), `activatedAt`, `deactivatedAt`, `deactivation` (STAFF, AUTOMATIC), `loginEmail`, `notifyDocuments`, `notifyTickets`, `lastLoginAt` (requirement 027).
- **PortalRequest** – request from the portal (requirement 059, ADR-029): `type`, `status` (SUBMITTED, IN_REVIEW, WAITING_FOR_REQUESTER, APPROVED, REJECTED, WITHDRAWN), `contactId`, `portalAccountId`, object (`propertyId`, `unitId`, `leaseId`), `payload` (JSON per type), `submittedAt`, `decidedBy`, `decidedAt`, `answer`, `resultType`, `resultId`; **PortalRequestMessage** – `text`, `internal`, `question`; attachments are documents of the request.
- **PortalAccess** – invitation by email (30 days) or access code for a letter (90 days): `contactId`, `kind` (EMAIL, CODE), `tokenHash`, `expiresAt`, `status` (OPEN, USED, WITHDRAWN), `portalAccountId`.

### `condominium` – WEG administration (requirement 029, ADR-020)
- **Community** – owners' association of a property (one per property): `name`, `totalShares` (sum of the co-ownership shares), `votingPrinciple` (HEAD, UNIT, SHARE), `managementStart`, `managementEnd`. The co-ownership share (MEA) of a unit is its allocation value with key CO_OWNERSHIP_SHARE.
- **Reserve** – maintenance reserve: `name`, `openingBalance`, `openingDate`.
- **Budget** – Wirtschaftsplan per year: `status` (DRAFT, ACTIVE, REPLACED), `activeFrom` (first month of house money), `continues` (Fortgeltung), `resolutionDate`, `resolutionReference`; **BudgetLine** – `kind` (COST with `costTypeId`, FEE, RESERVE with `reserveId`), `amount` per year, `allocationKey` (CO_OWNERSHIP_SHARE, UNITS, AREA); **BudgetUnitAmount** – year total and monthly house money per unit, stored on activation.
- **UnitAccount** – debtor of the house money of a unit for a period (`validFrom`, `validTo`), payment reference `W-000001`; the owners are the owners of the unit in that period; an owner change closes the account and opens a new one.
- **SpecialLevy** – Sonderumlage: `purpose`, `amount`, `allocationKey`, `dueDate`, resolution, optionally `reserveId`; charged to the current unit accounts.
- **CommunityBankAccount** – a managed bank account of the community with `openingBalance` and `openingDate` (requirement 030).
- **CommunityStatement** – annual statement (Jahresabrechnung) per year: `status` (DRAFT, FINAL), calculation with lines, checks and asset report (JSON), `resolutionDate`, `resolutionReference`, `settlementDueDate`, `correctsId`; **UnitStatement** – per unit allocated total, advances due and paid, settlement, apportionable share, § 35a labour costs, settlement charge and document. A **Bill** may carry `reserveId` (withdrawal from a reserve).
- **Meeting** – owners' meeting: `kind` (ORDINARY, EXTRAORDINARY), `startsAt`, `place`, `online`, `status` (PLANNED, INVITED, HELD, CANCELLED), invitation, chair, minutes and signed minutes (documents); **AgendaItem** – `title`, `proposal`, `kind` (RESOLUTION, INFORMATION), `majority` (SIMPLE, QUALIFIED, UNANIMOUS), at most one effect (budget, annual statement, special levy, key change), vote totals; **Attendance** per unit (PRESENT, ONLINE, PROXY with holder, ABSENT); **Vote** per owner and unit (YES, NO, ABSTAIN) (requirement 031).
- **Resolution** – entry of the register (Beschlusssammlung): `number` consecutive per community, `resolvedOn`, `kind` (MEETING, WRITTEN, COURT), title, wording, `result` (ACCEPTED, REJECTED), vote summary, `appliedAt`; never deleted, **ResolutionAnnotation** (CHALLENGED, ANNULLED, REVOKED, NOTE). **WrittenResolution** with **WrittenConsent** per owner; **AdvisoryBoardMember** – owner with `chair`, term and electing resolution.
- **Charge**, **Payment** and **DunningNotice** belong to either a lease or a unit account (ADR-020); charge types HOUSE_MONEY, SPECIAL_LEVY, SETTLEMENT.

### `contacts` – persons and companies (ADR-008)
- **Contact** – natural or legal person. Fields: `kind` (PERSON, COMPANY), `salutation`, `academicTitle`, `firstName`, `lastName`, `companyName`, `email`, `phoneLandline`, `phoneMobile`, `dateOfBirth`, `placeOfBirth`, `nationality` (ISO 3166-1 alpha-2), `idCardNumber`, `description`.
  `dateOfBirth`, `placeOfBirth`, `nationality` and `idCardNumber` are **sensitive personal data**: all optional, never logged, visible only to roles that need them, included in the deletion concept; their purpose must be documented in the record of processing activities.
  Roles are not stored on the contact; they follow from relations (LeaseParty → tenant, Ownership → owner, Bill.vendor → service provider).
- **ContactAddress** – `contactId`, `type` (CURRENT, PREVIOUS, FORWARDING), `street`, `houseNumber`, `addressSupplement`, `zipCode`, `city`, `countryCode` (ISO 3166-1 alpha-2), `validFrom`, `validTo`.
  Replaces `addressIdBefore`/`addressIdAfter`; the forwarding address is needed to deliver the utility statement after move-out.
- **BankAccount** – `contactId`, `iban`, `bic`, `accountHolder`.

### `property` – objects
- **Jurisdiction** of a property: derived from `property.countryCode` – DE, AT, CH, otherwise OTHER (requirement 064, decision 195); no field of its own.
- **Property** (Liegenschaft) – `name`, address (embedded), `description`, `cappingLimitPercent` (20 or 15, § 558 (3) BGB), `archivedAt` (archived properties are read-only and hidden from lists).
- **Ownership** – `ownerContactId`, `propertyId` (always) and optional `unitId` (empty = whole property), `shareNumerator`, `shareDenominator`, `validFrom`, `validTo`. Replaces `Owner.ownerFromDate/ownerToDate`.
- **Building** – `propertyId`, `name`, `description`, address (embedded, optional; defaults to the property address), `yearOfConstruction`, `historicPreservation`, `residentialAreaSqm`, `commercialAreaSqm`, `numberOfFloors`.
  The counts of flats, commercial units, parking and garage spaces are **derived** from the units, not stored.
- **Unit** – `buildingId`, `type` (APARTMENT, COMMERCIAL, PARKING_SPACE, GARAGE, CELLAR, OTHER), `name`, `floor`, `areaSqm`, `numberOfRooms`, `numberOfBathrooms`, `numberOfBalconies`, `numberOfFloors`, `hasGarden`, `hasKitchenRoom`, `hasBuiltInKitchen`, `yearOfLastRenovation`, `subsidizedHousing`, `subsidyBindingUntil`, `description`, `heatedAreaSqm` (if it differs from the area; heating costs, requirement 028).
  Parking spaces and garages are their own units because they are often rented separately.
  Every unit has its own page with its leases and vacancy periods (requirement 058); vacancy is derived from activated leases, never stored.
  `subsidizedHousing` marks publicly subsidized (rent-controlled) housing; the binding belongs to the unit, not to the rent, and ends at `subsidyBindingUntil` (a Task is generated before it expires). Special rules for subsidized housing (rent increases, tenant eligibility, statements) are worked out in a later phase.
- **Component** – building component with maintenance data. `buildingId` or `unitId` (exactly one), `type`, `name`, `description`, `locationDescription`, `yearOfInstallation`, `yearOfLastRenovation`, `lastMaintenanceDate`, `maintenanceInterval`, `customIntervalMonths`, `warrantyDurationYears`.
  Due maintenance generates a **Task**.
- **Meter** – `buildingId` or `unitId` (exactly one, needed for the statement), optional `componentId`, `officialId` (meter number), `type`, `measurementUnit`, `installationDate`, `calibratedUntil`, `replacedByMeterId`.
- **ReadingRequest** – tenants are asked to report readings (requirement 060): `propertyId`, optional `buildingId`, `readingDate`, `deadline`, `reason` (REGULAR, SPECIAL), `status` (OPEN, CLOSED), `remindedAt`. **Meter** has `readByService` (not reported by tenants).
- **MeterReading** – `meterId`, `readingDate`, `value`, `reader` (free text), `readerType` (STAFF, TENANT_PORTAL, HANDOVER, IMPORT), `portalRequestId`, `reason` (MeterReadingReason), `comment` (required for SPECIAL), optional `documentId` (photo), `estimated` with `estimateReason` (failed device, § 9a HeizkostenV).

### `tenancy` – leases
- **Lease** – `propertyId`, `reference` (payment reference, set on activation), `usage` (RESIDENTIAL, COMMERCIAL), `contractDate`, `startDate`, `endDate` (null = open-ended), `noticePeriodMonths`, `handoverOfKeysDate`, `moveInDate`, `moveOutDate`, `keyReturnDate`, `rentType` (STANDARD, INDEX, STEPPED), `indexBaseMonth`, `indexBaseValue` (index leases), `description`, `activatedAt` (null = draft). The status (DRAFT, FUTURE, ACTIVE, TERMINATED, ENDED) is derived (requirement 006).
- **LeaseUnit** – `leaseId`, `unitId`. A lease can cover a flat plus a garage.
- **LeaseParty** – `leaseId`, `contactId`, `role` (TENANT, GUARANTOR), `validFrom`, `validTo`. Several tenants per lease; a person can have several leases.
- **LeaseOccupant** – co-resident without being a party (requirement 061): `leaseId`, `firstName`, `lastName`, `relationship` (SPOUSE, PARTNER, CHILD, RELATIVE, OTHER), `movedInOn`, `movedOutOn`, `portalRequestId`; no date of birth (decision 175).
- **LeasePermission** – permission or refusal of the landlord: `leaseId`, `kind` (SUBLEASE, CO_RESIDENT), `persons`, `scope` (PART, WHOLE), `validFrom`, `validTo`, `conditions`, `decision` (GRANTED, REFUSED), `reason`, `documentId` (letter), `portalRequestId`.
- **LeaseContract** – generated lease contract (requirement 065): `leaseId`, `documentId`, `jurisdiction`, `language`, `translation`, `templateHash`, `clauses` (chosen and automatic clauses), `condition` (state, text, equipment, keys, fixed term reason, small repair limit), `attachments` (document IDs), `signedOn`, `signedDocumentId`. Every generation before signing is a new row (decision 217).
- **OccupancyPeriod** – `leaseId`, `validFrom`, `numberOfPersons`; `validTo` is derived from the next period. Basis for the "persons" allocation key.
- **RentTerm** – replaces `Rent` and the former `RentAdjustment`. `leaseId`, `validFrom` (`validTo` derived from the next term), `reason` (INITIAL, INDEX, STEP, COMPARATIVE_RENT, MODERNIZATION, AGREEMENT), `justification`, `documentId`.
  Total rent and "last adjustment date" are derived.
- **RentComponent** – one line of the rent within a RentTerm: `rentTermId`, `type` (RentComponentType), `amount`, `description` (required for OTHER).
  Whether a component is settled in the utility statement follows from its type: only UTILITY_PREPAYMENT and HEATING_PREPAYMENT are settled; all other components (including UTILITY_FLAT_RATE) are fixed amounts.
  Monthly charges are generated per component.
- **RentIncrease** – index or comparative rent increase (requirement 010): `leaseId`, `kind` (INDEX, COMPARATIVE_RENT), `status` (DRAFT, DECLARED, EFFECTIVE, REJECTED, CANCELLED), `currentBaseRent`, `newBaseRent`, `maxBaseRent`, old and new index (month, value), `justification`, `receivedDate`, `consentDeadline`, `consentDate`, `effectiveDate`, `rentTermId`.
- **PriceIndexValue** – consumer price index per organization: `month`, `value` (base 2020 = 100).
- **Deposit** – `leaseId`, `type` (CASH, SAVINGS_ACCOUNT, BANK_GUARANTEE, SURETY), `amount`, `institute`, `accountIban`, `receivedDate`, `returnedDate`, `returnedAmount`.

### `accounting` – payments and utility statements
Payments:
- **Charge** – receivable: `leaseId`, `type` (RENT, DEPOSIT, STATEMENT_BALANCE, DUNNING_FEE, OTHER), `rentComponentType` (for RENT), `origin` (GENERATED, CORRECTION, MANUAL), `periodFrom`, `periodTo`, `amount` (negative only for corrections), `dueDate`, `description` (requirement 007).
- **ManagedBankAccount** – bank account of the organization: `name`, `iban`, `bic`, `csvMapping`, properties it is used for (requirement 008).
- **BankStatementImport** – one imported file: `bankAccountId`, `format` (CAMT053, CSV), `fileName`, `fileHash`, counts; the file itself is not stored.
- **Payment** – `bankAccountId`, `importId`, `bookingDate`, `valueDate`, `amount`, `direction` (IN, OUT), `counterpartyName`, `counterpartyIban`, `purpose`, `bankReference`, `source` (BANK_IMPORT, MANUAL), `status` (OPEN, ALLOCATED, PARTIALLY_ALLOCATED, IGNORED), `leaseId`.
- **PaymentAllocation** – `paymentId`, `chargeId`, `amount`. (Renamed from "Allocation" to avoid confusion with AllocationKey.)
- **DunningNotice** – `leaseId`, `level` (1–3), `status` (DRAFT, APPROVED, DISCARDED, CANCELLED), `noticeDate`, `deadline`, `fee`, `totalOverdue`, `feeChargeId`, `documentId`; with **DunningNoticeItem** (`chargeId`, `openAmount`) per listed charge (requirement 009).
- **DunningLevel**, **DunningPolicy** – per organization: name, fee and deadline of each level; minimum amount and grace days.

Costs and utility statements:
- **CostType** – catalogue per organization, seeded with the cost categories of § 2 BetrKV: `code`, `name`, `apportionableByDefault`, `defaultAllocationKey`.
  Smoke detectors are two cost types: SMOKE_DETECTOR_MAINTENANCE (apportionable by default) and SMOKE_DETECTOR_RENTAL (not apportionable by default); overridable per bill via `apportionableAmount`.
- **Bill** – incoming invoice (former `Expense`): `propertyId`, optional `buildingId`/`unitId` (scope), `vendorContactId`, `costTypeId`, `invoiceNumber`, `invoiceDate`, `receivedDate`, `paidDate`, `servicePeriodFrom`, `servicePeriodTo`, `grossAmount`, `apportionableAmount`, `householdServicesLaborCost` (labor share for § 35a EStG), `status` (RECORDED, VOID), `description`, `documentId`; fuel bills also `fuelQuantity`, `fuelEnergyKwh`, `co2Kg`, `co2Costs` (requirement 028).
  `apportionableAmount` replaces `isApportionable` and allows partly apportionable bills (e.g. caretaker with repair share). `status` VOID replaces `isInvalid`.
- **CostAllocationRule** – `propertyId`, `costTypeId`, `allocationKey` (incl. HEATING_COSTS: calculated per HeizkostenV), `validFrom`.
- **HeatingSetup** – central heating of a property from a date (requirement 028): `system` (HEATING, HOT_WATER, COMBINED), `fuel` (GAS, OIL, PELLETS, ELECTRICITY, DISTRICT_HEATING), `heatingMeterType`, `heatingConsumptionPercent` and `hotWaterConsumptionPercent` (50–70), `hotWaterHeatMeterId`, `fuelEnergyKwhPerUnit`; **FuelStock** – `propertyId`, `date`, `quantity` (oil, pellets).
- **UnitAllocationValue** – manual allocation basis per unit where it cannot be derived (e.g. co-ownership shares, custom keys): `unitId`, `allocationKey`, `value`, `validFrom`, `validTo`. Successor of `UtilityCost` from the YAML design.
  Area comes from Unit, persons from OccupancyPeriod, consumption from MeterReadings.
- **ExternalCostShare** – per-unit amounts taken over from a third-party statement (e.g. a metering service's heating cost statement): `runId`, `unitId`, `periodFrom`, `periodTo` (one entry per occupant period if the tenant changed), `costTypeId`, `amount`, `householdServicesLaborCost`, `documentId`.
  Used with allocation key DIRECT. Initially heating and hot water costs are entered this way; calculating them from meter readings is a later feature.
- **UtilityStatementRun** – statement for one property and period: `propertyId`, `periodFrom`, `periodTo`, `status` (DRAFT, FINAL).
- **UtilityStatement** – one per lease and run: `runId`, `leaseId`, `periodFrom`, `periodTo` (partial if move-in/out during the period), `totalCosts`, `totalPrepayments`, `balance`, `sentDate`, `documentId`, `version`, `status` (DRAFT, SENT, CORRECTED).
- **UtilityStatementLine** – `statementId`, `costTypeId`, `allocationKey`, `totalAmount`, `totalBasis`, `unitBasis`, `amount`, `householdServicesLaborCost` (tenant's share of the § 35a EStG labor cost, allocated with the same key), `heating` (parts per HeizkostenV and CO₂ split, requirement 028).
  Shares of vacant units are borne by the owner.

### `documents`
- **Document** – `fileName`, `mimeType`, `sizeBytes`, `sha256`, `storageKey` (S3-compatible storage, ADR-004), `category` (DocumentCategory), `description`, `retentionUntil`, `portalAudience` (NONE, TENANTS, OWNERS, BOTH) and `sharedAt` (shared with the portal, requirements 027 and 032), and the object it belongs to: `propertyId` (optionally `unitId`), `contactId`, `leaseId` or `ticketId`; later objects (dunning notice) get their own reference (requirement 005).
- **ContactNote** (module `communication`, requirement 093) – `kind` (CALL, EMAIL, MEETING, OTHER), `direction` (IN, OUT; calls and emails), `occurredAt`, `subject`, `body`, `emailFrom`, `emailTo`, `taskId` (follow-up task); one **ContactNoteLink** per object it concerns (exactly one of `propertyId`, `unitId`, `contactId`, `leaseId`); a note without links is deleted. Its `.eml` original and attachments are documents of the category CORRESPONDENCE with `contactNoteId`.
- **DocumentDispatch** (module `portal`, requirement 092) – `subject`, `note`, `tags` (selection list `DISPATCH_TAG`), `propertyId` (for the filter), `documentCount`, `sentAt`/`sentBy`, `withdrawnAt`/`withdrawnBy`; with its documents (**DocumentDispatchDocument**) and one **DocumentDispatchRecipient** per contact (`contactId`, `leaseId` if chosen by lease, `notifiedAt`, `readAt` = first opening in the portal).

### `processes` – checklists with deadlines (requirement 062, ADR-030)
- **ProcessTemplate** – shipped (classpath JSON, German and English) or own (tenant-scoped; also own copies of shipped ones with `shippedHash`): `code`, `objectType` (LEASE, UNIT, PROPERTY, TICKET, OWNERSHIP_CHANGE), `reference` (LEASE_START, LEASE_END, TICKET_DATE, DATE, START), `name`, `description`, `steps` (JSON: title, description, `offsetDays`, `fromStart`, `optional`, `waits`, `assignee` rule, `action` with kind and parameter).
- **Process** – a started template on one object: `templateCode`, `name` (copy), `objectType`, `propertyId` (always), `unitId`/`leaseId`/`ticketId`, `referenceDate`, `status` (RUNNING, DONE, CANCELLED), `startedBy`, `startedAt`, `finishedAt`, `cancelReason`, `scheduleId`; one RUNNING process per template and object.
- **ProcessStep** – copied from the template at the start: `position`, `title`, `description`, `actionKind`, `actionParam`, `referenceKind`, `offsetDays`, `dueDate`, `assigneeRule`, `assigneeId`, `optional`, `waits`, `status` (WAITING, OPEN, DONE, SKIPPED), `completion` (MANUAL, AUTOMATIC), `completedBy`, `completedAt`, `skipReason`, `resultType`, `resultId`; an open step is a task.
- **ProcessSchedule** – `propertyId`, `templateCode`, `firstDate`, `intervalMonths` (6 or 12), `lastStartedFor`; the job starts the process 30 days before each date.

### `sales` – purchase and sale (requirement 063)
- **Sale** – `propertyId`, `contractDate`, `transferDate` (transfer of benefits and burdens), `landRegisterDate`, `firstSaleAfterDivision` (§ 577 BGB), `status` (RECORDED, CANCELLED), `description`; the process "Change of owner" runs on it (`process.saleId`).
- **SaleItem** – `saleId`, `unitId` (null = whole property), `sellerOwnershipId` with its former `validTo`, the share sold, `remainingOwnershipId` (partial sale), `unitAccountSplit`.
- **SaleBuyer** – `saleItemId`, `buyerContactId`, share, `buyerOwnershipId`.
- **Community** gets `saleConsentRequired` (§ 12 WEG).

### `tickets` – operations
- **Ticket** – damage report / order: `buildingId` or `unitId`, optional `componentId`, `title`, `description`, `status`, `priority`, `reportedByContactId`, `vendorContactId`, `source` (STAFF, PORTAL); its history **TicketEvent** has `visibleToReporter` and, for comments written in the portal, `portalAccountId` (requirement 027).
- **Task** – former `Reminder`: `type` (TaskType), `title`, `description`, `dueDate`, `status` (OPEN, DONE, CANCELLED), `assigneeUserId`, `entityType`, `entityId`, `source` (MANUAL, GENERATED).
  Generated, e.g., from component maintenance, meter calibration, statement deadline. A task of kind PROCESS_STEP belongs to a process step (`processStepId`, requirement 062).
- **AuditEntry** – who changed what and when (cross-cutting); the actor is a User or a PortalAccount (requirement 027).
- **BulkRun** – one action for many leases, rent increases, properties or statement runs (requirement 026, ADR-018): `kind`, `parameters`, `status` (PREVIEW, QUEUED, RUNNING, DONE, STOPPED, FAILED), `startedBy`, `startedAt`, `finishedAt`; with **BulkRunItem** – `targetType`, `targetId`, `status` (PENDING, DONE, SKIPPED, FAILED), `resultCode`, `resultId`, `details` (no personal data). Cross-cutting.

### Operations, appointments and re-letting (phases 32–34)
- **ServiceContract** (`property`, requirement 174): property, service provider (contact), subject, trade, cost type, term (start, minimum term, renewal, notice period, end), amounts with valid-from history (`ServiceContractAmount`), scope (buildings/units); bills and documents can link to it.
- **Inspection** (`tickets`, requirement 175): recurring check of a component, building or property with interval, lead time, legal basis and responsible (user, service provider or contract); `InspectionEvent` records completions (result, proof document, ticket) and orders.
- **LockingSystem**, **KeyType**, **KeyLock**, **KeyItem**, **KeyEvent** (`property`, requirement 176): key register with issue, return, loss and receipts; handover protocols book keys.
- **Appointment**, **AppointmentParticipant**, **AppointmentOffer**/**AppointmentSlot**, **CalendarFeed** (`appointments`, requirement 177).
- **Circular**, **CircularRecipient** (`communication`, requirement 178): notice to the tenants of a property through portal, email, letter and stairwell notice.
- **ChecklistTemplate**, **SiteInspection**, **SiteInspectionItem**, **SiteInspectionPhoto** (`tickets`, requirement 179).
- **Listing**, **Applicant** (`tenancy`, requirement 180): marketing of a unit, applications in three stages, selection into a draft lease, deletion after 6 months.

## Relationship diagrams
One diagram per module. Entities from other modules appear only where they are referenced (shown without their own relations).
Every tenant-scoped entity belongs to exactly one Organization; this is not drawn for each entity.

### Module overview
Arrows mean "references entities of".
```mermaid
flowchart LR
  property --> contacts
  tenancy --> property
  tenancy --> contacts
  accounting --> tenancy
  accounting --> property
  accounting --> contacts
  tickets --> property
  tickets --> contacts
  tickets --> organization
  documents --> property
  documents --> contacts
  documents -.-> tenancy
  documents -.-> accounting
  documents -.-> tickets
```

### `organization` and `contacts`
```mermaid
erDiagram
  ORGANIZATION ||--o{ USER : has
  USER ||--|{ USER_ROLE : has
  ORGANIZATION ||--o{ CONTACT : owns_data
  CONTACT ||--o{ CONTACT_ADDRESS : has
  CONTACT ||--o{ BANK_ACCOUNT : has
```

### `property`
```mermaid
erDiagram
  ORGANIZATION ||--o{ PROPERTY : owns_data
  PROPERTY ||--o{ BUILDING : contains
  BUILDING ||--o{ UNIT : contains
  PROPERTY |o--o{ OWNERSHIP : owned_via
  UNIT |o--o{ OWNERSHIP : owned_via
  CONTACT ||--o{ OWNERSHIP : owner
  BUILDING |o--o{ COMPONENT : has
  UNIT |o--o{ COMPONENT : has
  BUILDING |o--o{ METER : has
  UNIT |o--o{ METER : has
  COMPONENT |o--o| METER : is
  METER |o--o| METER : replaced_by
  METER ||--o{ METER_READING : has
```
Ownership, Component and Meter belong to exactly one of the two optional parents (property/building or unit).

### `tenancy`
```mermaid
erDiagram
  LEASE ||--|{ LEASE_UNIT : covers
  UNIT ||--o{ LEASE_UNIT : leased_in
  LEASE ||--|{ LEASE_PARTY : has
  CONTACT ||--o{ LEASE_PARTY : party
  LEASE ||--o{ OCCUPANCY_PERIOD : has
  LEASE ||--|{ RENT_TERM : has
  RENT_TERM ||--|{ RENT_COMPONENT : consists_of
  LEASE ||--o| DEPOSIT : has
```

### `accounting` – payments
```mermaid
erDiagram
  LEASE ||--o{ CHARGE : has
  CHARGE ||--o{ PAYMENT_ALLOCATION : settled_by
  PAYMENT ||--o{ PAYMENT_ALLOCATION : allocated_to
  LEASE ||--o{ DUNNING_NOTICE : has
```

### `accounting` – utility costs
```mermaid
erDiagram
  ORGANIZATION ||--o{ COST_TYPE : catalogue
  PROPERTY ||--o{ BILL : has
  BUILDING |o--o{ BILL : scope
  UNIT |o--o{ BILL : scope
  COST_TYPE ||--o{ BILL : classifies
  CONTACT |o--o{ BILL : vendor
  PROPERTY ||--o{ COST_ALLOCATION_RULE : has
  COST_TYPE ||--o{ COST_ALLOCATION_RULE : allocated_by
  UNIT ||--o{ UNIT_ALLOCATION_VALUE : has
  PROPERTY ||--o{ UTILITY_STATEMENT_RUN : has
  UTILITY_STATEMENT_RUN ||--o{ EXTERNAL_COST_SHARE : uses
  UNIT ||--o{ EXTERNAL_COST_SHARE : for
  COST_TYPE ||--o{ EXTERNAL_COST_SHARE : classifies
  UTILITY_STATEMENT_RUN ||--o{ UTILITY_STATEMENT : contains
  LEASE ||--o{ UTILITY_STATEMENT : receives
  UTILITY_STATEMENT ||--|{ UTILITY_STATEMENT_LINE : has
  COST_TYPE ||--o{ UTILITY_STATEMENT_LINE : classifies
```

### `tickets`
```mermaid
erDiagram
  BUILDING |o--o{ TICKET : concerns
  UNIT |o--o{ TICKET : concerns
  COMPONENT |o--o{ TICKET : concerns
  CONTACT |o--o{ TICKET : reported_by
  CONTACT |o--o{ TICKET : vendor
  USER |o--o{ TASK : assignee
```

### `documents` and cross-cutting
```mermaid
erDiagram
  PROPERTY |o--o{ DOCUMENT : has
  UNIT |o--o{ DOCUMENT : has
  CONTACT |o--o{ DOCUMENT : has
```
- **Documents** reference their object with typed foreign keys (requirement 005).
- **Generic links** (`entityType` + `entityId`, no foreign key): Note, Task can be attached to any entity.
- **Direct `documentId` references:** MeterReading (photo), RentTerm, DunningNotice, Bill, ExternalCostShare, UtilityStatement.
- **AuditEntry** records changes of all entities and is not drawn; **BulkRunItem** references its target by type and ID (no foreign key).

## Enums and reference data
Taken from the YAML design; changes noted.

| Enum | Values (code) | Change |
|---|---|---|
| UnitType | APARTMENT, COMMERCIAL, PARKING_SPACE, GARAGE, CELLAR, OTHER | new |
| ComponentType | DOOR, WINDOW, INTERCOM, KEY, WASHING_MACHINE_SPACE, MAILBOX, HEATING_SYSTEM, SMOKE_DETECTOR, OTHER | `Room` removed (rooms are unit attributes) |
| MaintenanceInterval | NONE, DAILY, WEEKLY, MONTHLY, YEARLY, EVERY_2_YEARS, EVERY_5_YEARS, EVERY_10_YEARS, CUSTOM | `Never` merged into `NONE` |
| MeterType | WATER, COLD_WATER, HOT_WATER, ELECTRICITY, GAS, HEATING, HEAT_COST_ALLOCATOR | + heat cost allocator |
| MeasurementUnit | M3, KWH, UNITS | + UNITS (heat cost allocators) |
| MeterReaderType | PROPERTY_MANAGEMENT, TENANT, JANITOR, METER_READING_SERVICE, OWNER, OTHER | unchanged |
| MeterReadingReason | MOVE_IN, MOVE_OUT, REGULAR, METER_REPLACEMENT, SPECIAL | now used by MeterReading (was String) |
| RentComponentType | BASE_RENT, UTILITY_PREPAYMENT, HEATING_PREPAYMENT, UTILITY_FLAT_RATE, PARKING, FURNITURE_SURCHARGE, SUBLETTING_SURCHARGE, OTHER | new |
| AllocationKey | AREA, PERSONS, UNITS, CONSUMPTION, CO_OWNERSHIP_SHARE, DIRECT | from UtilityCostKeyType + first draft |
| DocumentCategory | BILL, PICTURE, PLAN, CONTRACT, LETTER, STATEMENT, OTHER | + STATEMENT, OTHER |
| TaskType | SEND_BILL, REMINDER, CALL, MAINTENANCE, DEADLINE | from ReminderType |
| Salutation | MR, MS, NONE | split from TitleType |
| AcademicTitle | DR, PROF, PROF_DR | split from TitleType |

Replaced by other mechanisms:
- **NationalityType** → ISO 3166 country code (String) on Contact; display names from i18n.
- **CurrencyType** → `currency` field fixed to EUR for now (ADR-006).
- **BillType** → CostType catalogue plus `apportionableAmount`.
- **UtilityCostType** → seed data of the CostType catalogue (§ 2 BetrKV categories).

## Mapping from the YAML design
| YAML | v2 |
|---|---|
| Address | ContactAddress; embedded address on Property/Building |
| Owner | Contact + Ownership |
| Tenant | Contact + LeaseParty + Lease (+ Deposit, ContactAddress) |
| Building, Unit | Building, Unit (counts derived, parking as units) |
| Component, Meter, MeterReading | unchanged in substance, references added |
| Rent | RentTerm + RentComponent (`amount` derived, `baseRent` → component BASE_RENT); `isEconomicRent` → `Unit.subsidizedHousing` + `subsidyBindingUntil` |
| Bill | Bill (scope property/building/unit, vendor, service period) |
| UtilityCost | CostAllocationRule + UnitAllocationValue |
| UtilitiesStatement | UtilityStatementRun + UtilityStatement per lease + lines |
| DocumentFile | Document (file in S3) |
| Note | Note (generic link) |
| Reminder | Task |

## Domain rules (to be validated)
- A unit has at most one active lease at any point in time (no overlap across LeaseUnit).
- Ownership shares of a property/unit add up to 1 for any point in time. Not enforced: the UI shows a warning if they do not (see decision 13).
- The utility statement must reach the tenant at the latest 12 months after the end of the billing period.
- Deposit at most three months' net base rent (residential).
- Statements are immutable after dispatch; corrections create a new version.
- Move-in and move-out require meter readings for all meters of the leased units.
- Monetary amounts: decimal, EUR, commercial rounding.

## Open questions
1. ~~`Rent.isEconomicRent` (YAML): what does it mean?~~ **Resolved:** subsidized housing, modelled as `Unit.subsidizedHousing` + `subsidyBindingUntil`. A maximum permitted rent is not modelled for now.
2. ~~`Rent.amount` vs. `Rent.baseRent`?~~ **Resolved:** rent is a list of RentComponents per RentTerm; the total is derived.
3. ~~`UtilityCost` (YAML): allocation basis or cost amount?~~ **Resolved:** per-unit allocation basis; modelled as CostAllocationRule + UnitAllocationValue.
4. ~~GDPR: are ID card number, place of birth and nationality needed?~~ **Resolved:** kept on Contact as optional sensitive fields (see Contact).
   Still open: the documented purpose of each field (record of processing activities) and how long the data is kept after a lease ends.
5. ~~§ 35a EStG: should statements show household-related services?~~ **Resolved:** yes; `Bill.householdServicesLaborCost` and the tenant's share per UtilityStatementLine.
6. ~~Heating costs (HeizkostenV)?~~ **Resolved:** initially per-unit amounts from the metering service are entered as ExternalCostShare; the program's own calculation (consumption share 50–70 % per property) is a later feature.
7. ~~Smoke detectors: apportionable?~~ **Resolved:** two cost types, maintenance (apportionable by default) and rental (not apportionable by default).
8. ~~New backend module `contacts`?~~ **Resolved:** ADR-008.
9. Owners' associations (WEG management): stays in Phase 6 until the scope is clarified; for now Ownership supports shares per unit, nothing more.

### Decisions for Phase 1 (2026-11-17)
10. **Sensitive contact fields** (`dateOfBirth`, `placeOfBirth`, `nationality`, `idCardNumber`) are visible to `ADMIN` and `MANAGER` only; the API does not return them to `ACCOUNTANT` and `READONLY`. *(Extended to `CLERK` by decision 71.)*
11. **Deleting contacts:** only possible while the contact is not referenced by any other entity. Anonymization after the retention period follows with the deletion concept (not built yet).
12. **Buildings for small landlords:** creating a property also creates a first building with the same address. The building level is shown in the UI only once a property has more than one building.
13. **Ownership shares:** shares that do not add up to 1/1 cause a warning, not an error (data entry is often incomplete).
14. **Addresses:** country field with default `DE`; the postal code check (5 digits) applies to Germany only.
15. **Photos and floor plans** come with the document storage (Phase 1, step 6) as a document category.
16. **Write permissions for master data:** `ADMIN` and `MANAGER` create and change; `ACCOUNTANT` and `READONLY` read only. *Changed by decision 71: CLERK writes master data too; own bank accounts and dunning settings belong to ADMIN and ACCOUNTANT.*
17. **Owners of the whole property and of single units** may be recorded side by side in one property (e.g. the house belongs to A, one apartment in it to B). Shares are checked separately for the whole property and for each unit with own owners. Shares are stored as entered (e.g. 50/100), sums are shown reduced.

### Decisions for Phase 2 (2026-11-18)
Questions Q1–Q19 of `requirements/phase-2.md`; details in requirements 005–010.
18. **Document storage** is implemented first in the Phase 2 run (requirement 005); dunning letters are stored as documents.
19. **Permissions:** leases and rent increases are master data (`ADMIN`, `MANAGER`); charges, payments, bank statement imports and dunning may also be changed by `ACCOUNTANT` (`Permissions.ACCOUNTING_WRITE`).
20. **VAT** on commercial leases is not supported in Phase 2; it follows before the DATEV export (Phase 5). *(Changed by decision 81: postponed until after Phase 5.)*
21. **Deposit cap** (§ 551 BGB): exceeding three monthly base rents of a residential lease is a warning, not an error. Instalments and deposit interest are not modelled. *Changed by decision 241: deposits can be paid in up to three instalments, and interest is entered yearly.*
22. **Deposit as receivable:** the agreed deposit becomes a charge of type `DEPOSIT`.
23. **Due date of the rent:** third working day of the month (Monday to Friday, without nationwide public holidays).
24. **Partial months:** monthly amount × days covered ÷ calendar days of the month, per component, rounded HALF_UP to cents.
25. **Retroactive changes** never change existing charges; the difference becomes a correction charge.
26. **Bank formats:** CAMT.053 and CSV with a column mapping saved per bank account.
27. **Own bank accounts** are master data of the organization; all transactions are imported, only incoming ones are matched in Phase 2.
28. **Order of allocation** without a tenant's determination: fees first, then the oldest due charge; within the same due date base rent before other components.
29. **Automatic matching** only for unambiguous lease and amount; everything else is a suggestion. Overpayments are credit on the lease.
30. **Dunning:** three levels with configurable fee (default 0 €), deadline (default 14 days), minimum amount and grace days; no default interest. Approval creates a PDF letter that the user sends by post.
31. **Arrears relevant for termination** (§ 543 (2) no. 3 BGB) are shown as a hint only.
32. **Rent adjustments:** stepped, index and comparative rent; no modernization increases, cost rent or rent cap. Index values are maintained manually per organization; capping limit 20 % or 15 % per property; the comparative rent is entered as justification.
33. **Rent increase letters** follow with the form letters in Phase 4; Phase 2 computes and records increases.
34. **Accounting start** (added during implementation of requirement 007): an organization can set the month from which charges are generated, so leases recorded long after their start do not show years of fictitious arrears. Empty means from the start of each lease.

### Decisions for Phase 3 (2026-11-18)
Questions Q1–Q16 of `requirements/phase-3.md`; details in requirements 011–016.
35. **Cost types:** every organization starts with the catalogue of § 2 BetrKV; own types can be added, renamed and deactivated. Whether a cost type is agreed in the lease is not checked.
36. **Allocation keys:** area, persons (person-days), units, consumption, co-ownership share, direct; default per cost type, overridable per property; no deviating keys per lease.
37. **Participating units:** apartments and commercial units by default; parking spaces, garages and cellars only if chosen; a rule can be restricted to residential or commercial units; no automatic pre-deduction.
38. **Period allocation of bills:** service period principle, by days; bills without service period count with their invoice date.
39. **Mid-year changes:** by days or person-days; consumption from move-in/move-out readings, otherwise estimated by days with a warning.
40. **Vacancy** is borne by the owner; with the persons key a vacant unit counts as one person.
41. **Heating and hot water:** amounts of the metering service are entered by hand per unit and occupant period.
42. **Billing period:** any 12 months, default calendar year.
43. **Statements** for leases with prepayments (residential and commercial); none for flat rates.
44. **Balance:** additional payment as charge due 30 days after sending; credit as negative charge set off against the next rents.
45. **Prepayment adjustment:** proposal = costs ÷ 12, rounded up to whole euros, applied from the month after next following sending if accepted.
46. **Rounding** per line HALF_UP; total = sum of lines; no redistribution of rounding differences.
47. **Corrections** create a new version; the difference becomes a correction charge.
48. **Deadline:** overview with warning three months before; after the deadline no additional payment is charged for residential leases.
49. **Outgoing payments** can be linked to bills, with suggestions by amount and IBAN.
50. **Meter calibration** is only marked; tasks follow in Phase 4.

### Decisions for Phase 4 (2026-11-19)
Questions Q1–Q19 of `requirements/phase-4.md`; details in requirements 017–021.
51. **Generated tasks** (daily job, idempotent): statement deadline three months before, meter calibration three months before, component maintenance on the due date (shown 30 days before), lease end one month before, consent deadline of a declared rent increase on the deadline, end of the subsidy binding six months before; closed automatically when the reason is gone. Lead times are fixed for now.
52. **Permissions:** tasks for everyone except `READONLY`; tickets, components, handover protocols and letter templates `ADMIN` and `MANAGER`; letters and emails also `ACCOUNTANT`; sender settings `ADMIN`. *Extended to CLERK by decision 71.*
53. **Tasks** have one optional assignee; generated tasks are unassigned; notification only in the app. *Changed by decisions 380 and 382: due and overdue tasks are also sent by email (immediately or as a daily summary).*
54. **Recurrence** only for component maintenance (next task from the completion date).
55. **Components** of buildings and units with maintenance interval and warranty are introduced.
56. **Ticket status:** NEW, IN_PROGRESS, WAITING, DONE, CANCELLED with full history.
57. **Tickets** are recorded by users; the reporting contact is optional (tenant self-service in Phase 6).
58. **Contractor orders** from the template "contractor order" (letter or email) with optional cost limit; contractor invoices are bills linked to the ticket.
59. **Letter templates:** plain text with whitelisted placeholders, rendered into a fixed layout (ADR-015); editable per organization with preview.
60. **Shipped templates:** general letters to tenant and contact, appointment notice, contractor order, landlord confirmation (§ 19 BMG), rent increase letters (index, comparative rent), move-in confirmation. *Changed by decision 177: the landlord confirmation is a document template; the letter template was removed.*
61. **Email server:** one SMTP relay per installation; sender name and reply-to per organization (ADR-014).
62. **Email dispatch** for letters, statements, dunning letters, rent increases, protocols and contractor orders as PDF attachment; never for written-form declarations; all current tenants of a lease as recipients.
63. **Archiving:** every letter as PDF document; emails with time, recipients and delivery status; no tracking.
64. **Serial letters** to all or selected current leases of a property, as PDF or emails.
65. **Handover protocol content:** participants, rooms with items (OK/defect, note, photos), meter readings of all meters, keys, remarks, forwarding address at move-out; default rooms by unit type.
66. **Signatures** on screen or on paper (upload); completed protocols are read-only.
67. **Protocol effects:** lease dates (`handoverOfKeysDate`, `moveInDate`, `moveOutDate`, `keyReturnDate`), MOVE_IN/MOVE_OUT readings, forwarding address; move-out defects can become tickets; no deposit settlement.
68. **Dashboard figures:** vacancy (units, area, lost base rent), open items, payments to check, tickets, tasks, deadlines of the next 60 days, each linked to its list, optional property filter.
69. **One dashboard for all roles.**

### Decisions for Phase 5 (2026-11-19)
Questions Q1–Q19 of `requirements/phase-5.md`; details in requirements 022–026.
70. **Roles:** ADMIN, MANAGER, CLERK (new: prepares, does not approve), ACCOUNTANT, READONLY; several roles per user add up.
71. **Permission matrix** of requirement 022: approvals (declare rent increases and record consent, approve dunning, finalize and send utility and owner statements, DATEV export, bulk runs) for ADMIN and MANAGER, in accounting matters also ACCOUNTANT; CLERK also sees sensitive contact fields.
72. **Joining:** email invitation with a link valid 7 days; self-registration in Keycloak with email verification; no Keycloak admin credentials in the application.
73. **Leaving:** users are deactivated, never deleted; effective within one minute; the last administrator stays.
74. **Responsible user per property** for the filter "my properties" and generated tasks; no access restriction by property.
75. **Owner statements** on cash basis for a month, quarter or year; later bookings of a finalized period appear as corrections in the next statement.
76. **Unit owners** get the income and unit-scoped bills of their units; common costs go to the whole-property owners; shares on the booking date of each item; common costs of unit owners follow with WEG management (Phase 6). *Open point settled by decision 115: the house money of a unit let by the management is an expense of the owner statement.*
77. **Owner payouts** are outgoing payments linked to owner and property by hand (suggestion by IBAN); no SEPA files.
78. **Management fee:** net monthly fee per unit type and property, vacant units included, 19 % VAT on top; special fees as bills of the management company.
79. **Owner report** as appendix of the statement PDF: rent roll, vacancy, arrears, open tickets, lease ends of the next six months.
80. **DATEV clients:** one per organization by default, or one per owner (group) with its properties; a test import by the tax advisor confirms the format.
81. **VAT on commercial leases** is postponed until after Phase 5; the DATEV export has no tax keys and warns about commercial leases.
82. **DATEV postings** on accrual basis with a debtor per lease and a creditor per vendor; no shipped default accounts.
83. **Repeat DATEV exports** are allowed with a warning and a list of late postings; locking happens in DATEV.
84. **Audit log** of all business tables plus events, readable by ADMIN only (also as history tabs). *Readers: replaced by decision 136 (Phase 8).*
85. **Masking in the audit log:** sensitive contact fields as "changed", IBANs with the last four characters, long texts with their length; contacts listed by number.
86. **Audit log retention:** 10 years, then deleted automatically; anonymized with the contact under the deletion concept (not built yet).
87. **Bulk runs:** preview first, then background processing item by item with stop, retry and a task on completion; at most 1,000 items.
88. **Bulk scope:** index and comparative rent increases (creation, letters, receipt), utility statements (create and calculate, finalize, letters, sending) and acceptance of proposed prepayments.

### Decisions for Phase 6 (2026-11-19)
Questions Q1–Q28 of `requirements/phase-6.md`; details in requirements 027–032.
89. **Portal accounts** (ADR-019): one account per contact, separate from staff users; created by email invitation (30 days) or access code in a letter (90 days); one login can be tenant and owner; deactivated by staff or automatically 6 months after the last lease or ownership ended.
90. **Portal permissions:** `PORTAL_INVITE` (ADMIN, MANAGER, CLERK) invites, creates codes and shares documents; `PORTAL_ADMIN` (ADMIN, MANAGER) deactivates accounts.
91. **Tenant portal content:** own leases (current and ended), rent account without internal notes, utility statements, shared documents, own damage reports.
92. **Document sharing:** explicit flag; documents generated for the tenant (letters incl. dunning, statements, protocols, rent increase declarations) are shared automatically when sent.
93. **Damage reports** become tickets (source PORTAL, status NEW) with up to 5 photos; the tenant sees status and comments marked "visible to reporter" and may add comments and photos while open.
94. **Contact data in the portal:** phone and notification email are changed directly (audited); name, address and bank changes create a task for the responsible user.
95. **Portal notifications:** email with link only (no content) on shared documents and ticket status changes; can be switched off.
96. **Heating systems:** central heating with heat cost allocators or heat meters and hot water meters; combined systems split by the hot water heat meter, otherwise by the § 9 (2) formula with a warning; no per-flat gas heating or district heating rules.
97. **Consumption share** 50–70 % per property and cost type, default 70 %; the rest by heated area (unit area unless entered).
98. **Fuel costs:** gas, electricity, district heating by bills of the period; oil and pellets by stock, first-in-first-out.
99. **Tenant change (§ 9b):** interim reading required (handover protocol readings used); area shares by degree days (heating) and days (hot water); without interim reading the whole share is split this way with a warning.
100. **Estimates (§ 9a):** estimated readings with reason; more than 25 % of heated area estimated → allocation by area only with a warning.
101. **CO₂ cost split** by the ten-step model for residential leases with gas, oil or pellets, 50 : 50 for commercial leases; the landlord share is deducted in the tenant statement and shown in the owner statement.
102. **Heating not included:** monthly consumption information (§ 6a), rating factors, metering service imports, the tenant's 15 % cut.
103. **WEG community:** property marked as condominium with community, own bank accounts, total shares and MEA per unit; rental management of single units keeps working.
104. **Allocation keys** per cost type: MEA (default), units, area, consumption, direct; changes valid from a date with their resolution.
105. **Budget and house money:** calendar-year budget per cost type with key, management fee and reserve contributions; monthly house money due on the 3rd working day; continues after the year only if resolved, otherwise a task reminds the manager.
106. **Unit accounts** (ADR-020): house money, special levies and settlements are charges on a unit account per unit and owner period (reference W-000001), matched and dunned with the existing functions; an owner change splits the account at the transfer date, arrears stay.
107. **Special levies:** resolved amount split by key, due on a date, charged to the current owners.
108. **WEG annual statement:** cash basis of the community accounts per calendar year, heating by HeizkostenV; settlement = allocated costs − advances due; individual statements show the apportionable share and § 35a labour costs.
109. **Reserves and asset report:** contributions allocated as due, withdrawals by resolution not allocated; asset report with reserves, bank balances, open claims and open liabilities.
110. **Owner change in the statement:** the owner at the time of the resolution owes the settlement; the former owner's advances are shown for information.
111. **Meetings and votes:** invitation in text form at least 3 weeks before (warning otherwise); simple, qualified (§ 21 (2)) or unanimous majority per item; voting principle per community (head by default, unit or share); joint owners vote together; abstentions not counted; proxies in text form.
112. **Minutes and register:** minutes PDF generated, signed outside the program and uploaded; every resolution enters the register with a consecutive number per community, annotated but never deleted; owners of the same community see minutes and register with names.
113. **Written resolutions:** all owners must consent, or a majority if a prior resolution allows it.
114. **Advisory board:** owner members with chair and term; they see the community's bills in the portal.
115. **Rental owners in a WEG:** house money of a unit let by the management is an expense of the owner statement.
116. **Owner portal content:** rental owners see properties, units, owner statements, shared documents and ticket status; WEG owners see unit accounts, budget, individual statements, invitations, minutes, register and shared community documents; advisory board members additionally the bills.

### Decisions for Phase 7 (2026-11-20)
Questions Q1–Q10 of `requirements/phase-7.md`; details in requirements 033–041.
117. **Portal help:** the tenant and owner portals have their own help tab showing only what is relevant to the person (tenant, rental owner, WEG owner, advisory board member); staff chapters and release notes are not shown there.
118. **Context help:** a "?" button on each main page opens the matching help section.
119. **Search:** full-text search in the help of the current language, in the browser.
120. **Screenshots** in German and English, generated by script from the demo data and cropped to the relevant part.
121. **Legal references** are named with a short explanation and the hint that the help is not legal advice.
122. **Access:** the help is shown only after login, inside the application.
123. **Depth:** every function and every rule a user can run into, including the special cases and decisions of all phases; no technical internals; decision numbers only in hidden comments.
124. **Enforcing updates:** a CI check fails pull requests that change pages or UI texts without changing the help, unless labelled `no-docs`.
125. **What's new:** a release notes page (staff) with one entry per phase for Phases 0–7 and one per user-visible change from then on; an interactive tour is noted for later; videos, a PDF manual, further languages and a public help site are not included. *Changed by decision 579: one "Initial release" entry covers everything before the first public release; after that one section per release, written only when the release is made (changed 2026-12-23), with new features and noticeable changes, never bug fixes.*
126. **Findings while documenting:** small fixes in separate pull requests during the phase run; changes of behaviour or open domain questions stop the run.
127. **Prepayments before the accounting start** (finding of Phase 7, 2026-11-20): months of a statement period before the accounting start have no charges, so the utility statement counts the prepayments agreed in the lease for them (computed like charges, partial months by days); months that do have prepayment charges are not counted twice. The check of the run shows a hint per lease.
128. **Document list** (finding of Phase 7, 2026-11-20): the menu entry "Documents" lists all documents of the organization with search and filters; uploading stays on the records (requirement 005).
129. **Input formats** (2026-11-20, ADR-023): phone numbers are checked with Google's libphonenumber and stored in the international format ("+49 30 1234567"); numbers without country code are German. Existing numbers were converted once; invalid ones stay unchanged until the record is edited, then they must be corrected. Email addresses need a domain with a top-level domain; first and last names consist of letters with spaces, hyphens, apostrophes or dots; house numbers start with a digit; ID card numbers have 5–20 letters and digits (spaces removed, upper case); dates of birth are not before 1900; BICs have 8 or 11 characters. Frontend and backend check the same rules.
130. **Selection lists** (2026-11-20): the contact form offers salutation, academic title, nationality and country from lists. Per organization, administrators and property managers choose the offered salutations (Mr, Ms, Diverse, No salutation – new: Diverse), the titles (default Dr., Prof., Prof. Dr., Dipl.-Ing.) and the frequent countries shown first (default DE, AT, CH; all ISO 3166-1 countries follow by name); permission `SELECTION_LISTS_WRITE`. The lists steer only the form: stored values outside a list are kept and offered for that record. Letters greet Mr/Ms with "Sehr geehrter Herr / Sehr geehrte Frau" and the last name, Diverse and no salutation with "Guten Tag" and the full name (before: "Sehr geehrte Damen und Herren"), companies with "Sehr geehrte Damen und Herren".

### Decisions for Phase 8 (2026-11-25)
Questions Q1–Q20 of `requirements/phase-8.md`; details in requirements 042–052.
131. **List filters:** every list gets one filter bar (compact search, filter chips, reset) with the filters and sortable columns of requirement 043; search, filters, sorting and page are kept in the URL; no saved filter presets.
132. **Detail tabs:** lease, property and contact pages are grouped in tabs as in requirement 044; the open tab is part of the URL; header and warnings stay above the tabs. *Changed by decision 356: five tab groups with sub-tabs; the history is a button in the header.*
133. **Contact types:** derived from the data – tenant (current or future lease), former tenant, owner, service provider (flag with trade, or vendor of a bill / contractor of a ticket), portal user – plus person/company; trades are a selection list.
134. **Contact import:** CSV or Excel up to 5,000 rows with column mapping, the validation of the form and a duplicate check (email; name and date of birth; company name); valid rows are imported, invalid rows listed; no bank accounts.
135. **Contact export:** CSV or Excel of the filtered list by ADMIN and MANAGER (`CONTACT_EXPORT`); sensitive fields only with permission and explicit choice; every export is an audit event; no bank accounts.
136. **Change history** (replaces decision 84): ADMIN and MANAGER read the audit log and the history tabs; CLERK, ACCOUNTANT and READONLY see "created / last changed by … on …" on detail pages; tenants and owners never see change information.
137. **Document types:** new categories housing entitlement certificate (WBS), certificate, energy certificate, insurance policy, protocol; generated handover protocols and meeting minutes move to "protocol".
138. **Validity:** documents can have a "valid until" date; energy certificates and insurance policies create a renewal task 60 days before expiry, WBS do not.
139. **WBS details:** holder, issuing authority, issue date, valid until, household size, permitted rooms and/or m², type; visible only with `PERSONAL_DATA_READ`; kept like the contact's other personal data.
140. **WBS check date:** the WBS must be valid on the contract date of the lease, or on the lease start without contract date.
141. **WBS check:** for leases starting while the unit is subsidized: a valid WBS of at least one party, household size at least the persons of the lease, unit not larger than permitted; failures are warnings with a task, never a block.
142. **Exemption:** an exemption by the housing office is recorded on the lease with date, reason and optional document and removes the warnings.
143. **End of the binding:** after the binding date the unit shows "confirmation pending"; one confirmation by ADMIN or MANAGER (`SUBSIDY_CONFIRM`) or by a current owner of the unit in the owner portal ends the binding or extends it to a new date; the ended binding stays visible with who and when.
144. **Informing the other side:** an owner's confirmation creates a task for the responsible user; a staff confirmation sends owners with portal access an email notification (link only).
145. **Pictures:** pictures of properties and units have a type (exterior, interior, floor plan, condition, damage, fittings, meter, other; extendable as selection list), thumbnails and one cover picture each; JPEG, PNG, WebP, HEIC up to 20 MB; GPS metadata removed; handover and ticket photos appear in their unit's gallery. HEIC is converted to JPEG by the device when a picture is chosen (the server cannot decode it with an allowed library; requirement 049).
146. **License:** AGPL-3.0-only (decisions 258 and 305). Third-party notices in the repository and on a "Licenses" page in the application.
147. **Forbidden licenses:** GPL without exception, AGPL libraries, SSPL, BUSL/Commons Clause and unknown licenses fail the check; LGPL, MPL, EPL, CDDL are allowed as unmodified libraries. Exception with reason: Liquibase 5 (Functional Source License 1.1, Apache 2.0 after two years), listed in `backend/config/licenses/README.md`; confirmed by the owner on 2026-11-27, as Property Management does not compete with Liquibase. *Changed by decision 285: Liquibase 4.33 (Apache 2.0) replaces Liquibase 5, so the exception is gone.*
148. **CI split:** jobs per step and test kind with a test report check; verified locally until GitHub Actions is available again at the beginning of December 2026, then in a full run.
149. **Tour:** a staff tour and a portal tour with driver.js, offered once after the first login (remembered on the server), restartable from the help and the user menu; every start uses the steps and placement of the current display (phone, tablet, desktop). Demo users are not marked as seen; tests switch the offer off in the browser storage (requirement 052). *Changed by decision 370: the staff tour is one start tour through all main pages.*
150. **Cost rent:** the maximum rent check and a cost rent calculator for subsidized apartments stay under "Later".
151. **Dark mode** (added 2026-11-25, requirement 053): staff and portal follow the system setting by default; users choose System, Light or Dark in the menu, remembered in the browser; signature pad, PDFs, printouts and help screenshots stay light.

### Decisions for Phase 9 (2026-11-27)
Questions Q1–Q14 of `requirements/phase-9.md`; details in requirements 054–057.
152. **Template permissions:** letter layout, image library and document templates only ADMIN (`TEMPLATE_DESIGN`); letter text templates ADMIN and MANAGER (`TEMPLATE_WRITE`, decision 52); viewing templates and previews with `LETTER_WRITE`.
153. **Letter texts:** templates of single and serial letters keep the plain format of ADR-015 (`{{placeholder}}`, paragraphs, `**bold**`) and are edited per letter; the frame and the special documents are HTML templates in the restricted template language (ADR-027).
154. **Layout:** one layout per organization (also for WEG letters) – letterhead with logo, sender line and DIN 5008 address field on the first page, small header on following pages, footer with company details and "Page x of y" on every page, fold and punch marks optional; edited as form or as HTML/CSS.
155. **Images:** logo and up to 20 images per organization, PNG or JPEG, at most 1 MB each and 5 MB in total, referenced by name; no external URLs; images used by a template cannot be deleted.
156. **Template types:** every generated PDF (letter frame, dunning letter, utility statement, owner statement and report, WEG unit and community statements, meeting invitation, minutes, resolution register, handover protocol) and every email (staff and portal invitation, portal notifications, accompanying texts) is a template; exports (CSV, Excel, DATEV) are not.
157. **Required content:** templates of types with legally required content (utility statement: costs, keys, share, prepayments, balance; dunning letter: open items, total, deadline; meeting invitation: agenda; …) cannot be saved without the variables carrying it.
158. **Shipped updates:** an own copy stays in use when the shipped template changes; the list shows "newer shipped version available" with comparison and reset; no automatic merge.
159. **History and faults:** template changes are recorded in the audit log; generated documents stay archived as PDF; a template that fails when a document is generated stops that document (and a bulk run before it starts) with a clear message and a task for administrators – no silent fallback.
160. **Editor:** CodeMirror 6, loaded lazily, with highlighting, variable completion, check markers and preview (example data or a chosen record); read-only on phones.
161. **Languages:** German and English; organization language (default German) for contacts without their own setting and staff invitations; correspondence language per contact in the form, import/export and the portal profile; existing contacts keep the organization language.
162. **Several recipients:** a letter to several parties uses the language of the first party; differing languages are pointed out in the preview; serial letters and bulk runs decide per letter.
163. **Sending in one language:** the preview switches between German and English; only the chosen language is created, archived and sent; for English letters "Attach German version" (off by default) adds and archives the German PDF.
164. **English style:** British English; dates "15 January 2027" in text and "15/01/2027" in tables; amounts "€1,234.56"; salutations "Dear Ms …", "Dear Dr …", "Dear <full name>" (diverse or none), "Dear Sir or Madam"; key German legal terms once in brackets.
165. **English texts:** written by Claude, not legally reviewed; the help recommends a native-speaker review before the first real use.

### Decisions for Phase 10 (2026-11-27)
Questions Q1–Q29 of `requirements/phase-10.md`, all recommendations confirmed; details in requirements 058–063.
166. **Unit page:** every unit has a page with overview (master data, cover picture, subsidy binding, allocation values, current owners, current lease with rent per m², vacancy, WEG unit account) and tabs for leases with vacancy periods, meters and components, pictures, tickets and tasks, documents, processes and history (ADMIN, MANAGER). *Changed by decision 356: the tabs are grouped into five groups, and the history is a button in the header.*
167. **Unit page in the owner portal:** master data, shared pictures, own share, let or vacant since, ticket status and shared documents – no tenant names.
168. **Request types:** tenants: contact data, co-resident, sublease, landlord confirmation, meter readings, other; owners: contact data and other; no portal for guarantors.
169. **Request status:** submitted → in review ⇄ waiting for the requester → approved or rejected; withdrawable while open; decided requests are final.
170. **Request messages:** messages on both sides, internal staff notes never shown in the portal; an answer is required for rejections.
171. **Deciding requests:** ADMIN, MANAGER, CLERK (`REQUEST_DECIDE`); sublease permissions only ADMIN and MANAGER; the review task goes to the property's responsible user.
172. **Request limits:** 10 requests per contact and day, 5 attachments, one open co-resident, sublease or landlord confirmation request per lease.
173. **Contact data change:** name (with optional proof), postal address (owners, commercial tenants), forwarding address, bank account; applied on approval; phone, email and language stay direct changes.
174. **Co-residents:** reported with name, relationship and date; approval records the occupant and a new occupancy period; partners, other relatives and others need permission (§ 540 BGB, claim under § 553 BGB) and get a permission letter.
175. **No date of birth** for co-residents (data minimization).
176. **Sublease permission:** scope, subtenant, period, reason, furnished; permission or refusal letter, stored on the lease with a reminder before its end; a surcharge only by a link to a new rent term.
177. **Landlord confirmation:** a document template with the required content of § 19 (3) BMG, requested in the portal or created by staff, archived and shared; a task 14 days after the move-in; the old letter template is replaced.
178. **Landlord in the confirmation:** the owners of the unit or property, represented by the organization; an organization owning its property is landlord and owner; several owners are all named.
179. **Meters for tenants:** meters of the leased units of current leases, except meters "read by the metering service".
180. **Reading photo** is required.
181. **Plausibility:** future dates, dates before the lease or the last reading, lower values and too many decimals are refused; a daily consumption above 2.0 or below 0.5 times that between the last two approved readings is a warning the tenant confirms.
182. **Approval of readings:** per meter or "approve all plausible"; staff may correct the value with a note; stored with reader type "Tenant (portal)", photo and request; rejections need a reason.
183. **Reading requests** per property or building with reading date, deadline and reason; email and portal notice; progress per unit; one reminder after the deadline.
184. **Shipped process templates:** new letting, termination and move-out, dunning, rent increase, utility statement, repair, annual inspection, recording repair needs, meter reading, shut-off valves (steps as in requirement 062); editable by ADMIN and MANAGER with reset.
185. **Starting processes:** by hand with suggestions (new lease, end date entered, high-priority ticket); yearly or half-yearly schedules per property start 30 days before the date.
186. **Steps:** ordered, doable at any time unless "waits for the previous step"; optional steps skippable with reason; deadlines in calendar days from a reference date; assignee responsible user, starter, fixed user or nobody; no conditions or branches.
187. **Automatic completion** when the linked function is used for the process object; always also by hand; a process is done when all steps are done or skipped, cancellable with reason.
188. **Shut-off valves** every six months, adjustable per property.
189. **Dates of a sale:** contract date, transfer of benefits and burdens (ownerships change: seller until the day before, buyer from the day; owner statements and unit accounts split there) and the land register date, which starts the tenant information (§ 566 BGB).
190. **Tenants at a sale:** letter "Change of landlord" after the land register entry; deposit passed on (§ 566a BGB) as a step; leases, accounts and payment references unchanged.
191. **Utility statements around a sale:** ended periods for the seller, the running period as a whole for the buyer; no split, only a hint.
192. **WEG sale:** administrator consent step (§ 12 WEG) only if the community requires it; buyer portal step; arrears stay with the seller's account (decision 106), later settlements with the buyer (decision 110).
193. **Partial sales:** co-owner shares, several units at once, whole property; the organization may be the seller.
194. **Pre-emption right (§ 577 BGB):** the sale wizard asks "first sale after division?" for let units and adds a step to inform the tenant; no legal check.

### Decisions for Phase 11 (2026-11-27)
Questions Q1–Q24 of `requirements/phase-11.md`, all recommendations confirmed; details in requirements 064 and 065.
195. **Jurisdiction:** follows from the country of the property address – `DE`, `AT`, `CH`, otherwise `OTHER`; no own field; buildings lie in the country of their property.
196. **Other countries** behave like the framework: no legal automatics, warnings.
197. **Changing the country** of a property with leases is allowed after a confirmation that lists what changes; nothing already created is changed.
198. **Rent due date** in the framework: the first day of the month.
199. **Rent increases** in AT/CH: no wizard; rent changes are entered as rent terms; the capping limit is hidden.
200. **Utility statements** in AT/CH: calculation and letter as in Germany, without deadline, exclusion of arrears and § 35a section, with a warning.
201. **Heating costs** in AT/CH: free consumption share 0–100 %, no CO₂ split, warning.
202. **German legal references** in letters and documents for AT/CH properties: a warning before sending and before bulk runs; sending stays possible.
203. **Sublease letters** in AT/CH: available with that warning.
204. **Landlord confirmation (§ 19 BMG):** not offered for AT/CH; the portal request type is hidden there.
205. **WEG outside Germany:** house money, meetings and statements work; no invitation period check; warning on statements.
206. **Display:** a chip with the country in the property header ("Austria – framework"), hint lines on unit and lease pages, warnings at the affected functions.
207. **No organization country:** everything follows the property.
208. **Lease contracts** are generated by users with `LETTER_WRITE` and `PERSONAL_DATA_READ` (ADMIN, MANAGER, CLERK).
209. **German contract text:** a shipped sample written from the statutory rules, avoiding clauses courts regularly strike down, marked "sample, not legal advice – have it checked before first use"; organizations change or replace it.
210. **Austria and Switzerland:** framework templates with structure and variables and a notice "no legally checked text", until a domain source exists.
211. **Optional clauses (Germany):** cosmetic repairs (only if renovated), small repairs with organization-set limits, pets (no general ban), fixed term with reason (only with end date), mutual waiver of termination up to four years (not with fixed term), index and stepped rent from the rent type, garden, house rules, satellite/cable.
212. **Condition description** in the contract wizard (renovated/partly/not, text, equipment from the unit's components, keys); the move-in handover protocol stays separate and is attached if it exists.
213. **Landlord in the contract:** the owners of the unit or property, represented by the organization (contact person: the property's responsible user), as decision 178.
214. **Contract language:** the template's language (German for DE, AT, CH); for English-speaking tenants an English convenience translation can be added ("the German version prevails").
215. **Residential leases only;** commercial leases get no contract template in this phase.
216. **Signing** on paper; the user records "signed on" (sets the contract date if empty) and can upload the signed scan; no electronic signature.
217. **Regenerating** creates a new version until signed; afterwards only an addendum letter.
218. **Attachments:** house rules (new document category `HOUSE_RULES`), energy certificate, move-in handover protocol, operating cost list, appended to the PDF.

### Decisions for Phases 12 and 13 (2026-11-28)
Questions of the conversation of 2026-11-28 (V, A, F, N, R, D), all recommendations confirmed with the changes in 220–222 and 233; details in requirements 066–079.
219. **Order:** two new phases before the self-hosting package: Phase 12 "Reports and landlord finances", Phase 13 "Statements, users and developer documentation"; the self-hosting package becomes Phase 14. Implementation without a separate approval of the documents.
220. **Due date per lease:** third working day (Germany) or first of the month (elsewhere) preselected; changeable to working day 1–10, day of the month 1–28 or last day; applies to rent charges of months not yet due; existing leases keep the jurisdiction default.
221. **Missing rent:** a charge counts as missing when unpaid after its due date plus a number of days set per organization (0–15, default 3); the same rule for the tenant portal, the dashboard, the open items list and the reports; dunning keeps its own grace days.
222. **Tenant portal:** missing rent is shown on the home page and in the rent account with month, amount and due date; an unassigned payment is shown as "being assigned".
223. **Reports:** a menu "Reports" with the pages Letting, Rents and arrears, Costs, Finances; two charts on the dashboard.
224. **Report permissions:** all staff roles see the reports; exports need `REPORT_EXPORT` (ADMIN, MANAGER, ACCOUNTANT) and are logged in the audit log.
225. **Dates:** rents as expected (charges) and received (payments); income, expenses and tax by payment date; cost development by service period.
226. **Expense groups:** shipped cost types for costs not passed on (maintenance, modernization, management, insurance, bank charges, legal and advice, travel, other), each with an expense group and a tax category; they can never be apportionable; repair cost reports use the group "Maintenance".
227. **Costs per let unit** from final utility statements, compared between units and years; no external comparison values.
228. **Tenure and turnover:** average tenure of ended and running leases, move-outs per year, turnover rate (move-outs ÷ apartments and commercial units at the start of the year), average vacancy days between leases.
229. **Vacancy history:** monthly vacancy rate by area and lost base rent, default 24 months.
230. **Rent roll:** per unit base rent, prepayments, other components, total (warm rent), base rent per m², last rent change; sums per property.
231. **Expected and received rent:** per month received in time, received late, missing; matrix lease × month; arrears by age bands up to 30, 31–60, 61–90, over 90 days.
232. **Exports:** Excel and CSV of reports and lists, charts as PNG, printing via the browser; no PDF report.
233. **Owner portal charts** in this phase (change of the recommendation): income and expenses, vacancy, costs per unit for the owner's units and share; switchable per organization, default on.
234. **WEG:** reports cover rental management; for WEG properties only bills count in the cost development.
235. **Loans** per property (shares for several properties) and owner: annuity, repayment or bullet loan; plan calculated monthly (30/360); special repayments, rate changes and debt corrections as events; bank payments assignable as a check; task six months before the fixed interest ends.
236. **Finance permissions:** loans written with `ACCOUNTING_WRITE`; loans, tax overview and finance report read with the new `FINANCE_READ` (ADMIN, MANAGER, ACCOUNTANT, READONLY); CLERK sees no financing data.
237. **Tax overview:** per property in Germany, owner and year by the inflow/outflow principle, grouped with the labels of the Anlage V without line numbers; Excel export; marked "no tax advice".
238. **Co-owners:** property amounts split by ownership shares; loans belong to their owner.
239. **Depreciation:** linear, rate suggested from the year of completion (2.5 % before 1925, 2 % from 1925, 3 % from 2023), rate and basis changeable; no degressive or special depreciation.
240. **Spreading maintenance** per bill over 2–5 years (§ 82b EStDV).
241. **Deposits:** up to three instalments as charges; interest entered yearly by hand; overview of all deposits; settlement at move-out with offsetting of open items, other deductions, a retention for the pending utility statement and a letter; guarantees and sureties without money.
242. **Statement positions:** cost types with the same key grouped into named, ordered positions; default in the settings, own positions per property as a copy; final statements keep their position names.
243. **Mixed allocation key:** two or three parts (area, persons, units, co-ownership share, consumption) with percentages; each part rounded per lease.
244. **Statement layout** as shown in the mock-up of 2026-11-28: result first, one line per position with the calculation and the previous year, heating page, § 35a page, explanations.
245. **Plausibility checks:** change per cost type (25 %), missing cost type, possible duplicate bill (same vendor and amount within 7 days, or same invoice number), change per lease (30 %), prepayment coverage (70–130 %), consumption outlier (factor 2.0 / 0.3), persons missing; warnings only, can be marked as checked; thresholds per organization.
246. **Roles:** combining roles is already possible; an "All roles" shortcut is added; no per-user permission matrix, no restriction to properties, no custom roles.
247. **Developer documentation** in `docs/developer/` with ER diagrams generated from the schema, sequence diagrams, an API guide and `.http` files with a dev-realm token client; no Postman collection.
248. **House rules** per property from a sample template with a form, versioned as documents of the category "House rules", preselected as lease contract attachment, the current version shown to the tenants of the property in the portal.
249. **Self-hosting images** are private in GHCR for now; installations pull them with a read-only token. Public images may follow. *Superseded: the images are public since the publication on 2026-12-12 (requirements 101 and 201).*
250. **Versions** are calendar versions `YYYY.MM.N`, marked `-alpha.N` for now (e.g. `2026.12.0-alpha.1`); releases only on request; no `latest` tag.
251. **Installation:** one hostname with Keycloak under `/auth`, the Keycloak console only from the local network, self-registration with email verification, one organization per installation, TLS modes `caddy` and `external`, the first organization and administrator from `setup.sh` with an emailed invitation.
252. **Backups:** pgBackRest to S3, SFTP or a share of another device; 4 full backups (about five weeks), full on Sunday 02:00, differential daily, WAL continuously, document copy every 5 minutes, monthly restore test; `BACKUP_TARGET=none` only with a permanent warning; the key shown once and confirmed.
253. **Backup status** for all active administrators of a self-hosted installation; warnings as a task and by email (start, daily reminder, solved).
254. **Updates:** rollback only by point-in-time restore to the restore point of `update.sh`; no update check in the application until the images are public. *The images are public since 2026-12-12 (requirements 101 and 201); an update check is not built yet.*
255. **Testing the package** in a Linux VM and on a test installation on a NAS (x86_64) over SSH; handbook de/en in `infra/self-hosting/`.
256. **Deletion concept – backups** (requirement 082): deleted data leaves the backups after at most five weeks. Database backups expire with the fourth-oldest full backup, deleted documents are kept in `deleted/<time>` for (full backups + 1) weeks and then removed. The document copy is encrypted with the backup key like the database repository (rclone crypt), so the target never holds readable personal data.
257. **Plan of 2026-11-29:** Phases 15 (website, quality, usability), 16 (communication and data) and 17 (distribution); listings and cost rent as investigations first.
258. **Open source:** AGPL-3.0-only; the repository is published after a longer test phase (on 2026-12-12); contributions come with a CLA (decision 305); the license checks reject licenses incompatible with AGPL-3.0.
259. **Website:** static site in `website/` (de/en), local until a host is named; imprint of the maintainer (address on the imprint page of the website), `opentenancy@outlook.de`; free to use, support and change requests on time and material (changed by decision 581: a hobby project, support as time allows), donations later; download as placeholder until the publication; a pull request with a new "What's new" entry updates the website or has the label `no-website`. Changed by decision 654 (ADR-065): the website has its own repository `fabberner/OpenTenancyWebsite`; the pull request links one of the website repository or has the label `no-website`.
260. **Login:** no application shell before the login; a Keycloak login theme in the look of the application without external fonts.
261. **UI language** stored per user (null = organization language); for portal users the correspondence language of the contact is the portal language; Keycloak gets the language (`ui_locales`, user locale).
262. **Reports:** all four tabs and the owner portal charts in the style of the dashboard with one chart theme; the design draft is approved first.
263. **Security analysis:** critical and high findings are fixed in Phase 15; medium and low findings are reported in `docs/security/` and become roadmap items.
264. **Security scans** (dependencies, images, secrets) permanently in CI; critical findings fail the build.
265. **E2E tests:** gap analysis with missing flows, portal on phone size, Firefox and WebKit for the core flows, axe accessibility checks; no pixel comparisons.
266. **Release pipeline:** checked locally in Phase 15; the first real run is the first alpha release in the public repository.
267. **Document dispatch:** to individual contacts or all tenants or owners of a property, each recipient sees only their own; email notice without attachment; read confirmation; tags from a selection list; no reply; withdrawable (stays listed as withdrawn).
268. **Contact notes:** calls, emails and conversations at property, unit, tenant, owner and lease; emails entered or uploaded as `.eml`, no IMAP for now; one timeline per object with letters, emails and dispatches; visible to staff with `PERSONAL_DATA_READ`, never in the portals; deleted with the contact. *Changed by decisions 414 and 415: mailboxes are connected over IMAP and OAuth, and emails can be taken over from the inbox.*
269. **Kanban:** task board with the columns open, in progress, waiting and done (last 30 days), drag and drop and filters; a second board for tickets.
270. **Picture groups** at property and unit with title, date or period and description; one group per picture; optional before/during/after; optional link to a ticket and bills; shown to owners by switch.
271. **Property import:** one CSV/Excel file with one row per unit (properties, buildings, units); existing records are skipped and shown in the preview; a template to download.
272. **Desktop app:** first a client for an installation (Electron), then a fully local app; replaces "no desktop app" of ADR-031; alpha builds unsigned; at the publication Windows signing by the SignPath Foundation, macOS with an Apple Developer ID, a Homebrew cask in an own tap, Linux as AppImage and `.deb`. *Changed by decision 580: the Homebrew cask is offered already in the test phase, unsigned.*

### Decisions for Phase 16 (2026-11-30)
273. **Read confirmation of a dispatch:** the first opening in the portal is stored per recipient; it is not legal proof of receipt (§ 130 BGB), the help says so; no active confirmation for now.
274. **Recipients without portal account:** marked in the dispatch dialog; the dispatch becomes visible when they register; no email with attachment and no automatic letter.
275. **Dispatch tags:** selection list `DISPATCH_TAG` with the defaults Information, Abrechnung, Vertrag, Hausordnung, Einladung, Wartung, Sonstiges.
276. **Recipients of a dispatch** see only their own dispatch, never the other recipients.
277. **Notes and contact deletion:** a note that also concerns a property or unit stays there without the link to the deleted contact; the deletion dialog shows such notes and offers to delete them too.
278. **`.eml` originals** are stored as documents of the note and deleted with it.
279. **Follow-up task** can be created optionally from the note dialog and is linked to the note.
280. **Kanban order:** no manual order; cards follow the order of the list (due date, priority).
281. **Picture groups** are shown only in the owner portal, never in the tenant portal.
282. **Property import columns:** all fields the property, building and unit forms have; new fields only with a feature of their own.
283. **Property import permission:** `MASTER_DATA_WRITE`, no own permission.
284. **Property import into existing properties:** new buildings and units are added; existing records are skipped and never changed.

### Decisions for Phase 17 (2026-11-30)
285. **Migration tool:** Liquibase 4.33 (Apache 2.0) replaces Liquibase 5 (FSL); the XML changesets stay; Flyway only if Liquibase 4 stops working with Spring Boot.
286. **Images on the test installation:** ~~a fine-grained personal access token with `read:packages`~~; not needed since the images are public (2026-12-12).
287. **First update of the test installation:** a backup target on another device or a USB disk first; until then `--without-backup` with a manual `pg_dump` before the update.
288. **Self-signed certificates in the desktop app:** the fingerprint is confirmed once and pinned per address; installing the CA in the system stays possible.
289. **Name of the desktop app:** "Property Manager" (German UI: „Hausverwaltung"), bundle id `org.opentenancy.desktop`, until a product name is chosen. *Superseded by decision 304: the desktop app is called OpenTenancy.*
290. **Several installations** can be stored in the desktop app and chosen at start.
291. **Local app users:** several local users with the role model of the application, on this computer only.
292. **"Stay logged in"** in the local app is offered and off by default; otherwise the session ends after 12 hours of inactivity.
293. **Emails from the local app** via the user's own SMTP account, optional; the password is stored encrypted.
294. **Local backups:** into a folder of the user's choice on every quit and at most daily, 30 kept, encrypted with a backup password; a warning after 7 days without backup.
295. **No own encryption of the local database;** the help and the first start recommend the disk encryption of the operating system.
296. **Moving from the local app to a server** is not part of Phase 17; later as an export.
297. **Publication:** prepared in Phase 17; repository, packages and website become public only on the maintainer's explicit "Veröffentlichen".
298. **No license header in source files;** `LICENSE`, `NOTICE` and SPDX identifiers in the build files.
299. **Security reports** to `opentenancy@outlook.de` and GitHub's private vulnerability reporting.
300. **Code of conduct:** Contributor Covenant 2.1.
301. **Apple Developer account** at the publication; until then unsigned macOS builds.
302. **Website hosting:** GitHub Pages of the public repository; an own domain can point to it later. *Superseded: hosted at Hostinger (ADR-065, amendment of 2026-12-26).*
303. **Version at the publication:** still alpha until the maintainer declares the test phase finished.

### Decisions for Phases 18–20 (2026-11-30)
304. **Product name:** OpenTenancy (replaces the provisional name of decision 289); domains `opentenancy.org` and `opentenancy.de`, ~~GitHub organization `opentenancy`~~ (superseded by decision 578: repository `fabberner/OpenTenancy`).
305. **License and contributions:** AGPL-3.0-only; commercial licenses shall remain possible, so contributions come with a CLA.
306. **Donations:** not before the software leaves the alpha; then a platform is chosen. *Superseded by decision 582 (requirement 205): donations through PayPal already in the test phase, for administrators, managers and owners; switched off until the PayPal account accepts donations.*
307. **Website hosting:** GitHub Pages (confirms decision 302) under the own domain. *Superseded: hosted at Hostinger (ADR-065, amendment of 2026-12-26).*
308. **Phases:** 18 identity and publication, 19 design and usability, 20 mobile apps; the Dependabot minor and patch updates and the untranslated paginator labels are fixed before, outside a phase.
309. **Automatic logout** after 30 minutes of inactivity by default, configurable per organization, for staff and the portal (Phase 19).
310. **Profile pictures** for staff and portal users, visible to other users (Phase 19).

### Decisions for Phase 18 (2026-11-30)
311. **PostgreSQL 19** before the first release if Testcontainers, the bundled desktop binaries and the self-hosting backup work with it; existing installations upgrade by dump and restore in `update.sh`; otherwise 18 stays and Dependabot ignores the major version.
312. **TypeScript 7:** the frontend stays on 6 until Angular supports 7; desktop and website move when their tools support it.
313. **Internal names stay** (Java packages, database, roles, Keycloak realm and clients, environment variables); only names users and contributors see change to OpenTenancy. *Superseded by decision 572: internal names follow the product name as well (`org.opentenancy`, database and realm `opentenancy`, `OT_*`).*
314. **Name in the German interface:** "OpenTenancy"; subtitle „Hausverwaltung für Vermieter" / "Property management for landlords".
315. **Locations:** repository `fabberner/OpenTenancy`, images `ghcr.io/fabberner/opentenancy-*`, Homebrew tap `fabberner/homebrew-tap` with the cask `opentenancy` (decision 578; planned before: `opentenancy/opentenancy` in a GitHub organization `opentenancy`).
316. **Desktop app id** `org.opentenancy.desktop`; data folder "OpenTenancy", an existing "Property Manager" folder is moved on the first start. *Changed by decision 572: the old "Property Manager" folder is no longer moved; installations are set up again.*
317. **Contact address** `opentenancy@outlook.de` until the domain has a mailbox; then forwardings from `opentenancy.org`.
318. **Colors** come with the chosen icon; the application's theme changes in Phase 19.
319. **Demo photos:** a few CC0 photos without people or readable house numbers, listed in `NOTICE`.
320. **Demo data** are extended in the profile `dev`, no separate showcase data set.
321. **Website address** `opentenancy.org`; `opentenancy.de` forwards to the German pages.
322. **CLA** based on the Apache Individual CLA with the right to license contributions under other terms, signed by a comment on the first pull request (CLA Assistant Lite, signatures in the repository); a corporate CLA on request. *Added 2026-12-23: the text is used without a review by a lawyer; the maintainer read it and decided so.*
323. **Commercial licenses** are granted by the maintainer as a natural person.
324. **CI scope:** pull requests run only the jobs of changed areas; `main` after a merge and weekly runs everything; outside contributors' workflows need approval; issues for bugs and wishes, discussions for questions, labels by area and type. *Changed by decision 361: the weekly run became a nightly run.*
325. **SonarQube:** quality gate "Sonar way" on new code as required check from the publication; bugs, vulnerabilities and security hotspots of the first scan are fixed, code smells when the code is touched.
326. **Icon (2026-12-01):** draft B "key in the O" – the ring of a key is the O of "Open" – on a tile in the primary color `#2f4db3` (dark mode `#afc0ff`); colors and files in `docs/brand/`.
327. **Design (Phase 19):** Angular Material 3 stays; theme, shared styles and a few own components change.
328. **Links in tables:** the name stays a real link in the text color; the whole row reacts to hover and is clickable; links in running text keep their underline.
329. **Settings tabs:** Organization · Users & access · Templates · Lists · Operation; DATEV stays under Accounting.
330. **Tooltips:** on icon buttons, behind long field hints, on truncated texts, status chips and disabled buttons with a known reason.
331. **Toolbar:** language and logout stay visible; only the appearance moves into the user menu.
332. **Profile pictures** are visible to all staff of the organization, including roles without `PERSONAL_DATA_READ`.
333. **ADMIN** may remove another user's picture, not upload one for them.
334. **Pictures are deleted** when a user or portal access is deactivated or deleted.
335. **Pictures are stored** in the database (256 px JPEG without metadata), not in the document storage.
336. **Activity for the automatic logout:** keys, clicks, touch and scrolling; mouse moves alone do not count.
337. **No draft saving** before the automatic logout; the warning says unsaved changes are lost.
338. **Language flags:** German → Germany, English → United Kingdom.
339. **Payments:** allocating a payment to a property its account is not linked to is rejected (`PAYMENT_PROPERTY_MISMATCH`); accounts without linked properties stay usable for all.
340. **Bank statement import** in a dialog; the payments page starts with the list, property filter and open payments.
341. **Desktop start:** the start page at every start; option "Open this installation directly next time", off by default.
342. **Profile pictures in the portal (2026-12-01):** portal users never see pictures of staff; answers of the management appear in its name, as names of staff are hidden there already. Staff see the pictures of portal users at the contact and its requests.
343. **Design (2026-12-01):** the concept of requirement 108 (artifact "OpenTenancy Gestaltungsentwurf") is approved as shown.
344. **Phase 20 approved (2026-12-01)** with requirements 117–120 as recommended; order web app, certificates, phone layout, apps.
345. **Web app cache:** the installed web app keeps only program files (scripts, styles, icons, fonts, flags); no API data, no documents, no offline mode. *Changed by decision 495: walk-throughs work offline in the installed web app and the apps.*
346. **Install hint on iOS:** a one-time, dismissible note in the user menu on iPhone and iPad Safari, plus the help chapter.
347. **Staff on the phone:** overview, tasks, tickets with photos, requests, looking up properties, units, leases and contacts (call, email, map) and meter readings are comfortable on the phone; desk work keeps its tables.
348. **Devices and mode `lan`:** phones trust the installation through the page `/device-setup` (root certificate, iOS profile, QR code, steps); for tenants and owners from outside the setup recommends mode `caddy` or `external`.
349. **Unsigned iOS profile** is acceptable; the page explains "Not verified" and shows the fingerprint to compare.
350. **Native apps** are built now (Capacitor); Android as a signed APK in the releases, stores at the publication; if Apple rejects the app, iOS users keep the web app.
351. **No fingerprint trust in the apps:** they trust only what the device trusts; no unlock with Face ID or fingerprint for now.
352. **App id** `org.opentenancy.app`, display name "OpenTenancy", the icon of requirement 104.
353. **Files in the apps (2026-12-01):** PDFs and pictures open in the system's preview (with sharing), all other files (CSV, ZIP, DATEV …) in the share menu; the browser keeps downloading as before.
354. **Colour schemes (2026-12-01):** six predefined, tested schemes (light and dark), one per organization, chosen by administrators; no free colour.
355. **Undo in the history:** a single change of master data can be undone field by field; deletions and bookings are not undone (bookings are cancelled).
356. **Detail pages:** five tab groups with sub-tabs (overview, letting, finances, operation, file); the history is a button in the header.
357. **Notes** stay part of the communication; a "Notes" card on the overview shows pinned and recent notes.
358. **Website:** first a concept in two variants, then the rebuild in the chosen one.
359. **Tours:** short page tours for the main pages, started from the page's help button and the help page; nothing pops up on its own. *Changed by decision 370: the page's help button opens the help directly; page tours start from the help page only.*
360. **Income and expenses** are marked in all money tables; free bookings without lease or bill are a later item.
361. **CI:** browser E2E, iOS and SonarQube nightly and on `main`; iOS in PRs only for `mobile/ios` changes; caches; one frontend job. *Changed on 2027-01-01: weekly (Monday morning) instead of nightly.*
362. **Phase 21 approved (2026-12-01)** with requirements 121–130 as recommended. Favicon: a transparent margin and a smaller key until the browser is known.
363. **Cost limit:** the order form checks the server's limit with a clear message; a letter line whose placeholders are all empty is left out (all letter templates).
364. **Undo** in the history: administrators only, like the history itself.
365. **Colour schemes:** blue (default), green, teal, violet, burgundy, graphite (burgundy replaced red-brown after the preview, 2026-12-01).
366. **Website:** variant A "benefits first" (headline, one large screenshot, four benefit blocks, for landlords / for management companies, trust, download); no stop point.
367. **Colour schemes:** built without waiting for a review of the preview; changes come as fixes.
368. **Nightly CI:** a red nightly run opens or updates the issue "Nightly CI failed", closed by the next green run. *Changed on 2027-01-01: the run is weekly, the issue is called "Weekly CI failed".*
369. **Log format:** readable text by default; JSON (ECS) with `LOG_FORMAT=json`.
