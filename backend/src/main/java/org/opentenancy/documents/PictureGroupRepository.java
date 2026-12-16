package org.opentenancy.documents;

import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.PICTURE_GROUP;
import static org.opentenancy.jooq.Tables.PICTURE_GROUP_BILL;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.TICKET;
import static org.opentenancy.jooq.Tables.UNIT;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record1;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Picture groups of properties and units (requirement 095). */
@Repository
class PictureGroupRepository {

    private static final Field<Integer> PICTURES = DSL.field(DSL.selectCount().from(DOCUMENT)
            .where(DOCUMENT.PICTURE_GROUP_ID.eq(PICTURE_GROUP.ID))).as("pictures");
    private static final Field<String> TICKET_REFERENCE = DSL.when(TICKET.ID.isNotNull(),
            DSL.inline("T-").concat(DSL.lpad(TICKET.NUMBER.cast(String.class), 6, "0"))).as("ticket_reference");

    private final DSLContext dsl;

    PictureGroupRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    enum Phase {
        BEFORE,
        DURING,
        AFTER
    }

    record GroupData(Long unitId, String title, LocalDate dateFrom, LocalDate dateTo, String description,
            Long ticketId, boolean portalVisible) {

        @Override
        public String toString() {
            return "GroupData[unit=" + unitId + ", redacted]";
        }
    }

    /** A bill linked to a group, with what identifies it in a list. */
    record LinkedBill(long id, String vendorName, String invoiceNumber, LocalDate invoiceDate, BigDecimal amount) {

        @Override
        public String toString() {
            return "LinkedBill[id=" + id + ", redacted]";
        }
    }

    record Group(long id, long propertyId, String propertyName, Long unitId, String unitName, GroupData data,
            String ticketReference, String ticketTitle, List<LinkedBill> bills, int pictures, int version) {

        @Override
        public String toString() {
            return "Group[id=" + id + ", redacted]";
        }
    }

    long insert(long propertyId, GroupData data) {
        return dsl.insertInto(PICTURE_GROUP)
                .set(PICTURE_GROUP.PROPERTY_ID, propertyId)
                .set(PICTURE_GROUP.UNIT_ID, data.unitId())
                .set(PICTURE_GROUP.TITLE, data.title())
                .set(PICTURE_GROUP.DATE_FROM, data.dateFrom())
                .set(PICTURE_GROUP.DATE_TO, data.dateTo())
                .set(PICTURE_GROUP.DESCRIPTION, data.description())
                .set(PICTURE_GROUP.TICKET_ID, data.ticketId())
                .set(PICTURE_GROUP.PORTAL_VISIBLE, data.portalVisible())
                .returning(PICTURE_GROUP.ID).fetchSingle(PICTURE_GROUP.ID);
    }

    boolean update(long id, int version, GroupData data) {
        return dsl.update(PICTURE_GROUP)
                .set(PICTURE_GROUP.UNIT_ID, data.unitId())
                .set(PICTURE_GROUP.TITLE, data.title())
                .set(PICTURE_GROUP.DATE_FROM, data.dateFrom())
                .set(PICTURE_GROUP.DATE_TO, data.dateTo())
                .set(PICTURE_GROUP.DESCRIPTION, data.description())
                .set(PICTURE_GROUP.TICKET_ID, data.ticketId())
                .set(PICTURE_GROUP.PORTAL_VISIBLE, data.portalVisible())
                .where(PICTURE_GROUP.ID.eq(id), PICTURE_GROUP.VERSION.eq(version))
                .execute() == 1;
    }

    void replaceBills(long groupId, Collection<Long> billIds) {
        dsl.deleteFrom(PICTURE_GROUP_BILL).where(PICTURE_GROUP_BILL.GROUP_ID.eq(groupId),
                PICTURE_GROUP_BILL.BILL_ID.notIn(billIds)).execute();
        for (Long billId : billIds) {
            dsl.insertInto(PICTURE_GROUP_BILL).set(PICTURE_GROUP_BILL.GROUP_ID, groupId)
                    .set(PICTURE_GROUP_BILL.BILL_ID, billId).onConflictDoNothing().execute();
        }
    }

    /** Deletes the group; its pictures stay, without group and phase. */
    boolean delete(long id, int version) {
        dsl.update(DOCUMENT).setNull(DOCUMENT.PICTURE_GROUP_ID).setNull(DOCUMENT.PICTURE_PHASE)
                .where(DOCUMENT.PICTURE_GROUP_ID.eq(id)).execute();
        return dsl.deleteFrom(PICTURE_GROUP).where(PICTURE_GROUP.ID.eq(id), PICTURE_GROUP.VERSION.eq(version))
                .execute() == 1;
    }

    Optional<Group> find(long id) {
        return select(PICTURE_GROUP.ID.eq(id)).stream().findFirst();
    }

    /** Groups of the property, newest first; with {@code unitId} those of the unit. */
    List<Group> ofProperty(long propertyId, Long unitId) {
        Condition condition = PICTURE_GROUP.PROPERTY_ID.eq(propertyId);
        if (unitId != null) {
            condition = condition.and(PICTURE_GROUP.UNIT_ID.eq(unitId));
        }
        return select(condition);
    }

    List<Group> ofTicket(long ticketId) {
        return select(PICTURE_GROUP.TICKET_ID.eq(ticketId));
    }

    List<Group> ofBill(long billId) {
        return select(PICTURE_GROUP.ID.in(DSL.select(PICTURE_GROUP_BILL.GROUP_ID).from(PICTURE_GROUP_BILL)
                .where(PICTURE_GROUP_BILL.BILL_ID.eq(billId))));
    }

    /** Groups shown to owners: of the properties, or of the units, the conditions name. */
    List<Group> portalVisible(Condition owned) {
        return select(PICTURE_GROUP.PORTAL_VISIBLE.isTrue().and(owned));
    }

    // Assignment of pictures

    /** The own pictures of the property among the IDs, with their unit (null for the whole property). */
    List<Record> ownPictures(long propertyId, Collection<Long> documentIds) {
        return dsl.select(DOCUMENT.ID, DOCUMENT.UNIT_ID).from(DOCUMENT)
                .where(DOCUMENT.ID.in(documentIds), DOCUMENT.PROPERTY_ID.eq(propertyId),
                        DOCUMENT.CATEGORY.eq(DocumentCategory.PICTURE.name()))
                .fetch().stream().map(r -> (Record) r).toList();
    }

    Optional<Long> propertyOfPicture(long documentId) {
        return dsl.select(DOCUMENT.PROPERTY_ID).from(DOCUMENT)
                .where(DOCUMENT.ID.eq(documentId), DOCUMENT.CATEGORY.eq(DocumentCategory.PICTURE.name()),
                        DOCUMENT.PROPERTY_ID.isNotNull())
                .fetchOptional(Record1::value1);
    }

    void assign(long documentId, Long groupId, Phase phase) {
        dsl.update(DOCUMENT)
                .set(DOCUMENT.PICTURE_GROUP_ID, groupId)
                .set(DOCUMENT.PICTURE_PHASE, groupId == null || phase == null ? null : phase.name())
                .where(DOCUMENT.ID.eq(documentId))
                .execute();
    }

    /** The pictures of a group, by phase and date. */
    record GroupPicture(long documentId, String fileName, String caption, String phase) {

        @Override
        public String toString() {
            return "GroupPicture[id=" + documentId + ", redacted]";
        }
    }

    List<GroupPicture> pictures(long groupId) {
        Field<Integer> phaseRank = DSL.when(DOCUMENT.PICTURE_PHASE.eq("BEFORE"), 0)
                .when(DOCUMENT.PICTURE_PHASE.eq("DURING"), 1).when(DOCUMENT.PICTURE_PHASE.eq("AFTER"), 2).else_(3);
        return dsl.select(DOCUMENT.ID, DOCUMENT.FILE_NAME, DOCUMENT.CAPTION, DOCUMENT.PICTURE_PHASE).from(DOCUMENT)
                .where(DOCUMENT.PICTURE_GROUP_ID.eq(groupId))
                .orderBy(phaseRank, DOCUMENT.CREATED_AT, DOCUMENT.ID)
                .fetch(r -> new GroupPicture(r.value1(), r.value2(), r.value3(), r.value4()));
    }

    /** The pictures of the ticket (requirement 095: "From the ticket"), oldest first; never in a phase. */
    List<GroupPicture> ticketPictures(long ticketId) {
        return dsl.select(DOCUMENT.ID, DOCUMENT.FILE_NAME, DOCUMENT.CAPTION).from(DOCUMENT)
                .where(DOCUMENT.TICKET_ID.eq(ticketId), DOCUMENT.CATEGORY.eq(DocumentCategory.PICTURE.name()))
                .orderBy(DOCUMENT.CREATED_AT, DOCUMENT.ID)
                .fetch(r -> new GroupPicture(r.value1(), r.value2(), r.value3(), null));
    }

    boolean pictureInGroup(long groupId, long documentId) {
        return dsl.fetchExists(DOCUMENT, DOCUMENT.ID.eq(documentId), DOCUMENT.PICTURE_GROUP_ID.eq(groupId));
    }

    // Checks

    boolean unitOfProperty(long unitId, long propertyId) {
        return dsl.fetchExists(DSL.selectOne().from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(UNIT.ID.eq(unitId), BUILDING.PROPERTY_ID.eq(propertyId)));
    }

    boolean ticketOfProperty(long ticketId, long propertyId) {
        return dsl.fetchExists(TICKET, TICKET.ID.eq(ticketId), TICKET.PROPERTY_ID.eq(propertyId));
    }

    boolean billsOfProperty(Collection<Long> billIds, long propertyId) {
        return billIds.isEmpty() || dsl.fetchCount(BILL, BILL.ID.in(billIds), BILL.PROPERTY_ID.eq(propertyId))
                == billIds.size();
    }

    /** Empty if the property does not exist (in this organization); otherwise whether it is archived. */
    Optional<Boolean> propertyArchived(long propertyId) {
        return dsl.select(PROPERTY.ARCHIVED_AT).from(PROPERTY).where(PROPERTY.ID.eq(propertyId))
                .fetchOptional(r -> r.value1() != null);
    }

    private List<Group> select(Condition condition) {
        List<Record> rows = dsl.select(PICTURE_GROUP.fields())
                .select(PROPERTY.NAME, UNIT.NAME, TICKET_REFERENCE, TICKET.TITLE, PICTURES)
                .from(PICTURE_GROUP)
                .join(PROPERTY).on(PROPERTY.ID.eq(PICTURE_GROUP.PROPERTY_ID))
                .leftJoin(UNIT).on(UNIT.ID.eq(PICTURE_GROUP.UNIT_ID))
                .leftJoin(TICKET).on(TICKET.ID.eq(PICTURE_GROUP.TICKET_ID))
                .where(condition)
                .orderBy(PICTURE_GROUP.DATE_FROM.desc(), PICTURE_GROUP.ID.desc())
                .fetch().stream().toList();
        return rows.stream().map(r -> new Group(r.get(PICTURE_GROUP.ID), r.get(PICTURE_GROUP.PROPERTY_ID),
                r.get(PROPERTY.NAME), r.get(PICTURE_GROUP.UNIT_ID), r.get(UNIT.NAME),
                new GroupData(r.get(PICTURE_GROUP.UNIT_ID), r.get(PICTURE_GROUP.TITLE), r.get(PICTURE_GROUP.DATE_FROM),
                        r.get(PICTURE_GROUP.DATE_TO), r.get(PICTURE_GROUP.DESCRIPTION), r.get(PICTURE_GROUP.TICKET_ID),
                        r.get(PICTURE_GROUP.PORTAL_VISIBLE)),
                r.get(TICKET_REFERENCE), r.get(TICKET.TITLE), bills(r.get(PICTURE_GROUP.ID)), r.get(PICTURES),
                r.get(PICTURE_GROUP.VERSION))).toList();
    }

    private List<LinkedBill> bills(long groupId) {
        return dsl.select(BILL.ID, CONTACT.DISPLAY_NAME, BILL.INVOICE_NUMBER, BILL.INVOICE_DATE, BILL.GROSS_AMOUNT)
                .from(PICTURE_GROUP_BILL)
                .join(BILL).on(BILL.ID.eq(PICTURE_GROUP_BILL.BILL_ID))
                .leftJoin(CONTACT).on(CONTACT.ID.eq(BILL.VENDOR_CONTACT_ID))
                .where(PICTURE_GROUP_BILL.GROUP_ID.eq(groupId))
                .orderBy(BILL.INVOICE_DATE, BILL.ID)
                .fetch(r -> new LinkedBill(r.value1(), r.value2(), r.value3(), r.value4(), r.value5()));
    }
}
