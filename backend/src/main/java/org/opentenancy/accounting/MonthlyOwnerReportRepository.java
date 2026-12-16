package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.COMMUNITY;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.jooq.Tables.INSPECTION;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.LISTING;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.opentenancy.jooq.Tables.OWNER_PAYOUT;
import static org.opentenancy.jooq.Tables.OWNER_REPORT;
import static org.opentenancy.jooq.Tables.PAYMENT;
import static org.opentenancy.jooq.Tables.PAYMENT_ALLOCATION;
import static org.opentenancy.jooq.Tables.PORTAL_ACCOUNT;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.TICKET;
import static org.opentenancy.jooq.Tables.UNIT;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Record1;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * The figures of the monthly owner report (requirement 186, decisions 536–537): which owners get one and, per owned
 * property or unit, rent target and received, arrears at month end, vacancy days, tickets with their bill costs, bills,
 * due inspections, re-lettings and payouts. Reads the tables of the property, tenancy, tickets and accounting modules
 * through jOOQ. No tenant names: leases appear by their number.
 */
@Repository
class MonthlyOwnerReportRepository {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    private final DSLContext dsl;

    MonthlyOwnerReportRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** An ownership counted for the month: the owner's days within it, the property or one unit, and the share. */
    record Scope(long ownerContactId, String ownerName, long propertyId, String propertyName, Long unitId,
            int shareNumerator, int shareDenominator, LocalDate from, LocalDate to) {

        boolean wholeProperty() {
            return unitId == null;
        }

        @Override
        public String toString() {
            return "Scope[owner=" + ownerContactId + ", property=" + propertyId + ", unit=" + unitId + "]";
        }
    }

    record UnitRef(long id, String name) {
    }

    record LeaseLine(long leaseId, String reference, String units, BigDecimal target, BigDecimal received,
            BigDecimal arrears) {
    }

    record VacancyLine(String unit, int days) {
    }

    record TicketLine(int number, String title, String status, boolean opened, boolean closed, BigDecimal costs) {
    }

    record BillLine(LocalDate date, String costType, String description, BigDecimal amount) {
    }

    record InspectionLine(String name, String place, LocalDate due) {
    }

    record ListingLine(String title, String unit, String status, LocalDate availableFrom, LocalDate letOn) {
    }

    record PayoutLine(LocalDate date, BigDecimal amount) {
    }

    record ReportRow(long id, long contactId, LocalDate period, Long documentId, String delivery,
            java.time.Instant createdAt) {
    }

    // Recipients (decision 536)

    /**
     * Ownerships overlapping the month whose owner gets a report: the whole property or a unit of a property that is
     * no WEG community; in a WEG only units with a lease managed here (rented condominium flats). The days are cut to
     * the month (owners who sold within it get their days).
     */
    List<Scope> scopes(YearMonth period, Long ownerContactId) {
        LocalDate first = period.atDay(1);
        LocalDate last = period.atEndOfMonth();
        Condition weg = DSL.exists(DSL.selectOne().from(COMMUNITY).where(COMMUNITY.PROPERTY_ID.eq(OWNERSHIP.PROPERTY_ID),
                COMMUNITY.MANAGEMENT_END.isNull().or(COMMUNITY.MANAGEMENT_END.ge(first))));
        Condition managedUnit = DSL.exists(DSL.selectOne().from(LEASE_UNIT).join(LEASE)
                .on(LEASE.ID.eq(LEASE_UNIT.LEASE_ID))
                .where(LEASE_UNIT.UNIT_ID.eq(OWNERSHIP.UNIT_ID), LEASE.ACTIVATED_AT.isNotNull()));
        return dsl.select(OWNERSHIP.OWNER_CONTACT_ID, CONTACT.DISPLAY_NAME, OWNERSHIP.PROPERTY_ID, PROPERTY.NAME,
                        OWNERSHIP.UNIT_ID, OWNERSHIP.SHARE_NUMERATOR, OWNERSHIP.SHARE_DENOMINATOR,
                        OWNERSHIP.VALID_FROM, OWNERSHIP.VALID_TO)
                .from(OWNERSHIP)
                .join(CONTACT).on(CONTACT.ID.eq(OWNERSHIP.OWNER_CONTACT_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(OWNERSHIP.PROPERTY_ID))
                .where(OWNERSHIP.VALID_FROM.isNull().or(OWNERSHIP.VALID_FROM.le(last)),
                        OWNERSHIP.VALID_TO.isNull().or(OWNERSHIP.VALID_TO.ge(first)),
                        PROPERTY.ARCHIVED_AT.isNull(),
                        DSL.not(weg).or(OWNERSHIP.UNIT_ID.isNotNull().and(managedUnit)),
                        ownerContactId == null ? DSL.noCondition() : OWNERSHIP.OWNER_CONTACT_ID.eq(ownerContactId))
                .orderBy(CONTACT.DISPLAY_NAME, OWNERSHIP.OWNER_CONTACT_ID, PROPERTY.NAME, OWNERSHIP.UNIT_ID.nullsFirst())
                .fetch(r -> new Scope(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6(),
                        r.value7(), max(first, r.value8()), min(last, r.value9())));
    }

    /** Owners who switched the report off (contact › "Monthly report"). */
    Set<Long> switchedOff(Collection<Long> contactIds) {
        return Set.copyOf(dsl.select(CONTACT.ID).from(CONTACT)
                .where(CONTACT.ID.in(contactIds), CONTACT.MONTHLY_REPORT.isFalse()).fetch(CONTACT.ID));
    }

    boolean monthlyReport(long contactId) {
        return dsl.select(CONTACT.MONTHLY_REPORT).from(CONTACT).where(CONTACT.ID.eq(contactId))
                .fetchOptional(CONTACT.MONTHLY_REPORT).orElseThrow();
    }

    boolean setMonthlyReport(long contactId, boolean enabled) {
        return dsl.update(CONTACT).set(CONTACT.MONTHLY_REPORT, enabled).where(CONTACT.ID.eq(contactId)).execute() == 1;
    }

    boolean organizationEnabled() {
        return dsl.select(ORGANIZATION.OWNER_REPORTS).from(ORGANIZATION).fetchSingle(ORGANIZATION.OWNER_REPORTS);
    }

    void setOrganizationEnabled(boolean enabled) {
        dsl.update(ORGANIZATION).set(ORGANIZATION.OWNER_REPORTS, enabled).execute();
    }

    boolean hasPortalAccess(long contactId) {
        return dsl.fetchExists(PORTAL_ACCOUNT, PORTAL_ACCOUNT.CONTACT_ID.eq(contactId),
                PORTAL_ACCOUNT.STATUS.eq("ACTIVE"));
    }

    // Figures of one scope (decision 537)

    List<UnitRef> units(Scope scope) {
        return dsl.select(UNIT.ID, UNIT.NAME).from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .where(BUILDING.PROPERTY_ID.eq(scope.propertyId()),
                        scope.wholeProperty() ? DSL.noCondition() : UNIT.ID.eq(scope.unitId()))
                .orderBy(UNIT.NAME, UNIT.ID).fetch(r -> new UnitRef(r.value1(), r.value2()));
    }

    /**
     * The activated leases of the units overlapping the days: rent charges due in them (target), what was paid on them
     * by the last day (received), and everything due by the last day and still open then (arrears).
     */
    List<LeaseLine> leases(Scope scope, List<UnitRef> units) {
        if (units.isEmpty()) {
            return List.of();
        }
        Map<Long, String> names = units.stream().collect(Collectors.toMap(UnitRef::id, UnitRef::name));
        Map<Long, List<String>> leaseUnits = new LinkedHashMap<>();
        Map<Long, String> references = new LinkedHashMap<>();
        dsl.select(LEASE.ID, LEASE.REFERENCE, LEASE_UNIT.UNIT_ID).from(LEASE)
                .join(LEASE_UNIT).on(LEASE_UNIT.LEASE_ID.eq(LEASE.ID))
                .where(LEASE_UNIT.UNIT_ID.in(names.keySet()), LEASE.ACTIVATED_AT.isNotNull(),
                        LEASE.START_DATE.le(scope.to()), LEASE.END_DATE.isNull().or(LEASE.END_DATE.ge(scope.from())))
                .orderBy(LEASE.REFERENCE, LEASE_UNIT.UNIT_ID)
                .forEach(r -> {
                    leaseUnits.computeIfAbsent(r.value1(), k -> new ArrayList<>()).add(names.get(r.value3()));
                    references.put(r.value1(), r.value2());
                });
        List<LeaseLine> lines = new ArrayList<>();
        for (var entry : leaseUnits.entrySet()) {
            long lease = entry.getKey();
            BigDecimal target = sum(dsl.select(DSL.sum(CHARGE.AMOUNT)).from(CHARGE)
                    .where(CHARGE.LEASE_ID.eq(lease), CHARGE.TYPE.eq(ChargeType.RENT.name()),
                            CHARGE.DUE_DATE.between(scope.from(), scope.to()))
                    .fetchOne(0, BigDecimal.class));
            BigDecimal received = sum(dsl.select(DSL.sum(PAYMENT_ALLOCATION.AMOUNT)).from(PAYMENT_ALLOCATION)
                    .join(CHARGE).on(CHARGE.ID.eq(PAYMENT_ALLOCATION.CHARGE_ID))
                    .join(PAYMENT).on(PAYMENT.ID.eq(PAYMENT_ALLOCATION.PAYMENT_ID))
                    .where(CHARGE.LEASE_ID.eq(lease), CHARGE.TYPE.eq(ChargeType.RENT.name()),
                            CHARGE.DUE_DATE.between(scope.from(), scope.to()), PAYMENT.BOOKING_DATE.le(scope.to()))
                    .fetchOne(0, BigDecimal.class));
            lines.add(new LeaseLine(lease, references.get(lease), String.join(", ", entry.getValue()), target,
                    received, arrears(lease, scope.to())));
        }
        return lines;
    }

    private BigDecimal arrears(long leaseId, LocalDate day) {
        var paid = DSL.select(DSL.coalesce(DSL.sum(PAYMENT_ALLOCATION.AMOUNT), BigDecimal.ZERO))
                .from(PAYMENT_ALLOCATION).join(PAYMENT).on(PAYMENT.ID.eq(PAYMENT_ALLOCATION.PAYMENT_ID))
                .where(PAYMENT_ALLOCATION.CHARGE_ID.eq(CHARGE.ID), PAYMENT.BOOKING_DATE.le(day)).asField();
        var open = CHARGE.AMOUNT.minus(paid);
        return sum(dsl.select(DSL.sum(DSL.greatest(open, DSL.inline(BigDecimal.ZERO)))).from(CHARGE)
                .where(CHARGE.LEASE_ID.eq(leaseId), CHARGE.DUE_DATE.le(day), CHARGE.TYPE.ne(ChargeType.DEPOSIT.name()))
                .fetchOne(0, BigDecimal.class));
    }

    /** Days of the scope a unit had no activated lease. */
    List<VacancyLine> vacancy(Scope scope, List<UnitRef> units) {
        List<VacancyLine> lines = new ArrayList<>();
        for (UnitRef unit : units) {
            List<LocalDate[]> leases = dsl.select(LEASE.START_DATE, LEASE.END_DATE).from(LEASE)
                    .join(LEASE_UNIT).on(LEASE_UNIT.LEASE_ID.eq(LEASE.ID))
                    .where(LEASE_UNIT.UNIT_ID.eq(unit.id()), LEASE.ACTIVATED_AT.isNotNull(),
                            LEASE.START_DATE.le(scope.to()),
                            LEASE.END_DATE.isNull().or(LEASE.END_DATE.ge(scope.from())))
                    .fetch(r -> new LocalDate[] {r.value1(), r.value2()});
            int days = 0;
            for (LocalDate d = scope.from(); !d.isAfter(scope.to()); d = d.plusDays(1)) {
                LocalDate day = d;
                if (leases.stream().noneMatch(l -> !l[0].isAfter(day) && (l[1] == null || !l[1].isBefore(day)))) {
                    days++;
                }
            }
            if (days > 0) {
                lines.add(new VacancyLine(unit.name(), days));
            }
        }
        return lines;
    }

    /** Tickets of the property (or the unit) reported or done within the days, with the bills recorded for them. */
    List<TicketLine> tickets(Scope scope) {
        var from = scope.from().atStartOfDay(BERLIN).toOffsetDateTime();
        var until = scope.to().plusDays(1).atStartOfDay(BERLIN).toOffsetDateTime();
        Condition opened = TICKET.REPORTED_AT.between(scope.from(), scope.to());
        Condition closed = TICKET.STATUS.eq("DONE").and(TICKET.DONE_AT.ge(from)).and(TICKET.DONE_AT.lt(until));
        var costs = DSL.select(DSL.coalesce(DSL.sum(BILL.GROSS_AMOUNT), BigDecimal.ZERO)).from(BILL)
                .where(BILL.TICKET_ID.eq(TICKET.ID), BILL.STATUS.eq(BillStatus.RECORDED.name())).asField("costs");
        return dsl.select(TICKET.NUMBER, TICKET.TITLE, TICKET.STATUS, DSL.field(opened), DSL.field(closed), costs)
                .from(TICKET)
                .where(TICKET.PROPERTY_ID.eq(scope.propertyId()),
                        scope.wholeProperty() ? DSL.noCondition() : TICKET.UNIT_ID.eq(scope.unitId()),
                        opened.or(closed))
                .orderBy(TICKET.NUMBER)
                .fetch(r -> new TicketLine(r.value1(), r.value2(), r.value3(), Boolean.TRUE.equals(r.value4()),
                        Boolean.TRUE.equals(r.value5()), (BigDecimal) r.value6()));
    }

    /** Recorded bills with an invoice date within the days: all of the property for its owners, else of the unit. */
    List<BillLine> bills(Scope scope) {
        return dsl.select(BILL.INVOICE_DATE, COST_TYPE.NAME, BILL.DESCRIPTION, BILL.GROSS_AMOUNT).from(BILL)
                .leftJoin(COST_TYPE).on(COST_TYPE.ID.eq(BILL.COST_TYPE_ID))
                .where(BILL.PROPERTY_ID.eq(scope.propertyId()), BILL.STATUS.eq(BillStatus.RECORDED.name()),
                        BILL.INVOICE_DATE.between(scope.from(), scope.to()),
                        scope.wholeProperty() ? DSL.noCondition() : BILL.UNIT_ID.eq(scope.unitId()))
                .orderBy(BILL.INVOICE_DATE, BILL.ID)
                .fetch(r -> new BillLine(r.value1(), r.value2(), r.value3(), r.value4()));
    }

    /** Inspections of the property (or the unit) due by two months after the month; never done ones are due now. */
    List<InspectionLine> inspections(Scope scope, LocalDate monthEnd) {
        LocalDate limit = monthEnd.plusMonths(2);
        return dsl.select(INSPECTION.NAME, INSPECTION.KIND, INSPECTION.LAST_DATE, INSPECTION.INTERVAL_MONTHS,
                        UNIT.NAME, BUILDING.NAME)
                .from(INSPECTION)
                .leftJoin(UNIT).on(UNIT.ID.eq(INSPECTION.UNIT_ID))
                .leftJoin(BUILDING).on(BUILDING.ID.eq(INSPECTION.BUILDING_ID))
                .where(INSPECTION.PROPERTY_ID.eq(scope.propertyId()),
                        scope.wholeProperty() ? DSL.noCondition() : INSPECTION.UNIT_ID.eq(scope.unitId()))
                .fetch().stream()
                .map(r -> new InspectionLine(r.value1() != null ? r.value1() : r.value2(),
                        r.value5() != null ? r.value5() : r.value6(),
                        r.value3() == null ? monthEnd : r.value3().plusMonths(r.value4())))
                .filter(i -> !i.due().isAfter(limit))
                .sorted(java.util.Comparator.comparing(InspectionLine::due))
                .toList();
    }

    /** Listings of the units that were open in the month or let within it. */
    List<ListingLine> listings(Scope scope, List<UnitRef> units) {
        if (units.isEmpty()) {
            return List.of();
        }
        var first = scope.from().atStartOfDay(BERLIN).toOffsetDateTime();
        var until = scope.to().plusDays(1).atStartOfDay(BERLIN).toOffsetDateTime();
        return dsl.select(LISTING.TITLE, UNIT.NAME, LISTING.STATUS, LISTING.AVAILABLE_FROM, LISTING.LET_AT)
                .from(LISTING).join(UNIT).on(UNIT.ID.eq(LISTING.UNIT_ID))
                .where(LISTING.UNIT_ID.in(units.stream().map(UnitRef::id).toList()),
                        LISTING.STATUS.eq("PUBLISHED")
                                .or(LISTING.LET_AT.ge(first).and(LISTING.LET_AT.lt(until))))
                .orderBy(UNIT.NAME, LISTING.ID)
                .fetch(r -> new ListingLine(r.value1(), r.value2(), r.value3(), r.value4(),
                        r.value5() == null ? null : r.value5().atZoneSameInstant(BERLIN).toLocalDate()));
    }

    /** Payouts to the owner from the property booked within the days (requirement 032). */
    List<PayoutLine> payouts(Scope scope) {
        return dsl.select(PAYMENT.BOOKING_DATE, PAYMENT.AMOUNT).from(OWNER_PAYOUT)
                .join(PAYMENT).on(PAYMENT.ID.eq(OWNER_PAYOUT.PAYMENT_ID))
                .where(OWNER_PAYOUT.OWNER_CONTACT_ID.eq(scope.ownerContactId()),
                        OWNER_PAYOUT.PROPERTY_ID.eq(scope.propertyId()),
                        PAYMENT.BOOKING_DATE.between(scope.from(), scope.to()))
                .orderBy(PAYMENT.BOOKING_DATE)
                .fetch(r -> new PayoutLine(r.value1(), r.value2().abs()));
    }

    // Reports

    Optional<ReportRow> report(long contactId, LocalDate period) {
        return dsl.selectFrom(OWNER_REPORT).where(OWNER_REPORT.CONTACT_ID.eq(contactId), OWNER_REPORT.PERIOD.eq(period))
                .fetchOptional(r -> new ReportRow(r.getId(), r.getContactId(), r.getPeriod(), r.getDocumentId(),
                        r.getDelivery(), r.getCreatedAt().toInstant()));
    }

    List<ReportRow> reports(LocalDate period) {
        return dsl.selectFrom(OWNER_REPORT).where(OWNER_REPORT.PERIOD.eq(period)).orderBy(OWNER_REPORT.ID)
                .fetch(r -> new ReportRow(r.getId(), r.getContactId(), r.getPeriod(), r.getDocumentId(),
                        r.getDelivery(), r.getCreatedAt().toInstant()));
    }

    long insert(long contactId, LocalDate period, long documentId, String delivery) {
        return dsl.insertInto(OWNER_REPORT).set(OWNER_REPORT.CONTACT_ID, contactId).set(OWNER_REPORT.PERIOD, period)
                .set(OWNER_REPORT.DOCUMENT_ID, documentId).set(OWNER_REPORT.DELIVERY, delivery)
                .returning(OWNER_REPORT.ID).fetchSingle().getId();
    }

    String organizationName() {
        return dsl.select(DSL.coalesce(ORGANIZATION.SENDER_NAME, ORGANIZATION.NAME)).from(ORGANIZATION)
                .fetchSingle(Record1::value1);
    }

    static long days(LocalDate from, LocalDate to) {
        return ChronoUnit.DAYS.between(from, to) + 1;
    }

    private static BigDecimal sum(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static LocalDate max(LocalDate a, LocalDate b) {
        return b == null || a.isAfter(b) ? a : b;
    }

    private static LocalDate min(LocalDate a, LocalDate b) {
        return b == null || a.isBefore(b) ? a : b;
    }
}
