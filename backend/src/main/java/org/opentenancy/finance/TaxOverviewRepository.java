package org.opentenancy.finance;

import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.BUILDING;
import static org.opentenancy.jooq.Tables.BUILDING_DEPRECIATION;
import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.opentenancy.jooq.Tables.PAYMENT;
import static org.opentenancy.jooq.Tables.PAYMENT_ALLOCATION;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.SALE;
import static org.opentenancy.jooq.Tables.SALE_BUYER;
import static org.opentenancy.jooq.Tables.SALE_ITEM;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.jooq.DSLContext;
import org.jooq.Record1;
import org.springframework.stereotype.Repository;

/** Reads what the tax overview needs (requirement 071). Requires the tenant to be bound. */
@Repository
class TaxOverviewRepository {

    private final DSLContext dsl;

    TaxOverviewRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    record PropertyInfo(long id, String name, String countryCode) {
    }

    Optional<PropertyInfo> property(long id) {
        return dsl.select(PROPERTY.ID, PROPERTY.NAME, PROPERTY.COUNTRY_CODE).from(PROPERTY).where(PROPERTY.ID.eq(id))
                .fetchOptional(r -> new PropertyInfo(r.value1(), r.value2(), r.value3()));
    }

    Optional<String> contactName(long id) {
        return dsl.select(CONTACT.DISPLAY_NAME).from(CONTACT).where(CONTACT.ID.eq(id)).fetchOptional(Record1::value1);
    }

    /** An ownership of the whole property with its share and period. */
    record Share(long ownerContactId, int numerator, int denominator, LocalDate validFrom, LocalDate validTo) {
    }

    List<Share> propertyShares(long propertyId) {
        return dsl.select(OWNERSHIP.OWNER_CONTACT_ID, OWNERSHIP.SHARE_NUMERATOR, OWNERSHIP.SHARE_DENOMINATOR,
                        OWNERSHIP.VALID_FROM, OWNERSHIP.VALID_TO)
                .from(OWNERSHIP).where(OWNERSHIP.PROPERTY_ID.eq(propertyId), OWNERSHIP.UNIT_ID.isNull())
                .fetch(r -> new Share(r.value1(), r.value2(), r.value3(), r.value4(), r.value5()));
    }

    /** Money received on a charge of a lease of the property. */
    record Received(LocalDate bookingDate, LocalDate dueDate, String chargeType, String component, BigDecimal amount,
            String reference) {
    }

    List<Received> received(long propertyId, LocalDate from, LocalDate to) {
        return dsl.select(PAYMENT.BOOKING_DATE, CHARGE.DUE_DATE, CHARGE.TYPE, CHARGE.RENT_COMPONENT_TYPE,
                        PAYMENT_ALLOCATION.AMOUNT, LEASE.REFERENCE)
                .from(PAYMENT_ALLOCATION).join(PAYMENT).on(PAYMENT.ID.eq(PAYMENT_ALLOCATION.PAYMENT_ID))
                .join(CHARGE).on(CHARGE.ID.eq(PAYMENT_ALLOCATION.CHARGE_ID))
                .join(LEASE).on(LEASE.ID.eq(CHARGE.LEASE_ID))
                .where(LEASE.PROPERTY_ID.eq(propertyId), PAYMENT.BOOKING_DATE.between(from, to))
                .orderBy(PAYMENT.BOOKING_DATE)
                .fetch(r -> new Received(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6()));
    }

    /** A recorded bill of the property with its tax category. */
    record PaidBill(long id, LocalDate paidDate, LocalDate invoiceDate, String costTypeName, String taxCategory,
            BigDecimal amount, Integer spreadYears, String vendorName) {

        @Override
        public String toString() {
            return "PaidBill[id=" + id + ", redacted]";
        }
    }

    /** Recorded bills paid up to the day (spread maintenance looks back); unpaid ones have no paid date. */
    List<PaidBill> bills(long propertyId, LocalDate until) {
        var vendor = CONTACT.as("vendor");
        return dsl.select(BILL.ID, BILL.PAID_DATE, BILL.INVOICE_DATE, COST_TYPE.NAME, COST_TYPE.TAX_CATEGORY,
                        BILL.GROSS_AMOUNT, BILL.SPREAD_YEARS, vendor.DISPLAY_NAME)
                .from(BILL).join(COST_TYPE).on(COST_TYPE.ID.eq(BILL.COST_TYPE_ID))
                .leftJoin(vendor).on(vendor.ID.eq(BILL.VENDOR_CONTACT_ID))
                .where(BILL.PROPERTY_ID.eq(propertyId), BILL.STATUS.eq("RECORDED"),
                        BILL.PAID_DATE.isNull().or(BILL.PAID_DATE.le(until)))
                .orderBy(BILL.PAID_DATE, BILL.ID)
                .fetch(r -> new PaidBill(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(),
                        r.value6(), r.value7() == null ? null : r.value7().intValue(), r.value8()));
    }

    /** A buyer of a share of the whole property from a recorded sale, with the transfer of benefits and burdens. */
    record Transfer(long buyerContactId, LocalDate transferDate) {
    }

    /** The buyers of shares of the whole property from the property's recorded (not undone) sales (requirement 213). */
    List<Transfer> saleTransfers(long propertyId) {
        return dsl.select(SALE_BUYER.BUYER_CONTACT_ID, SALE.TRANSFER_DATE).from(SALE_BUYER)
                .join(SALE_ITEM).on(SALE_ITEM.ID.eq(SALE_BUYER.SALE_ITEM_ID))
                .join(SALE).on(SALE.ID.eq(SALE_ITEM.SALE_ID))
                .where(SALE.PROPERTY_ID.eq(propertyId), SALE.STATUS.eq("RECORDED"), SALE_ITEM.UNIT_ID.isNull())
                .orderBy(SALE.TRANSFER_DATE)
                .fetch(r -> new Transfer(r.value1(), r.value2()));
    }

    /** A building of the property with its depreciation data, if entered. */
    record BuildingData(long buildingId, String name, Integer yearOfConstruction, Depreciation.Data data,
            Integer version) {
    }

    List<BuildingData> buildings(long propertyId) {
        return dsl.select(BUILDING.ID, BUILDING.NAME, BUILDING.YEAR_OF_CONSTRUCTION, BUILDING_DEPRECIATION.ACQUISITION_DATE,
                        BUILDING_DEPRECIATION.ACQUISITION_COST, BUILDING_DEPRECIATION.LAND_SHARE_AMOUNT,
                        BUILDING_DEPRECIATION.COMPLETION_YEAR, BUILDING_DEPRECIATION.RATE_PERCENT,
                        BUILDING_DEPRECIATION.BASIS_OVERRIDE, BUILDING_DEPRECIATION.VERSION)
                .from(BUILDING).leftJoin(BUILDING_DEPRECIATION).on(BUILDING_DEPRECIATION.BUILDING_ID.eq(BUILDING.ID))
                .where(BUILDING.PROPERTY_ID.eq(propertyId)).orderBy(BUILDING.NAME, BUILDING.ID)
                .fetch(r -> new BuildingData(r.value1(), r.value2(),
                        r.value3() == null ? null : r.value3().intValue(), r.value4() == null ? null
                        : new Depreciation.Data(r.value4(), r.value5(), r.value6(), r.value7(), r.value8(),
                                r.value9()), r.value10()));
    }

    Optional<Long> propertyOfBuilding(long buildingId) {
        return dsl.select(BUILDING.PROPERTY_ID).from(BUILDING).where(BUILDING.ID.eq(buildingId))
                .fetchOptional(Record1::value1);
    }

    /** Inserts or updates; false on a concurrent change. */
    boolean saveDepreciation(long buildingId, Integer version, Depreciation.Data d) {
        if (version == null) {
            return dsl.insertInto(BUILDING_DEPRECIATION).set(BUILDING_DEPRECIATION.BUILDING_ID, buildingId)
                    .set(BUILDING_DEPRECIATION.ACQUISITION_DATE, d.acquisitionDate())
                    .set(BUILDING_DEPRECIATION.ACQUISITION_COST, d.acquisitionCost())
                    .set(BUILDING_DEPRECIATION.LAND_SHARE_AMOUNT, d.landShare())
                    .set(BUILDING_DEPRECIATION.COMPLETION_YEAR, d.completionYear())
                    .set(BUILDING_DEPRECIATION.RATE_PERCENT, d.rate())
                    .set(BUILDING_DEPRECIATION.BASIS_OVERRIDE, d.basisOverride())
                    .onConflictDoNothing().execute() == 1;
        }
        return dsl.update(BUILDING_DEPRECIATION)
                .set(BUILDING_DEPRECIATION.ACQUISITION_DATE, d.acquisitionDate())
                .set(BUILDING_DEPRECIATION.ACQUISITION_COST, d.acquisitionCost())
                .set(BUILDING_DEPRECIATION.LAND_SHARE_AMOUNT, d.landShare())
                .set(BUILDING_DEPRECIATION.COMPLETION_YEAR, d.completionYear())
                .set(BUILDING_DEPRECIATION.RATE_PERCENT, d.rate())
                .set(BUILDING_DEPRECIATION.BASIS_OVERRIDE, d.basisOverride())
                .where(BUILDING_DEPRECIATION.BUILDING_ID.eq(buildingId), BUILDING_DEPRECIATION.VERSION.eq(version))
                .execute() == 1;
    }
}
