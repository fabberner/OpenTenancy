package org.opentenancy.property;

import static org.opentenancy.jooq.Tables.TICKET;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.COMMUNITY;
import static org.opentenancy.jooq.Tables.CONTACT_NOTE;
import static org.opentenancy.jooq.Tables.CONTACT_NOTE_LINK;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.jooq.tables.records.PropertyRecord;
import org.opentenancy.shared.address.Address;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.SortOptions;
import org.opentenancy.shared.text.Strings;
import org.opentenancy.shared.time.BusinessDays;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Requires the tenant to be bound (row-level security). Audit fields and version: ADR-013. */
@Repository
class PropertyRepository {

    private static final char LIKE_ESCAPE = '\\';

    private static final Field<Integer> BUILDING_COUNT = DSL.field(
            DSL.selectCount().from(BUILDING).where(BUILDING.PROPERTY_ID.eq(PROPERTY.ID))).as("building_count");

    private static final Field<Integer> UNIT_COUNT = DSL.field(
            DSL.selectCount().from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                    .where(BUILDING.PROPERTY_ID.eq(PROPERTY.ID))).as("unit_count");

    private static final SortOptions SORT = SortOptions.of(Map.of(
            "name", DSL.lower(PROPERTY.NAME),
            "city", DSL.lower(PROPERTY.CITY),
            "units", DSL.field(DSL.selectCount().from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                    .where(BUILDING.PROPERTY_ID.eq(PROPERTY.ID))),
            "id", PROPERTY.ID), "name", PROPERTY.ID);

    /**
     * Units let today (requirement 137): with an activated lease that has begun and not ended (tables of the module
     * {@code tenancy}, read-only here).
     */
    private static final Field<Integer> OCCUPIED_UNITS = DSL.field(
            DSL.select(DSL.countDistinct(LEASE_UNIT.UNIT_ID)).from(LEASE_UNIT)
                    .join(LEASE).on(LEASE.ID.eq(LEASE_UNIT.LEASE_ID))
                    .where(LEASE.PROPERTY_ID.eq(PROPERTY.ID), LEASE.ACTIVATED_AT.isNotNull(),
                            LEASE.START_DATE.le(BusinessDays.TODAY),
                            LEASE.END_DATE.isNull().or(LEASE.END_DATE.ge(BusinessDays.TODAY))))
            .as("occupied_units");

    /** Open tickets of the property (requirement 137; table of the module {@code tickets}, read-only here). */
    private static final Field<Integer> OPEN_TICKETS = DSL.field(
            DSL.selectCount().from(TICKET).where(TICKET.PROPERTY_ID.eq(PROPERTY.ID),
                    TICKET.STATUS.notIn("DONE", "CANCELLED"))).as("open_tickets");

    /** Condominiums have a WEG community (table of module {@code condominium}, read-only here). */
    private static final Condition IS_CONDOMINIUM = DSL.exists(DSL.selectOne().from(COMMUNITY)
            .where(COMMUNITY.PROPERTY_ID.eq(PROPERTY.ID)));

    private static final String PINNED_NOTE = "pinned_note";
    /** Length of the pinned note in the list tooltip, subject included (requirement 221). */
    private static final int PINNED_NOTE_LENGTH = 150;

    private final DSLContext dsl;

    PropertyRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    PageResponse<PropertySummary> list(PageQuery query, boolean includeArchived, Long responsibleUserId) {
        return list(query, includeArchived, responsibleUserId, null, false);
    }

    /**
     * As above, only rental properties or only condominiums (WEG) if {@code kind} is given. {@code withPinnedNote}:
     * the rows carry the first pinned note (requirement 221; only with access to personal data, decision 636).
     */
    PageResponse<PropertySummary> list(PageQuery query, boolean includeArchived, Long responsibleUserId,
            PropertyKind kind, boolean withPinnedNote) {
        List<Condition> conditions = new ArrayList<>();
        if (kind != null) {
            conditions.add(kind == PropertyKind.CONDOMINIUM ? IS_CONDOMINIUM : DSL.not(IS_CONDOMINIUM));
        }
        if (!includeArchived) {
            conditions.add(PROPERTY.ARCHIVED_AT.isNull());
        }
        if (responsibleUserId != null) {
            conditions.add(PROPERTY.RESPONSIBLE_USER_ID.eq(responsibleUserId));
        }
        String pattern = query.containsPattern();
        if (pattern != null) {
            conditions.add(DSL.or(
                    PROPERTY.NAME.likeIgnoreCase(pattern, LIKE_ESCAPE),
                    PROPERTY.STREET.likeIgnoreCase(pattern, LIKE_ESCAPE),
                    PROPERTY.ZIP_CODE.likeIgnoreCase(pattern, LIKE_ESCAPE),
                    PROPERTY.CITY.likeIgnoreCase(pattern, LIKE_ESCAPE)));
        }
        Condition where = DSL.and(conditions);

        // Requirement 125: the number of pinned notes, for an icon in the list.
        Field<Integer> pinnedNotes = DSL.field(DSL.selectCount().from(CONTACT_NOTE_LINK)
                .where(CONTACT_NOTE_LINK.PROPERTY_ID.eq(PROPERTY.ID), CONTACT_NOTE_LINK.PINNED_AT.isNotNull()));
        Field<String> pinnedNote = withPinnedNote ? pinnedNote() : DSL.inline((String) null).as(PINNED_NOTE);
        List<PropertySummary> items = dsl.select(PROPERTY.fields())
                .select(BUILDING_COUNT, UNIT_COUNT, pinnedNotes, OCCUPIED_UNITS, OPEN_TICKETS, pinnedNote)
                .from(PROPERTY)
                .where(where)
                .orderBy(SORT.orderBy(query.sort()))
                .limit(query.size())
                .offset(query.offset())
                .fetch(r -> new PropertySummary(r.get(PROPERTY.ID), r.get(PROPERTY.NAME), address(r),
                        r.get(BUILDING_COUNT), r.get(UNIT_COUNT), r.get(PROPERTY.ARCHIVED_AT) != null,
                        r.get(PROPERTY.RESPONSIBLE_USER_ID), r.get(PROPERTY.COVER_DOCUMENT_ID), r.get(pinnedNotes),
                        r.get(OCCUPIED_UNITS), r.get(OPEN_TICKETS),
                        Strings.shorten(r.get(pinnedNote), PINNED_NOTE_LENGTH)));
        return PageResponse.of(items, query, dsl.fetchCount(PROPERTY, where));
    }

    /**
     * Requirement 221: subject and start of the text of the note pinned last at the property – the note the notes
     * card shows first (tables of module {@code communication}, read-only here).
     */
    private static Field<String> pinnedNote() {
        Field<String> text = DSL.field("concat_ws(' – ', {0}, nullif(btrim(substring({1} from 1 for {2})), ''))",
                String.class, CONTACT_NOTE.SUBJECT, CONTACT_NOTE.BODY, DSL.inline(PINNED_NOTE_LENGTH));
        return DSL.field(DSL.select(text)
                        .from(CONTACT_NOTE_LINK)
                        .join(CONTACT_NOTE).on(CONTACT_NOTE.ID.eq(CONTACT_NOTE_LINK.NOTE_ID))
                        .where(CONTACT_NOTE_LINK.PROPERTY_ID.eq(PROPERTY.ID), CONTACT_NOTE_LINK.PINNED_AT.isNotNull())
                        .orderBy(CONTACT_NOTE_LINK.PINNED_AT.desc(), CONTACT_NOTE.ID.desc())
                        .limit(1))
                .as(PINNED_NOTE);
    }

    /** Sets or removes the cover picture (requirement 049); false if the property does not exist. */
    boolean setCover(long propertyId, Long documentId) {
        return dsl.update(PROPERTY).set(PROPERTY.COVER_DOCUMENT_ID, documentId).where(PROPERTY.ID.eq(propertyId))
                .execute() == 1;
    }

    /** Whether the user is an active user of the bound organization (table of module {@code organization}). */
    boolean isActiveUser(long userId) {
        return dsl.fetchExists(APP_USER, APP_USER.ID.eq(userId), APP_USER.STATUS.eq("ACTIVE"));
    }

    Optional<Property> find(long id) {
        return dsl.selectFrom(PROPERTY).where(PROPERTY.ID.eq(id)).fetchOptional(PropertyRepository::toProperty);
    }

    long insert(String name, Address address, String description, int cappingLimitPercent,
            Long responsibleUserId) {
        return dsl.insertInto(PROPERTY)
                .set(values(name, address, description, cappingLimitPercent, responsibleUserId))
                .returning(PROPERTY.ID).fetchSingle(PROPERTY.ID);
    }

    /** False if the property does not exist or has a different version. */
    boolean update(long id, int expectedVersion, String name, Address address, String description,
            int cappingLimitPercent, Long responsibleUserId) {
        return dsl.update(PROPERTY).set(values(name, address, description, cappingLimitPercent, responsibleUserId))
                .where(PROPERTY.ID.eq(id), PROPERTY.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    boolean setArchived(long id, int expectedVersion, boolean archived) {
        return dsl.update(PROPERTY)
                .set(PROPERTY.ARCHIVED_AT, archived ? DSL.currentOffsetDateTime() : DSL.inline(null, PROPERTY.ARCHIVED_AT))
                .where(PROPERTY.ID.eq(id), PROPERTY.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    /** Deletes the property with its buildings; false if it does not exist or has a different version. */
    boolean delete(long id, int expectedVersion) {
        return dsl.deleteFrom(PROPERTY)
                .where(PROPERTY.ID.eq(id), PROPERTY.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    /** All changeable columns, including nulls (a record would skip values equal to its initial null). */
    private static Map<Field<?>, Object> values(String name, Address address, String description,
            int cappingLimitPercent, Long responsibleUserId) {
        Map<Field<?>, Object> values = new HashMap<>();
        values.put(PROPERTY.CAPPING_LIMIT_PERCENT, cappingLimitPercent);
        values.put(PROPERTY.RESPONSIBLE_USER_ID, responsibleUserId);
        values.put(PROPERTY.NAME, name);
        values.put(PROPERTY.STREET, address.street());
        values.put(PROPERTY.HOUSE_NUMBER, address.houseNumber());
        values.put(PROPERTY.ADDRESS_SUPPLEMENT, address.addressSupplement());
        values.put(PROPERTY.ZIP_CODE, address.zipCode());
        values.put(PROPERTY.CITY, address.city());
        values.put(PROPERTY.COUNTRY_CODE, address.countryCode());
        values.put(PROPERTY.DESCRIPTION, description);
        return values;
    }

    private static Address address(Record r) {
        return new Address(r.get(PROPERTY.STREET), r.get(PROPERTY.HOUSE_NUMBER), r.get(PROPERTY.ADDRESS_SUPPLEMENT),
                r.get(PROPERTY.ZIP_CODE), r.get(PROPERTY.CITY), r.get(PROPERTY.COUNTRY_CODE));
    }

    private static Property toProperty(PropertyRecord r) {
        return new Property(r.getId(), r.getName(), address(r), r.getDescription(), r.getArchivedAt(),
                r.getCappingLimitPercent(), r.getResponsibleUserId(), r.getVersion(), r.getCoverDocumentId());
    }
}
