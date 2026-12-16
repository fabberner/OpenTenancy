package org.opentenancy.documents;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.HANDOVER_ITEM;
import static org.opentenancy.jooq.Tables.HANDOVER_PROTOCOL;
import static org.opentenancy.jooq.Tables.HANDOVER_ROOM;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.TICKET;
import static org.opentenancy.jooq.Tables.UNIT;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The pictures of a property and its units (requirement 049): the property's own pictures, the photos of the handover
 * protocols of its leases (type "condition") and of its tickets (type "damage"). Handover and ticket photos are only
 * shown here; they are changed where they belong.
 */
@Service
@Transactional(readOnly = true)
public class PictureGallery {

    /** Where a picture comes from. */
    public enum Source {
        PROPERTY,
        HANDOVER,
        TICKET
    }

    /** A picture of the gallery; {@code cover} for the cover of the property or of its unit. */
    record Picture(long id, String fileName, String pictureType, String caption, Long unitId, String unitName,
            Source source, Long leaseId, Long protocolId, Long ticketId, String ticketTitle, Instant createdAt,
            String createdBy, boolean cover, Long groupId, String phase, int version) {

        @Override
        public String toString() {
            return "Picture[id=" + id + ", redacted]";
        }
    }

    static final String CONDITION = "CONDITION";
    static final String DAMAGE = "DAMAGE";

    private static final Field<Long> PROTOCOL_ID = DSL.field("protocol_id", Long.class);

    private final DSLContext dsl;

    PictureGallery(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** The pictures, newest first; with {@code unitId} those of the unit, with {@code type} those of the type. */
    List<Picture> list(long propertyId, Long unitId, String type) {
        Record cover = dsl.select(PROPERTY.COVER_DOCUMENT_ID).from(PROPERTY).where(PROPERTY.ID.eq(propertyId))
                .fetchOptional().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Long propertyCover = cover.get(PROPERTY.COVER_DOCUMENT_ID);
        List<Picture> pictures = new ArrayList<>();
        pictures.addAll(own(propertyId, unitId, propertyCover));
        pictures.addAll(handover(propertyId, unitId));
        pictures.addAll(tickets(propertyId, unitId));
        return pictures.stream()
                .filter(p -> type == null || type.equals(p.pictureType()))
                .sorted(Comparator.comparing(Picture::createdAt).reversed().thenComparing(Picture::id))
                .toList();
    }

    /** Whether the document is an own picture of the property (or one of its units) – a possible cover picture. */
    public boolean isPictureOf(long documentId, long propertyId) {
        return dsl.fetchExists(DOCUMENT, DOCUMENT.ID.eq(documentId), DOCUMENT.PROPERTY_ID.eq(propertyId),
                DOCUMENT.CATEGORY.eq(DocumentCategory.PICTURE.name()));
    }

    private List<Picture> own(long propertyId, Long unitId, Long propertyCover) {
        Condition condition = DOCUMENT.PROPERTY_ID.eq(propertyId)
                .and(DOCUMENT.CATEGORY.eq(DocumentCategory.PICTURE.name()));
        if (unitId != null) {
            condition = condition.and(DOCUMENT.UNIT_ID.eq(unitId));
        }
        return dsl.select(DOCUMENT.ID, DOCUMENT.FILE_NAME, DOCUMENT.PICTURE_TYPE, DOCUMENT.CAPTION, DOCUMENT.UNIT_ID,
                UNIT.NAME, UNIT.COVER_DOCUMENT_ID, DOCUMENT.CREATED_AT, APP_USER.DISPLAY_NAME, DOCUMENT.VERSION,
                DOCUMENT.PICTURE_GROUP_ID, DOCUMENT.PICTURE_PHASE)
                .from(DOCUMENT)
                .leftJoin(UNIT).on(UNIT.ID.eq(DOCUMENT.UNIT_ID))
                .leftJoin(APP_USER).on(APP_USER.ID.eq(DOCUMENT.CREATED_BY))
                .where(condition)
                .fetch(r -> {
                    long id = r.get(DOCUMENT.ID);
                    boolean cover = Long.valueOf(id).equals(propertyCover)
                            || Long.valueOf(id).equals(r.get(UNIT.COVER_DOCUMENT_ID));
                    return new Picture(id, r.get(DOCUMENT.FILE_NAME), type(r.get(DOCUMENT.PICTURE_TYPE)),
                            r.get(DOCUMENT.CAPTION), r.get(DOCUMENT.UNIT_ID), r.get(UNIT.NAME), Source.PROPERTY, null,
                            null, null, null, r.get(DOCUMENT.CREATED_AT).toInstant(), r.get(APP_USER.DISPLAY_NAME),
                            cover, r.get(DOCUMENT.PICTURE_GROUP_ID), r.get(DOCUMENT.PICTURE_PHASE),
                            r.get(DOCUMENT.VERSION));
                });
    }

    /** Photos of handover protocols: picture documents of a lease of the property named in a protocol item. */
    private List<Picture> handover(long propertyId, Long unitId) {
        var protocolOfPhoto = DSL.select(HANDOVER_PROTOCOL.ID).from(HANDOVER_ITEM)
                .join(HANDOVER_ROOM).on(HANDOVER_ROOM.ID.eq(HANDOVER_ITEM.ROOM_ID))
                .join(HANDOVER_PROTOCOL).on(HANDOVER_PROTOCOL.ID.eq(HANDOVER_ROOM.PROTOCOL_ID))
                .where(DSL.condition("{0} = ANY({1})", DOCUMENT.ID, HANDOVER_ITEM.PHOTO_IDS))
                .limit(1);
        Condition condition = LEASE.PROPERTY_ID.eq(propertyId)
                .and(DOCUMENT.CATEGORY.eq(DocumentCategory.PICTURE.name()));
        if (unitId != null) {
            condition = condition.and(DSL.exists(DSL.selectOne().from(LEASE_UNIT)
                    .where(LEASE_UNIT.LEASE_ID.eq(LEASE.ID), LEASE_UNIT.UNIT_ID.eq(unitId))));
        }
        // The unit of a lease with exactly one unit; a lease of several units shows none.
        var singleUnit = DSL.select(DSL.max(LEASE_UNIT.UNIT_ID)).from(LEASE_UNIT)
                .where(LEASE_UNIT.LEASE_ID.eq(LEASE.ID)).having(DSL.count().eq(1));
        Field<Long> leaseUnit = DSL.field(singleUnit).as("lease_unit_id");
        return dsl.select(DOCUMENT.ID, DOCUMENT.FILE_NAME, DOCUMENT.CAPTION, DOCUMENT.LEASE_ID,
                DSL.field(protocolOfPhoto).as(PROTOCOL_ID), leaseUnit, DOCUMENT.CREATED_AT, APP_USER.DISPLAY_NAME,
                DOCUMENT.VERSION)
                .from(DOCUMENT)
                .join(LEASE).on(LEASE.ID.eq(DOCUMENT.LEASE_ID))
                .leftJoin(APP_USER).on(APP_USER.ID.eq(DOCUMENT.CREATED_BY))
                .where(condition)
                .fetch()
                .stream()
                .filter(r -> r.get(PROTOCOL_ID) != null)
                .map(r -> {
                    Long unit = unitId != null ? unitId : r.get(leaseUnit);
                    return new Picture(r.get(DOCUMENT.ID), r.get(DOCUMENT.FILE_NAME), CONDITION,
                            r.get(DOCUMENT.CAPTION), unit, unit == null ? null : unitName(unit), Source.HANDOVER,
                            r.get(DOCUMENT.LEASE_ID), r.get(PROTOCOL_ID), null, null,
                            r.get(DOCUMENT.CREATED_AT).toInstant(), r.get(APP_USER.DISPLAY_NAME), false, null, null,
                            r.get(DOCUMENT.VERSION));
                })
                .toList();
    }

    /** Photos of the tickets of the property (damage reports), with the ticket's unit. */
    private List<Picture> tickets(long propertyId, Long unitId) {
        Condition condition = TICKET.PROPERTY_ID.eq(propertyId)
                .and(DOCUMENT.CATEGORY.eq(DocumentCategory.PICTURE.name()));
        if (unitId != null) {
            condition = condition.and(TICKET.UNIT_ID.eq(unitId));
        }
        return dsl.select(DOCUMENT.ID, DOCUMENT.FILE_NAME, DOCUMENT.CAPTION, TICKET.ID, TICKET.TITLE, TICKET.UNIT_ID,
                UNIT.NAME, DOCUMENT.CREATED_AT, APP_USER.DISPLAY_NAME, DOCUMENT.VERSION)
                .from(DOCUMENT)
                .join(TICKET).on(TICKET.ID.eq(DOCUMENT.TICKET_ID))
                .leftJoin(UNIT).on(UNIT.ID.eq(TICKET.UNIT_ID))
                .leftJoin(APP_USER).on(APP_USER.ID.eq(DOCUMENT.CREATED_BY))
                .where(condition)
                .fetch(r -> new Picture(r.get(DOCUMENT.ID), r.get(DOCUMENT.FILE_NAME), DAMAGE,
                        r.get(DOCUMENT.CAPTION), r.get(TICKET.UNIT_ID), r.get(UNIT.NAME), Source.TICKET, null, null,
                        r.get(TICKET.ID), r.get(TICKET.TITLE), r.get(DOCUMENT.CREATED_AT).toInstant(),
                        r.get(APP_USER.DISPLAY_NAME), false, null, null, r.get(DOCUMENT.VERSION)));
    }

    private String unitName(long unitId) {
        return dsl.select(UNIT.NAME).from(UNIT).where(UNIT.ID.eq(unitId)).fetchOne(UNIT.NAME);
    }

    private static String type(String stored) {
        return stored == null ? DocumentMetadata.OTHER_PICTURE : stored;
    }
}
