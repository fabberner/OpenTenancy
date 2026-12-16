package org.opentenancy.contacts;

import static org.opentenancy.jooq.Tables.BANK_ACCOUNT;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.jooq.tables.records.BankAccountRecord;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.springframework.stereotype.Repository;

/** Requires the tenant to be bound (row-level security). Audit fields and version: ADR-013. */
@Repository
class BankAccountRepository {

    private final DSLContext dsl;

    BankAccountRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    List<BankAccount> findByContact(long contactId) {
        return dsl.selectFrom(BANK_ACCOUNT).where(BANK_ACCOUNT.CONTACT_ID.eq(contactId))
                .orderBy(BANK_ACCOUNT.ID).fetch(BankAccountRepository::toAccount);
    }

    /** The contact of a bank account (undo from the history, requirement 132); empty if it is gone. */
    Optional<Long> contactOf(long accountId) {
        return dsl.select(BANK_ACCOUNT.CONTACT_ID).from(BANK_ACCOUNT).where(BANK_ACCOUNT.ID.eq(accountId))
                .fetchOptional(BANK_ACCOUNT.CONTACT_ID);
    }

    Optional<BankAccount> find(long contactId, long accountId) {
        return dsl.selectFrom(BANK_ACCOUNT)
                .where(BANK_ACCOUNT.CONTACT_ID.eq(contactId), BANK_ACCOUNT.ID.eq(accountId))
                .fetchOptional(BankAccountRepository::toAccount);
    }

    long insert(long contactId, String iban, String bic, String accountHolder) {
        Map<Field<?>, Object> values = values(iban, bic, accountHolder);
        values.put(BANK_ACCOUNT.CONTACT_ID, contactId);
        return dsl.insertInto(BANK_ACCOUNT).set(values).returning(BANK_ACCOUNT.ID).fetchSingle(BANK_ACCOUNT.ID);
    }

    boolean update(long contactId, long accountId, int expectedVersion, String iban, String bic,
            String accountHolder) {
        return dsl.update(BANK_ACCOUNT).set(values(iban, bic, accountHolder))
                .where(BANK_ACCOUNT.CONTACT_ID.eq(contactId), BANK_ACCOUNT.ID.eq(accountId),
                        BANK_ACCOUNT.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    boolean delete(long contactId, long accountId, int expectedVersion) {
        return dsl.deleteFrom(BANK_ACCOUNT)
                .where(BANK_ACCOUNT.CONTACT_ID.eq(contactId), BANK_ACCOUNT.ID.eq(accountId),
                        BANK_ACCOUNT.VERSION.eq(expectedVersion))
                .execute() == 1;
    }

    private static Map<Field<?>, Object> values(String iban, String bic, String accountHolder) {
        Map<Field<?>, Object> values = new HashMap<>();
        values.put(BANK_ACCOUNT.IBAN, iban);
        values.put(BANK_ACCOUNT.BIC, bic);
        values.put(BANK_ACCOUNT.ACCOUNT_HOLDER, accountHolder);
        return values;
    }

    private static BankAccount toAccount(BankAccountRecord r) {
        return new BankAccount(r.getId(), r.getIban(), r.getBic(), r.getAccountHolder(), r.getVersion());
    }
}
