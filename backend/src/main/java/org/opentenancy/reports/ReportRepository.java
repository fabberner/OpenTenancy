package org.opentenancy.reports;

import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.COMMUNITY;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.opentenancy.jooq.Tables.PAYMENT;
import static org.opentenancy.jooq.Tables.PAYMENT_ALLOCATION;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.RENT_COMPONENT;
import static org.opentenancy.jooq.Tables.RENT_TERM;
import static org.opentenancy.jooq.Tables.UNIT;
import static org.opentenancy.jooq.Tables.UTILITY_STATEMENT;
import static org.opentenancy.jooq.Tables.UTILITY_STATEMENT_RUN;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import org.opentenancy.reports.Letting.LeaseSpan;
import org.opentenancy.reports.Letting.UnitInfo;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.DatePart;
import org.jooq.Record2;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/**
 * Reads what the reports need (requirement 068). Requires the tenant to be bound; row-level security limits all
 * queries to the own organization.
 */
@Repository
class ReportRepository {

    static final List<String> RENTED_SPACE = List.of("APARTMENT", "COMMERCIAL");

    private final DSLContext dsl;

    ReportRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** A unit of any type with its property, for the scope and the rent roll. */
    record ScopeUnit(long id, String name, String type, long propertyId, String propertyName, BigDecimal area) {

        UnitInfo info() {
            return new UnitInfo(id, name, type, propertyId, propertyName, area);
        }
    }

    /**
     * The units the reports look at: units of properties that are not archived; units of WEG communities only once
     * let (as on the dashboard, requirement 029); optionally one property and the units of one owner in the period.
     */
    List<ScopeUnit> units(Long propertyId, Long ownerContactId, LocalDate from, LocalDate to) {
        Condition rental = DSL.notExists(DSL.selectOne().from(COMMUNITY).where(COMMUNITY.PROPERTY_ID.eq(PROPERTY.ID)))
                .or(DSL.exists(DSL.selectOne().from(LEASE_UNIT).where(LEASE_UNIT.UNIT_ID.eq(UNIT.ID))));
        Condition condition = PROPERTY.ARCHIVED_AT.isNull()
                .and(propertyId == null ? DSL.noCondition() : PROPERTY.ID.eq(propertyId));
        if (ownerContactId != null) {
            Condition owned = OWNERSHIP.OWNER_CONTACT_ID.eq(ownerContactId)
                    .and(OWNERSHIP.VALID_FROM.isNull().or(OWNERSHIP.VALID_FROM.le(to)))
                    .and(OWNERSHIP.VALID_TO.isNull().or(OWNERSHIP.VALID_TO.ge(from)));
            condition = condition.and(DSL.exists(DSL.selectOne().from(OWNERSHIP).where(owned,
                    OWNERSHIP.UNIT_ID.eq(UNIT.ID)
                            .or(OWNERSHIP.UNIT_ID.isNull().and(OWNERSHIP.PROPERTY_ID.eq(PROPERTY.ID))))));
        }
        return dsl.select(UNIT.ID, UNIT.NAME, UNIT.TYPE, PROPERTY.ID, PROPERTY.NAME, UNIT.AREA_SQM)
                .from(UNIT).join(BUILDING).on(BUILDING.ID.eq(UNIT.BUILDING_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(BUILDING.PROPERTY_ID))
                .where(condition, rental)
                .orderBy(PROPERTY.NAME, UNIT.NAME, UNIT.ID)
                .fetch(r -> new ScopeUnit(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6()));
    }

    /**
     * Properties the reports look at: not archived, optionally one property and those of one owner in the period
     * (also properties without units, e.g. for their loans and bills).
     */
    List<Long> propertyIds(Long propertyId, Long ownerContactId, LocalDate from, LocalDate to) {
        Condition condition = PROPERTY.ARCHIVED_AT.isNull()
                .and(propertyId == null ? DSL.noCondition() : PROPERTY.ID.eq(propertyId));
        if (ownerContactId != null) {
            condition = condition.and(DSL.exists(DSL.selectOne().from(OWNERSHIP).where(
                    OWNERSHIP.OWNER_CONTACT_ID.eq(ownerContactId), OWNERSHIP.PROPERTY_ID.eq(PROPERTY.ID),
                    OWNERSHIP.VALID_FROM.isNull().or(OWNERSHIP.VALID_FROM.le(to)),
                    OWNERSHIP.VALID_TO.isNull().or(OWNERSHIP.VALID_TO.ge(from)))));
        }
        return dsl.select(PROPERTY.ID).from(PROPERTY).where(condition).orderBy(PROPERTY.NAME).fetch(PROPERTY.ID);
    }

    /** Activated leases of the units with the base rent of their last term (or the term valid today). */
    List<LeaseSpan> leases(Collection<Long> unitIds, LocalDate today) {
        if (unitIds.isEmpty()) {
            return List.of();
        }
        Map<Long, List<Long>> units = new HashMap<>();
        Map<Long, LocalDate[]> periods = new HashMap<>();
        dsl.select(LEASE.ID, LEASE_UNIT.UNIT_ID, LEASE.START_DATE, LEASE.END_DATE).from(LEASE)
                .join(LEASE_UNIT).on(LEASE_UNIT.LEASE_ID.eq(LEASE.ID))
                .where(LEASE.ACTIVATED_AT.isNotNull(), LEASE_UNIT.UNIT_ID.in(unitIds))
                .orderBy(LEASE.ID, LEASE_UNIT.UNIT_ID)
                .forEach(r -> {
                    units.computeIfAbsent(r.value1(), k -> new ArrayList<>()).add(r.value2());
                    periods.put(r.value1(), new LocalDate[] {r.value3(), r.value4()});
                });
        Map<Long, TreeMap<LocalDate, BigDecimal>> baseRents = baseRents(units.keySet());
        List<LeaseSpan> leases = new ArrayList<>();
        units.forEach((lease, ids) -> {
            LocalDate[] period = periods.get(lease);
            LocalDate at = period[1] != null && period[1].isBefore(today) ? period[1] : today;
            TreeMap<LocalDate, BigDecimal> terms = baseRents.getOrDefault(lease, new TreeMap<>());
            var term = terms.floorEntry(at);
            BigDecimal rent = term != null ? term.getValue()
                    : terms.isEmpty() ? BigDecimal.ZERO : terms.firstEntry().getValue();
            leases.add(new LeaseSpan(lease, ids, period[0], period[1], rent));
        });
        leases.sort(Comparator.comparing(LeaseSpan::start).thenComparing(LeaseSpan::leaseId));
        return leases;
    }

    /** Base rent per rent term start, per lease. */
    private Map<Long, TreeMap<LocalDate, BigDecimal>> baseRents(Set<Long> leaseIds) {
        Map<Long, TreeMap<LocalDate, BigDecimal>> result = new HashMap<>();
        dsl.select(RENT_TERM.LEASE_ID, RENT_TERM.VALID_FROM,
                        DSL.coalesce(DSL.sum(RENT_COMPONENT.AMOUNT).filterWhere(RENT_COMPONENT.TYPE.eq("BASE_RENT")),
                                BigDecimal.ZERO))
                .from(RENT_TERM).leftJoin(RENT_COMPONENT).on(RENT_COMPONENT.RENT_TERM_ID.eq(RENT_TERM.ID))
                .where(RENT_TERM.LEASE_ID.in(leaseIds))
                .groupBy(RENT_TERM.ID, RENT_TERM.LEASE_ID, RENT_TERM.VALID_FROM)
                .forEach(r -> result.computeIfAbsent(r.value1(), k -> new TreeMap<>()).put(r.value2(), r.value3()));
        return result;
    }

    /** One line of the current rent of a lease. */
    record RentLine(long leaseId, LocalDate termFrom, String type, BigDecimal amount) {
    }

    /** The components of the rent term valid on the day, per lease, and the start of that term. */
    Map<Long, List<RentLine>> currentRent(Collection<Long> leaseIds, LocalDate day) {
        if (leaseIds.isEmpty()) {
            return Map.of();
        }
        var other = RENT_TERM.as("t2");
        var latest = DSL.select(DSL.max(other.VALID_FROM)).from(other)
                .where(other.LEASE_ID.eq(RENT_TERM.LEASE_ID), other.VALID_FROM.le(day));
        return dsl.select(RENT_TERM.LEASE_ID, RENT_TERM.VALID_FROM, RENT_COMPONENT.TYPE, RENT_COMPONENT.AMOUNT)
                .from(RENT_TERM).join(RENT_COMPONENT).on(RENT_COMPONENT.RENT_TERM_ID.eq(RENT_TERM.ID))
                .where(RENT_TERM.LEASE_ID.in(leaseIds), RENT_TERM.VALID_FROM.eq(latest))
                .fetch(r -> new RentLine(r.value1(), r.value2(), r.value3(), r.value4()))
                .stream().collect(Collectors.groupingBy(RentLine::leaseId));
    }

    /** Start of the latest rent term that is not the initial one, per lease. */
    Map<Long, LocalDate> lastRentChange(Collection<Long> leaseIds, LocalDate day) {
        if (leaseIds.isEmpty()) {
            return Map.of();
        }
        return dsl.select(RENT_TERM.LEASE_ID, DSL.max(RENT_TERM.VALID_FROM)).from(RENT_TERM)
                .where(RENT_TERM.LEASE_ID.in(leaseIds), RENT_TERM.REASON.ne("INITIAL"), RENT_TERM.VALID_FROM.le(day))
                .groupBy(RENT_TERM.LEASE_ID)
                .fetchMap(Record2::value1, Record2::value2);
    }

    /** Lease number and the names of the tenants valid on the day, per lease. */
    record LeaseLabel(long leaseId, String reference, List<String> tenantNames) {

        @Override
        public String toString() {
            return "LeaseLabel[leaseId=" + leaseId + ", redacted]";
        }
    }

    Map<Long, LeaseLabel> labels(Collection<Long> leaseIds, LocalDate day) {
        if (leaseIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<String>> names = new HashMap<>();
        dsl.select(LEASE_PARTY.LEASE_ID, CONTACT.DISPLAY_NAME).from(LEASE_PARTY)
                .join(CONTACT).on(CONTACT.ID.eq(LEASE_PARTY.CONTACT_ID))
                .where(LEASE_PARTY.LEASE_ID.in(leaseIds), LEASE_PARTY.ROLE.eq("TENANT"),
                        LEASE_PARTY.VALID_FROM.isNull().or(LEASE_PARTY.VALID_FROM.le(day)))
                .orderBy(LEASE_PARTY.LEASE_ID, LEASE_PARTY.VALID_TO.desc().nullsFirst(), CONTACT.DISPLAY_NAME)
                .forEach(r -> names.computeIfAbsent(r.value1(), k -> new ArrayList<>()).add(r.value2()));
        Map<Long, LeaseLabel> labels = new HashMap<>();
        dsl.select(LEASE.ID, LEASE.REFERENCE).from(LEASE).where(LEASE.ID.in(leaseIds))
                .forEach(r -> labels.put(r.value1(), new LeaseLabel(r.value1(), r.value2(),
                        names.getOrDefault(r.value1(), List.of()).stream().distinct().toList())));
        return labels;
    }

    /** A rent charge with what was paid on it and when. */
    record RentCharge(long chargeId, long leaseId, LocalDate dueDate, BigDecimal amount, List<Paid> paid) {

        BigDecimal paidAmount() {
            return paid.stream().map(Paid::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        }
    }

    record Paid(LocalDate bookingDate, BigDecimal amount) {
    }

    /** Rent charges due between the days, of the leases, with their allocations. */
    List<RentCharge> rentCharges(Collection<Long> leaseIds, LocalDate from, LocalDate to) {
        if (leaseIds.isEmpty()) {
            return List.of();
        }
        Map<Long, List<Paid>> paid = new HashMap<>();
        dsl.select(PAYMENT_ALLOCATION.CHARGE_ID, PAYMENT.BOOKING_DATE, PAYMENT_ALLOCATION.AMOUNT)
                .from(PAYMENT_ALLOCATION).join(PAYMENT).on(PAYMENT.ID.eq(PAYMENT_ALLOCATION.PAYMENT_ID))
                .join(CHARGE).on(CHARGE.ID.eq(PAYMENT_ALLOCATION.CHARGE_ID))
                .where(CHARGE.LEASE_ID.in(leaseIds), CHARGE.TYPE.eq("RENT"), CHARGE.DUE_DATE.between(from, to))
                .forEach(r -> paid.computeIfAbsent(r.value1(), k -> new ArrayList<>())
                        .add(new Paid(r.value2(), r.value3())));
        return dsl.select(CHARGE.ID, CHARGE.LEASE_ID, CHARGE.DUE_DATE, CHARGE.AMOUNT).from(CHARGE)
                .where(CHARGE.LEASE_ID.in(leaseIds), CHARGE.TYPE.eq("RENT"), CHARGE.DUE_DATE.between(from, to))
                .orderBy(CHARGE.DUE_DATE, CHARGE.ID)
                .fetch(r -> new RentCharge(r.value1(), r.value2(), r.value3(), r.value4(),
                        paid.getOrDefault(r.value1(), List.of())));
    }

    /** A recorded bill with its cost type and group. */
    record BillRow(long id, long propertyId, Long unitId, long costTypeId, String costTypeName, String costTypeCode,
            String expenseGroup, LocalDate invoiceDate, LocalDate servicePeriodFrom, LocalDate servicePeriodTo,
            BigDecimal grossAmount, BigDecimal energyKwh, LocalDate paidDate, String vendorName, String description,
            Long ticketId) {

        @Override
        public String toString() {
            return "BillRow[id=" + id + ", redacted]";
        }
    }

    /**
     * Recorded bills of the properties whose service period or invoice date or payment date touches the days;
     * bills of a single unit only if the unit is in scope.
     */
    List<BillRow> bills(Collection<Long> propertyIds, Collection<Long> unitIds, LocalDate from, LocalDate to) {
        if (propertyIds.isEmpty()) {
            return List.of();
        }
        Condition period = DSL.coalesce(BILL.SERVICE_PERIOD_FROM, BILL.INVOICE_DATE).le(to)
                .and(DSL.coalesce(BILL.SERVICE_PERIOD_TO, BILL.INVOICE_DATE).ge(from))
                .or(BILL.PAID_DATE.between(from, to));
        var vendor = CONTACT.as("vendor");
        return dsl.select(BILL.ID, BILL.PROPERTY_ID, BILL.UNIT_ID, BILL.COST_TYPE_ID, COST_TYPE.NAME, COST_TYPE.CODE,
                        COST_TYPE.EXPENSE_GROUP, BILL.INVOICE_DATE, BILL.SERVICE_PERIOD_FROM, BILL.SERVICE_PERIOD_TO,
                        BILL.GROSS_AMOUNT, BILL.FUEL_ENERGY_KWH, BILL.PAID_DATE, vendor.DISPLAY_NAME,
                        BILL.DESCRIPTION, BILL.TICKET_ID)
                .from(BILL).join(COST_TYPE).on(COST_TYPE.ID.eq(BILL.COST_TYPE_ID))
                .leftJoin(vendor).on(vendor.ID.eq(BILL.VENDOR_CONTACT_ID))
                .where(BILL.STATUS.eq("RECORDED"), BILL.PROPERTY_ID.in(propertyIds), period,
                        BILL.UNIT_ID.isNull().or(BILL.UNIT_ID.in(unitIds)))
                .orderBy(BILL.INVOICE_DATE, BILL.ID)
                .fetch(r -> new BillRow(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6(),
                        r.value7(), r.value8(), r.value9(), r.value10(), r.value11(), r.value12(), r.value13(),
                        r.value14(), r.value15(), r.value16()));
    }

    /** The statement of a lease in a final run. */
    record StatementRow(long leaseId, List<Long> unitIds, LocalDate periodFrom, LocalDate periodTo,
            BigDecimal totalCosts) {
    }

    List<StatementRow> finalStatements(Collection<Long> propertyIds, int fromYear, int toYear) {
        if (propertyIds.isEmpty()) {
            return List.of();
        }
        Map<Long, List<Long>> units = new HashMap<>();
        dsl.select(LEASE_UNIT.LEASE_ID, LEASE_UNIT.UNIT_ID).from(LEASE_UNIT)
                .join(LEASE).on(LEASE.ID.eq(LEASE_UNIT.LEASE_ID))
                .where(LEASE.PROPERTY_ID.in(propertyIds))
                .forEach(r -> units.computeIfAbsent(r.value1(), k -> new ArrayList<>()).add(r.value2()));
        return dsl.select(UTILITY_STATEMENT.LEASE_ID, UTILITY_STATEMENT.PERIOD_FROM, UTILITY_STATEMENT.PERIOD_TO,
                        UTILITY_STATEMENT.TOTAL_COSTS)
                .from(UTILITY_STATEMENT).join(UTILITY_STATEMENT_RUN)
                .on(UTILITY_STATEMENT_RUN.ID.eq(UTILITY_STATEMENT.RUN_ID))
                .where(UTILITY_STATEMENT_RUN.STATUS.eq("FINAL"), UTILITY_STATEMENT_RUN.PROPERTY_ID.in(propertyIds),
                        UTILITY_STATEMENT.LEASE_ID.isNotNull(), UTILITY_STATEMENT.STATUS.ne("CORRECTED"),
                        DSL.extract(UTILITY_STATEMENT.PERIOD_TO, DatePart.YEAR).between(fromYear, toYear))
                .fetch(r -> new StatementRow(r.value1(), units.getOrDefault(r.value1(), List.of()), r.value2(),
                        r.value3(), r.value4()));
    }

    /** Money received on charges of the leases: booking date, charge type and rent component. */
    record Income(LocalDate bookingDate, String chargeType, String component, BigDecimal amount) {
    }

    List<Income> income(Collection<Long> leaseIds, LocalDate from, LocalDate to) {
        if (leaseIds.isEmpty()) {
            return List.of();
        }
        return dsl.select(PAYMENT.BOOKING_DATE, CHARGE.TYPE, CHARGE.RENT_COMPONENT_TYPE, PAYMENT_ALLOCATION.AMOUNT)
                .from(PAYMENT_ALLOCATION).join(PAYMENT).on(PAYMENT.ID.eq(PAYMENT_ALLOCATION.PAYMENT_ID))
                .join(CHARGE).on(CHARGE.ID.eq(PAYMENT_ALLOCATION.CHARGE_ID))
                .where(CHARGE.LEASE_ID.in(leaseIds), PAYMENT.BOOKING_DATE.between(from, to))
                .fetch(r -> new Income(r.value1(), r.value2(), r.value3(), r.value4()));
    }

    /** Name of a property for the filter lines of an export. */
    String propertyName(long propertyId) {
        return dsl.select(PROPERTY.NAME).from(PROPERTY).where(PROPERTY.ID.eq(propertyId)).fetchOptional(PROPERTY.NAME)
                .orElse("–");
    }

    /** Display name of a contact (owner filter) for the filter lines of an export. */
    String contactName(long contactId) {
        return dsl.select(CONTACT.DISPLAY_NAME).from(CONTACT).where(CONTACT.ID.eq(contactId))
                .fetchOptional(CONTACT.DISPLAY_NAME).orElse("–");
    }
}
