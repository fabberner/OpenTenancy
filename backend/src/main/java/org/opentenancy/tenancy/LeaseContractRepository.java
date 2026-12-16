package org.opentenancy.tenancy;

import static org.opentenancy.jooq.Tables.APP_USER;
import static org.opentenancy.jooq.Tables.COMPONENT;
import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.CONTACT_ADDRESS;
import static org.opentenancy.jooq.Tables.COST_ALLOCATION_RULE;
import static org.opentenancy.jooq.Tables.COST_TYPE;
import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.HEATING_SETUP;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_CONTRACT;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.LETTER_LAYOUT;
import static org.opentenancy.jooq.Tables.MANAGED_BANK_ACCOUNT;
import static org.opentenancy.jooq.Tables.MANAGED_BANK_ACCOUNT_PROPERTY;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.OWNERSHIP;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.jooq.Record1;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Reads the facts of a lease contract (requirement 065) and stores the generated contracts. */
@Repository
class LeaseContractRepository {

    private final DSLContext dsl;

    LeaseContractRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** A person or company of the contract with the current postal address, if known. */
    record Party(long contactId, String name, String address) {

        @Override
        public String toString() {
            return "Party[" + contactId + ", redacted]";
        }
    }

    /** A unit of the lease. */
    record UnitFacts(long id, String name, String type, String floor, BigDecimal area, BigDecimal rooms) {
    }

    /** An allocable cost type of the property with its allocation key. */
    record CostTypeFacts(String name, String key) {
    }

    /** A document that can be attached to the contract. */
    record AttachmentFacts(long documentId, String category, String fileName, String mimeType) {
    }

    /** A stored contract of the lease. */
    record StoredContract(long id, long leaseId, Long documentId, String jurisdiction, String language,
            boolean translation, String clauses, String condition, String attachments, LocalDate signedOn,
            Long signedDocumentId, java.time.Instant createdAt, int version) {

        @Override
        public String toString() {
            return "StoredContract[" + id + ", lease=" + leaseId + ", redacted]";
        }
    }

    /** The tenants (or guarantors) of the lease valid on the day, with their current address. */
    List<Party> parties(long leaseId, PartyRole role, LocalDate day) {
        Condition valid = LEASE_PARTY.VALID_FROM.isNull().or(LEASE_PARTY.VALID_FROM.le(day))
                .and(LEASE_PARTY.VALID_TO.isNull().or(LEASE_PARTY.VALID_TO.ge(day)));
        return dsl.select(CONTACT.ID, CONTACT.DISPLAY_NAME).from(LEASE_PARTY)
                .join(CONTACT).on(CONTACT.ID.eq(LEASE_PARTY.CONTACT_ID))
                .where(LEASE_PARTY.LEASE_ID.eq(leaseId), LEASE_PARTY.ROLE.eq(role.name()), valid)
                .orderBy(LEASE_PARTY.ID)
                .fetch(r -> new Party(r.value1(), r.value2(), address(r.value1())));
    }

    /** The owners of the lease's units on the day, else those of the whole property (decision 213, as 178). */
    List<Party> landlords(long leaseId, long propertyId, LocalDate day) {
        Condition current = OWNERSHIP.VALID_FROM.isNull().or(OWNERSHIP.VALID_FROM.le(day))
                .and(OWNERSHIP.VALID_TO.isNull().or(OWNERSHIP.VALID_TO.ge(day)));
        Condition ofUnits = OWNERSHIP.UNIT_ID.in(DSL.select(LEASE_UNIT.UNIT_ID).from(LEASE_UNIT)
                .where(LEASE_UNIT.LEASE_ID.eq(leaseId)));
        List<Party> owners = owners(current.and(ofUnits));
        return owners.isEmpty()
                ? owners(current.and(OWNERSHIP.PROPERTY_ID.eq(propertyId)).and(OWNERSHIP.UNIT_ID.isNull()))
                : owners;
    }

    private List<Party> owners(Condition condition) {
        return dsl.selectDistinct(CONTACT.ID, CONTACT.DISPLAY_NAME).from(OWNERSHIP)
                .join(CONTACT).on(CONTACT.ID.eq(OWNERSHIP.OWNER_CONTACT_ID))
                .where(condition).orderBy(CONTACT.DISPLAY_NAME)
                .fetch(r -> new Party(r.value1(), r.value2(), address(r.value1())));
    }

    private String address(long contactId) {
        return dsl.select(CONTACT_ADDRESS.STREET, CONTACT_ADDRESS.HOUSE_NUMBER, CONTACT_ADDRESS.ZIP_CODE,
                        CONTACT_ADDRESS.CITY)
                .from(CONTACT_ADDRESS)
                .where(CONTACT_ADDRESS.CONTACT_ID.eq(contactId), CONTACT_ADDRESS.TYPE.eq("CURRENT"),
                        CONTACT_ADDRESS.VALID_TO.isNull())
                .orderBy(CONTACT_ADDRESS.VALID_FROM.desc().nullsLast())
                .limit(1)
                .fetchOptional(r -> r.value1() + " " + r.value2() + ", " + r.value3() + " " + r.value4())
                .orElse(null);
    }

    /** The property's address in one line. */
    String propertyAddress(long propertyId) {
        return dsl.select(PROPERTY.STREET, PROPERTY.HOUSE_NUMBER, PROPERTY.ZIP_CODE, PROPERTY.CITY).from(PROPERTY)
                .where(PROPERTY.ID.eq(propertyId))
                .fetchSingle(r -> r.value1() + " " + r.value2() + ", " + r.value3() + " " + r.value4());
    }

    String propertyCity(long propertyId) {
        return dsl.select(PROPERTY.CITY).from(PROPERTY).where(PROPERTY.ID.eq(propertyId)).fetchSingle(PROPERTY.CITY);
    }

    List<UnitFacts> units(long leaseId) {
        return dsl.select(UNIT.ID, UNIT.NAME, UNIT.TYPE, UNIT.FLOOR, UNIT.AREA_SQM, UNIT.NUMBER_OF_ROOMS)
                .from(LEASE_UNIT).join(UNIT).on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID))
                .where(LEASE_UNIT.LEASE_ID.eq(leaseId)).orderBy(DSL.lower(UNIT.NAME))
                .fetch(r -> new UnitFacts(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6()));
    }

    /** The components of the lease's units (built-in kitchen, floor coverings …) as equipment suggestion. */
    List<String> equipment(long leaseId) {
        return dsl.select(COMPONENT.NAME).from(COMPONENT)
                .where(COMPONENT.UNIT_ID.in(DSL.select(LEASE_UNIT.UNIT_ID).from(LEASE_UNIT)
                        .where(LEASE_UNIT.LEASE_ID.eq(leaseId))))
                .orderBy(COMPONENT.NAME).fetch(COMPONENT.NAME);
    }

    /** The management in the contract: sender line of the letter layout, else the organization's sender name. */
    String management() {
        String line = dsl.select(LETTER_LAYOUT.SENDER_LINE).from(LETTER_LAYOUT).fetchOptional(Record1::value1)
                .orElse(null);
        if (line != null && !line.isBlank()) {
            return line;
        }
        return dsl.select(ORGANIZATION.NAME, ORGANIZATION.SENDER_NAME).from(ORGANIZATION)
                .fetchOptional(r -> r.value2() != null ? r.value2() : r.value1()).orElseThrow();
    }

    /** The responsible user of the property as contact person, if any. */
    Optional<String> contactPerson(long propertyId) {
        return dsl.select(APP_USER.DISPLAY_NAME).from(PROPERTY)
                .join(APP_USER).on(APP_USER.ID.eq(PROPERTY.RESPONSIBLE_USER_ID))
                .where(PROPERTY.ID.eq(propertyId)).fetchOptional(APP_USER.DISPLAY_NAME);
    }

    /** The bank account of the property, else the first managed account: name and IBAN. */
    Optional<Map.Entry<String, String>> bankAccount(long propertyId) {
        Optional<Map.Entry<String, String>> own = dsl.select(MANAGED_BANK_ACCOUNT.NAME, MANAGED_BANK_ACCOUNT.IBAN)
                .from(MANAGED_BANK_ACCOUNT).join(MANAGED_BANK_ACCOUNT_PROPERTY)
                .on(MANAGED_BANK_ACCOUNT_PROPERTY.BANK_ACCOUNT_ID.eq(MANAGED_BANK_ACCOUNT.ID))
                .where(MANAGED_BANK_ACCOUNT_PROPERTY.PROPERTY_ID.eq(propertyId))
                .orderBy(MANAGED_BANK_ACCOUNT.ID).limit(1)
                .fetchOptional(r -> Map.entry(r.value1(), r.value2()));
        return own.isPresent() ? own : dsl.select(MANAGED_BANK_ACCOUNT.NAME, MANAGED_BANK_ACCOUNT.IBAN)
                .from(MANAGED_BANK_ACCOUNT).orderBy(MANAGED_BANK_ACCOUNT.ID).limit(1)
                .fetchOptional(r -> Map.entry(r.value1(), r.value2()));
    }

    /**
     * The allocable cost types of the property with the key valid on the day: the property's latest rule, else the
     * default key of the cost type; only active cost types that are apportionable by default.
     */
    List<CostTypeFacts> costTypes(long propertyId, LocalDate day) {
        Map<Long, String> ruleKeys = new LinkedHashMap<>();
        dsl.select(COST_ALLOCATION_RULE.COST_TYPE_ID, COST_ALLOCATION_RULE.ALLOCATION_KEY)
                .from(COST_ALLOCATION_RULE)
                .where(COST_ALLOCATION_RULE.PROPERTY_ID.eq(propertyId),
                        COST_ALLOCATION_RULE.VALID_FROM.isNull().or(COST_ALLOCATION_RULE.VALID_FROM.le(day)))
                .orderBy(COST_ALLOCATION_RULE.VALID_FROM.asc().nullsFirst())
                .forEach(r -> ruleKeys.put(r.value1(), r.value2()));
        return dsl.select(COST_TYPE.ID, COST_TYPE.NAME, COST_TYPE.DEFAULT_ALLOCATION_KEY).from(COST_TYPE)
                .where(COST_TYPE.ACTIVE.isTrue(), COST_TYPE.APPORTIONABLE_BY_DEFAULT.isTrue())
                .orderBy(COST_TYPE.SORT_ORDER, COST_TYPE.NAME)
                .fetch(r -> new CostTypeFacts(r.value2(), ruleKeys.getOrDefault(r.value1(), r.value3())));
    }

    /** The heating consumption share of the property's setup valid on the day, if any. */
    Optional<Integer> heatingPercent(long propertyId, LocalDate day) {
        return dsl.select(HEATING_SETUP.HEATING_CONSUMPTION_PERCENT).from(HEATING_SETUP)
                .where(HEATING_SETUP.PROPERTY_ID.eq(propertyId), HEATING_SETUP.VALID_FROM.le(day))
                .orderBy(HEATING_SETUP.VALID_FROM.desc()).limit(1)
                .fetchOptional(HEATING_SETUP.HEATING_CONSUMPTION_PERCENT)
                .or(() -> dsl.select(HEATING_SETUP.HEATING_CONSUMPTION_PERCENT).from(HEATING_SETUP)
                        .where(HEATING_SETUP.PROPERTY_ID.eq(propertyId))
                        .orderBy(HEATING_SETUP.VALID_FROM).limit(1)
                        .fetchOptional(HEATING_SETUP.HEATING_CONSUMPTION_PERCENT));
    }

    /**
     * Documents that can be attached (decision 218): house rules and energy certificates of the property and the
     * protocols of the lease.
     */
    List<AttachmentFacts> attachments(long leaseId, long propertyId) {
        Condition property = DOCUMENT.PROPERTY_ID.eq(propertyId)
                .and(DOCUMENT.CATEGORY.in("HOUSE_RULES", "ENERGY_CERTIFICATE"));
        Condition lease = DOCUMENT.LEASE_ID.eq(leaseId).and(DOCUMENT.CATEGORY.eq("PROTOCOL"));
        return dsl.select(DOCUMENT.ID, DOCUMENT.CATEGORY, DOCUMENT.FILE_NAME, DOCUMENT.MIME_TYPE).from(DOCUMENT)
                .where(property.or(lease)).orderBy(DOCUMENT.CATEGORY, DOCUMENT.CREATED_AT.desc())
                .fetch(r -> new AttachmentFacts(r.value1(), r.value2(), r.value3(), r.value4()));
    }

    // Stored contracts

    long insert(long leaseId, long documentId, String jurisdiction, String language, boolean translation,
            String templateHash, String clauses, String condition, String attachments) {
        return dsl.insertInto(LEASE_CONTRACT)
                .set(LEASE_CONTRACT.LEASE_ID, leaseId)
                .set(LEASE_CONTRACT.DOCUMENT_ID, documentId)
                .set(LEASE_CONTRACT.JURISDICTION, jurisdiction)
                .set(LEASE_CONTRACT.LANGUAGE, language)
                .set(LEASE_CONTRACT.TRANSLATION, translation)
                .set(LEASE_CONTRACT.TEMPLATE_HASH, templateHash)
                .set(LEASE_CONTRACT.CLAUSES, JSONB.valueOf(clauses))
                .set(LEASE_CONTRACT.CONDITION, JSONB.valueOf(condition))
                .set(LEASE_CONTRACT.ATTACHMENTS, JSONB.valueOf(attachments))
                .returning(LEASE_CONTRACT.ID).fetchSingle(LEASE_CONTRACT.ID);
    }

    List<StoredContract> contracts(long leaseId) {
        return dsl.selectFrom(LEASE_CONTRACT).where(LEASE_CONTRACT.LEASE_ID.eq(leaseId))
                .orderBy(LEASE_CONTRACT.CREATED_AT.desc(), LEASE_CONTRACT.ID.desc())
                .fetch(r -> new StoredContract(r.getId(), r.getLeaseId(), r.getDocumentId(), r.getJurisdiction(),
                        r.getLanguage(), r.getTranslation(), r.getClauses().data(), r.getCondition().data(),
                        r.getAttachments().data(), r.getSignedOn(), r.getSignedDocumentId(),
                        r.getCreatedAt().toInstant(), r.getVersion()));
    }

    Optional<StoredContract> contract(long id) {
        return dsl.selectFrom(LEASE_CONTRACT).where(LEASE_CONTRACT.ID.eq(id))
                .fetchOptional(r -> new StoredContract(r.getId(), r.getLeaseId(), r.getDocumentId(),
                        r.getJurisdiction(), r.getLanguage(), r.getTranslation(), r.getClauses().data(),
                        r.getCondition().data(), r.getAttachments().data(), r.getSignedOn(),
                        r.getSignedDocumentId(), r.getCreatedAt().toInstant(), r.getVersion()));
    }

    boolean sign(long id, int version, LocalDate signedOn, Long signedDocumentId) {
        return dsl.update(LEASE_CONTRACT)
                .set(LEASE_CONTRACT.SIGNED_ON, signedOn)
                .set(LEASE_CONTRACT.SIGNED_DOCUMENT_ID, signedDocumentId)
                .where(LEASE_CONTRACT.ID.eq(id), LEASE_CONTRACT.VERSION.eq(version))
                .execute() == 1;
    }

    /** The signing date becomes the lease's contract date if it has none (decision 216). */
    void setContractDateIfEmpty(long leaseId, LocalDate signedOn) {
        dsl.update(LEASE).set(LEASE.CONTRACT_DATE, signedOn)
                .where(LEASE.ID.eq(leaseId), LEASE.CONTRACT_DATE.isNull()).execute();
    }
}
