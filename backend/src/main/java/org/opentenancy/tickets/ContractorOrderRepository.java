package org.opentenancy.tickets;

import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.CONTRACTOR_ORDER;
import static org.opentenancy.jooq.Tables.CONTRACTOR_SLOT;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.TICKET;
import static org.opentenancy.jooq.Tables.TICKET_EVENT;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.opentenancy.jooq.Tables;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.springframework.stereotype.Repository;

/** Contractor orders with their secret link and the dates proposed (requirement 184, ADR-058). */
@Repository
class ContractorOrderRepository {

    enum Status {
        SENT, ACCEPTED, DECLINED, DONE
    }

    record Order(long id, long ticketId, long contactId, String contactName, String tokenSecret, Status status,
            String declineReason, Instant sentAt, int version) {

        @Override
        public String toString() {
            return "Order[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    record Slot(long id, long orderId, Instant startsAt, Instant endsAt, boolean confirmed, Long appointmentId) {
    }

    record TokenOwner(long orderId, long tenantId) {
    }

    /** A message between management and contractor, oldest first. */
    record Message(Instant at, boolean fromContractor, String text) {

        @Override
        public String toString() {
            return "Message[redacted]";
        }
    }

    /** Name and reply address of the management for the public page. */
    record Management(String name, String email) {
    }

    private final DSLContext dsl;

    ContractorOrderRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** Resolves a link without a bound tenant (SECURITY DEFINER function). */
    Optional<TokenOwner> byToken(String tokenHash) {
        return dsl.selectFrom(Tables.FIND_CONTRACTOR_ORDER_BY_TOKEN(tokenHash))
                .fetchOptional(r -> new TokenOwner(r.getOrderId(), r.getTenantId()));
    }

    Optional<Order> ofTicket(long ticketId) {
        return select().where(CONTRACTOR_ORDER.TICKET_ID.eq(ticketId)).fetchOptional(ContractorOrderRepository::order);
    }

    Optional<Order> find(long id) {
        return select().where(CONTRACTOR_ORDER.ID.eq(id)).fetchOptional(ContractorOrderRepository::order);
    }

    /** Creates the order of the ticket or replaces its link; a new contractor starts again with SENT. */
    long save(long ticketId, long contactId, String tokenHash, String tokenSecret, Instant now) {
        return dsl.insertInto(CONTRACTOR_ORDER)
                .set(CONTRACTOR_ORDER.TICKET_ID, ticketId)
                .set(CONTRACTOR_ORDER.CONTACT_ID, contactId)
                .set(CONTRACTOR_ORDER.TOKEN_HASH, tokenHash)
                .set(CONTRACTOR_ORDER.TOKEN_SECRET, tokenSecret)
                .set(CONTRACTOR_ORDER.SENT_AT, utc(now))
                .onConflict(CONTRACTOR_ORDER.TICKET_ID).doUpdate()
                .set(CONTRACTOR_ORDER.TOKEN_HASH, tokenHash)
                .set(CONTRACTOR_ORDER.TOKEN_SECRET, tokenSecret)
                .set(CONTRACTOR_ORDER.SENT_AT, utc(now))
                .set(CONTRACTOR_ORDER.STATUS,
                        org.jooq.impl.DSL.when(CONTRACTOR_ORDER.CONTACT_ID.eq(contactId), CONTRACTOR_ORDER.STATUS)
                                .otherwise(Status.SENT.name()))
                .set(CONTRACTOR_ORDER.DECLINE_REASON,
                        org.jooq.impl.DSL.when(CONTRACTOR_ORDER.CONTACT_ID.eq(contactId),
                                CONTRACTOR_ORDER.DECLINE_REASON).otherwise((String) null))
                .set(CONTRACTOR_ORDER.CONTACT_ID, contactId)
                .returning(CONTRACTOR_ORDER.ID).fetchSingle(CONTRACTOR_ORDER.ID);
    }

    void setStatus(long id, Status status, String declineReason) {
        dsl.update(CONTRACTOR_ORDER).set(CONTRACTOR_ORDER.STATUS, status.name())
                .set(CONTRACTOR_ORDER.DECLINE_REASON, declineReason)
                .where(CONTRACTOR_ORDER.ID.eq(id)).execute();
    }

    List<Slot> slots(long orderId) {
        return dsl.selectFrom(CONTRACTOR_SLOT).where(CONTRACTOR_SLOT.ORDER_ID.eq(orderId))
                .orderBy(CONTRACTOR_SLOT.STARTS_AT)
                .fetch(r -> new Slot(r.getId(), r.getOrderId(), r.getStartsAt().toInstant(),
                        r.getEndsAt().toInstant(), r.getConfirmed(), r.getAppointmentId()));
    }

    void addSlot(long orderId, Instant startsAt, Instant endsAt) {
        dsl.insertInto(CONTRACTOR_SLOT).set(CONTRACTOR_SLOT.ORDER_ID, orderId)
                .set(CONTRACTOR_SLOT.STARTS_AT, utc(startsAt)).set(CONTRACTOR_SLOT.ENDS_AT, utc(endsAt)).execute();
    }

    /** Removes the proposals not confirmed yet (a new proposal replaces them). */
    void removeOpenSlots(long orderId) {
        dsl.deleteFrom(CONTRACTOR_SLOT)
                .where(CONTRACTOR_SLOT.ORDER_ID.eq(orderId), CONTRACTOR_SLOT.CONFIRMED.isFalse()).execute();
    }

    void confirm(long slotId, long appointmentId) {
        dsl.update(CONTRACTOR_SLOT).set(CONTRACTOR_SLOT.CONFIRMED, true)
                .set(CONTRACTOR_SLOT.APPOINTMENT_ID, appointmentId).where(CONTRACTOR_SLOT.ID.eq(slotId)).execute();
    }

    /** The messages of the ticket between management and contractor. */
    List<Message> messages(long ticketId) {
        return dsl.select(TICKET_EVENT.CREATED_AT, TICKET_EVENT.TYPE, TICKET_EVENT.TEXT).from(TICKET_EVENT)
                .where(TICKET_EVENT.TICKET_ID.eq(ticketId), TICKET_EVENT.TYPE.in(
                        TicketEventType.CONTRACTOR_MESSAGE.name(), TicketEventType.MESSAGE_TO_CONTRACTOR.name()))
                .orderBy(TICKET_EVENT.ID)
                .fetch(r -> new Message(r.value1().toInstant(),
                        TicketEventType.CONTRACTOR_MESSAGE.name().equals(r.value2()), r.value3()));
    }

    /** The note of the latest order of the ticket ("access, contact person on site"). */
    Optional<String> orderNote(long ticketId) {
        return dsl.select(TICKET_EVENT.TEXT).from(TICKET_EVENT)
                .where(TICKET_EVENT.TICKET_ID.eq(ticketId), TICKET_EVENT.TYPE.eq(TicketEventType.ORDERED.name()))
                .orderBy(TICKET_EVENT.ID.desc()).limit(1).fetchOptional(TICKET_EVENT.TEXT);
    }

    /** Photos of the ticket (pictures stored with it). */
    List<Long> photos(long ticketId) {
        return dsl.select(DOCUMENT.ID).from(DOCUMENT)
                .where(DOCUMENT.TICKET_ID.eq(ticketId), DOCUMENT.CATEGORY.eq("PICTURE"))
                .orderBy(DOCUMENT.ID).fetch(DOCUMENT.ID);
    }

    /** The address of the property ("Lindenstraße 12, 10969 Berlin"). */
    String address(long propertyId) {
        var p = dsl.select(PROPERTY.STREET, PROPERTY.HOUSE_NUMBER, PROPERTY.ZIP_CODE, PROPERTY.CITY).from(PROPERTY)
                .where(PROPERTY.ID.eq(propertyId)).fetchSingle();
        return p.value1() + " " + p.value2() + ", " + p.value3() + " " + p.value4();
    }

    /** Name and phone of the reporting tenant, released for the contractor (decision 529). */
    record TenantContact(String name, String phone) {

        @Override
        public String toString() {
            return "TenantContact[redacted]";
        }
    }

    Optional<TenantContact> tenantContact(long ticketId) {
        return dsl.select(CONTACT.DISPLAY_NAME, CONTACT.PHONE_MOBILE, CONTACT.PHONE_LANDLINE).from(TICKET)
                .join(CONTACT).on(CONTACT.ID.eq(TICKET.REPORTED_BY_CONTACT_ID))
                .where(TICKET.ID.eq(ticketId), TICKET.CONTACT_CONSENT.isTrue().or(TICKET.CONTACT_RELEASE.isTrue()))
                .fetchOptional(r -> new TenantContact(r.value1(), r.value2() != null ? r.value2() : r.value3()));
    }

    /** Whether the reporter agreed, and whether staff released the contact details. */
    record Release(boolean consent, boolean release) {
    }

    Release release(long ticketId) {
        return dsl.select(TICKET.CONTACT_CONSENT, TICKET.CONTACT_RELEASE).from(TICKET).where(TICKET.ID.eq(ticketId))
                .fetchSingle(r -> new Release(r.value1(), r.value2()));
    }

    void setRelease(long ticketId, boolean release) {
        dsl.update(TICKET).set(TICKET.CONTACT_RELEASE, release).where(TICKET.ID.eq(ticketId)).execute();
    }

    void setConsent(long ticketId, boolean consent) {
        dsl.update(TICKET).set(TICKET.CONTACT_CONSENT, consent).where(TICKET.ID.eq(ticketId)).execute();
    }

    /** Removes the contractor from the ticket after a decline. */
    void removeVendor(long ticketId) {
        dsl.update(TICKET).setNull(TICKET.VENDOR_CONTACT_ID).where(TICKET.ID.eq(ticketId)).execute();
    }

    Management management() {
        return dsl.select(org.jooq.impl.DSL.coalesce(ORGANIZATION.SENDER_NAME, ORGANIZATION.NAME),
                        ORGANIZATION.REPLY_TO_EMAIL).from(ORGANIZATION)
                .where(ORGANIZATION.ID.eq(org.opentenancy.shared.tenant.TenantContext.currentTenant()
                        .orElseThrow()))
                .fetchSingle(r -> new Management(r.value1(), r.value2()));
    }

    private org.jooq.SelectOnConditionStep<Record> select() {
        return dsl.select(CONTRACTOR_ORDER.fields()).select(CONTACT.DISPLAY_NAME).from(CONTRACTOR_ORDER)
                .join(CONTACT).on(CONTACT.ID.eq(CONTRACTOR_ORDER.CONTACT_ID));
    }

    private static Order order(Record r) {
        return new Order(r.get(CONTRACTOR_ORDER.ID), r.get(CONTRACTOR_ORDER.TICKET_ID),
                r.get(CONTRACTOR_ORDER.CONTACT_ID), r.get(CONTACT.DISPLAY_NAME), r.get(CONTRACTOR_ORDER.TOKEN_SECRET),
                Status.valueOf(r.get(CONTRACTOR_ORDER.STATUS)), r.get(CONTRACTOR_ORDER.DECLINE_REASON),
                r.get(CONTRACTOR_ORDER.SENT_AT).toInstant(), r.get(CONTRACTOR_ORDER.VERSION));
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
