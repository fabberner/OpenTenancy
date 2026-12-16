package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.BILL;
import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.CONTACT_ADDRESS;
import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.jooq.Tables.DATEV_ACCOUNT_MAPPING;
import static org.opentenancy.jooq.Tables.DATEV_CLIENT;
import static org.opentenancy.jooq.Tables.DATEV_CLIENT_PROPERTY;
import static org.opentenancy.jooq.Tables.DATEV_EXPORT;
import static org.opentenancy.jooq.Tables.DATEV_PERSONAL_ACCOUNT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.MANAGED_BANK_ACCOUNT;
import static org.opentenancy.jooq.Tables.OWNER_PAYOUT;
import static org.opentenancy.jooq.Tables.PAYMENT;
import static org.opentenancy.jooq.Tables.PROPERTY;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.opentenancy.accounting.DatevPostings.BillFact;
import org.opentenancy.accounting.DatevPostings.BillPaymentFact;
import org.opentenancy.accounting.DatevPostings.ChargeFact;
import org.opentenancy.accounting.DatevPostings.Mapped;
import org.opentenancy.accounting.DatevPostings.MappingKind;
import org.opentenancy.accounting.DatevPostings.PaymentFact;
import org.opentenancy.accounting.DatevWriter.Contact;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Record2;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** DATEV clients, account mapping, personal accounts, exports and the facts to post (requirement 024). */
@Repository
class DatevRepository {

    private final DSLContext dsl;

    DatevRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    record DatevClient(long id, String name, int consultantNumber, int clientNumber, String chartOfAccounts,
            int accountLength, int fiscalYearStartMonth, int debtorRangeStart, int creditorRangeStart,
            List<Long> propertyIds, int version) {
    }

    record ClientData(String name, int consultantNumber, int clientNumber, String chartOfAccounts, int accountLength,
            int fiscalYearStartMonth, int debtorRangeStart, int creditorRangeStart) {
    }

    // Clients

    List<DatevClient> clients() {
        Map<Long, List<Long>> properties = dsl.selectFrom(DATEV_CLIENT_PROPERTY)
                .orderBy(DATEV_CLIENT_PROPERTY.PROPERTY_ID)
                .fetchGroups(DATEV_CLIENT_PROPERTY.CLIENT_ID, DATEV_CLIENT_PROPERTY.PROPERTY_ID);
        return dsl.selectFrom(DATEV_CLIENT).orderBy(DATEV_CLIENT.NAME, DATEV_CLIENT.ID)
                .fetch(r -> new DatevClient(r.getId(), r.getName(), r.getConsultantNumber(), r.getClientNumber(),
                        r.getChartOfAccounts(), r.getAccountLength(), r.getFiscalYearStartMonth(),
                        r.getDebtorRangeStart(), r.getCreditorRangeStart(),
                        properties.getOrDefault(r.getId(), List.of()), r.getVersion()));
    }

    Optional<DatevClient> client(long id) {
        return clients().stream().filter(c -> c.id() == id).findFirst();
    }

    long insert(ClientData d) {
        return dsl.insertInto(DATEV_CLIENT).set(values(d)).returning(DATEV_CLIENT.ID).fetchSingle(DATEV_CLIENT.ID);
    }

    boolean update(long id, int version, ClientData d) {
        return dsl.update(DATEV_CLIENT).set(values(d))
                .where(DATEV_CLIENT.ID.eq(id), DATEV_CLIENT.VERSION.eq(version)).execute() == 1;
    }

    boolean delete(long id, int version) {
        return dsl.deleteFrom(DATEV_CLIENT).where(DATEV_CLIENT.ID.eq(id), DATEV_CLIENT.VERSION.eq(version))
                .execute() == 1;
    }

    private static Map<org.jooq.Field<?>, Object> values(ClientData d) {
        Map<org.jooq.Field<?>, Object> values = new HashMap<>();
        values.put(DATEV_CLIENT.NAME, d.name());
        values.put(DATEV_CLIENT.CONSULTANT_NUMBER, d.consultantNumber());
        values.put(DATEV_CLIENT.CLIENT_NUMBER, d.clientNumber());
        values.put(DATEV_CLIENT.CHART_OF_ACCOUNTS, d.chartOfAccounts());
        values.put(DATEV_CLIENT.ACCOUNT_LENGTH, d.accountLength());
        values.put(DATEV_CLIENT.FISCAL_YEAR_START_MONTH, d.fiscalYearStartMonth());
        values.put(DATEV_CLIENT.DEBTOR_RANGE_START, d.debtorRangeStart());
        values.put(DATEV_CLIENT.CREDITOR_RANGE_START, d.creditorRangeStart());
        return values;
    }

    /** Properties assigned to another client than {@code clientId}. */
    Set<Long> propertiesOfOtherClients(long clientId) {
        return Set.copyOf(dsl.select(DATEV_CLIENT_PROPERTY.PROPERTY_ID).from(DATEV_CLIENT_PROPERTY)
                .where(DATEV_CLIENT_PROPERTY.CLIENT_ID.ne(clientId)).fetch(DATEV_CLIENT_PROPERTY.PROPERTY_ID));
    }

    void replaceProperties(long clientId, Collection<Long> propertyIds) {
        dsl.deleteFrom(DATEV_CLIENT_PROPERTY).where(DATEV_CLIENT_PROPERTY.CLIENT_ID.eq(clientId)).execute();
        for (long propertyId : propertyIds) {
            dsl.insertInto(DATEV_CLIENT_PROPERTY).set(DATEV_CLIENT_PROPERTY.CLIENT_ID, clientId)
                    .set(DATEV_CLIENT_PROPERTY.PROPERTY_ID, propertyId).execute();
        }
    }

    boolean propertiesExist(Collection<Long> propertyIds) {
        return dsl.fetchCount(PROPERTY, PROPERTY.ID.in(propertyIds)) == propertyIds.size();
    }

    /** The client's properties; a client without own properties covers all properties of no other client. */
    List<Long> scope(DatevClient client) {
        if (!client.propertyIds().isEmpty()) {
            return client.propertyIds();
        }
        Set<Long> taken = propertiesOfOtherClients(client.id());
        return dsl.select(PROPERTY.ID).from(PROPERTY).fetch(PROPERTY.ID).stream()
                .filter(id -> !taken.contains(id)).toList();
    }

    // Account mapping

    Map<Mapped, Long> mappings(long clientId) {
        Map<Mapped, Long> mappings = new LinkedHashMap<>();
        dsl.selectFrom(DATEV_ACCOUNT_MAPPING).where(DATEV_ACCOUNT_MAPPING.CLIENT_ID.eq(clientId))
                .forEach(r -> mappings.put(new Mapped(MappingKind.valueOf(r.getKind()), r.getMappingKey()),
                        r.getAccountNumber().longValue()));
        return mappings;
    }

    void replaceMappings(long clientId, Map<Mapped, Long> mappings) {
        dsl.deleteFrom(DATEV_ACCOUNT_MAPPING).where(DATEV_ACCOUNT_MAPPING.CLIENT_ID.eq(clientId)).execute();
        mappings.forEach((key, account) -> dsl.insertInto(DATEV_ACCOUNT_MAPPING)
                .set(DATEV_ACCOUNT_MAPPING.CLIENT_ID, clientId)
                .set(DATEV_ACCOUNT_MAPPING.KIND, key.kind().name())
                .set(DATEV_ACCOUNT_MAPPING.MAPPING_KEY, key.key())
                .set(DATEV_ACCOUNT_MAPPING.ACCOUNT_NUMBER, account.intValue())
                .execute());
    }

    /** Cost types (ID → name) and bank accounts (ID → name) for the mapping slots. */
    Map<Long, String> costTypes() {
        return dsl.select(COST_TYPE.ID, COST_TYPE.NAME).from(COST_TYPE).orderBy(COST_TYPE.NAME)
                .fetchMap(COST_TYPE.ID, COST_TYPE.NAME);
    }

    Map<Long, String> bankAccounts() {
        return dsl.select(MANAGED_BANK_ACCOUNT.ID, MANAGED_BANK_ACCOUNT.NAME).from(MANAGED_BANK_ACCOUNT)
                .orderBy(MANAGED_BANK_ACCOUNT.NAME).fetchMap(MANAGED_BANK_ACCOUNT.ID, MANAGED_BANK_ACCOUNT.NAME);
    }

    // Facts of a period

    List<ChargeFact> charges(List<Long> properties, LocalDate from, LocalDate to) {
        return dsl.select(CHARGE.ID, CHARGE.LEASE_ID, LEASE.REFERENCE, CHARGE.TYPE, CHARGE.RENT_COMPONENT_TYPE,
                        CHARGE.AMOUNT, CHARGE.DUE_DATE, CHARGE.PERIOD_FROM)
                .from(CHARGE).join(LEASE).on(LEASE.ID.eq(CHARGE.LEASE_ID))
                .where(LEASE.PROPERTY_ID.in(properties), CHARGE.DUE_DATE.between(from, to),
                        CHARGE.AMOUNT.ne(BigDecimal.ZERO))
                .orderBy(CHARGE.DUE_DATE, CHARGE.ID)
                .fetch(r -> new ChargeFact(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6(),
                        r.value7(), r.value8()));
    }

    /** Leases of the period's charges that are commercial: VAT cannot be represented yet (decision 81). */
    int commercialLeases(List<Long> properties, LocalDate from, LocalDate to) {
        return dsl.fetchCount(DSL.selectDistinct(LEASE.ID).from(CHARGE).join(LEASE).on(LEASE.ID.eq(CHARGE.LEASE_ID))
                .where(LEASE.PROPERTY_ID.in(properties), CHARGE.DUE_DATE.between(from, to),
                        LEASE.USAGE.eq("COMMERCIAL")));
    }

    /** Incoming payments assigned to leases of the properties. */
    List<PaymentFact> leasePayments(List<Long> properties, LocalDate from, LocalDate to) {
        return dsl.select(PAYMENT.ID, PAYMENT.BANK_ACCOUNT_ID, PAYMENT.AMOUNT, PAYMENT.BOOKING_DATE,
                        PAYMENT.BANK_REFERENCE, PAYMENT.LEASE_ID, LEASE.REFERENCE)
                .from(PAYMENT).join(LEASE).on(LEASE.ID.eq(PAYMENT.LEASE_ID))
                .where(PAYMENT.DIRECTION.eq(PaymentDirection.IN.name()), LEASE.PROPERTY_ID.in(properties),
                        PAYMENT.BOOKING_DATE.between(from, to))
                .orderBy(PAYMENT.BOOKING_DATE, PAYMENT.ID)
                .fetch(r -> new PaymentFact(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6(),
                        r.value7()));
    }

    /** Incoming payments without lease, booked on one of the bank accounts. */
    List<PaymentFact> unassignedPayments(Collection<Long> bankAccounts, boolean cash, LocalDate from,
            LocalDate to) {
        // A split payment is booked by its parts on their leases (requirement 214), not as unassigned.
        return payments(PAYMENT.DIRECTION.eq(PaymentDirection.IN.name()).and(PAYMENT.LEASE_ID.isNull())
                        .and(PAYMENT.UNIT_ACCOUNT_ID.isNull()).and(PAYMENT.STATUS.ne(PaymentStatus.SPLIT.name())),
                bankAccounts, cash, from, to);
    }

    /** Outgoing payments neither linked to a bill nor paid out to an owner, booked on one of the bank accounts. */
    List<PaymentFact> otherOutgoingPayments(Collection<Long> bankAccounts, boolean cash, LocalDate from,
            LocalDate to) {
        return payments(PAYMENT.DIRECTION.eq(PaymentDirection.OUT.name())
                        .andNotExists(DSL.selectOne().from(BILL).where(BILL.PAYMENT_ID.eq(PAYMENT.ID)))
                        .andNotExists(DSL.selectOne().from(OWNER_PAYOUT).where(OWNER_PAYOUT.PAYMENT_ID.eq(PAYMENT.ID))),
                bankAccounts, cash, from, to);
    }

    private List<PaymentFact> payments(Condition condition, Collection<Long> bankAccounts, boolean cash,
            LocalDate from, LocalDate to) {
        Condition account = PAYMENT.BANK_ACCOUNT_ID.in(bankAccounts);
        if (cash) {
            account = account.or(PAYMENT.BANK_ACCOUNT_ID.isNull());
        }
        return dsl.select(PAYMENT.ID, PAYMENT.BANK_ACCOUNT_ID, PAYMENT.AMOUNT, PAYMENT.BOOKING_DATE,
                        PAYMENT.BANK_REFERENCE)
                .from(PAYMENT)
                .where(condition, account, PAYMENT.BOOKING_DATE.between(from, to))
                .orderBy(PAYMENT.BOOKING_DATE, PAYMENT.ID)
                .fetch(r -> new PaymentFact(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), null, null));
    }

    List<BillFact> bills(List<Long> properties, LocalDate from, LocalDate to) {
        return dsl.select(BILL.ID, BILL.VENDOR_CONTACT_ID, BILL.COST_TYPE_ID, COST_TYPE.NAME, BILL.GROSS_AMOUNT,
                        BILL.INVOICE_DATE, BILL.INVOICE_NUMBER)
                .from(BILL).join(COST_TYPE).on(COST_TYPE.ID.eq(BILL.COST_TYPE_ID))
                .where(BILL.PROPERTY_ID.in(properties), BILL.STATUS.eq(BillStatus.RECORDED.name()),
                        BILL.INVOICE_DATE.between(from, to))
                .orderBy(BILL.INVOICE_DATE, BILL.ID)
                .fetch(r -> new BillFact(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6(),
                        r.value7()));
    }

    /** Outgoing payments linked to bills of the properties (the first bill's vendor if several). */
    List<BillPaymentFact> billPayments(List<Long> properties, LocalDate from, LocalDate to) {
        Map<Long, BillPaymentFact> payments = new LinkedHashMap<>();
        dsl.select(PAYMENT.ID, PAYMENT.BANK_ACCOUNT_ID, PAYMENT.AMOUNT, PAYMENT.BOOKING_DATE, BILL.VENDOR_CONTACT_ID,
                        BILL.INVOICE_NUMBER)
                .from(PAYMENT).join(BILL).on(BILL.PAYMENT_ID.eq(PAYMENT.ID))
                .where(PAYMENT.DIRECTION.eq(PaymentDirection.OUT.name()), BILL.PROPERTY_ID.in(properties),
                        PAYMENT.BOOKING_DATE.between(from, to))
                .orderBy(PAYMENT.BOOKING_DATE, PAYMENT.ID, BILL.ID)
                .forEach(r -> payments.putIfAbsent(r.value1(), new BillPaymentFact(r.value1(), r.value2(),
                        r.value3(), r.value4(), r.value5(), r.value6())));
        return List.copyOf(payments.values());
    }

    List<PaymentFact> ownerPayouts(List<Long> properties, LocalDate from, LocalDate to) {
        return dsl.select(PAYMENT.ID, PAYMENT.BANK_ACCOUNT_ID, PAYMENT.AMOUNT, PAYMENT.BOOKING_DATE,
                        PAYMENT.BANK_REFERENCE)
                .from(PAYMENT).join(OWNER_PAYOUT).on(OWNER_PAYOUT.PAYMENT_ID.eq(PAYMENT.ID))
                .where(OWNER_PAYOUT.PROPERTY_ID.in(properties), PAYMENT.BOOKING_DATE.between(from, to))
                .orderBy(PAYMENT.BOOKING_DATE, PAYMENT.ID)
                .fetch(r -> new PaymentFact(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), null, null));
    }

    /** Charges, payments and bills of the properties in the period created after {@code since} (late postings). */
    int createdAfter(List<Long> properties, LocalDate from, LocalDate to, Instant since) {
        OffsetDateTime after = since.atOffset(ZoneOffset.UTC);
        return dsl.fetchCount(DSL.selectOne().from(CHARGE).join(LEASE).on(LEASE.ID.eq(CHARGE.LEASE_ID))
                        .where(LEASE.PROPERTY_ID.in(properties), CHARGE.DUE_DATE.between(from, to),
                                CHARGE.CREATED_AT.gt(after)))
                + dsl.fetchCount(DSL.selectOne().from(PAYMENT).leftJoin(LEASE).on(LEASE.ID.eq(PAYMENT.LEASE_ID))
                        .where(LEASE.PROPERTY_ID.in(properties).or(PAYMENT.LEASE_ID.isNull()),
                                PAYMENT.BOOKING_DATE.between(from, to), PAYMENT.CREATED_AT.gt(after)))
                + dsl.fetchCount(DSL.selectOne().from(BILL)
                        .where(BILL.PROPERTY_ID.in(properties), BILL.INVOICE_DATE.between(from, to),
                                BILL.CREATED_AT.gt(after)));
    }

    // Personal accounts

    Map<Long, Long> debtors(long clientId) {
        return dsl.select(DATEV_PERSONAL_ACCOUNT.LEASE_ID, DATEV_PERSONAL_ACCOUNT.ACCOUNT_NUMBER)
                .from(DATEV_PERSONAL_ACCOUNT)
                .where(DATEV_PERSONAL_ACCOUNT.CLIENT_ID.eq(clientId), DATEV_PERSONAL_ACCOUNT.LEASE_ID.isNotNull())
                .fetchMap(Record2::value1, r -> r.value2().longValue());
    }

    Map<Long, Long> creditors(long clientId) {
        return dsl.select(DATEV_PERSONAL_ACCOUNT.VENDOR_CONTACT_ID, DATEV_PERSONAL_ACCOUNT.ACCOUNT_NUMBER)
                .from(DATEV_PERSONAL_ACCOUNT)
                .where(DATEV_PERSONAL_ACCOUNT.CLIENT_ID.eq(clientId),
                        DATEV_PERSONAL_ACCOUNT.VENDOR_CONTACT_ID.isNotNull())
                .fetchMap(Record2::value1, r -> r.value2().longValue());
    }

    void insertPersonalAccount(long clientId, Long leaseId, Long vendorContactId, long accountNumber) {
        dsl.insertInto(DATEV_PERSONAL_ACCOUNT)
                .set(DATEV_PERSONAL_ACCOUNT.CLIENT_ID, clientId)
                .set(DATEV_PERSONAL_ACCOUNT.LEASE_ID, leaseId)
                .set(DATEV_PERSONAL_ACCOUNT.VENDOR_CONTACT_ID, vendorContactId)
                .set(DATEV_PERSONAL_ACCOUNT.ACCOUNT_NUMBER, Math.toIntExact(accountNumber))
                .execute();
    }

    /** Master data of debtors: the lease's tenants and the property address (personal data). */
    List<Contact> debtorContacts(Map<Long, Long> accounts) {
        if (accounts.isEmpty()) {
            return List.of();
        }
        Map<Long, String> tenants = dsl.select(LEASE_PARTY.LEASE_ID, CONTACT.DISPLAY_NAME).from(LEASE_PARTY)
                .join(CONTACT).on(CONTACT.ID.eq(LEASE_PARTY.CONTACT_ID))
                .where(LEASE_PARTY.LEASE_ID.in(accounts.keySet()), LEASE_PARTY.ROLE.eq("TENANT"))
                .orderBy(CONTACT.DISPLAY_NAME)
                .fetchGroups(LEASE_PARTY.LEASE_ID, CONTACT.DISPLAY_NAME).entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> String.join(" / ", e.getValue())));
        List<Contact> contacts = new ArrayList<>();
        dsl.select(LEASE.ID, LEASE.REFERENCE, PROPERTY.STREET, PROPERTY.HOUSE_NUMBER, PROPERTY.ZIP_CODE,
                        PROPERTY.CITY, PROPERTY.COUNTRY_CODE)
                .from(LEASE).join(PROPERTY).on(PROPERTY.ID.eq(LEASE.PROPERTY_ID))
                .where(LEASE.ID.in(accounts.keySet()))
                .forEach(r -> contacts.add(new Contact(accounts.get(r.value1()), Contact.Kind.UNSPECIFIED, null,
                        null, null, tenants.getOrDefault(r.value1(), r.value2()), r.value2(),
                        r.value3() + " " + r.value4(), r.value5(), r.value6(), r.value7())));
        contacts.sort(java.util.Comparator.comparingLong(Contact::account));
        return contacts;
    }

    /** Master data of creditors: company or person with the current address (personal data). */
    List<Contact> creditorContacts(Map<Long, Long> accounts) {
        if (accounts.isEmpty()) {
            return List.of();
        }
        Map<Long, org.jooq.Record> addresses = new HashMap<>();
        dsl.selectFrom(CONTACT_ADDRESS)
                .where(CONTACT_ADDRESS.CONTACT_ID.in(accounts.keySet()), CONTACT_ADDRESS.TYPE.eq("CURRENT"))
                .orderBy(CONTACT_ADDRESS.VALID_FROM.desc().nullsLast(), CONTACT_ADDRESS.ID.desc())
                .forEach(a -> addresses.putIfAbsent(a.getContactId(), a));
        List<Contact> contacts = new ArrayList<>();
        dsl.selectFrom(CONTACT).where(CONTACT.ID.in(accounts.keySet())).forEach(c -> {
            org.jooq.Record a = addresses.get(c.getId());
            boolean company = "COMPANY".equals(c.getKind());
            contacts.add(new Contact(accounts.get(c.getId()), company ? Contact.Kind.COMPANY : Contact.Kind.PERSON,
                    c.getCompanyName(), c.getLastName(), c.getFirstName(), null, null,
                    a == null ? null : a.get(CONTACT_ADDRESS.STREET) + " " + a.get(CONTACT_ADDRESS.HOUSE_NUMBER),
                    a == null ? null : a.get(CONTACT_ADDRESS.ZIP_CODE), a == null ? null : a.get(CONTACT_ADDRESS.CITY),
                    a == null ? null : a.get(CONTACT_ADDRESS.COUNTRY_CODE)));
        });
        contacts.sort(java.util.Comparator.comparingLong(Contact::account));
        return contacts;
    }

    // Exports

    record Export(long id, LocalDate periodFrom, LocalDate periodTo, int postingCount, BigDecimal totalAmount,
            Instant exportedAt, String exportedBy) {
    }

    void insertExport(long clientId, LocalDate from, LocalDate to, int count, BigDecimal total, String hash) {
        dsl.insertInto(DATEV_EXPORT).set(DATEV_EXPORT.CLIENT_ID, clientId).set(DATEV_EXPORT.PERIOD_FROM, from)
                .set(DATEV_EXPORT.PERIOD_TO, to).set(DATEV_EXPORT.POSTING_COUNT, count)
                .set(DATEV_EXPORT.TOTAL_AMOUNT, total).set(DATEV_EXPORT.FILE_HASH, hash).execute();
    }

    List<Export> exports(long clientId) {
        var user = org.opentenancy.jooq.Tables.APP_USER;
        return dsl.select(DATEV_EXPORT.ID, DATEV_EXPORT.PERIOD_FROM, DATEV_EXPORT.PERIOD_TO,
                        DATEV_EXPORT.POSTING_COUNT, DATEV_EXPORT.TOTAL_AMOUNT, DATEV_EXPORT.CREATED_AT,
                        user.DISPLAY_NAME)
                .from(DATEV_EXPORT).leftJoin(user).on(user.ID.eq(DATEV_EXPORT.CREATED_BY))
                .where(DATEV_EXPORT.CLIENT_ID.eq(clientId))
                .orderBy(DATEV_EXPORT.CREATED_AT.desc(), DATEV_EXPORT.ID.desc())
                .fetch(r -> new Export(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(),
                        r.value6().toInstant(), r.value7()));
    }

    /** Exports of the client overlapping the period, newest first. */
    List<Export> overlapping(long clientId, LocalDate from, LocalDate to) {
        return exports(clientId).stream()
                .filter(e -> !e.periodFrom().isAfter(to) && !e.periodTo().isBefore(from)).toList();
    }
}
