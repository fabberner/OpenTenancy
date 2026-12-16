package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.BANK_ACCOUNT;
import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.SERVICE_CONTRACT;
import static org.opentenancy.jooq.Tables.TICKET;

import java.text.Normalizer;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.jooq.impl.SQLDataType;
import org.springframework.stereotype.Repository;

/** Lookups for the proposal of a bill from an e-invoice (requirement 182, decision 518). */
@Repository
class EInvoiceRepository {

    /** Similarity (pg_trgm) a contact name needs to be proposed as vendor. */
    private static final double MIN_SIMILARITY = 0.45;

    private final DSLContext dsl;

    EInvoiceRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    record Vendor(long id, String name) {

        @Override
        public String toString() {
            return "Vendor[id=" + id + ", redacted]";
        }
    }

    Optional<Vendor> vendorByVatId(String vatId) {
        return dsl.select(CONTACT.ID, CONTACT.DISPLAY_NAME).from(CONTACT).where(CONTACT.VAT_ID.eq(vatId))
                .orderBy(CONTACT.ID).limit(1).fetchOptional(r -> new Vendor(r.value1(), r.value2()));
    }

    Optional<Vendor> vendorByIban(Collection<String> ibans) {
        if (ibans.isEmpty()) {
            return Optional.empty();
        }
        Field<String> iban = DSL.upper(DSL.replace(BANK_ACCOUNT.IBAN, " ", ""));
        return dsl.select(CONTACT.ID, CONTACT.DISPLAY_NAME).from(BANK_ACCOUNT)
                .join(CONTACT).on(CONTACT.ID.eq(BANK_ACCOUNT.CONTACT_ID))
                .where(iban.in(ibans))
                .orderBy(CONTACT.SERVICE_PROVIDER.desc(), CONTACT.ID).limit(1)
                .fetchOptional(r -> new Vendor(r.value1(), r.value2()));
    }

    /** The contact with the same or the most similar name; service providers first. */
    Optional<Vendor> vendorByName(String name) {
        Field<Double> similarity = DSL.field("similarity(ot_unaccent(lower({0})), ot_unaccent(lower({1})))",
                SQLDataType.DOUBLE, CONTACT.DISPLAY_NAME, DSL.val(name.toLowerCase(Locale.ROOT)));
        return dsl.select(CONTACT.ID, CONTACT.DISPLAY_NAME).from(CONTACT)
                .where(CONTACT.DISPLAY_NAME.isNotNull(), similarity.ge(MIN_SIMILARITY))
                .orderBy(similarity.desc(), CONTACT.SERVICE_PROVIDER.desc(), CONTACT.ID).limit(1)
                .fetchOptional(r -> new Vendor(r.value1(), r.value2()));
    }

    record TicketScope(long id, int number, long propertyId, Long buildingId, Long unitId, Long vendorContactId) {
    }

    Optional<TicketScope> ticket(int number) {
        return dsl.select(TICKET.ID, TICKET.NUMBER, TICKET.PROPERTY_ID, TICKET.BUILDING_ID, TICKET.UNIT_ID,
                        TICKET.VENDOR_CONTACT_ID)
                .from(TICKET).join(PROPERTY).on(PROPERTY.ID.eq(TICKET.PROPERTY_ID))
                .where(TICKET.NUMBER.eq(number), PROPERTY.ARCHIVED_AT.isNull())
                .fetchOptional(r -> new TicketScope(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(),
                        r.value6()));
    }

    Optional<TicketScope> ticketById(long id) {
        return dsl.select(TICKET.ID, TICKET.NUMBER, TICKET.PROPERTY_ID, TICKET.BUILDING_ID, TICKET.UNIT_ID,
                        TICKET.VENDOR_CONTACT_ID)
                .from(TICKET).where(TICKET.ID.eq(id))
                .fetchOptional(r -> new TicketScope(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(),
                        r.value6()));
    }

    /** A property or one of its buildings at an address. */
    record Place(long propertyId, Long buildingId) {
    }

    /**
     * The property (or building) at the delivery address: same postcode and the same street and house number,
     * compared without spaces, case, accents and the "straße"/"str." difference.
     */
    Optional<Place> placeAt(String streetLine, String zip) {
        if (streetLine == null || zip == null) {
            return Optional.empty();
        }
        String wanted = street(streetLine);
        String postcode = zip.strip();
        List<Place> buildings = dsl.select(BUILDING.PROPERTY_ID, BUILDING.ID, BUILDING.STREET, BUILDING.HOUSE_NUMBER)
                .from(BUILDING).join(PROPERTY).on(PROPERTY.ID.eq(BUILDING.PROPERTY_ID))
                .where(BUILDING.ZIP_CODE.eq(postcode), PROPERTY.ARCHIVED_AT.isNull())
                .orderBy(BUILDING.ID)
                .fetch().stream()
                .filter(r -> wanted.equals(street(join(r.value3(), r.value4()))))
                .map(r -> new Place(r.value1(), r.value2()))
                .toList();
        if (!buildings.isEmpty()) {
            Place building = buildings.getFirst();
            boolean several = dsl.fetchCount(BUILDING, BUILDING.PROPERTY_ID.eq(building.propertyId())) > 1;
            return Optional.of(new Place(building.propertyId(), several ? building.buildingId() : null));
        }
        return dsl.select(PROPERTY.ID, PROPERTY.STREET, PROPERTY.HOUSE_NUMBER).from(PROPERTY)
                .where(PROPERTY.ZIP_CODE.eq(postcode), PROPERTY.ARCHIVED_AT.isNull())
                .orderBy(PROPERTY.ID)
                .fetch().stream()
                .filter(r -> wanted.equals(street(join(r.value2(), r.value3()))))
                .map(r -> new Place(r.value1(), null))
                .findFirst();
    }

    record Contract(long id, long costTypeId, boolean apportionable) {
    }

    /** The vendor's service contract at the property with a cost type, the current or latest one first. */
    Optional<Contract> contract(long vendorContactId, long propertyId) {
        return dsl.select(SERVICE_CONTRACT.ID, SERVICE_CONTRACT.COST_TYPE_ID, SERVICE_CONTRACT.APPORTIONABLE)
                .from(SERVICE_CONTRACT)
                .where(SERVICE_CONTRACT.CONTACT_ID.eq(vendorContactId), SERVICE_CONTRACT.PROPERTY_ID.eq(propertyId),
                        SERVICE_CONTRACT.COST_TYPE_ID.isNotNull())
                .orderBy(SERVICE_CONTRACT.END_DATE.isNull().desc(), SERVICE_CONTRACT.START_DATE.desc().nullsLast(),
                        SERVICE_CONTRACT.ID.desc())
                .limit(1)
                .fetchOptional(r -> new Contract(r.value1(), r.value2(), !Boolean.FALSE.equals(r.value3())));
    }

    record LastBill(long propertyId, Long buildingId, Long unitId, long costTypeId, boolean apportionable) {
    }

    /** The vendor's most recent recorded bill, at the property if given, of a property that is not archived. */
    Optional<LastBill> lastBill(long vendorContactId, Long propertyId) {
        return dsl.select(BILL.PROPERTY_ID, BILL.BUILDING_ID, BILL.UNIT_ID, BILL.COST_TYPE_ID,
                        BILL.APPORTIONABLE_AMOUNT)
                .from(BILL).join(PROPERTY).on(PROPERTY.ID.eq(BILL.PROPERTY_ID))
                .where(BILL.VENDOR_CONTACT_ID.eq(vendorContactId), BILL.STATUS.eq(BillStatus.RECORDED.name()),
                        PROPERTY.ARCHIVED_AT.isNull(),
                        propertyId == null ? DSL.noCondition() : BILL.PROPERTY_ID.eq(propertyId))
                .orderBy(BILL.INVOICE_DATE.desc(), BILL.ID.desc()).limit(1)
                .fetchOptional(r -> new LastBill(r.value1(), r.value2(), r.value3(), r.value4(),
                        r.value5() != null && r.value5().signum() > 0));
    }

    /** A recorded bill of the vendor with the invoice number. */
    Optional<Long> duplicate(long vendorContactId, String invoiceNumber) {
        return dsl.select(BILL.ID).from(BILL)
                .where(BILL.VENDOR_CONTACT_ID.eq(vendorContactId), BILL.INVOICE_NUMBER.eq(invoiceNumber),
                        BILL.STATUS.eq(BillStatus.RECORDED.name()))
                .orderBy(BILL.ID).limit(1).fetchOptional(BILL.ID);
    }

    void setEInvoiceDocuments(long billId, long viewDocumentId, long originalDocumentId) {
        dsl.update(BILL).set(BILL.DOCUMENT_ID, viewDocumentId).set(BILL.E_INVOICE_DOCUMENT_ID, originalDocumentId)
                .where(BILL.ID.eq(billId)).execute();
    }

    private static String join(String street, String houseNumber) {
        return (street == null ? "" : street) + " " + (houseNumber == null ? "" : houseNumber);
    }

    /** "Ahornweg 5", "AHORNWEG5" and "Ahorn-Weg 5" compare equal; "Hauptstraße" equals "Hauptstr.". */
    static String street(String value) {
        String text = Normalizer.normalize(value.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replace("ß", "ss")
                .replaceAll("strasse\\b|str\\.?(?=\\s|\\d|$)", "str");
        return text.replaceAll("[^a-z0-9]", "");
    }
}
