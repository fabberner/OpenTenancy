package org.opentenancy.tenancy;

import static org.opentenancy.jooq.Tables.APPLICANT;
import static org.opentenancy.jooq.Tables.APPLICANT_DOCUMENT;
import static org.opentenancy.jooq.Tables.APPOINTMENT;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.LISTING;
import static org.opentenancy.jooq.Tables.LISTING_VIEWING;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.SortOptions;
import org.opentenancy.shared.time.BusinessDays;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.JSONB;
import org.jooq.Record;
import org.jooq.SelectOnConditionStep;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** Listings, applicants and viewings of re-letting (requirement 180). Requires the tenant to be bound. */
@Repository
class ListingRepository {

    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {
    };
    private static final SortOptions SORT = SortOptions.of(Map.of("createdAt", LISTING.CREATED_AT,
            "availableFrom", LISTING.AVAILABLE_FROM), "createdAt", LISTING.ID);
    private static final char LIKE_ESCAPE = '\\';

    /** The address of the building, or of the property when the building has none of its own. */
    private static final Field<String> STREET = DSL.coalesce(BUILDING.STREET, PROPERTY.STREET).as("street");
    private static final Field<String> HOUSE_NUMBER = DSL.coalesce(BUILDING.HOUSE_NUMBER, PROPERTY.HOUSE_NUMBER)
            .as("house_number");
    private static final Field<String> ZIP_CODE = DSL.coalesce(BUILDING.ZIP_CODE, PROPERTY.ZIP_CODE).as("zip_code");
    private static final Field<String> CITY = DSL.coalesce(BUILDING.CITY, PROPERTY.CITY).as("city");

    private final DSLContext dsl;
    private final ObjectMapper json;

    ListingRepository(DSLContext dsl, ObjectMapper json) {
        this.dsl = dsl;
        this.json = json;
    }

    enum Status {
        DRAFT, PUBLISHED, LET, WITHDRAWN
    }

    enum EnergyKind {
        DEMAND, CONSUMPTION
    }

    /** The mandatory details of ads (§ 87 GEG, decision 500). */
    record Energy(EnergyKind kind, BigDecimal value, String source, Integer year, String efficiencyClass) {

        static final Energy NONE = new Energy(null, null, null, null, null);

        /** Whether all details an ad must contain are present (the class only for residential buildings). */
        boolean complete() {
            return kind != null && value != null && source != null && !source.isBlank() && year != null
                    && efficiencyClass != null;
        }
    }

    record ListingData(String title, LocalDate availableFrom, BigDecimal baseRent, BigDecimal utilityPrepayment,
            BigDecimal heatingPrepayment, BigDecimal deposit, String description, List<String> features,
            List<Long> pictureIds, String viewingNote, Energy energy) {
    }

    /** The unit as the listing shows it. */
    record UnitFacts(long unitId, String unitName, long propertyId, String propertyName, String street,
            String houseNumber, String zipCode, String city, BigDecimal areaSqm, BigDecimal rooms, String floor,
            Integer yearOfConstruction, boolean subsidized) {

        String address() {
            return (text(street) + " " + text(houseNumber)).strip() + ", " + (text(zipCode) + " " + text(city)).strip();
        }

        private static String text(String value) {
            return value == null ? "" : value;
        }
    }

    record Listing(long id, ListingData data, Status status, boolean online, UnitFacts unit, Long leaseId,
            Instant letAt, Instant withdrawnAt, Instant createdAt, int applicants, int openApplicants,
            int version) {
    }

    record Filter(Long unitId, Long propertyId, Status status) {
    }

    long insert(long unitId, ListingData d) {
        return dsl.insertInto(LISTING).set(LISTING.UNIT_ID, unitId).set(values(d))
                .returning(LISTING.ID).fetchOne(LISTING.ID);
    }

    boolean update(long id, int version, ListingData d) {
        return dsl.update(LISTING).set(values(d))
                .where(LISTING.ID.eq(id), LISTING.VERSION.eq(version)).execute() == 1;
    }

    private Map<Field<?>, Object> values(ListingData d) {
        Map<Field<?>, Object> v = new java.util.HashMap<>();
        v.put(LISTING.TITLE, d.title());
        v.put(LISTING.AVAILABLE_FROM, d.availableFrom());
        v.put(LISTING.BASE_RENT, d.baseRent());
        v.put(LISTING.UTILITY_PREPAYMENT, d.utilityPrepayment());
        v.put(LISTING.HEATING_PREPAYMENT, d.heatingPrepayment());
        v.put(LISTING.DEPOSIT, d.deposit());
        v.put(LISTING.DESCRIPTION, d.description());
        v.put(LISTING.FEATURES, JSONB.jsonb(json.writeValueAsString(d.features())));
        v.put(LISTING.PICTURE_IDS, d.pictureIds().toArray(Long[]::new));
        v.put(LISTING.VIEWING_NOTE, d.viewingNote());
        v.put(LISTING.ENERGY_KIND, d.energy().kind() == null ? null : d.energy().kind().name());
        v.put(LISTING.ENERGY_VALUE, d.energy().value());
        v.put(LISTING.ENERGY_SOURCE, d.energy().source());
        v.put(LISTING.ENERGY_YEAR, d.energy().year());
        v.put(LISTING.ENERGY_CLASS, d.energy().efficiencyClass());
        return v;
    }

    Optional<Listing> find(long id) {
        return select().where(LISTING.ID.eq(id)).fetchOptional(this::toListing);
    }

    PageResponse<Listing> list(Filter filter, PageQuery query) {
        List<Condition> conditions = new ArrayList<>();
        if (filter.unitId() != null) {
            conditions.add(LISTING.UNIT_ID.eq(filter.unitId()));
        }
        if (filter.propertyId() != null) {
            conditions.add(BUILDING.PROPERTY_ID.eq(filter.propertyId()));
        }
        if (filter.status() != null) {
            conditions.add(LISTING.STATUS.eq(filter.status().name()));
        }
        String pattern = query.containsPattern();
        if (pattern != null) {
            conditions.add(DSL.or(LISTING.TITLE.likeIgnoreCase(pattern, LIKE_ESCAPE),
                    UNIT.NAME.likeIgnoreCase(pattern, LIKE_ESCAPE), PROPERTY.NAME.likeIgnoreCase(pattern, LIKE_ESCAPE)));
        }
        Condition where = DSL.and(conditions);
        List<Listing> items = select().where(where)
                .orderBy(SORT.orderBy(query.sort() == null ? "createdAt,desc" : query.sort()))
                .limit(query.size()).offset(query.offset()).fetch(this::toListing);
        long total = dsl.fetchCount(DSL.selectOne().from(LISTING).join(UNIT).on(UNIT.ID.eq(LISTING.UNIT_ID))
                .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID)).join(PROPERTY)
                .on(PROPERTY.ID.eq(BUILDING.PROPERTY_ID)).where(where));
        return PageResponse.of(items, query, total);
    }

    void setStatus(long id, Status status) {
        var update = dsl.update(LISTING).set(LISTING.STATUS, status.name());
        if (status == Status.WITHDRAWN) {
            update = update.set(LISTING.WITHDRAWN_AT, DSL.currentOffsetDateTime());
        }
        update.where(LISTING.ID.eq(id)).execute();
    }

    void setToken(long id, String tokenHash, String encrypted) {
        dsl.update(LISTING).set(LISTING.PUBLIC_TOKEN_HASH, tokenHash).set(LISTING.PUBLIC_TOKEN_SECRET, encrypted)
                .where(LISTING.ID.eq(id)).execute();
    }

    Optional<String> tokenSecret(long id) {
        return dsl.select(LISTING.PUBLIC_TOKEN_SECRET).from(LISTING).where(LISTING.ID.eq(id))
                .fetchOptional(LISTING.PUBLIC_TOKEN_SECRET).filter(java.util.Objects::nonNull);
    }

    void let(long id, long leaseId) {
        dsl.update(LISTING).set(LISTING.STATUS, Status.LET.name()).set(LISTING.LEASE_ID, leaseId)
                .set(LISTING.LET_AT, DSL.currentOffsetDateTime()).set(LISTING.PUBLIC_TOKEN_HASH, (String) null)
                .set(LISTING.PUBLIC_TOKEN_SECRET, (String) null)
                .where(LISTING.ID.eq(id)).execute();
    }

    /** The unit with its address; empty if it does not exist. */
    Optional<UnitFacts> unit(long unitId) {
        return dsl.select(UNIT.ID, UNIT.NAME, PROPERTY.ID, PROPERTY.NAME, STREET, HOUSE_NUMBER, ZIP_CODE, CITY, UNIT.AREA_SQM, UNIT.NUMBER_OF_ROOMS, UNIT.FLOOR,
                        BUILDING.YEAR_OF_CONSTRUCTION, UNIT.SUBSIDIZED_HOUSING)
                .from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(BUILDING.PROPERTY_ID))
                .where(UNIT.ID.eq(unitId))
                .fetchOptional(ListingRepository::toUnit);
    }

    boolean propertyArchived(long unitId) {
        return dsl.fetchExists(DSL.selectOne().from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(BUILDING.PROPERTY_ID))
                .where(UNIT.ID.eq(unitId), PROPERTY.ARCHIVED_AT.isNotNull()));
    }

    /** The lease periods of the unit that are not ended before {@code today} (activated and drafts excluded). */
    record Occupancy(long leaseId, LocalDate start, LocalDate end) {
    }

    List<Occupancy> occupancy(long unitId, LocalDate today) {
        return dsl.select(LEASE.ID, LEASE.START_DATE, LEASE.END_DATE).from(LEASE)
                .join(LEASE_UNIT).on(LEASE_UNIT.LEASE_ID.eq(LEASE.ID))
                .where(LEASE_UNIT.UNIT_ID.eq(unitId), LEASE.ACTIVATED_AT.isNotNull(),
                        LEASE.END_DATE.isNull().or(LEASE.END_DATE.ge(today)))
                .fetch(r -> new Occupancy(r.get(LEASE.ID), r.get(LEASE.START_DATE), r.get(LEASE.END_DATE)));
    }

    /** The newest lease of the unit (for the default amounts). */
    Optional<Long> lastLease(long unitId) {
        return dsl.select(LEASE.ID).from(LEASE).join(LEASE_UNIT).on(LEASE_UNIT.LEASE_ID.eq(LEASE.ID))
                .where(LEASE_UNIT.UNIT_ID.eq(unitId), LEASE.ACTIVATED_AT.isNotNull())
                .orderBy(LEASE.START_DATE.desc()).limit(1).fetchOptional(LEASE.ID);
    }

    /** The energy details of the newest listing in the same building, as default for a new one. */
    Optional<Energy> lastEnergy(long unitId) {
        return dsl.select(LISTING.ENERGY_KIND, LISTING.ENERGY_VALUE, LISTING.ENERGY_SOURCE, LISTING.ENERGY_YEAR,
                        LISTING.ENERGY_CLASS)
                .from(LISTING).join(UNIT).on(UNIT.ID.eq(LISTING.UNIT_ID))
                .where(UNIT.BUILDING_ID.eq(DSL.select(UNIT.BUILDING_ID).from(UNIT).where(UNIT.ID.eq(unitId))),
                        LISTING.ENERGY_KIND.isNotNull())
                .orderBy(LISTING.CREATED_AT.desc()).limit(1)
                .fetchOptional(ListingRepository::toEnergy);
    }

    /** Pictures of the unit or its property that may be shown in the listing. */
    boolean picturesOfUnit(List<Long> documentIds, long unitId, long propertyId) {
        if (documentIds.isEmpty()) {
            return true;
        }
        return dsl.fetchCount(DOCUMENT, DOCUMENT.ID.in(documentIds), DOCUMENT.CATEGORY.eq("PICTURE"),
                DOCUMENT.PROPERTY_ID.eq(propertyId),
                DOCUMENT.UNIT_ID.isNull().or(DOCUMENT.UNIT_ID.eq(unitId))) == documentIds.size();
    }

    /** The stored file of a picture of the listing. */
    record PictureFile(String storageKey, String mimeType, String fileName) {
    }

    Optional<PictureFile> picture(long listingId, long documentId) {
        return dsl.select(DOCUMENT.STORAGE_KEY, DOCUMENT.MIME_TYPE, DOCUMENT.FILE_NAME).from(DOCUMENT)
                .join(LISTING).on(DSL.val(documentId).eq(DSL.any(LISTING.PICTURE_IDS)))
                .join(UNIT).on(UNIT.ID.eq(LISTING.UNIT_ID)).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(LISTING.ID.eq(listingId), DOCUMENT.ID.eq(documentId), DOCUMENT.CATEGORY.eq("PICTURE"),
                        DOCUMENT.PROPERTY_ID.eq(BUILDING.PROPERTY_ID),
                        DOCUMENT.UNIT_ID.isNull().or(DOCUMENT.UNIT_ID.eq(LISTING.UNIT_ID)))
                .fetchOptional(r -> new PictureFile(r.get(DOCUMENT.STORAGE_KEY), r.get(DOCUMENT.MIME_TYPE),
                        r.get(DOCUMENT.FILE_NAME)));
    }

    /** Name and email of the organization for public pages and the exposé. */
    record Organization(String name, String email) {
    }

    Organization organization() {
        return dsl.select(DSL.coalesce(ORGANIZATION.SENDER_NAME, ORGANIZATION.NAME), ORGANIZATION.REPLY_TO_EMAIL)
                .from(ORGANIZATION).where(ORGANIZATION.ID.eq(DSL.field("current_tenant_id()", Long.class)))
                .fetchOne(r -> new Organization(r.value1(), r.value2()));
    }

    /** What a public token belongs to (ADR-054). */
    record TokenOwner(long id, long tenantId) {
    }

    /** Resolves a listing link without a bound tenant (SECURITY DEFINER function). */
    Optional<TokenOwner> listingByToken(String tokenHash) {
        return dsl.selectFrom(org.opentenancy.jooq.Tables.FIND_LISTING_BY_TOKEN(tokenHash))
                .fetchOptional(r -> new TokenOwner(r.getListingId(), r.getTenantId()));
    }

    /** Resolves an application link without a bound tenant (SECURITY DEFINER function). */
    Optional<TokenOwner> applicantByToken(String tokenHash) {
        return dsl.selectFrom(org.opentenancy.jooq.Tables.FIND_APPLICANT_BY_TOKEN(tokenHash))
                .fetchOptional(r -> new TokenOwner(r.getApplicantId(), r.getTenantId()));
    }

    // Viewings

    record Viewing(long id, long appointmentId, Instant startsAt, Instant endsAt, String place, int capacity,
            int booked, boolean cancelled) {

        boolean full() {
            return booked >= capacity;
        }
    }

    long insertViewing(long listingId, long appointmentId, int capacity) {
        return dsl.insertInto(LISTING_VIEWING).set(LISTING_VIEWING.LISTING_ID, listingId)
                .set(LISTING_VIEWING.APPOINTMENT_ID, appointmentId).set(LISTING_VIEWING.CAPACITY, capacity)
                .returning(LISTING_VIEWING.ID).fetchOne(LISTING_VIEWING.ID);
    }

    List<Viewing> viewings(long listingId) {
        Field<Integer> booked = DSL.field(DSL.selectCount().from(APPLICANT)
                .where(APPLICANT.VIEWING_ID.eq(LISTING_VIEWING.ID))).as("booked");
        return dsl.select(LISTING_VIEWING.ID, LISTING_VIEWING.APPOINTMENT_ID, LISTING_VIEWING.CAPACITY,
                        APPOINTMENT.STARTS_AT, APPOINTMENT.ENDS_AT, APPOINTMENT.PLACE, APPOINTMENT.STATUS, booked)
                .from(LISTING_VIEWING).join(APPOINTMENT).on(APPOINTMENT.ID.eq(LISTING_VIEWING.APPOINTMENT_ID))
                .where(LISTING_VIEWING.LISTING_ID.eq(listingId))
                .orderBy(APPOINTMENT.STARTS_AT)
                .fetch(r -> new Viewing(r.get(LISTING_VIEWING.ID), r.get(LISTING_VIEWING.APPOINTMENT_ID),
                        instant(r.get(APPOINTMENT.STARTS_AT)), instant(r.get(APPOINTMENT.ENDS_AT)),
                        r.get(APPOINTMENT.PLACE), r.get(LISTING_VIEWING.CAPACITY), r.get(booked),
                        "CANCELLED".equals(r.get(APPOINTMENT.STATUS))));
    }

    /** Locks the viewing row while a booking counts its places. */
    void lockViewing(long viewingId) {
        dsl.select(LISTING_VIEWING.ID).from(LISTING_VIEWING).where(LISTING_VIEWING.ID.eq(viewingId)).forUpdate()
                .execute();
    }

    // Applicants

    enum ApplicantStatus {
        NEW, INVITED, VIEWED, DISCLOSED, SHORTLISTED, SELECTED, REJECTED, WITHDRAWN;

        boolean open() {
            return this != SELECTED && this != REJECTED && this != WITHDRAWN;
        }
    }

    enum Employment {
        EMPLOYED, SELF_EMPLOYED, CIVIL_SERVANT, STUDENT, RETIRED, OTHER
    }

    enum Pets {
        NONE, SMALL, DOG, CAT, OTHER
    }

    enum DocumentKind {
        INCOME, CREDIT, LANDLORD, OTHER
    }

    /** Stage 1 (decision 502): the enquiry. */
    record Enquiry(String firstName, String lastName, String email, String phone, String message,
            String preferredTime) {

        @Override
        public String toString() {
            return "Enquiry[redacted]";
        }
    }

    /** Stage 2 (decision 502): the self-disclosure after the viewing – nothing else is asked (DSK guidance). */
    record Disclosure(Integer adults, Integer children, BigDecimal netIncome, Employment employment, Pets pets,
            Boolean wbs, LocalDate wbsValidUntil) {

        @Override
        public String toString() {
            return "Disclosure[redacted]";
        }
    }

    record ApplicantDocument(long id, DocumentKind kind, String fileName, String mimeType, long sizeBytes,
            String storageKey) {

        @Override
        public String toString() {
            return "ApplicantDocument[id=" + id + ", kind=" + kind + ", redacted]";
        }
    }

    record Applicant(long id, long listingId, ApplicantStatus status, Enquiry enquiry, boolean byStaff,
            Instant consentAt, Long viewingId, Instant disclosureRequestedAt, Disclosure disclosure,
            Instant disclosedAt, Instant documentsRequestedAt, String notes, Long contactId, Instant withdrawnAt,
            LocalDate deleteAfter, Instant createdAt, int documents, int version) {

        @Override
        public String toString() {
            return "Applicant[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    long insertApplicant(long listingId, String tokenHash, String tokenSecret, Enquiry e, boolean byStaff) {
        return dsl.insertInto(APPLICANT).set(APPLICANT.LISTING_ID, listingId).set(APPLICANT.TOKEN_HASH, tokenHash)
                .set(APPLICANT.TOKEN_SECRET, tokenSecret)
                .set(APPLICANT.FIRST_NAME, e.firstName()).set(APPLICANT.LAST_NAME, e.lastName())
                .set(APPLICANT.EMAIL, e.email()).set(APPLICANT.PHONE, e.phone()).set(APPLICANT.MESSAGE, e.message())
                .set(APPLICANT.PREFERRED_TIME, e.preferredTime()).set(APPLICANT.BY_STAFF, byStaff)
                .set(APPLICANT.CONSENT_AT, byStaff ? null : DSL.currentOffsetDateTime())
                .returning(APPLICANT.ID).fetchOne(APPLICANT.ID);
    }

    /** Replaces the link and the enquiry, when the stored link can no longer be decrypted. */
    void updateEnquiry(long applicantId, String tokenHash, String tokenSecret, Enquiry e) {
        dsl.update(APPLICANT).set(APPLICANT.TOKEN_HASH, tokenHash).set(APPLICANT.TOKEN_SECRET, tokenSecret)
                .set(APPLICANT.FIRST_NAME, e.firstName())
                .set(APPLICANT.LAST_NAME, e.lastName()).set(APPLICANT.PHONE, e.phone())
                .set(APPLICANT.MESSAGE, e.message()).set(APPLICANT.PREFERRED_TIME, e.preferredTime())
                .set(APPLICANT.CONSENT_AT, DSL.currentOffsetDateTime())
                .where(APPLICANT.ID.eq(applicantId)).execute();
    }

    Optional<String> applicantTokenSecret(long id) {
        return dsl.select(APPLICANT.TOKEN_SECRET).from(APPLICANT).where(APPLICANT.ID.eq(id))
                .fetchOptional(APPLICANT.TOKEN_SECRET).filter(java.util.Objects::nonNull);
    }

    Optional<Long> applicantByEmail(long listingId, String email) {
        return dsl.select(APPLICANT.ID).from(APPLICANT)
                .where(APPLICANT.LISTING_ID.eq(listingId), DSL.lower(APPLICANT.EMAIL).eq(email.toLowerCase()))
                .fetchOptional(APPLICANT.ID);
    }

    Optional<Applicant> applicant(long id) {
        return applicants().where(APPLICANT.ID.eq(id)).fetchOptional(ListingRepository::toApplicant);
    }

    List<Applicant> applicants(long listingId) {
        return applicants().where(APPLICANT.LISTING_ID.eq(listingId)).orderBy(APPLICANT.CREATED_AT)
                .fetch(ListingRepository::toApplicant);
    }

    boolean setApplicantStatus(long id, int version, ApplicantStatus status) {
        return dsl.update(APPLICANT).set(APPLICANT.STATUS, status.name())
                .where(APPLICANT.ID.eq(id), APPLICANT.VERSION.eq(version)).execute() == 1;
    }

    void setApplicantStatus(long id, ApplicantStatus status) {
        dsl.update(APPLICANT).set(APPLICANT.STATUS, status.name()).where(APPLICANT.ID.eq(id)).execute();
    }

    boolean setNotes(long id, int version, String notes) {
        return dsl.update(APPLICANT).set(APPLICANT.NOTES, notes)
                .where(APPLICANT.ID.eq(id), APPLICANT.VERSION.eq(version)).execute() == 1;
    }

    void requestDisclosure(long id) {
        dsl.update(APPLICANT).set(APPLICANT.DISCLOSURE_REQUESTED_AT, DSL.currentOffsetDateTime())
                .where(APPLICANT.ID.eq(id)).execute();
    }

    void requestDocuments(long id) {
        dsl.update(APPLICANT).set(APPLICANT.DOCUMENTS_REQUESTED_AT, DSL.currentOffsetDateTime())
                .where(APPLICANT.ID.eq(id)).execute();
    }

    void saveDisclosure(long id, Disclosure d) {
        dsl.update(APPLICANT).set(APPLICANT.ADULTS, d.adults()).set(APPLICANT.CHILDREN, d.children())
                .set(APPLICANT.NET_INCOME, d.netIncome())
                .set(APPLICANT.EMPLOYMENT, d.employment() == null ? null : d.employment().name())
                .set(APPLICANT.PETS, d.pets() == null ? null : d.pets().name()).set(APPLICANT.WBS, d.wbs())
                .set(APPLICANT.WBS_VALID_UNTIL, d.wbsValidUntil())
                .set(APPLICANT.DISCLOSED_AT, DSL.currentOffsetDateTime())
                .set(APPLICANT.STATUS, DSL.when(APPLICANT.STATUS.eq(ApplicantStatus.VIEWED.name()),
                        ApplicantStatus.DISCLOSED.name()).otherwise(APPLICANT.STATUS))
                .where(APPLICANT.ID.eq(id)).execute();
    }

    void book(long id, Long viewingId) {
        dsl.update(APPLICANT).set(APPLICANT.VIEWING_ID, viewingId).where(APPLICANT.ID.eq(id)).execute();
    }

    void withdraw(long id, LocalDate deleteAfter) {
        dsl.update(APPLICANT).set(APPLICANT.STATUS, ApplicantStatus.WITHDRAWN.name())
                .set(APPLICANT.WITHDRAWN_AT, DSL.currentOffsetDateTime()).set(APPLICANT.VIEWING_ID, (Long) null)
                .set(APPLICANT.DELETE_AFTER, deleteAfter).where(APPLICANT.ID.eq(id)).execute();
    }

    void selected(long id, long contactId) {
        dsl.update(APPLICANT).set(APPLICANT.STATUS, ApplicantStatus.SELECTED.name())
                .set(APPLICANT.CONTACT_ID, contactId).where(APPLICANT.ID.eq(id)).execute();
    }

    /** Sets the deletion date of the applicants of the listing that were not selected (decision 505). */
    void scheduleDeletion(long listingId, LocalDate deleteAfter) {
        dsl.update(APPLICANT).set(APPLICANT.DELETE_AFTER, DSL.least(DSL.coalesce(APPLICANT.DELETE_AFTER,
                        DSL.val(deleteAfter)), DSL.val(deleteAfter)))
                .where(APPLICANT.LISTING_ID.eq(listingId), APPLICANT.STATUS.ne(ApplicantStatus.SELECTED.name()))
                .execute();
    }

    long insertDocument(long applicantId, DocumentKind kind, String fileName, String mimeType, long size,
            String storageKey) {
        return dsl.insertInto(APPLICANT_DOCUMENT).set(APPLICANT_DOCUMENT.APPLICANT_ID, applicantId)
                .set(APPLICANT_DOCUMENT.KIND, kind.name()).set(APPLICANT_DOCUMENT.FILE_NAME, fileName)
                .set(APPLICANT_DOCUMENT.MIME_TYPE, mimeType).set(APPLICANT_DOCUMENT.SIZE_BYTES, size)
                .set(APPLICANT_DOCUMENT.STORAGE_KEY, storageKey)
                .returning(APPLICANT_DOCUMENT.ID).fetchOne(APPLICANT_DOCUMENT.ID);
    }

    List<ApplicantDocument> documents(long applicantId) {
        return dsl.selectFrom(APPLICANT_DOCUMENT).where(APPLICANT_DOCUMENT.APPLICANT_ID.eq(applicantId))
                .orderBy(APPLICANT_DOCUMENT.ID)
                .fetch(r -> new ApplicantDocument(r.getId(), DocumentKind.valueOf(r.getKind()), r.getFileName(),
                        r.getMimeType(), r.getSizeBytes(), r.getStorageKey()));
    }

    void deleteDocuments(long applicantId) {
        dsl.deleteFrom(APPLICANT_DOCUMENT).where(APPLICANT_DOCUMENT.APPLICANT_ID.eq(applicantId)).execute();
    }

    /**
     * When the draft lease of a let listing was activated, the deletion date of its other applicants starts six months
     * later (decision 505).
     */
    record LetListing(long listingId, LocalDate activatedOn) {
    }

    List<LetListing> activatedLettings() {
        return dsl.select(LISTING.ID, LEASE.ACTIVATED_AT).from(LISTING).join(LEASE).on(LEASE.ID.eq(LISTING.LEASE_ID))
                .where(LISTING.STATUS.eq(Status.LET.name()), LEASE.ACTIVATED_AT.isNotNull())
                .fetch(r -> new LetListing(r.value1(), BusinessDays.dayOf(r.value2())));
    }

    List<LetListing> withdrawnListings() {
        return dsl.select(LISTING.ID, LISTING.WITHDRAWN_AT).from(LISTING)
                .where(LISTING.STATUS.eq(Status.WITHDRAWN.name()), LISTING.WITHDRAWN_AT.isNotNull())
                .fetch(r -> new LetListing(r.value1(), BusinessDays.dayOf(r.value2())));
    }

    /** Applicants whose data is due for deletion. */
    List<Long> dueForDeletion(LocalDate today) {
        return dsl.select(APPLICANT.ID).from(APPLICANT)
                .where(APPLICANT.DELETE_AFTER.le(today), APPLICANT.STATUS.ne(ApplicantStatus.SELECTED.name()))
                .fetch(APPLICANT.ID);
    }

    void deleteApplicant(long id) {
        dsl.deleteFrom(OUTGOING_EMAIL).where(OUTGOING_EMAIL.SOURCE.eq("APPLICATION"), OUTGOING_EMAIL.SOURCE_ID.eq(id))
                .execute();
        dsl.deleteFrom(APPLICANT).where(APPLICANT.ID.eq(id)).execute();
    }

    private SelectOnConditionStep<Record> select() {
        Field<Integer> all = DSL.field(DSL.selectCount().from(APPLICANT).where(APPLICANT.LISTING_ID.eq(LISTING.ID)))
                .as("applicants");
        Field<Integer> open = DSL.field(DSL.selectCount().from(APPLICANT)
                .where(APPLICANT.LISTING_ID.eq(LISTING.ID), APPLICANT.STATUS.notIn("SELECTED", "REJECTED",
                        "WITHDRAWN"))).as("open");
        return dsl.select(LISTING.asterisk(), UNIT.ID, UNIT.NAME, PROPERTY.ID, PROPERTY.NAME, STREET, HOUSE_NUMBER,
                        ZIP_CODE, CITY, UNIT.AREA_SQM, UNIT.NUMBER_OF_ROOMS,
                        UNIT.FLOOR, BUILDING.YEAR_OF_CONSTRUCTION, UNIT.SUBSIDIZED_HOUSING, all, open)
                .from(LISTING).join(UNIT).on(UNIT.ID.eq(LISTING.UNIT_ID))
                .join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(BUILDING.PROPERTY_ID));
    }

    private org.jooq.SelectJoinStep<Record> applicants() {
        Field<Integer> documents = DSL.field(DSL.selectCount().from(APPLICANT_DOCUMENT)
                .where(APPLICANT_DOCUMENT.APPLICANT_ID.eq(APPLICANT.ID))).as("documents");
        return dsl.select(APPLICANT.asterisk(), documents).from(APPLICANT);
    }

    private Listing toListing(Record r) {
        return new Listing(r.get(LISTING.ID), new ListingData(r.get(LISTING.TITLE), r.get(LISTING.AVAILABLE_FROM),
                r.get(LISTING.BASE_RENT), r.get(LISTING.UTILITY_PREPAYMENT), r.get(LISTING.HEATING_PREPAYMENT),
                r.get(LISTING.DEPOSIT), r.get(LISTING.DESCRIPTION),
                json.readValue(r.get(LISTING.FEATURES).data(), STRINGS),
                Arrays.asList(r.get(LISTING.PICTURE_IDS)), r.get(LISTING.VIEWING_NOTE), toEnergy(r)),
                Status.valueOf(r.get(LISTING.STATUS)), r.get(LISTING.PUBLIC_TOKEN_HASH) != null, toUnit(r),
                r.get(LISTING.LEASE_ID), instant(r.get(LISTING.LET_AT)), instant(r.get(LISTING.WITHDRAWN_AT)),
                instant(r.get(LISTING.CREATED_AT)), r.get("applicants", Integer.class), r.get("open", Integer.class),
                r.get(LISTING.VERSION));
    }

    private static Energy toEnergy(Record r) {
        String kind = r.get(LISTING.ENERGY_KIND);
        return new Energy(kind == null ? null : EnergyKind.valueOf(kind), r.get(LISTING.ENERGY_VALUE),
                r.get(LISTING.ENERGY_SOURCE), r.get(LISTING.ENERGY_YEAR), r.get(LISTING.ENERGY_CLASS));
    }

    private static UnitFacts toUnit(Record r) {
        Boolean subsidized = r.get(UNIT.SUBSIDIZED_HOUSING);
        Short year = r.get(BUILDING.YEAR_OF_CONSTRUCTION);
        return new UnitFacts(r.get(UNIT.ID), r.get(UNIT.NAME), r.get(PROPERTY.ID), r.get(PROPERTY.NAME),
                r.get(STREET), r.get(HOUSE_NUMBER), r.get(ZIP_CODE), r.get(CITY),
                r.get(UNIT.AREA_SQM), r.get(UNIT.NUMBER_OF_ROOMS), r.get(UNIT.FLOOR),
                year == null ? null : year.intValue(), Boolean.TRUE.equals(subsidized));
    }

    private static Applicant toApplicant(Record r) {
        String employment = r.get(APPLICANT.EMPLOYMENT);
        String pets = r.get(APPLICANT.PETS);
        return new Applicant(r.get(APPLICANT.ID), r.get(APPLICANT.LISTING_ID),
                ApplicantStatus.valueOf(r.get(APPLICANT.STATUS)),
                new Enquiry(r.get(APPLICANT.FIRST_NAME), r.get(APPLICANT.LAST_NAME), r.get(APPLICANT.EMAIL),
                        r.get(APPLICANT.PHONE), r.get(APPLICANT.MESSAGE), r.get(APPLICANT.PREFERRED_TIME)),
                r.get(APPLICANT.BY_STAFF), instant(r.get(APPLICANT.CONSENT_AT)), r.get(APPLICANT.VIEWING_ID),
                instant(r.get(APPLICANT.DISCLOSURE_REQUESTED_AT)),
                new Disclosure(r.get(APPLICANT.ADULTS), r.get(APPLICANT.CHILDREN), r.get(APPLICANT.NET_INCOME),
                        employment == null ? null : Employment.valueOf(employment),
                        pets == null ? null : Pets.valueOf(pets), r.get(APPLICANT.WBS),
                        r.get(APPLICANT.WBS_VALID_UNTIL)),
                instant(r.get(APPLICANT.DISCLOSED_AT)), instant(r.get(APPLICANT.DOCUMENTS_REQUESTED_AT)),
                r.get(APPLICANT.NOTES), r.get(APPLICANT.CONTACT_ID), instant(r.get(APPLICANT.WITHDRAWN_AT)),
                r.get(APPLICANT.DELETE_AFTER), instant(r.get(APPLICANT.CREATED_AT)),
                r.get("documents", Integer.class), r.get(APPLICANT.VERSION));
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.withOffsetSameInstant(ZoneOffset.UTC).toInstant();
    }
}
