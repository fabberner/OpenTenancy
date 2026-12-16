package org.opentenancy.condominium;

import static org.opentenancy.jooq.Tables.COMMUNITY_BANK_ACCOUNT;
import static org.opentenancy.jooq.Tables.COMMUNITY_STATEMENT;
import static org.opentenancy.jooq.Tables.MANAGED_BANK_ACCOUNT;
import static org.opentenancy.jooq.Tables.ORGANIZATION;
import static org.opentenancy.jooq.Tables.PROPERTY;
import static org.opentenancy.jooq.Tables.UNIT;
import static org.opentenancy.jooq.Tables.UNIT_ACCOUNT;
import static org.opentenancy.jooq.Tables.UNIT_STATEMENT;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import org.opentenancy.condominium.CommunityStatementCalculator.UnitLine;
import org.opentenancy.jooq.tables.records.CommunityStatementRecord;
import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** Bank accounts and annual statements of WEG communities (requirement 030). */
@Repository
class CommunityStatementRepository {

    private final DSLContext dsl;
    private final ObjectMapper json;

    CommunityStatementRepository(DSLContext dsl, ObjectMapper json) {
        this.dsl = dsl;
        this.json = json;
    }

    record BankAccount(long id, long bankAccountId, String name, String iban, BigDecimal openingBalance,
            LocalDate openingDate, int version) {
    }

    enum Status {
        DRAFT,
        FINAL
    }

    record Statement(long id, long communityId, int year, Status status, Long correctsId,
            OffsetDateTime calculatedAt, StatementResult result, LocalDate resolutionDate,
            String resolutionReference, LocalDate settlementDueDate, OffsetDateTime finalizedAt, Long documentId,
            int version) {
    }

    /** An owner of the unit during the year whose account is not the one owing the settlement (decision 110). */
    record FormerOwner(String reference, List<String> owners, BigDecimal advancesDue, BigDecimal advancesPaid) {

        @Override
        public String toString() {
            return "FormerOwner[reference=" + reference + ", redacted]";
        }
    }

    record UnitStatement(long id, long statementId, long unitId, String unitName, Long unitAccountId,
            String reference, BigDecimal allocatedTotal, BigDecimal advancesDue, BigDecimal advancesPaid,
            BigDecimal settlement, BigDecimal apportionable, BigDecimal laborCost, List<UnitLine> lines,
            List<FormerOwner> formerOwners, Long settlementChargeId, Long documentId) {
    }

    record UnitStatementData(long unitId, Long unitAccountId, BigDecimal allocatedTotal, BigDecimal advancesDue,
            BigDecimal advancesPaid, BigDecimal settlement, BigDecimal apportionable, BigDecimal laborCost,
            List<UnitLine> lines, List<FormerOwner> formerOwners) {
    }

    /** Sender and property of the statement letters. */
    record Letterhead(String organization, String propertyName, String propertyAddress) {
    }

    Letterhead letterhead(long propertyId) {
        var r = dsl.select(ORGANIZATION.NAME, ORGANIZATION.SENDER_NAME, PROPERTY.NAME, PROPERTY.STREET,
                        PROPERTY.HOUSE_NUMBER, PROPERTY.ZIP_CODE, PROPERTY.CITY)
                .from(PROPERTY).crossJoin(ORGANIZATION).where(PROPERTY.ID.eq(propertyId)).fetchSingle();
        return new Letterhead(r.value2() != null ? r.value2() : r.value1(), r.value3(),
                r.value4() + " " + r.value5() + ", " + r.value6() + " " + r.value7());
    }

    // Bank accounts

    List<BankAccount> bankAccounts(long communityId) {
        return dsl.select(COMMUNITY_BANK_ACCOUNT.ID, COMMUNITY_BANK_ACCOUNT.BANK_ACCOUNT_ID, MANAGED_BANK_ACCOUNT.NAME,
                        MANAGED_BANK_ACCOUNT.IBAN, COMMUNITY_BANK_ACCOUNT.OPENING_BALANCE,
                        COMMUNITY_BANK_ACCOUNT.OPENING_DATE, COMMUNITY_BANK_ACCOUNT.VERSION)
                .from(COMMUNITY_BANK_ACCOUNT)
                .join(MANAGED_BANK_ACCOUNT).on(MANAGED_BANK_ACCOUNT.ID.eq(COMMUNITY_BANK_ACCOUNT.BANK_ACCOUNT_ID))
                .where(COMMUNITY_BANK_ACCOUNT.COMMUNITY_ID.eq(communityId))
                .orderBy(MANAGED_BANK_ACCOUNT.NAME)
                .fetch(r -> new BankAccount(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6(),
                        r.value7()));
    }

    boolean managedBankAccountExists(long bankAccountId) {
        return dsl.fetchExists(MANAGED_BANK_ACCOUNT, MANAGED_BANK_ACCOUNT.ID.eq(bankAccountId));
    }

    boolean bankAccountAssigned(long bankAccountId) {
        return dsl.fetchExists(COMMUNITY_BANK_ACCOUNT, COMMUNITY_BANK_ACCOUNT.BANK_ACCOUNT_ID.eq(bankAccountId));
    }

    long insertBankAccount(long communityId, long bankAccountId, BigDecimal opening, LocalDate date) {
        return dsl.insertInto(COMMUNITY_BANK_ACCOUNT).set(COMMUNITY_BANK_ACCOUNT.COMMUNITY_ID, communityId)
                .set(COMMUNITY_BANK_ACCOUNT.BANK_ACCOUNT_ID, bankAccountId)
                .set(COMMUNITY_BANK_ACCOUNT.OPENING_BALANCE, opening)
                .set(COMMUNITY_BANK_ACCOUNT.OPENING_DATE, date)
                .returning(COMMUNITY_BANK_ACCOUNT.ID).fetchSingle(COMMUNITY_BANK_ACCOUNT.ID);
    }

    boolean deleteBankAccount(long id, long communityId, int version) {
        return dsl.deleteFrom(COMMUNITY_BANK_ACCOUNT).where(COMMUNITY_BANK_ACCOUNT.ID.eq(id),
                COMMUNITY_BANK_ACCOUNT.COMMUNITY_ID.eq(communityId), COMMUNITY_BANK_ACCOUNT.VERSION.eq(version))
                .execute() == 1;
    }

    // Statements

    List<Statement> statements(long communityId) {
        return dsl.selectFrom(COMMUNITY_STATEMENT).where(COMMUNITY_STATEMENT.COMMUNITY_ID.eq(communityId))
                .orderBy(COMMUNITY_STATEMENT.YEAR.desc(), COMMUNITY_STATEMENT.ID.desc()).fetch(this::toStatement);
    }

    Optional<Statement> statement(long id) {
        return dsl.selectFrom(COMMUNITY_STATEMENT).where(COMMUNITY_STATEMENT.ID.eq(id))
                .fetchOptional(this::toStatement);
    }

    boolean draftExists(long communityId, int year) {
        return dsl.fetchExists(COMMUNITY_STATEMENT, COMMUNITY_STATEMENT.COMMUNITY_ID.eq(communityId),
                COMMUNITY_STATEMENT.YEAR.eq(year), COMMUNITY_STATEMENT.STATUS.eq(Status.DRAFT.name()));
    }

    /** The latest final statement of the year (the one a new statement corrects). */
    Optional<Long> latestFinal(long communityId, int year) {
        return dsl.select(COMMUNITY_STATEMENT.ID).from(COMMUNITY_STATEMENT)
                .where(COMMUNITY_STATEMENT.COMMUNITY_ID.eq(communityId), COMMUNITY_STATEMENT.YEAR.eq(year),
                        COMMUNITY_STATEMENT.STATUS.eq(Status.FINAL.name()))
                .orderBy(COMMUNITY_STATEMENT.FINALIZED_AT.desc()).limit(1).fetchOptional(COMMUNITY_STATEMENT.ID);
    }

    long insertStatement(long communityId, int year, Long correctsId) {
        return dsl.insertInto(COMMUNITY_STATEMENT).set(COMMUNITY_STATEMENT.COMMUNITY_ID, communityId)
                .set(COMMUNITY_STATEMENT.YEAR, year).set(COMMUNITY_STATEMENT.CORRECTS_ID, correctsId)
                .returning(COMMUNITY_STATEMENT.ID).fetchSingle(COMMUNITY_STATEMENT.ID);
    }

    /** Stores a calculation and replaces the unit statements; false if the version does not match. */
    boolean saveCalculation(long id, int version, StatementResult result, OffsetDateTime at,
            List<UnitStatementData> units) {
        boolean updated = dsl.update(COMMUNITY_STATEMENT)
                .set(COMMUNITY_STATEMENT.RESULT, JSONB.jsonb(json.writeValueAsString(result)))
                .set(COMMUNITY_STATEMENT.CALCULATED_AT, at)
                .where(COMMUNITY_STATEMENT.ID.eq(id), COMMUNITY_STATEMENT.VERSION.eq(version),
                        COMMUNITY_STATEMENT.STATUS.eq(Status.DRAFT.name()))
                .execute() == 1;
        if (!updated) {
            return false;
        }
        dsl.deleteFrom(UNIT_STATEMENT).where(UNIT_STATEMENT.STATEMENT_ID.eq(id)).execute();
        for (UnitStatementData u : units) {
            dsl.insertInto(UNIT_STATEMENT).set(UNIT_STATEMENT.STATEMENT_ID, id).set(UNIT_STATEMENT.UNIT_ID, u.unitId())
                    .set(UNIT_STATEMENT.UNIT_ACCOUNT_ID, u.unitAccountId())
                    .set(UNIT_STATEMENT.ALLOCATED_TOTAL, u.allocatedTotal())
                    .set(UNIT_STATEMENT.ADVANCES_DUE, u.advancesDue())
                    .set(UNIT_STATEMENT.ADVANCES_PAID, u.advancesPaid())
                    .set(UNIT_STATEMENT.SETTLEMENT, u.settlement())
                    .set(UNIT_STATEMENT.APPORTIONABLE, u.apportionable())
                    .set(UNIT_STATEMENT.LABOR_COST, u.laborCost())
                    .set(UNIT_STATEMENT.LINES, JSONB.jsonb(json.writeValueAsString(u.lines())))
                    .set(UNIT_STATEMENT.FORMER_OWNERS, u.formerOwners().isEmpty() ? null
                            : JSONB.jsonb(json.writeValueAsString(u.formerOwners())))
                    .execute();
        }
        return true;
    }

    boolean deleteDraft(long id, int version) {
        return dsl.deleteFrom(COMMUNITY_STATEMENT).where(COMMUNITY_STATEMENT.ID.eq(id),
                COMMUNITY_STATEMENT.VERSION.eq(version), COMMUNITY_STATEMENT.STATUS.eq(Status.DRAFT.name()))
                .execute() == 1;
    }

    boolean finalizeStatement(long id, int version, LocalDate resolutionDate, String resolutionReference,
            LocalDate dueDate, OffsetDateTime at, Long documentId) {
        return dsl.update(COMMUNITY_STATEMENT).set(COMMUNITY_STATEMENT.STATUS, Status.FINAL.name())
                .set(COMMUNITY_STATEMENT.RESOLUTION_DATE, resolutionDate)
                .set(COMMUNITY_STATEMENT.RESOLUTION_REFERENCE, resolutionReference)
                .set(COMMUNITY_STATEMENT.SETTLEMENT_DUE_DATE, dueDate)
                .set(COMMUNITY_STATEMENT.FINALIZED_AT, at)
                .set(COMMUNITY_STATEMENT.DOCUMENT_ID, documentId)
                .where(COMMUNITY_STATEMENT.ID.eq(id), COMMUNITY_STATEMENT.VERSION.eq(version),
                        COMMUNITY_STATEMENT.STATUS.eq(Status.DRAFT.name()))
                .execute() == 1;
    }

    void finalizeUnit(long unitStatementId, Long unitAccountId, Long chargeId, Long documentId) {
        dsl.update(UNIT_STATEMENT).set(UNIT_STATEMENT.UNIT_ACCOUNT_ID, unitAccountId)
                .set(UNIT_STATEMENT.SETTLEMENT_CHARGE_ID, chargeId).set(UNIT_STATEMENT.DOCUMENT_ID, documentId)
                .where(UNIT_STATEMENT.ID.eq(unitStatementId)).execute();
    }

    List<UnitStatement> unitStatements(long statementId) {
        return dsl.select(UNIT_STATEMENT.fields()).select(UNIT.NAME, UNIT_ACCOUNT.REFERENCE).from(UNIT_STATEMENT)
                .join(UNIT).on(UNIT.ID.eq(UNIT_STATEMENT.UNIT_ID))
                .leftJoin(UNIT_ACCOUNT).on(UNIT_ACCOUNT.ID.eq(UNIT_STATEMENT.UNIT_ACCOUNT_ID))
                .where(UNIT_STATEMENT.STATEMENT_ID.eq(statementId))
                .orderBy(UNIT.NAME, UNIT.ID)
                .fetch(r -> new UnitStatement(r.get(UNIT_STATEMENT.ID), r.get(UNIT_STATEMENT.STATEMENT_ID),
                        r.get(UNIT_STATEMENT.UNIT_ID), r.get(UNIT.NAME), r.get(UNIT_STATEMENT.UNIT_ACCOUNT_ID),
                        r.get(UNIT_ACCOUNT.REFERENCE), r.get(UNIT_STATEMENT.ALLOCATED_TOTAL),
                        r.get(UNIT_STATEMENT.ADVANCES_DUE), r.get(UNIT_STATEMENT.ADVANCES_PAID),
                        r.get(UNIT_STATEMENT.SETTLEMENT), r.get(UNIT_STATEMENT.APPORTIONABLE),
                        r.get(UNIT_STATEMENT.LABOR_COST),
                        json.readValue(r.get(UNIT_STATEMENT.LINES).data(), new TypeReference<List<UnitLine>>() {
                        }),
                        r.get(UNIT_STATEMENT.FORMER_OWNERS) == null ? List.of()
                                : json.readValue(r.get(UNIT_STATEMENT.FORMER_OWNERS).data(),
                                        new TypeReference<List<FormerOwner>>() {
                                        }),
                        r.get(UNIT_STATEMENT.SETTLEMENT_CHARGE_ID), r.get(UNIT_STATEMENT.DOCUMENT_ID)));
    }

    Optional<UnitStatement> unitStatement(long id) {
        return dsl.select(UNIT_STATEMENT.STATEMENT_ID).from(UNIT_STATEMENT).where(UNIT_STATEMENT.ID.eq(id))
                .fetchOptional(UNIT_STATEMENT.STATEMENT_ID)
                .flatMap(statementId -> unitStatements(statementId).stream().filter(u -> u.id() == id).findFirst());
    }

    private Statement toStatement(CommunityStatementRecord r) {
        return new Statement(r.getId(), r.getCommunityId(), r.getYear(), Status.valueOf(r.getStatus()),
                r.getCorrectsId(), r.getCalculatedAt(),
                r.getResult() == null ? null : json.readValue(r.getResult().data(), StatementResult.class),
                r.getResolutionDate(), r.getResolutionReference(), r.getSettlementDueDate(), r.getFinalizedAt(),
                r.getDocumentId(), r.getVersion());
    }
}
