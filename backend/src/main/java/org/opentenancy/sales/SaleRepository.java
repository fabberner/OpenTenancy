package org.opentenancy.sales;

import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.DEPOSIT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.opentenancy.jooq.Tables.OWNER_STATEMENT;
import static org.opentenancy.jooq.Tables.PROCESS;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.SALE;
import static org.opentenancy.jooq.Tables.SALE_BUYER;
import static org.opentenancy.jooq.Tables.SALE_ITEM;
import static org.opentenancy.jooq.Tables.UNIT;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.jooq.tables.Contact;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Sales with their items and buyers, and what the check of the wizard reads (requirement 063). */
@Repository
class SaleRepository {

    private static final Contact SELLER = CONTACT.as("seller");

    private final DSLContext dsl;

    SaleRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    record BuyerView(long contactId, String name, int shareNumerator, int shareDenominator, Long ownershipId) {

        @Override
        public String toString() {
            return "BuyerView[contactId=" + contactId + ", redacted]";
        }
    }

    record ItemView(long id, Long unitId, String unitName, long sellerOwnershipId, long sellerContactId,
            String sellerName, LocalDate sellerPreviousValidTo, int soldNumerator, int soldDenominator,
            Long remainingOwnershipId, boolean unitAccountSplit, List<BuyerView> buyers) {

        @Override
        public String toString() {
            return "ItemView[id=" + id + ", redacted]";
        }
    }

    record SaleView(long id, long propertyId, String propertyName, String propertyAddress, LocalDate contractDate,
            LocalDate transferDate, LocalDate landRegisterDate, boolean firstSaleAfterDivision, String status,
            String description, List<ItemView> items, int version) {

        @Override
        public String toString() {
            return "SaleView[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    /** A lease of a sold unit with its tenants and deposit (requirement 063, § 566a BGB). */
    record LeaseInfo(long leaseId, String reference, List<String> tenants, List<String> units,
            String depositType, BigDecimal depositAmount, LocalDate depositReceived) {

        @Override
        public String toString() {
            return "LeaseInfo[leaseId=" + leaseId + ", redacted]";
        }
    }

    record OwnerStatementInfo(long id, LocalDate periodFrom, LocalDate periodTo, String status) {
    }

    // Writing

    long insertSale(long propertyId, LocalDate contract, LocalDate transfer, LocalDate landRegister,
            boolean firstSaleAfterDivision, String description) {
        return dsl.insertInto(SALE).set(SALE.PROPERTY_ID, propertyId).set(SALE.CONTRACT_DATE, contract)
                .set(SALE.TRANSFER_DATE, transfer).set(SALE.LAND_REGISTER_DATE, landRegister)
                .set(SALE.FIRST_SALE_AFTER_DIVISION, firstSaleAfterDivision).set(SALE.DESCRIPTION, description)
                .returning(SALE.ID).fetchSingle(SALE.ID);
    }

    long insertItem(long saleId, Long unitId, long sellerOwnershipId, LocalDate sellerPreviousValidTo,
            int soldNumerator, int soldDenominator, Long remainingOwnershipId, boolean unitAccountSplit) {
        return dsl.insertInto(SALE_ITEM).set(SALE_ITEM.SALE_ID, saleId).set(SALE_ITEM.UNIT_ID, unitId)
                .set(SALE_ITEM.SELLER_OWNERSHIP_ID, sellerOwnershipId)
                .set(SALE_ITEM.SELLER_PREVIOUS_VALID_TO, sellerPreviousValidTo)
                .set(SALE_ITEM.SOLD_SHARE_NUMERATOR, soldNumerator)
                .set(SALE_ITEM.SOLD_SHARE_DENOMINATOR, soldDenominator)
                .set(SALE_ITEM.REMAINING_OWNERSHIP_ID, remainingOwnershipId)
                .set(SALE_ITEM.UNIT_ACCOUNT_SPLIT, unitAccountSplit)
                .returning(SALE_ITEM.ID).fetchSingle(SALE_ITEM.ID);
    }

    void insertBuyer(long itemId, long contactId, int numerator, int denominator, long ownershipId) {
        dsl.insertInto(SALE_BUYER).set(SALE_BUYER.SALE_ITEM_ID, itemId).set(SALE_BUYER.BUYER_CONTACT_ID, contactId)
                .set(SALE_BUYER.SHARE_NUMERATOR, numerator).set(SALE_BUYER.SHARE_DENOMINATOR, denominator)
                .set(SALE_BUYER.BUYER_OWNERSHIP_ID, ownershipId).execute();
    }

    boolean setLandRegisterDate(long saleId, int version, LocalDate date) {
        return dsl.update(SALE).set(SALE.LAND_REGISTER_DATE, date)
                .where(SALE.ID.eq(saleId), SALE.VERSION.eq(version)).execute() == 1;
    }

    boolean cancel(long saleId, int version) {
        return dsl.update(SALE).set(SALE.STATUS, "CANCELLED")
                .where(SALE.ID.eq(saleId), SALE.VERSION.eq(version), SALE.STATUS.eq("RECORDED")).execute() == 1;
    }

    void lock(long saleId) {
        dsl.select(SALE.ID).from(SALE).where(SALE.ID.eq(saleId)).forUpdate().fetch();
    }

    // Reading

    Optional<SaleView> find(long saleId) {
        return sales(SALE.ID.eq(saleId)).stream().findFirst();
    }

    /** The sales of a property, newest transfer first; with a unit, those that sold it. */
    List<SaleView> list(long propertyId, Long unitId) {
        Condition condition = SALE.PROPERTY_ID.eq(propertyId);
        if (unitId != null) {
            condition = condition.and(SALE.ID.in(DSL.select(SALE_ITEM.SALE_ID).from(SALE_ITEM)
                    .where(SALE_ITEM.UNIT_ID.eq(unitId))));
        }
        return sales(condition);
    }

    /** A recorded sale of the same scope (unit, or the whole property) with a transfer on or after the date. */
    boolean laterSaleExists(long propertyId, Long unitId, LocalDate transfer) {
        return dsl.fetchExists(DSL.selectOne().from(SALE_ITEM).join(SALE).on(SALE.ID.eq(SALE_ITEM.SALE_ID))
                .where(SALE.PROPERTY_ID.eq(propertyId), SALE.STATUS.eq("RECORDED"),
                        SALE_ITEM.UNIT_ID.isNotDistinctFrom(unitId), SALE.TRANSFER_DATE.ge(transfer)));
    }

    String propertyName(long propertyId) {
        return dsl.select(PROPERTY.NAME).from(PROPERTY).where(PROPERTY.ID.eq(propertyId)).fetchSingle(PROPERTY.NAME);
    }

    Map<Long, String> unitNames(long propertyId) {
        Map<Long, String> names = new LinkedHashMap<>();
        dsl.select(UNIT.ID, UNIT.NAME).from(UNIT)
                .where(UNIT.BUILDING_ID.in(DSL.select(org.opentenancy.jooq.Tables.BUILDING.ID)
                        .from(org.opentenancy.jooq.Tables.BUILDING)
                        .where(org.opentenancy.jooq.Tables.BUILDING.PROPERTY_ID.eq(propertyId))))
                .orderBy(DSL.lower(UNIT.NAME)).forEach(r -> names.put(r.value1(), r.value2()));
        return names;
    }

    Map<Long, String> contactNames(Collection<Long> contactIds) {
        Map<Long, String> names = new HashMap<>();
        dsl.select(CONTACT.ID, CONTACT.DISPLAY_NAME).from(CONTACT).where(CONTACT.ID.in(contactIds))
                .forEach(r -> names.put(r.value1(), r.value2()));
        return names;
    }

    boolean contactExists(long contactId) {
        return dsl.fetchExists(CONTACT, CONTACT.ID.eq(contactId));
    }

    /** Activated leases of the units that run on the day or start later. */
    List<LeaseInfo> leases(Collection<Long> unitIds, LocalDate day) {
        if (unitIds.isEmpty()) {
            return List.of();
        }
        var leases = dsl.selectDistinct(LEASE.ID, LEASE.REFERENCE, DEPOSIT.TYPE, DEPOSIT.AMOUNT,
                        DEPOSIT.RECEIVED_DATE)
                .from(LEASE).join(LEASE_UNIT).on(LEASE_UNIT.LEASE_ID.eq(LEASE.ID))
                .leftJoin(DEPOSIT).on(DEPOSIT.LEASE_ID.eq(LEASE.ID))
                .where(LEASE_UNIT.UNIT_ID.in(unitIds), LEASE.ACTIVATED_AT.isNotNull(),
                        DSL.coalesce(LEASE.MOVE_OUT_DATE, LEASE.END_DATE).isNull()
                                .or(DSL.coalesce(LEASE.MOVE_OUT_DATE, LEASE.END_DATE).ge(day)))
                .orderBy(LEASE.REFERENCE).fetch();
        List<LeaseInfo> result = new ArrayList<>();
        for (var l : leases) {
            List<String> tenants = dsl.select(CONTACT.DISPLAY_NAME).from(LEASE_PARTY)
                    .join(CONTACT).on(CONTACT.ID.eq(LEASE_PARTY.CONTACT_ID))
                    .where(LEASE_PARTY.LEASE_ID.eq(l.value1()), LEASE_PARTY.ROLE.eq("TENANT"))
                    .orderBy(LEASE_PARTY.ID).fetch(CONTACT.DISPLAY_NAME);
            List<String> units = dsl.select(UNIT.NAME).from(LEASE_UNIT).join(UNIT).on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID))
                    .where(LEASE_UNIT.LEASE_ID.eq(l.value1())).orderBy(DSL.lower(UNIT.NAME)).fetch(UNIT.NAME);
            result.add(new LeaseInfo(l.value1(), l.value2(), tenants, units, l.value3(), l.value4(), l.value5()));
        }
        return result;
    }

    /** Owner statements of the property whose period covers the day. */
    List<OwnerStatementInfo> ownerStatements(long propertyId, LocalDate day) {
        return dsl.select(OWNER_STATEMENT.ID, OWNER_STATEMENT.PERIOD_FROM, OWNER_STATEMENT.PERIOD_TO,
                        OWNER_STATEMENT.STATUS)
                .from(OWNER_STATEMENT)
                .where(OWNER_STATEMENT.PROPERTY_ID.eq(propertyId), OWNER_STATEMENT.PERIOD_FROM.le(day),
                        OWNER_STATEMENT.PERIOD_TO.ge(day))
                .orderBy(OWNER_STATEMENT.PERIOD_FROM)
                .fetch(r -> new OwnerStatementInfo(r.value1(), r.value2(), r.value3(), r.value4()));
    }

    /** Running processes on the units or their leases (other than changes of owner). */
    int runningProcesses(Collection<Long> unitIds) {
        if (unitIds.isEmpty()) {
            return 0;
        }
        return dsl.fetchCount(PROCESS, PROCESS.STATUS.eq("RUNNING"), PROCESS.UNIT_ID.in(unitIds)
                .or(PROCESS.LEASE_ID.in(DSL.select(LEASE_UNIT.LEASE_ID).from(LEASE_UNIT)
                        .where(LEASE_UNIT.UNIT_ID.in(unitIds)))));
    }

    private List<SaleView> sales(Condition condition) {
        var rows = dsl.select(SALE.fields()).select(PROPERTY.NAME, PROPERTY.STREET, PROPERTY.HOUSE_NUMBER,
                        PROPERTY.ZIP_CODE, PROPERTY.CITY)
                .from(SALE).join(PROPERTY).on(PROPERTY.ID.eq(SALE.PROPERTY_ID))
                .where(condition).orderBy(SALE.TRANSFER_DATE.desc(), SALE.ID.desc()).fetch();
        List<Long> ids = rows.stream().map(r -> r.get(SALE.ID)).toList();
        Map<Long, List<ItemView>> items = items(ids);
        return rows.stream().map(r -> new SaleView(r.get(SALE.ID), r.get(SALE.PROPERTY_ID), r.get(PROPERTY.NAME),
                r.get(PROPERTY.STREET) + " " + r.get(PROPERTY.HOUSE_NUMBER) + ", " + r.get(PROPERTY.ZIP_CODE) + " "
                        + r.get(PROPERTY.CITY),
                r.get(SALE.CONTRACT_DATE), r.get(SALE.TRANSFER_DATE), r.get(SALE.LAND_REGISTER_DATE),
                r.get(SALE.FIRST_SALE_AFTER_DIVISION), r.get(SALE.STATUS), r.get(SALE.DESCRIPTION),
                items.getOrDefault(r.get(SALE.ID), List.of()), r.get(SALE.VERSION))).toList();
    }

    private Map<Long, List<ItemView>> items(List<Long> saleIds) {
        Map<Long, List<ItemView>> items = new HashMap<>();
        if (saleIds.isEmpty()) {
            return items;
        }
        var rows = dsl.select(SALE_ITEM.fields()).select(UNIT.NAME, OWNERSHIP.OWNER_CONTACT_ID, SELLER.DISPLAY_NAME)
                .from(SALE_ITEM)
                .leftJoin(UNIT).on(UNIT.ID.eq(SALE_ITEM.UNIT_ID))
                .join(OWNERSHIP).on(OWNERSHIP.ID.eq(SALE_ITEM.SELLER_OWNERSHIP_ID))
                .join(SELLER).on(SELLER.ID.eq(OWNERSHIP.OWNER_CONTACT_ID))
                .where(SALE_ITEM.SALE_ID.in(saleIds)).orderBy(DSL.lower(UNIT.NAME).nullsFirst(), SALE_ITEM.ID)
                .fetch();
        List<Long> itemIds = rows.stream().map(r -> r.get(SALE_ITEM.ID)).toList();
        Map<Long, List<BuyerView>> buyers = new HashMap<>();
        dsl.select(SALE_BUYER.fields()).select(CONTACT.DISPLAY_NAME).from(SALE_BUYER)
                .join(CONTACT).on(CONTACT.ID.eq(SALE_BUYER.BUYER_CONTACT_ID))
                .where(SALE_BUYER.SALE_ITEM_ID.in(itemIds)).orderBy(SALE_BUYER.ID)
                .forEach(r -> buyers.computeIfAbsent(r.get(SALE_BUYER.SALE_ITEM_ID), k -> new ArrayList<>())
                        .add(new BuyerView(r.get(SALE_BUYER.BUYER_CONTACT_ID), r.get(CONTACT.DISPLAY_NAME),
                                r.get(SALE_BUYER.SHARE_NUMERATOR), r.get(SALE_BUYER.SHARE_DENOMINATOR),
                                r.get(SALE_BUYER.BUYER_OWNERSHIP_ID))));
        for (var r : rows) {
            items.computeIfAbsent(r.get(SALE_ITEM.SALE_ID), k -> new ArrayList<>()).add(new ItemView(
                    r.get(SALE_ITEM.ID), r.get(SALE_ITEM.UNIT_ID), r.get(UNIT.NAME),
                    r.get(SALE_ITEM.SELLER_OWNERSHIP_ID), r.get(OWNERSHIP.OWNER_CONTACT_ID), r.get(SELLER.DISPLAY_NAME),
                    r.get(SALE_ITEM.SELLER_PREVIOUS_VALID_TO), r.get(SALE_ITEM.SOLD_SHARE_NUMERATOR),
                    r.get(SALE_ITEM.SOLD_SHARE_DENOMINATOR), r.get(SALE_ITEM.REMAINING_OWNERSHIP_ID),
                    r.get(SALE_ITEM.UNIT_ACCOUNT_SPLIT), buyers.getOrDefault(r.get(SALE_ITEM.ID), List.of())));
        }
        return items;
    }
}
