package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.BANK_ACCOUNT;
import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.COMMUNITY;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.PAYMENT;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.RESERVE;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.SERVICE_CONTRACT;
import static org.opentenancy.jooq.Tables.TICKET;
import static org.opentenancy.jooq.Tables.UNIT;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.jooq.tables.Bill;
import org.opentenancy.jooq.tables.Building;
import org.opentenancy.jooq.tables.records.BillRecord;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.SortOptions;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record1;
import org.jooq.Record;
import org.jooq.UpdateSetMoreStep;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * Bills of properties (requirement 012). Requires the tenant to be bound (row-level security); audit fields and
 * version: ADR-013.
 */
@Repository
class BillRepository {

    private static final char LIKE_ESCAPE = '\\';
    private static final Building SCOPE_BUILDING = BUILDING.as("scope_building");
    private static final Bill OTHER = BILL.as("other_bill");

    /** Another valid bill of the same vendor with the same invoice number (warning only). */
    private static final Field<Boolean> POSSIBLE_DUPLICATE = DSL.field(DSL.exists(DSL.selectOne().from(OTHER)
            .where(OTHER.ID.ne(BILL.ID), OTHER.VENDOR_CONTACT_ID.eq(BILL.VENDOR_CONTACT_ID),
                    DSL.lower(OTHER.INVOICE_NUMBER).eq(DSL.lower(BILL.INVOICE_NUMBER)),
                    OTHER.STATUS.ne(BillStatus.VOID.name())))).as("possible_duplicate");

    /** The Paperless-ngx document the bill's file came from (requirement 218, L48). */
    private static final Field<Long> PAPERLESS_DOCUMENT_ID = DSL.field(DSL.select(DOCUMENT.PAPERLESS_DOCUMENT_ID)
            .from(DOCUMENT).where(DOCUMENT.ID.eq(BILL.DOCUMENT_ID))).as("paperless_document_id");

    private static final SortOptions SORT = SortOptions.of(Map.of(
            "invoiceDate", BILL.INVOICE_DATE,
            "grossAmount", BILL.GROSS_AMOUNT,
            "vendor", DSL.lower(CONTACT.DISPLAY_NAME)), "invoiceDate", BILL.ID);

    private final DSLContext dsl;

    BillRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** A bill with the names of property, scope, vendor and cost type. */
    record BillView(long id, long propertyId, String propertyName, Long buildingId, Long unitId, String scopeName,
            Long vendorContactId, String vendorName, long costTypeId, String costTypeName, String invoiceNumber,
            LocalDate invoiceDate, LocalDate receivedDate, LocalDate servicePeriodFrom, LocalDate servicePeriodTo,
            BigDecimal grossAmount, BigDecimal apportionableAmount, BigDecimal laborCost, BillStatus status,
            Long paymentId, LocalDate paidDate, String description, Long documentId, Long ticketId,
            Integer ticketNumber, boolean possibleDuplicate, Fuel fuel, Long reserveId, Integer spreadYears,
            Long eInvoiceDocumentId, Long paperlessDocumentId, int version) {

        @Override
        public String toString() {
            return "BillView[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    /**
     * Figures of a fuel bill (requirement 028): quantity (litres, kg; for the stock valuation of oil and pellets),
     * energy in kWh (for the split of combined systems) and the CO₂ emissions and costs stated on the bill.
     */
    record Fuel(BigDecimal quantity, BigDecimal energyKwh, BigDecimal co2Kg, BigDecimal co2Costs) {

        static final Fuel NONE = new Fuel(null, null, null, null);
    }

    /** The fields of a bill entered by users. */
    record BillData(long propertyId, Long buildingId, Long unitId, Long vendorContactId, long costTypeId,
            String invoiceNumber, LocalDate invoiceDate, LocalDate receivedDate, LocalDate servicePeriodFrom,
            LocalDate servicePeriodTo, BigDecimal grossAmount, BigDecimal apportionableAmount, BigDecimal laborCost,
            LocalDate paidDate, String description, Long documentId, Long ticketId, Fuel fuel, Long reserveId,
            Integer spreadYears, Long serviceContractId) {

        BillData(long propertyId, Long buildingId, Long unitId, Long vendorContactId, long costTypeId,
                String invoiceNumber, LocalDate invoiceDate, LocalDate receivedDate, LocalDate servicePeriodFrom,
                LocalDate servicePeriodTo, BigDecimal grossAmount, BigDecimal apportionableAmount,
                BigDecimal laborCost, LocalDate paidDate, String description, Long documentId, Long ticketId,
                Fuel fuel, Long reserveId, Integer spreadYears) {
            this(propertyId, buildingId, unitId, vendorContactId, costTypeId, invoiceNumber, invoiceDate,
                    receivedDate, servicePeriodFrom, servicePeriodTo, grossAmount, apportionableAmount, laborCost,
                    paidDate, description, documentId, ticketId, fuel, reserveId, spreadYears, null);
        }

        @Override
        public String toString() {
            return "BillData[propertyId=" + propertyId + ", costTypeId=" + costTypeId + ", redacted]";
        }
    }

    record Filter(Long propertyId, Long costTypeId, Integer year, BillStatus status, Long ticketId,
            Long serviceContractId) {

        Filter(Long propertyId, Long costTypeId, Integer year, BillStatus status, Long ticketId) {
            this(propertyId, costTypeId, year, status, ticketId, null);
        }
    }

    /** An open outgoing payment that may pay the bill. */
    record PaymentCandidate(long paymentId, LocalDate bookingDate, BigDecimal amount, String counterpartyName,
            String purpose, boolean amountMatches, boolean ibanMatches) {

        @Override
        public String toString() {
            return "PaymentCandidate[paymentId=" + paymentId + ", redacted]";
        }
    }

    PageResponse<BillView> list(Filter filter, PageQuery query) {
        List<Condition> conditions = new ArrayList<>();
        if (filter.propertyId() != null) {
            conditions.add(BILL.PROPERTY_ID.eq(filter.propertyId()));
        }
        if (filter.costTypeId() != null) {
            conditions.add(BILL.COST_TYPE_ID.eq(filter.costTypeId()));
        }
        if (filter.year() != null) {
            conditions.add(inYear(filter.year()));
        }
        if (filter.status() != null) {
            conditions.add(BILL.STATUS.eq(filter.status().name()));
        }
        if (filter.ticketId() != null) {
            conditions.add(BILL.TICKET_ID.eq(filter.ticketId()));
        }
        if (filter.serviceContractId() != null) {
            conditions.add(BILL.SERVICE_CONTRACT_ID.eq(filter.serviceContractId()));
        }
        String pattern = query.containsPattern();
        if (pattern != null) {
            conditions.add(DSL.or(CONTACT.DISPLAY_NAME.likeIgnoreCase(pattern, LIKE_ESCAPE),
                    BILL.INVOICE_NUMBER.likeIgnoreCase(pattern, LIKE_ESCAPE),
                    BILL.DESCRIPTION.likeIgnoreCase(pattern, LIKE_ESCAPE)));
        }
        Condition where = DSL.and(conditions);
        List<BillView> items = select().where(where)
                .orderBy(SORT.orderBy(query.sort()))
                .limit(query.size())
                .offset(query.offset())
                .fetch(BillRepository::toView);
        long total = dsl.fetchCount(DSL.selectOne().from(BILL).leftJoin(CONTACT)
                .on(CONTACT.ID.eq(BILL.VENDOR_CONTACT_ID)).where(where));
        return PageResponse.of(items, query, total);
    }

    Optional<BillView> find(long id) {
        return select().where(BILL.ID.eq(id)).fetchOptional(BillRepository::toView);
    }

    long insert(BillData data) {
        return dsl.insertInto(BILL)
                .set(BILL.PROPERTY_ID, data.propertyId())
                .set(BILL.BUILDING_ID, data.buildingId())
                .set(BILL.UNIT_ID, data.unitId())
                .set(BILL.VENDOR_CONTACT_ID, data.vendorContactId())
                .set(BILL.COST_TYPE_ID, data.costTypeId())
                .set(BILL.INVOICE_NUMBER, data.invoiceNumber())
                .set(BILL.INVOICE_DATE, data.invoiceDate())
                .set(BILL.RECEIVED_DATE, data.receivedDate())
                .set(BILL.SERVICE_PERIOD_FROM, data.servicePeriodFrom())
                .set(BILL.SERVICE_PERIOD_TO, data.servicePeriodTo())
                .set(BILL.GROSS_AMOUNT, data.grossAmount())
                .set(BILL.APPORTIONABLE_AMOUNT, data.apportionableAmount())
                .set(BILL.LABOR_COST, data.laborCost())
                .set(BILL.PAID_DATE, data.paidDate())
                .set(BILL.DESCRIPTION, data.description())
                .set(BILL.DOCUMENT_ID, data.documentId())
                .set(BILL.TICKET_ID, data.ticketId())
                .set(BILL.SERVICE_CONTRACT_ID, data.serviceContractId())
                .set(BILL.RESERVE_ID, data.reserveId())
                .set(BILL.SPREAD_YEARS, data.spreadYears() == null ? null : data.spreadYears().shortValue())
                .set(BILL.FUEL_QUANTITY, data.fuel().quantity())
                .set(BILL.FUEL_ENERGY_KWH, data.fuel().energyKwh())
                .set(BILL.CO2_KG, data.fuel().co2Kg())
                .set(BILL.CO2_COSTS, data.fuel().co2Costs())
                .returning(BILL.ID).fetchSingle(BILL.ID);
    }

    /** Updates the fields; the paid date is kept if a payment is linked. */
    boolean update(long id, int expectedVersion, BillData data, boolean keepPaidDate) {
        UpdateSetMoreStep<BillRecord> update = dsl.update(BILL)
                .set(BILL.PROPERTY_ID, data.propertyId())
                .set(BILL.BUILDING_ID, data.buildingId())
                .set(BILL.UNIT_ID, data.unitId())
                .set(BILL.VENDOR_CONTACT_ID, data.vendorContactId())
                .set(BILL.COST_TYPE_ID, data.costTypeId())
                .set(BILL.INVOICE_NUMBER, data.invoiceNumber())
                .set(BILL.INVOICE_DATE, data.invoiceDate())
                .set(BILL.RECEIVED_DATE, data.receivedDate())
                .set(BILL.SERVICE_PERIOD_FROM, data.servicePeriodFrom())
                .set(BILL.SERVICE_PERIOD_TO, data.servicePeriodTo())
                .set(BILL.GROSS_AMOUNT, data.grossAmount())
                .set(BILL.APPORTIONABLE_AMOUNT, data.apportionableAmount())
                .set(BILL.LABOR_COST, data.laborCost())
                .set(BILL.DESCRIPTION, data.description())
                .set(BILL.DOCUMENT_ID, data.documentId())
                .set(BILL.TICKET_ID, data.ticketId())
                .set(BILL.SERVICE_CONTRACT_ID, DSL.coalesce(DSL.val(data.serviceContractId(), Long.class),
                        BILL.SERVICE_CONTRACT_ID))
                .set(BILL.RESERVE_ID, data.reserveId())
                .set(BILL.SPREAD_YEARS, data.spreadYears() == null ? null : data.spreadYears().shortValue())
                .set(BILL.FUEL_QUANTITY, data.fuel().quantity())
                .set(BILL.FUEL_ENERGY_KWH, data.fuel().energyKwh())
                .set(BILL.CO2_KG, data.fuel().co2Kg())
                .set(BILL.CO2_COSTS, data.fuel().co2Costs());
        if (!keepPaidDate) {
            update = update.set(BILL.PAID_DATE, data.paidDate());
        }
        return update.where(BILL.ID.eq(id), BILL.VERSION.eq(expectedVersion)).execute() == 1;
    }

    boolean setStatus(long id, int expectedVersion, BillStatus status) {
        return dsl.update(BILL).set(BILL.STATUS, status.name())
                .where(BILL.ID.eq(id), BILL.VERSION.eq(expectedVersion)).execute() == 1;
    }

    /** Links or unlinks ({@code paymentId} null) an outgoing payment; the paid date follows the payment. */
    boolean setPayment(long id, Integer expectedVersion, Long paymentId, LocalDate paidDate) {
        Condition version = expectedVersion == null ? DSL.noCondition() : BILL.VERSION.eq(expectedVersion);
        return dsl.update(BILL).set(BILL.PAYMENT_ID, paymentId).set(BILL.PAID_DATE, paidDate)
                .where(BILL.ID.eq(id), version).execute() == 1;
    }

    void setDocument(long id, long documentId) {
        dsl.update(BILL).set(BILL.DOCUMENT_ID, documentId).where(BILL.ID.eq(id)).execute();
    }

    boolean paymentLinked(long paymentId) {
        return dsl.fetchExists(BILL, BILL.PAYMENT_ID.eq(paymentId));
    }

    /**
     * Open outgoing payments with the gross amount of the bill or the IBAN of its vendor, best matches first, then
     * by distance to the invoice date.
     */
    List<PaymentCandidate> paymentCandidates(BigDecimal amount, Long vendorContactId, LocalDate invoiceDate) {
        Condition vendorIban = vendorContactId == null ? DSL.falseCondition()
                : PAYMENT.COUNTERPARTY_IBAN.in(DSL.select(BANK_ACCOUNT.IBAN).from(BANK_ACCOUNT)
                        .where(BANK_ACCOUNT.CONTACT_ID.eq(vendorContactId)));
        Field<Boolean> amountMatches = DSL.field(PAYMENT.AMOUNT.eq(amount)).as("amount_matches");
        Field<Boolean> ibanMatches = DSL.field(vendorIban).as("iban_matches");
        Field<Integer> distance = DSL.abs(DSL.localDateDiff(PAYMENT.BOOKING_DATE, DSL.val(invoiceDate)));
        return dsl.select(PAYMENT.ID, PAYMENT.BOOKING_DATE, PAYMENT.AMOUNT, PAYMENT.COUNTERPARTY_NAME,
                        PAYMENT.PURPOSE, amountMatches, ibanMatches)
                .from(PAYMENT)
                .where(PAYMENT.DIRECTION.eq(PaymentDirection.OUT.name()),
                        PAYMENT.STATUS.eq(PaymentStatus.OPEN.name()),
                        DSL.or(PAYMENT.AMOUNT.eq(amount), vendorIban))
                .orderBy(DSL.when(DSL.and(PAYMENT.AMOUNT.eq(amount), vendorIban), 0)
                        .when(PAYMENT.AMOUNT.eq(amount), 1).otherwise(2), distance, PAYMENT.ID)
                .limit(10)
                .fetch(r -> new PaymentCandidate(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(),
                        Boolean.TRUE.equals(r.value6()), Boolean.TRUE.equals(r.value7())));
    }

    // Checks

    /** Empty if the property does not exist; otherwise whether it is archived. */
    Optional<Boolean> propertyArchived(long propertyId) {
        return dsl.select(PROPERTY.ARCHIVED_AT).from(PROPERTY).where(PROPERTY.ID.eq(propertyId))
                .fetchOptional(r -> r.value1() != null);
    }

    boolean buildingOfProperty(long buildingId, long propertyId) {
        return dsl.fetchExists(BUILDING, BUILDING.ID.eq(buildingId), BUILDING.PROPERTY_ID.eq(propertyId));
    }

    boolean unitOfProperty(long unitId, long propertyId) {
        return dsl.fetchExists(DSL.selectOne().from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(UNIT.ID.eq(unitId), BUILDING.PROPERTY_ID.eq(propertyId)));
    }

    boolean contactExists(long contactId) {
        return dsl.fetchExists(CONTACT, CONTACT.ID.eq(contactId));
    }

    Optional<TaxCategory> costTypeTaxCategory(long costTypeId) {
        return dsl.select(COST_TYPE.TAX_CATEGORY).from(COST_TYPE).where(COST_TYPE.ID.eq(costTypeId))
                .fetchOptional(r -> TaxCategory.valueOf(r.value1()));
    }

    /** The expense group of a cost type (requirement 067). */
    Optional<ExpenseGroup> costTypeGroup(long costTypeId) {
        return dsl.select(COST_TYPE.EXPENSE_GROUP).from(COST_TYPE).where(COST_TYPE.ID.eq(costTypeId))
                .fetchOptional(r -> ExpenseGroup.valueOf(r.value1()));
    }

    /** Empty if the cost type does not exist; otherwise whether it is active. */
    Optional<Boolean> costTypeActive(long costTypeId) {
        return dsl.select(COST_TYPE.ACTIVE).from(COST_TYPE).where(COST_TYPE.ID.eq(costTypeId))
                .fetchOptional(Record1::value1);
    }

    /**
     * A document of the property, of one of its leases or tickets, or of a contact (e.g. an invoice received by email
     * and stored with the vendor, requirement 170).
     */
    boolean documentOfProperty(long documentId, long propertyId) {
        return dsl.fetchExists(DOCUMENT, DOCUMENT.ID.eq(documentId), DOCUMENT.PORTAL_REQUEST_ID.isNull(),
                DOCUMENT.PROPERTY_ID.eq(propertyId)
                        .or(DOCUMENT.LEASE_ID.in(DSL.select(LEASE.ID).from(LEASE)
                                .where(LEASE.PROPERTY_ID.eq(propertyId))))
                        .or(DOCUMENT.TICKET_ID.in(DSL.select(TICKET.ID).from(TICKET)
                                .where(TICKET.PROPERTY_ID.eq(propertyId))))
                        .or(DOCUMENT.CONTACT_ID.isNotNull()));
    }

    /** A reserve of the WEG community of the property (withdrawal by resolution, requirement 030). */
    boolean reserveOfProperty(long reserveId, long propertyId) {
        return dsl.fetchExists(DSL.selectOne().from(RESERVE).join(COMMUNITY).on(COMMUNITY.ID.eq(RESERVE.COMMUNITY_ID))
                .where(RESERVE.ID.eq(reserveId), COMMUNITY.PROPERTY_ID.eq(propertyId)));
    }

    boolean serviceContractOfProperty(long contractId, long propertyId) {
        return dsl.fetchExists(SERVICE_CONTRACT, SERVICE_CONTRACT.ID.eq(contractId),
                SERVICE_CONTRACT.PROPERTY_ID.eq(propertyId));
    }

    /** Tickets are linked within their property. */
    boolean ticketOfProperty(long ticketId, long propertyId) {
        return dsl.fetchExists(TICKET, TICKET.ID.eq(ticketId), TICKET.PROPERTY_ID.eq(propertyId));
    }

    private static Condition inYear(int year) {
        LocalDate from = LocalDate.of(year, 1, 1);
        LocalDate to = LocalDate.of(year, 12, 31);
        return DSL.or(
                DSL.and(BILL.SERVICE_PERIOD_FROM.isNotNull(), BILL.SERVICE_PERIOD_FROM.le(to),
                        BILL.SERVICE_PERIOD_TO.ge(from)),
                DSL.and(BILL.SERVICE_PERIOD_FROM.isNull(), BILL.INVOICE_DATE.between(from, to)));
    }

    private org.jooq.SelectOnConditionStep<Record> select() {
        return dsl.select(BILL.fields())
                .select(PROPERTY.NAME, DSL.coalesce(UNIT.NAME, SCOPE_BUILDING.NAME).as("scope_name"),
                        CONTACT.DISPLAY_NAME, COST_TYPE.NAME, TICKET.NUMBER, POSSIBLE_DUPLICATE,
                        PAPERLESS_DOCUMENT_ID)
                .from(BILL)
                .join(PROPERTY).on(PROPERTY.ID.eq(BILL.PROPERTY_ID))
                .join(COST_TYPE).on(COST_TYPE.ID.eq(BILL.COST_TYPE_ID))
                .leftJoin(SCOPE_BUILDING).on(SCOPE_BUILDING.ID.eq(BILL.BUILDING_ID))
                .leftJoin(UNIT).on(UNIT.ID.eq(BILL.UNIT_ID))
                .leftJoin(CONTACT).on(CONTACT.ID.eq(BILL.VENDOR_CONTACT_ID))
                .leftJoin(TICKET).on(TICKET.ID.eq(BILL.TICKET_ID));
    }

    private static BillView toView(Record r) {
        return new BillView(r.get(BILL.ID), r.get(BILL.PROPERTY_ID), r.get(PROPERTY.NAME), r.get(BILL.BUILDING_ID),
                r.get(BILL.UNIT_ID), r.get("scope_name", String.class), r.get(BILL.VENDOR_CONTACT_ID),
                r.get(CONTACT.DISPLAY_NAME), r.get(BILL.COST_TYPE_ID), r.get(COST_TYPE.NAME),
                r.get(BILL.INVOICE_NUMBER), r.get(BILL.INVOICE_DATE), r.get(BILL.RECEIVED_DATE),
                r.get(BILL.SERVICE_PERIOD_FROM), r.get(BILL.SERVICE_PERIOD_TO), r.get(BILL.GROSS_AMOUNT),
                r.get(BILL.APPORTIONABLE_AMOUNT), r.get(BILL.LABOR_COST), BillStatus.valueOf(r.get(BILL.STATUS)),
                r.get(BILL.PAYMENT_ID), r.get(BILL.PAID_DATE), r.get(BILL.DESCRIPTION), r.get(BILL.DOCUMENT_ID),
                r.get(BILL.TICKET_ID), r.get(TICKET.NUMBER), Boolean.TRUE.equals(r.get(POSSIBLE_DUPLICATE)),
                new Fuel(r.get(BILL.FUEL_QUANTITY), r.get(BILL.FUEL_ENERGY_KWH), r.get(BILL.CO2_KG),
                        r.get(BILL.CO2_COSTS)), r.get(BILL.RESERVE_ID),
                r.get(BILL.SPREAD_YEARS) == null ? null : r.get(BILL.SPREAD_YEARS).intValue(),
                r.get(BILL.E_INVOICE_DOCUMENT_ID), r.get(PAPERLESS_DOCUMENT_ID), r.get(BILL.VERSION));
    }
}
