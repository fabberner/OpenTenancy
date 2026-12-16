package org.opentenancy.accounting;

import static org.opentenancy.jooq.Tables.OWNER_STATEMENT;
import static org.opentenancy.jooq.Tables.OWNER_STATEMENT_SHARE;
import static org.opentenancy.jooq.Tables.PROPERTY;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.jooq.DSLContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Final owner statements of an owner for the owner portal (requirements 023, 032). Requires the tenant bound. */
@Component
public class PortalOwnerStatements {

    private final DSLContext dsl;
    private final OwnerStatementService statements;

    PortalOwnerStatements(DSLContext dsl, OwnerStatementService statements) {
        this.dsl = dsl;
        this.statements = statements;
    }

    /** An owner's share of a final owner statement. */
    public record PortalOwnerStatement(long statementId, long shareId, long propertyId, String propertyName,
            LocalDate periodFrom, LocalDate periodTo, BigDecimal closingBalance) {
    }

    @Transactional(readOnly = true)
    public List<PortalOwnerStatement> finals(long contactId) {
        return dsl.select(OWNER_STATEMENT.ID, OWNER_STATEMENT_SHARE.ID, OWNER_STATEMENT.PROPERTY_ID, PROPERTY.NAME,
                        OWNER_STATEMENT.PERIOD_FROM, OWNER_STATEMENT.PERIOD_TO, OWNER_STATEMENT_SHARE.CLOSING_BALANCE)
                .from(OWNER_STATEMENT_SHARE)
                .join(OWNER_STATEMENT).on(OWNER_STATEMENT.ID.eq(OWNER_STATEMENT_SHARE.STATEMENT_ID))
                .join(PROPERTY).on(PROPERTY.ID.eq(OWNER_STATEMENT.PROPERTY_ID))
                .where(OWNER_STATEMENT_SHARE.OWNER_CONTACT_ID.eq(contactId), OWNER_STATEMENT.STATUS.eq("FINAL"))
                .orderBy(OWNER_STATEMENT.PERIOD_TO.desc(), OWNER_STATEMENT.ID.desc())
                .fetch(r -> new PortalOwnerStatement(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(),
                        r.value6(), r.value7()));
    }

    /** The letter with owner report of the owner's share of a final statement; empty if it is not theirs. */
    @Transactional
    public Optional<byte[]> letter(long shareId, long contactId) {
        return finals(contactId).stream().filter(s -> s.shareId() == shareId).findFirst()
                .map(s -> statements.letter(s.statementId(), s.shareId()));
    }
}
