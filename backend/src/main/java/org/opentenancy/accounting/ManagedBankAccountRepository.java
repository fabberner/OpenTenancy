package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.MANAGED_BANK_ACCOUNT;
import static org.opentenancy.jooq.Tables.MANAGED_BANK_ACCOUNT_PROPERTY;
import static org.opentenancy.jooq.Tables.PROPERTY;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.ObjectMapper;

/**
 * Bank accounts of the organization (requirement 008). Requires the tenant to be bound (row-level security); audit
 * fields and version: ADR-013.
 */
@Repository
class ManagedBankAccountRepository {

    private final DSLContext dsl;
    private final ObjectMapper json;

    ManagedBankAccountRepository(DSLContext dsl, ObjectMapper json) {
        this.dsl = dsl;
        this.json = json;
    }

    /** An account with the properties it is used for. */
    record ManagedBankAccount(long id, String name, String iban, String bic, CsvMapping csvMapping,
            List<Long> propertyIds, int version) {

        ManagedBankAccount {
            propertyIds = List.copyOf(propertyIds);
        }
    }

    List<ManagedBankAccount> findAll() {
        return find(DSL.noCondition());
    }

    Optional<ManagedBankAccount> find(long id) {
        return find(MANAGED_BANK_ACCOUNT.ID.eq(id)).stream().findFirst();
    }

    long insert(String name, String iban, String bic, CsvMapping mapping) {
        return dsl.insertInto(MANAGED_BANK_ACCOUNT)
                .set(MANAGED_BANK_ACCOUNT.NAME, name)
                .set(MANAGED_BANK_ACCOUNT.IBAN, iban)
                .set(MANAGED_BANK_ACCOUNT.BIC, bic)
                .set(MANAGED_BANK_ACCOUNT.CSV_MAPPING, toJson(mapping))
                .returning(MANAGED_BANK_ACCOUNT.ID).fetchSingle(MANAGED_BANK_ACCOUNT.ID);
    }

    boolean update(long id, int expectedVersion, String name, String iban, String bic, CsvMapping mapping) {
        return dsl.update(MANAGED_BANK_ACCOUNT)
                .set(MANAGED_BANK_ACCOUNT.NAME, name)
                .set(MANAGED_BANK_ACCOUNT.IBAN, iban)
                .set(MANAGED_BANK_ACCOUNT.BIC, bic)
                .set(MANAGED_BANK_ACCOUNT.CSV_MAPPING, toJson(mapping))
                .where(MANAGED_BANK_ACCOUNT.ID.eq(id), MANAGED_BANK_ACCOUNT.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    boolean delete(long id, int expectedVersion) {
        return dsl.deleteFrom(MANAGED_BANK_ACCOUNT)
                .where(MANAGED_BANK_ACCOUNT.ID.eq(id), MANAGED_BANK_ACCOUNT.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    void replaceProperties(long accountId, Collection<Long> propertyIds) {
        dsl.deleteFrom(MANAGED_BANK_ACCOUNT_PROPERTY)
                .where(MANAGED_BANK_ACCOUNT_PROPERTY.BANK_ACCOUNT_ID.eq(accountId),
                        MANAGED_BANK_ACCOUNT_PROPERTY.PROPERTY_ID.notIn(propertyIds))
                .execute();
        for (long propertyId : propertyIds) {
            dsl.insertInto(MANAGED_BANK_ACCOUNT_PROPERTY)
                    .set(MANAGED_BANK_ACCOUNT_PROPERTY.BANK_ACCOUNT_ID, accountId)
                    .set(MANAGED_BANK_ACCOUNT_PROPERTY.PROPERTY_ID, propertyId)
                    .onConflictDoNothing().execute();
        }
    }

    /** The properties the account is used for; empty: all (requirement 115). */
    List<Long> propertyIds(long accountId) {
        return dsl.select(MANAGED_BANK_ACCOUNT_PROPERTY.PROPERTY_ID).from(MANAGED_BANK_ACCOUNT_PROPERTY)
                .where(MANAGED_BANK_ACCOUNT_PROPERTY.BANK_ACCOUNT_ID.eq(accountId))
                .fetch(MANAGED_BANK_ACCOUNT_PROPERTY.PROPERTY_ID);
    }

    /** Whether all properties exist in this organization. */
    boolean propertiesExist(Collection<Long> propertyIds) {
        return dsl.fetchCount(PROPERTY, PROPERTY.ID.in(propertyIds)) == propertyIds.size();
    }

    private List<ManagedBankAccount> find(org.jooq.Condition condition) {
        Map<Long, List<Long>> properties = new HashMap<>();
        dsl.select(MANAGED_BANK_ACCOUNT_PROPERTY.BANK_ACCOUNT_ID, MANAGED_BANK_ACCOUNT_PROPERTY.PROPERTY_ID)
                .from(MANAGED_BANK_ACCOUNT_PROPERTY)
                .orderBy(MANAGED_BANK_ACCOUNT_PROPERTY.PROPERTY_ID)
                .forEach(r -> properties.computeIfAbsent(r.value1(), k -> new ArrayList<>()).add(r.value2()));
        return dsl.selectFrom(MANAGED_BANK_ACCOUNT).where(condition)
                .orderBy(DSL.lower(MANAGED_BANK_ACCOUNT.NAME), MANAGED_BANK_ACCOUNT.ID)
                .fetch(r -> new ManagedBankAccount(r.getId(), r.getName(), r.getIban(), r.getBic(),
                        fromJson(r.getCsvMapping()), properties.getOrDefault(r.getId(), List.of()),
                        r.getVersion()));
    }

    private JSONB toJson(CsvMapping mapping) {
        return mapping == null ? null : JSONB.jsonb(json.writeValueAsString(mapping));
    }

    private CsvMapping fromJson(JSONB value) {
        return value == null ? null : json.readValue(value.data(), CsvMapping.class);
    }
}
