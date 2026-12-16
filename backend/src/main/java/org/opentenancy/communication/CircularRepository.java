package org.opentenancy.communication;

import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CIRCULAR;
import static org.opentenancy.jooq.Tables.CIRCULAR_RECIPIENT;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.OUTGOING_EMAIL;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.opentenancy.jooq.Tables.PORTAL_ACCOUNT;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.communication.CircularAudience.Channel;
import org.opentenancy.communication.CircularAudience.LeaseCandidate;
import org.opentenancy.communication.CircularAudience.OwnerCandidate;
import org.opentenancy.communication.LetterFacts.Address;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.SortOptions;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record1;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Circulars and their recipients (requirement 178). Requires the tenant to be bound (row-level security). */
@Repository
class CircularRepository {

    private static final char LIKE_ESCAPE = '\\';
    private static final SortOptions SORT = SortOptions.of(Map.of("createdAt", CIRCULAR.CREATED_AT), "createdAt",
            CIRCULAR.ID);
    private static final Field<Integer> RECIPIENTS = DSL.field(DSL.select(DSL.count()).from(CIRCULAR_RECIPIENT)
            .where(CIRCULAR_RECIPIENT.CIRCULAR_ID.eq(CIRCULAR.ID))).as("recipients");
    private static final Field<Integer> READ = DSL.field(DSL.select(DSL.count()).from(CIRCULAR_RECIPIENT)
            .where(CIRCULAR_RECIPIENT.CIRCULAR_ID.eq(CIRCULAR.ID), CIRCULAR_RECIPIENT.READ_AT.isNotNull()))
            .as("read");

    private final DSLContext dsl;

    CircularRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    enum Status {
        SENT,
        WITHDRAWN
    }

    /** The text in a second language, kept for an unchanged shipped template. */
    record Translation(String language, String subject, String body) {

        @Override
        public String toString() {
            return "Translation[language=" + language + "]";
        }
    }

    record NewCircular(long propertyId, String subject, String body, String language, String templateCode,
            Translation translation, LocalDate referenceDate, LocalDate visibleFrom, LocalDate visibleTo,
            Set<Channel> channels, boolean includeOwners, Set<Long> buildingIds, Set<Long> unitIds,
            Long appointmentId, Long inspectionId) {
    }

    record Circular(long id, long propertyId, String propertyName, String subject, String body, String language,
            String templateCode, LocalDate referenceDate, LocalDate visibleFrom, LocalDate visibleTo,
            List<Channel> channels, boolean includeOwners, List<Long> buildingIds, List<Long> unitIds, Status status,
            Long appointmentId, Long inspectionId, Long lettersDocumentId, Long noticeDocumentId, Instant createdAt,
            int recipients, int read, int version) {

        @Override
        public String toString() {
            return "Circular[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    /** One household and channel; {@code name} is the lease reference with the tenants or the owner's name. */
    record Recipient(long id, Long leaseId, Long contactId, String name, Channel channel, String language,
            Long emailId, String emailStatus, Instant readAt) {

        @Override
        public String toString() {
            return "Recipient[id=" + id + ", channel=" + channel + ", redacted]";
        }
    }

    /** A circular as the portal user sees it, in their language when it was kept. */
    record PortalCircular(long id, String subject, String body, String propertyName, LocalDate visibleFrom,
            LocalDate visibleTo, Instant publishedAt, Instant readAt) {

        @Override
        public String toString() {
            return "PortalCircular[id=" + id + ", redacted]";
        }
    }

    // Writing

    long insert(NewCircular c) {
        return dsl.insertInto(CIRCULAR)
                .set(CIRCULAR.PROPERTY_ID, c.propertyId())
                .set(CIRCULAR.SUBJECT, c.subject())
                .set(CIRCULAR.BODY, c.body())
                .set(CIRCULAR.LANGUAGE, c.language())
                .set(CIRCULAR.TEMPLATE_CODE, c.templateCode())
                .set(CIRCULAR.ALT_LANGUAGE, c.translation() == null ? null : c.translation().language())
                .set(CIRCULAR.ALT_SUBJECT, c.translation() == null ? null : c.translation().subject())
                .set(CIRCULAR.ALT_BODY, c.translation() == null ? null : c.translation().body())
                .set(CIRCULAR.REFERENCE_DATE, c.referenceDate())
                .set(CIRCULAR.VISIBLE_FROM, c.visibleFrom())
                .set(CIRCULAR.VISIBLE_TO, c.visibleTo())
                .set(CIRCULAR.CHANNELS, c.channels().stream().map(Channel::name).toArray(String[]::new))
                .set(CIRCULAR.INCLUDE_OWNERS, c.includeOwners())
                .set(CIRCULAR.BUILDING_IDS, c.buildingIds().stream().sorted().toArray(Long[]::new))
                .set(CIRCULAR.UNIT_IDS, c.unitIds().stream().sorted().toArray(Long[]::new))
                .set(CIRCULAR.APPOINTMENT_ID, c.appointmentId())
                .set(CIRCULAR.INSPECTION_ID, c.inspectionId())
                .returning(CIRCULAR.ID).fetchSingle(CIRCULAR.ID);
    }

    void insertRecipient(long circularId, Long leaseId, Long contactId, Channel channel, String language,
            Long portalAccountId, Long emailId) {
        dsl.insertInto(CIRCULAR_RECIPIENT)
                .set(CIRCULAR_RECIPIENT.CIRCULAR_ID, circularId)
                .set(CIRCULAR_RECIPIENT.LEASE_ID, leaseId)
                .set(CIRCULAR_RECIPIENT.CONTACT_ID, contactId)
                .set(CIRCULAR_RECIPIENT.CHANNEL, channel.name())
                .set(CIRCULAR_RECIPIENT.LANGUAGE, language)
                .set(CIRCULAR_RECIPIENT.PORTAL_ACCOUNT_ID, portalAccountId)
                .set(CIRCULAR_RECIPIENT.EMAIL_ID, emailId)
                .execute();
    }

    void setDocuments(long circularId, Long lettersDocumentId, Long noticeDocumentId) {
        dsl.update(CIRCULAR)
                .set(CIRCULAR.LETTERS_DOCUMENT_ID, lettersDocumentId)
                .set(CIRCULAR.NOTICE_DOCUMENT_ID, noticeDocumentId)
                .where(CIRCULAR.ID.eq(circularId)).execute();
    }

    boolean withdraw(long circularId, int expectedVersion) {
        return dsl.update(CIRCULAR).set(CIRCULAR.STATUS, Status.WITHDRAWN.name())
                .where(CIRCULAR.ID.eq(circularId), CIRCULAR.VERSION.eq(expectedVersion)).execute() == 1;
    }

    // Reading

    Optional<Circular> find(long id) {
        return select().where(CIRCULAR.ID.eq(id)).fetchOptional(CircularRepository::toCircular);
    }

    record Filter(Long propertyId, Long appointmentId, Long inspectionId) {
    }

    PageResponse<Circular> list(Filter filter, PageQuery query) {
        List<Condition> conditions = new ArrayList<>();
        if (filter.propertyId() != null) {
            conditions.add(CIRCULAR.PROPERTY_ID.eq(filter.propertyId()));
        }
        if (filter.appointmentId() != null) {
            conditions.add(CIRCULAR.APPOINTMENT_ID.eq(filter.appointmentId()));
        }
        if (filter.inspectionId() != null) {
            conditions.add(CIRCULAR.INSPECTION_ID.eq(filter.inspectionId()));
        }
        String pattern = query.containsPattern();
        if (pattern != null) {
            conditions.add(DSL.or(CIRCULAR.SUBJECT.likeIgnoreCase(pattern, LIKE_ESCAPE),
                    PROPERTY.NAME.likeIgnoreCase(pattern, LIKE_ESCAPE)));
        }
        Condition where = DSL.and(conditions);
        List<Circular> items = select().where(where)
                .orderBy(SORT.orderBy(query.sort() == null ? "createdAt,desc" : query.sort()))
                .limit(query.size()).offset(query.offset()).fetch(CircularRepository::toCircular);
        long total = dsl.fetchCount(DSL.selectOne().from(CIRCULAR)
                .join(PROPERTY).on(PROPERTY.ID.eq(CIRCULAR.PROPERTY_ID)).where(where));
        return PageResponse.of(items, query, total);
    }

    List<Recipient> recipients(long circularId) {
        Field<String> leaseName = DSL.field(DSL.select(DSL.groupConcat(CONTACT.DISPLAY_NAME).separator("; "))
                .from(LEASE_PARTY).join(CONTACT).on(CONTACT.ID.eq(LEASE_PARTY.CONTACT_ID))
                .where(LEASE_PARTY.LEASE_ID.eq(CIRCULAR_RECIPIENT.LEASE_ID), LEASE_PARTY.ROLE.eq("TENANT")));
        return dsl.select(CIRCULAR_RECIPIENT.fields())
                .select(LEASE.REFERENCE, leaseName.as("tenants"), CONTACT.DISPLAY_NAME, OUTGOING_EMAIL.STATUS)
                .from(CIRCULAR_RECIPIENT)
                .leftJoin(LEASE).on(LEASE.ID.eq(CIRCULAR_RECIPIENT.LEASE_ID))
                .leftJoin(CONTACT).on(CONTACT.ID.eq(CIRCULAR_RECIPIENT.CONTACT_ID))
                .leftJoin(OUTGOING_EMAIL).on(OUTGOING_EMAIL.ID.eq(CIRCULAR_RECIPIENT.EMAIL_ID))
                .where(CIRCULAR_RECIPIENT.CIRCULAR_ID.eq(circularId))
                .orderBy(LEASE.REFERENCE.nullsLast(), CONTACT.DISPLAY_NAME, CIRCULAR_RECIPIENT.CHANNEL,
                        CIRCULAR_RECIPIENT.ID)
                .fetch(r -> {
                    String name = r.get(CIRCULAR_RECIPIENT.LEASE_ID) != null
                            ? r.get(LEASE.REFERENCE) + " – " + r.get("tenants", String.class)
                            : r.get(CONTACT.DISPLAY_NAME);
                    return new Recipient(r.get(CIRCULAR_RECIPIENT.ID), r.get(CIRCULAR_RECIPIENT.LEASE_ID),
                            r.get(CIRCULAR_RECIPIENT.CONTACT_ID), name,
                            Channel.valueOf(r.get(CIRCULAR_RECIPIENT.CHANNEL)), r.get(CIRCULAR_RECIPIENT.LANGUAGE),
                            r.get(CIRCULAR_RECIPIENT.EMAIL_ID), r.get(OUTGOING_EMAIL.STATUS),
                            instant(r.get(CIRCULAR_RECIPIENT.READ_AT)));
                });
    }

    // Recipients

    /** The leases of the property with their units and buildings. */
    List<LeaseCandidate> leaseCandidates(long propertyId) {
        Map<Long, Set<Long>> units = new LinkedHashMap<>();
        Map<Long, Set<Long>> buildings = new LinkedHashMap<>();
        dsl.select(LEASE_UNIT.LEASE_ID, UNIT.ID, UNIT.BUILDING_ID).from(LEASE_UNIT)
                .join(UNIT).on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID))
                .join(LEASE).on(LEASE.ID.eq(LEASE_UNIT.LEASE_ID))
                .where(LEASE.PROPERTY_ID.eq(propertyId))
                .forEach(r -> {
                    units.computeIfAbsent(r.value1(), k -> new HashSet<>()).add(r.value2());
                    if (r.value3() != null) {
                        buildings.computeIfAbsent(r.value1(), k -> new HashSet<>()).add(r.value3());
                    }
                });
        return dsl.select(LEASE.ID, LEASE.ACTIVATED_AT, LEASE.START_DATE, LEASE.END_DATE).from(LEASE)
                .where(LEASE.PROPERTY_ID.eq(propertyId)).orderBy(LEASE.REFERENCE)
                .fetch(r -> new LeaseCandidate(r.value1(), r.value2() != null, r.value3(), r.value4(),
                        units.getOrDefault(r.value1(), Set.of()), buildings.getOrDefault(r.value1(), Set.of())));
    }

    List<OwnerCandidate> ownerCandidates(long propertyId) {
        return dsl.select(OWNERSHIP.OWNER_CONTACT_ID, OWNERSHIP.UNIT_ID, UNIT.BUILDING_ID, OWNERSHIP.VALID_FROM,
                        OWNERSHIP.VALID_TO)
                .from(OWNERSHIP).leftJoin(UNIT).on(UNIT.ID.eq(OWNERSHIP.UNIT_ID))
                .where(OWNERSHIP.PROPERTY_ID.eq(propertyId)).orderBy(OWNERSHIP.ID)
                .fetch(r -> new OwnerCandidate(r.value1(), r.value2(), r.value3(), r.value4(), r.value5()));
    }

    /** The tenants of the lease on the day (all tenants when none is current). */
    List<Long> tenants(long leaseId, LocalDate day) {
        List<Record> parties = dsl.select(LEASE_PARTY.CONTACT_ID, LEASE_PARTY.VALID_FROM, LEASE_PARTY.VALID_TO)
                .from(LEASE_PARTY).where(LEASE_PARTY.LEASE_ID.eq(leaseId), LEASE_PARTY.ROLE.eq("TENANT"))
                .orderBy(LEASE_PARTY.ID).fetch().map(r -> r);
        List<Long> current = parties.stream()
                .filter(r -> (r.get(LEASE_PARTY.VALID_FROM) == null || !r.get(LEASE_PARTY.VALID_FROM).isAfter(day))
                        && (r.get(LEASE_PARTY.VALID_TO) == null || !r.get(LEASE_PARTY.VALID_TO).isBefore(day)))
                .map(r -> r.get(LEASE_PARTY.CONTACT_ID)).toList();
        return !current.isEmpty() ? current : parties.stream().map(r -> r.get(LEASE_PARTY.CONTACT_ID)).toList();
    }

    /** Active portal accounts of the contacts: account ID by contact ID (a contact has at most one). */
    Map<Long, Long> portalAccounts(Set<Long> contactIds) {
        Map<Long, Long> accounts = new LinkedHashMap<>();
        if (contactIds.isEmpty()) {
            return accounts;
        }
        dsl.select(PORTAL_ACCOUNT.CONTACT_ID, PORTAL_ACCOUNT.ID).from(PORTAL_ACCOUNT)
                .where(PORTAL_ACCOUNT.CONTACT_ID.in(contactIds), PORTAL_ACCOUNT.STATUS.eq("ACTIVE"))
                .orderBy(PORTAL_ACCOUNT.ID)
                .forEach(r -> accounts.putIfAbsent(r.value1(), r.value2()));
        return accounts;
    }

    record PropertyFacts(String name, String address, List<Long> buildingIds, Map<Long, Long> buildingOfUnit) {
    }

    Optional<PropertyFacts> property(long propertyId) {
        return dsl.selectFrom(PROPERTY).where(PROPERTY.ID.eq(propertyId)).fetchOptional().map(p -> {
            List<Long> buildings = dsl.select(BUILDING.ID).from(BUILDING).where(BUILDING.PROPERTY_ID.eq(propertyId))
                    .orderBy(BUILDING.NAME, BUILDING.ID).fetch(Record1::value1);
            Map<Long, Long> buildingOfUnit = new LinkedHashMap<>();
            dsl.select(UNIT.ID, UNIT.BUILDING_ID).from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                    .where(BUILDING.PROPERTY_ID.eq(propertyId))
                    .forEach(r -> buildingOfUnit.put(r.value1(), r.value2()));
            String address = p.getStreet() == null ? ""
                    : new Address(p.getStreet(), p.getHouseNumber(), null, p.getZipCode(), p.getCity()).singleLine();
            return new PropertyFacts(p.getName(), address, buildings, buildingOfUnit);
        });
    }

    /** A building for the stairwell notice: its name and address. */
    record BuildingFacts(String name, String address) {
    }

    Optional<BuildingFacts> building(long buildingId) {
        return dsl.selectFrom(BUILDING).where(BUILDING.ID.eq(buildingId)).fetchOptional()
                .map(b -> new BuildingFacts(b.getName(), b.getStreet() == null ? null
                        : new Address(b.getStreet(), b.getHouseNumber(), null, b.getZipCode(), b.getCity())
                                .singleLine()));
    }

    // Portal

    /**
     * The circulars of the portal account that are not withdrawn, visible from today and shown until at most a year
     * after their display period; the text in the account's language when it was kept.
     */
    List<PortalCircular> forPortal(long portalAccountId, LocalDate today) {
        return dsl.select(CIRCULAR.fields()).select(PROPERTY.NAME, CIRCULAR_RECIPIENT.LANGUAGE,
                        CIRCULAR_RECIPIENT.READ_AT)
                .from(CIRCULAR_RECIPIENT)
                .join(CIRCULAR).on(CIRCULAR.ID.eq(CIRCULAR_RECIPIENT.CIRCULAR_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(CIRCULAR.PROPERTY_ID))
                .where(CIRCULAR_RECIPIENT.PORTAL_ACCOUNT_ID.eq(portalAccountId),
                        CIRCULAR.STATUS.eq(Status.SENT.name()), CIRCULAR.VISIBLE_FROM.le(today),
                        CIRCULAR.VISIBLE_TO.ge(today.minusYears(1)))
                .orderBy(CIRCULAR.VISIBLE_FROM.desc(), CIRCULAR.ID.desc())
                .fetch(r -> {
                    boolean translated = r.get(CIRCULAR_RECIPIENT.LANGUAGE).equals(r.get(CIRCULAR.ALT_LANGUAGE));
                    return new PortalCircular(r.get(CIRCULAR.ID),
                            translated ? r.get(CIRCULAR.ALT_SUBJECT) : r.get(CIRCULAR.SUBJECT),
                            translated ? r.get(CIRCULAR.ALT_BODY) : r.get(CIRCULAR.BODY), r.get(PROPERTY.NAME),
                            r.get(CIRCULAR.VISIBLE_FROM), r.get(CIRCULAR.VISIBLE_TO),
                            instant(r.get(CIRCULAR.CREATED_AT)), instant(r.get(CIRCULAR_RECIPIENT.READ_AT)));
                });
    }

    /** Marks the circular read by the account; false when it is not one of the account's. */
    boolean markRead(long portalAccountId, long circularId, Instant now) {
        boolean known = dsl.fetchExists(CIRCULAR_RECIPIENT, CIRCULAR_RECIPIENT.PORTAL_ACCOUNT_ID.eq(portalAccountId),
                CIRCULAR_RECIPIENT.CIRCULAR_ID.eq(circularId));
        dsl.update(CIRCULAR_RECIPIENT).set(CIRCULAR_RECIPIENT.READ_AT, now.atOffset(ZoneOffset.UTC))
                .where(CIRCULAR_RECIPIENT.PORTAL_ACCOUNT_ID.eq(portalAccountId),
                        CIRCULAR_RECIPIENT.CIRCULAR_ID.eq(circularId), CIRCULAR_RECIPIENT.READ_AT.isNull())
                .execute();
        return known;
    }

    boolean appointmentExists(long id) {
        return dsl.fetchExists(DSL.table("appointment"), DSL.field("id", Long.class).eq(id));
    }

    boolean inspectionExists(long id) {
        return dsl.fetchExists(DSL.table("inspection"), DSL.field("id", Long.class).eq(id));
    }

    // Mapping

    private org.jooq.SelectOnConditionStep<Record> select() {
        return dsl.select(CIRCULAR.fields()).select(PROPERTY.NAME, RECIPIENTS, READ)
                .from(CIRCULAR).join(PROPERTY).on(PROPERTY.ID.eq(CIRCULAR.PROPERTY_ID));
    }

    private static Circular toCircular(Record r) {
        return new Circular(r.get(CIRCULAR.ID), r.get(CIRCULAR.PROPERTY_ID), r.get(PROPERTY.NAME),
                r.get(CIRCULAR.SUBJECT), r.get(CIRCULAR.BODY), r.get(CIRCULAR.LANGUAGE), r.get(CIRCULAR.TEMPLATE_CODE),
                r.get(CIRCULAR.REFERENCE_DATE), r.get(CIRCULAR.VISIBLE_FROM), r.get(CIRCULAR.VISIBLE_TO),
                Arrays.stream(r.get(CIRCULAR.CHANNELS)).map(Channel::valueOf).toList(),
                r.get(CIRCULAR.INCLUDE_OWNERS), Arrays.asList(r.get(CIRCULAR.BUILDING_IDS)),
                Arrays.asList(r.get(CIRCULAR.UNIT_IDS)), Status.valueOf(r.get(CIRCULAR.STATUS)),
                r.get(CIRCULAR.APPOINTMENT_ID), r.get(CIRCULAR.INSPECTION_ID), r.get(CIRCULAR.LETTERS_DOCUMENT_ID),
                r.get(CIRCULAR.NOTICE_DOCUMENT_ID), instant(r.get(CIRCULAR.CREATED_AT)), r.get(RECIPIENTS),
                r.get(READ), r.get(CIRCULAR.VERSION));
    }

    private static Instant instant(java.time.OffsetDateTime time) {
        return time == null ? null : time.toInstant();
    }
}
