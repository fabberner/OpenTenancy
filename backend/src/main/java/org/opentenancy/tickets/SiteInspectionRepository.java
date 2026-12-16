package org.opentenancy.tickets;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.INSPECTION;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.SITE_INSPECTION;
import static org.opentenancy.jooq.Tables.SITE_INSPECTION_ITEM;
import static org.opentenancy.jooq.Tables.SITE_INSPECTION_PHOTO;
import static org.opentenancy.jooq.Tables.TICKET;
import static org.opentenancy.jooq.Tables.UNIT;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.SortOptions;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.SelectOnConditionStep;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Site inspections, their items and photos (requirement 179). Requires the tenant to be bound. */
@Repository
class SiteInspectionRepository {

    private static final SortOptions SORT = SortOptions.of(Map.of("createdAt", SITE_INSPECTION.CREATED_AT),
            "createdAt", SITE_INSPECTION.ID);
    private static final Field<Long> CURRENT_USER = DSL.field("current_app_user_id()", Long.class);

    private final DSLContext dsl;

    SiteInspectionRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    enum Status {
        IN_PROGRESS, COMPLETED, CANCELLED
    }

    enum Result {
        OK, DEFECT, NOT_CHECKED
    }

    record SiteInspection(long id, long propertyId, String propertyName, String templateName, String language,
            List<Long> buildingIds, Status status, String deviceId, String deviceName, Instant deviceSince,
            String deviceUserName, String participants, String weather, Instant completedAt, Long documentId,
            Long inspectionId, Instant createdAt, int defects, int answered, int items, int version) {
    }

    /** A point of the walk-through; {@code extra}: a defect added on site without a point of the checklist. */
    record Item(long id, UUID clientId, int position, String section, String text, String hint, boolean extra,
            Result result, String note, String place, Long buildingId, Long unitId, TicketPriority priority,
            Long ticketId, Integer ticketNumber, List<Photo> photos) {
    }

    record Photo(long id, UUID clientId, Long documentId) {
    }

    /** What the device sends for an item; text and section only count for extra defects. */
    record ItemData(int position, String section, String text, Result result, String note, String place,
            Long buildingId, Long unitId, TicketPriority priority) {

        @Override
        public String toString() {
            return "ItemData[result=" + result + ", redacted]";
        }
    }

    record Start(long propertyId, String templateName, String language, List<Long> buildingIds, String deviceId,
            String deviceName, Long inspectionId) {
    }

    long insert(Start s) {
        return dsl.insertInto(SITE_INSPECTION)
                .set(SITE_INSPECTION.PROPERTY_ID, s.propertyId())
                .set(SITE_INSPECTION.TEMPLATE_NAME, s.templateName())
                .set(SITE_INSPECTION.LANGUAGE, s.language())
                .set(SITE_INSPECTION.BUILDING_IDS, s.buildingIds().toArray(Long[]::new))
                .set(SITE_INSPECTION.DEVICE_ID, s.deviceId())
                .set(SITE_INSPECTION.DEVICE_NAME, s.deviceName())
                .set(SITE_INSPECTION.DEVICE_SINCE, DSL.currentOffsetDateTime())
                .set(SITE_INSPECTION.INSPECTION_ID, s.inspectionId())
                .returning(SITE_INSPECTION.ID).fetchOne(SITE_INSPECTION.ID);
    }

    void insertItem(long siteInspectionId, UUID clientId, int position, String section, String text, String hint) {
        dsl.insertInto(SITE_INSPECTION_ITEM)
                .set(SITE_INSPECTION_ITEM.SITE_INSPECTION_ID, siteInspectionId)
                .set(SITE_INSPECTION_ITEM.CLIENT_ID, clientId)
                .set(SITE_INSPECTION_ITEM.POSITION, position)
                .set(SITE_INSPECTION_ITEM.SECTION, section)
                .set(SITE_INSPECTION_ITEM.TEXT, text)
                .set(SITE_INSPECTION_ITEM.HINT, hint)
                .execute();
    }

    Optional<SiteInspection> find(long id) {
        return select().where(SITE_INSPECTION.ID.eq(id)).fetchOptional(this::toInspection);
    }

    Optional<Long> running(long propertyId) {
        return dsl.select(SITE_INSPECTION.ID).from(SITE_INSPECTION)
                .where(SITE_INSPECTION.PROPERTY_ID.eq(propertyId), SITE_INSPECTION.STATUS.eq(Status.IN_PROGRESS.name()))
                .fetchOptional(SITE_INSPECTION.ID);
    }

    PageResponse<SiteInspection> list(long propertyId, PageQuery query) {
        Condition where = SITE_INSPECTION.PROPERTY_ID.eq(propertyId);
        List<SiteInspection> items = select().where(where)
                .orderBy(SORT.orderBy(query.sort() == null ? "createdAt,desc" : query.sort()))
                .limit(query.size()).offset(query.offset()).fetch(this::toInspection);
        return PageResponse.of(items, query, dsl.fetchCount(SITE_INSPECTION, where));
    }

    List<Item> items(long siteInspectionId) {
        Map<Long, List<Photo>> photos = new HashMap<>();
        dsl.select(SITE_INSPECTION_PHOTO.ID, SITE_INSPECTION_PHOTO.ITEM_ID, SITE_INSPECTION_PHOTO.CLIENT_ID,
                        SITE_INSPECTION_PHOTO.DOCUMENT_ID)
                .from(SITE_INSPECTION_PHOTO)
                .join(SITE_INSPECTION_ITEM).on(SITE_INSPECTION_ITEM.ID.eq(SITE_INSPECTION_PHOTO.ITEM_ID))
                .where(SITE_INSPECTION_ITEM.SITE_INSPECTION_ID.eq(siteInspectionId))
                .orderBy(SITE_INSPECTION_PHOTO.ID)
                .forEach(r -> photos.computeIfAbsent(r.get(SITE_INSPECTION_PHOTO.ITEM_ID), k -> new ArrayList<>())
                        .add(new Photo(r.get(SITE_INSPECTION_PHOTO.ID), r.get(SITE_INSPECTION_PHOTO.CLIENT_ID),
                                r.get(SITE_INSPECTION_PHOTO.DOCUMENT_ID))));
        return dsl.select(SITE_INSPECTION_ITEM.asterisk(), TICKET.NUMBER)
                .from(SITE_INSPECTION_ITEM)
                .leftJoin(TICKET).on(TICKET.ID.eq(SITE_INSPECTION_ITEM.TICKET_ID))
                .where(SITE_INSPECTION_ITEM.SITE_INSPECTION_ID.eq(siteInspectionId))
                .orderBy(SITE_INSPECTION_ITEM.POSITION, SITE_INSPECTION_ITEM.ID)
                .fetch(r -> new Item(r.get(SITE_INSPECTION_ITEM.ID), r.get(SITE_INSPECTION_ITEM.CLIENT_ID),
                        r.get(SITE_INSPECTION_ITEM.POSITION), r.get(SITE_INSPECTION_ITEM.SECTION),
                        r.get(SITE_INSPECTION_ITEM.TEXT), r.get(SITE_INSPECTION_ITEM.HINT),
                        r.get(SITE_INSPECTION_ITEM.EXTRA), enumOf(Result.class, r.get(SITE_INSPECTION_ITEM.RESULT)),
                        r.get(SITE_INSPECTION_ITEM.NOTE), r.get(SITE_INSPECTION_ITEM.PLACE),
                        r.get(SITE_INSPECTION_ITEM.BUILDING_ID), r.get(SITE_INSPECTION_ITEM.UNIT_ID),
                        enumOf(TicketPriority.class, r.get(SITE_INSPECTION_ITEM.PRIORITY)),
                        r.get(SITE_INSPECTION_ITEM.TICKET_ID), r.get(TICKET.NUMBER),
                        photos.getOrDefault(r.get(SITE_INSPECTION_ITEM.ID), List.of())));
    }

    Optional<Long> itemId(long siteInspectionId, UUID clientId) {
        return dsl.select(SITE_INSPECTION_ITEM.ID).from(SITE_INSPECTION_ITEM)
                .where(SITE_INSPECTION_ITEM.SITE_INSPECTION_ID.eq(siteInspectionId),
                        SITE_INSPECTION_ITEM.CLIENT_ID.eq(clientId))
                .fetchOptional(SITE_INSPECTION_ITEM.ID);
    }

    /** Changes the result of a point of the checklist. */
    void updateItem(long itemId, ItemData d) {
        dsl.update(SITE_INSPECTION_ITEM)
                .set(SITE_INSPECTION_ITEM.RESULT, d.result() == null ? null : d.result().name())
                .set(SITE_INSPECTION_ITEM.NOTE, d.note())
                .set(SITE_INSPECTION_ITEM.PLACE, d.place())
                .set(SITE_INSPECTION_ITEM.BUILDING_ID, d.buildingId())
                .set(SITE_INSPECTION_ITEM.UNIT_ID, d.unitId())
                .set(SITE_INSPECTION_ITEM.PRIORITY, d.priority() == null ? null : d.priority().name())
                .where(SITE_INSPECTION_ITEM.ID.eq(itemId))
                .execute();
    }

    /** Changes an extra defect: also its text and section. */
    void updateExtra(long itemId, ItemData d) {
        dsl.update(SITE_INSPECTION_ITEM)
                .set(SITE_INSPECTION_ITEM.TEXT, d.text())
                .set(SITE_INSPECTION_ITEM.SECTION, d.section())
                .where(SITE_INSPECTION_ITEM.ID.eq(itemId))
                .execute();
        updateItem(itemId, d);
    }

    /** Adds an extra defect; a second insert of the same client ID (a repeated upload) changes nothing. */
    void insertExtra(long siteInspectionId, UUID clientId, ItemData d) {
        dsl.insertInto(SITE_INSPECTION_ITEM)
                .set(SITE_INSPECTION_ITEM.SITE_INSPECTION_ID, siteInspectionId)
                .set(SITE_INSPECTION_ITEM.CLIENT_ID, clientId)
                .set(SITE_INSPECTION_ITEM.POSITION, d.position())
                .set(SITE_INSPECTION_ITEM.SECTION, d.section())
                .set(SITE_INSPECTION_ITEM.TEXT, d.text())
                .set(SITE_INSPECTION_ITEM.EXTRA, true)
                .onConflict(SITE_INSPECTION_ITEM.SITE_INSPECTION_ID, SITE_INSPECTION_ITEM.CLIENT_ID).doNothing()
                .execute();
    }

    void deleteItem(long itemId) {
        dsl.deleteFrom(SITE_INSPECTION_ITEM).where(SITE_INSPECTION_ITEM.ID.eq(itemId)).execute();
    }

    Optional<Photo> photo(long itemId, UUID clientId) {
        return dsl.selectFrom(SITE_INSPECTION_PHOTO)
                .where(SITE_INSPECTION_PHOTO.ITEM_ID.eq(itemId), SITE_INSPECTION_PHOTO.CLIENT_ID.eq(clientId))
                .fetchOptional(r -> new Photo(r.getId(), r.getClientId(), r.getDocumentId()));
    }

    void insertPhoto(long itemId, UUID clientId, long documentId) {
        dsl.insertInto(SITE_INSPECTION_PHOTO)
                .set(SITE_INSPECTION_PHOTO.ITEM_ID, itemId)
                .set(SITE_INSPECTION_PHOTO.CLIENT_ID, clientId)
                .set(SITE_INSPECTION_PHOTO.DOCUMENT_ID, documentId)
                .execute();
    }

    void deletePhoto(long photoId) {
        dsl.deleteFrom(SITE_INSPECTION_PHOTO).where(SITE_INSPECTION_PHOTO.ID.eq(photoId)).execute();
    }

    void setPhotoDocument(long photoId, long documentId) {
        dsl.update(SITE_INSPECTION_PHOTO).set(SITE_INSPECTION_PHOTO.DOCUMENT_ID, documentId)
                .where(SITE_INSPECTION_PHOTO.ID.eq(photoId)).execute();
    }

    void setTicket(long itemId, long ticketId) {
        dsl.update(SITE_INSPECTION_ITEM).set(SITE_INSPECTION_ITEM.TICKET_ID, ticketId)
                .where(SITE_INSPECTION_ITEM.ID.eq(itemId)).execute();
    }

    /** The walk-through now belongs to this device and the current user (decision 495). */
    void takeOver(long id, String deviceId, String deviceName) {
        dsl.update(SITE_INSPECTION)
                .set(SITE_INSPECTION.DEVICE_ID, deviceId)
                .set(SITE_INSPECTION.DEVICE_NAME, deviceName)
                .set(SITE_INSPECTION.DEVICE_SINCE, DSL.currentOffsetDateTime())
                .set(SITE_INSPECTION.DEVICE_USER_ID, CURRENT_USER)
                .where(SITE_INSPECTION.ID.eq(id))
                .execute();
    }

    void complete(long id, String participants, String weather, Long documentId, Long inspectionId) {
        dsl.update(SITE_INSPECTION)
                .set(SITE_INSPECTION.STATUS, Status.COMPLETED.name())
                .set(SITE_INSPECTION.COMPLETED_AT, DSL.currentOffsetDateTime())
                .set(SITE_INSPECTION.PARTICIPANTS, participants)
                .set(SITE_INSPECTION.WEATHER, weather)
                .set(SITE_INSPECTION.DOCUMENT_ID, documentId)
                .set(SITE_INSPECTION.INSPECTION_ID, inspectionId)
                .where(SITE_INSPECTION.ID.eq(id))
                .execute();
    }

    void cancel(long id) {
        dsl.update(SITE_INSPECTION).set(SITE_INSPECTION.STATUS, Status.CANCELLED.name())
                .where(SITE_INSPECTION.ID.eq(id)).execute();
    }

    /** The planned inspection of kind "Site inspection" of the property that is due first (decision 498). */
    Optional<Long> plannedInspection(long propertyId) {
        return dsl.select(INSPECTION.ID).from(INSPECTION)
                .where(INSPECTION.PROPERTY_ID.eq(propertyId), INSPECTION.KIND.eq("SITE_INSPECTION"))
                .orderBy(INSPECTION.LAST_DATE.asc().nullsFirst(), INSPECTION.ID)
                .limit(1).fetchOptional(INSPECTION.ID);
    }

    boolean inspectionOfProperty(long inspectionId, long propertyId) {
        return dsl.fetchExists(INSPECTION, INSPECTION.ID.eq(inspectionId), INSPECTION.PROPERTY_ID.eq(propertyId));
    }

    record PropertyInfo(String name, boolean archived, List<Long> buildingIds) {
    }

    Optional<PropertyInfo> property(long propertyId) {
        return dsl.select(PROPERTY.NAME, PROPERTY.ARCHIVED_AT).from(PROPERTY).where(PROPERTY.ID.eq(propertyId))
                .fetchOptional(r -> new PropertyInfo(r.get(PROPERTY.NAME), r.get(PROPERTY.ARCHIVED_AT) != null,
                        dsl.select(BUILDING.ID).from(BUILDING).where(BUILDING.PROPERTY_ID.eq(propertyId))
                                .orderBy(BUILDING.ID).fetch(BUILDING.ID)));
    }

    Map<Long, String> buildingNames(long propertyId) {
        Map<Long, String> names = new HashMap<>();
        dsl.select(BUILDING.ID, BUILDING.NAME).from(BUILDING).where(BUILDING.PROPERTY_ID.eq(propertyId))
                .forEach(r -> names.put(r.get(BUILDING.ID), r.get(BUILDING.NAME)));
        return names;
    }

    Map<Long, String> unitNames(long propertyId) {
        Map<Long, String> names = new HashMap<>();
        dsl.select(UNIT.ID, UNIT.NAME).from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(BUILDING.PROPERTY_ID.eq(propertyId))
                .forEach(r -> names.put(r.get(UNIT.ID), r.get(UNIT.NAME)));
        return names;
    }

    boolean openTicketOfProperty(long ticketId, long propertyId) {
        return dsl.fetchExists(TICKET, TICKET.ID.eq(ticketId), TICKET.PROPERTY_ID.eq(propertyId),
                TICKET.STATUS.notIn("DONE", "CANCELLED"));
    }

    String organizationName() {
        return dsl.select(ORGANIZATION.NAME).from(ORGANIZATION)
                .where(ORGANIZATION.ID.eq(DSL.field("current_tenant_id()", Long.class))).fetchOne(ORGANIZATION.NAME);
    }

    private SelectOnConditionStep<Record> select() {
        Field<Integer> defects = DSL.field(DSL.selectCount().from(SITE_INSPECTION_ITEM)
                .where(SITE_INSPECTION_ITEM.SITE_INSPECTION_ID.eq(SITE_INSPECTION.ID),
                        SITE_INSPECTION_ITEM.RESULT.eq(Result.DEFECT.name()))).as("defects");
        Field<Integer> answered = DSL.field(DSL.selectCount().from(SITE_INSPECTION_ITEM)
                .where(SITE_INSPECTION_ITEM.SITE_INSPECTION_ID.eq(SITE_INSPECTION.ID),
                        SITE_INSPECTION_ITEM.RESULT.isNotNull())).as("answered");
        Field<Integer> items = DSL.field(DSL.selectCount().from(SITE_INSPECTION_ITEM)
                .where(SITE_INSPECTION_ITEM.SITE_INSPECTION_ID.eq(SITE_INSPECTION.ID))).as("items");
        return dsl.select(SITE_INSPECTION.asterisk(), PROPERTY.NAME, APP_USER.DISPLAY_NAME, defects, answered, items)
                .from(SITE_INSPECTION)
                .join(PROPERTY).on(PROPERTY.ID.eq(SITE_INSPECTION.PROPERTY_ID))
                .leftJoin(APP_USER).on(APP_USER.ID.eq(SITE_INSPECTION.DEVICE_USER_ID));
    }

    private SiteInspection toInspection(Record r) {
        return new SiteInspection(r.get(SITE_INSPECTION.ID), r.get(SITE_INSPECTION.PROPERTY_ID), r.get(PROPERTY.NAME),
                r.get(SITE_INSPECTION.TEMPLATE_NAME), r.get(SITE_INSPECTION.LANGUAGE),
                Arrays.asList(r.get(SITE_INSPECTION.BUILDING_IDS)),
                Status.valueOf(r.get(SITE_INSPECTION.STATUS)), r.get(SITE_INSPECTION.DEVICE_ID),
                r.get(SITE_INSPECTION.DEVICE_NAME), instant(r.get(SITE_INSPECTION.DEVICE_SINCE)),
                r.get(APP_USER.DISPLAY_NAME), r.get(SITE_INSPECTION.PARTICIPANTS), r.get(SITE_INSPECTION.WEATHER),
                instant(r.get(SITE_INSPECTION.COMPLETED_AT)), r.get(SITE_INSPECTION.DOCUMENT_ID),
                r.get(SITE_INSPECTION.INSPECTION_ID), instant(r.get(SITE_INSPECTION.CREATED_AT)),
                r.get("defects", Integer.class), r.get("answered", Integer.class), r.get("items", Integer.class),
                r.get(SITE_INSPECTION.VERSION));
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.withOffsetSameInstant(ZoneOffset.UTC).toInstant();
    }

    private static <E extends Enum<E>> E enumOf(Class<E> type, String value) {
        return value == null ? null : Enum.valueOf(type, value);
    }
}
