package org.opentenancy.condominium;

import static org.opentenancy.jooq.Tables.CHARGE;
import static org.opentenancy.jooq.Tables.COMMUNITY;
import static org.opentenancy.jooq.Tables.PAYMENT;
import static org.opentenancy.jooq.Tables.UNIT_ACCOUNT;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import org.opentenancy.accounting.UnitAccountLedger;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.ProblemCodes;
import org.jooq.DSLContext;
import org.jooq.Record1;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The unit accounts of a WEG at a sale (requirement 063, decision 106): the seller's account ends the day before the
 * transfer, the buyer's starts on it, arrears stay on the seller's account. Undoing a sale removes the new account
 * again while it has no bookings.
 */
@Component
public class UnitAccountChanges {

    /** The WEG of a property, with its setting for the administrator's consent (§ 12 WEG). */
    public record CommunityInfo(long id, boolean saleConsentRequired) {
    }

    /** The account of a unit valid on the day before the transfer, with its open amount up to then. */
    public record SellerAccount(long id, String reference, BigDecimal openAtTransfer) {
    }

    private final DSLContext dsl;
    private final CondominiumRepository repository;
    private final UnitAccountLedger ledger;

    UnitAccountChanges(DSLContext dsl, CondominiumRepository repository, UnitAccountLedger ledger) {
        this.dsl = dsl;
        this.repository = repository;
        this.ledger = ledger;
    }

    @Transactional(readOnly = true)
    public Optional<CommunityInfo> community(long propertyId) {
        return dsl.select(COMMUNITY.ID, COMMUNITY.SALE_CONSENT_REQUIRED).from(COMMUNITY)
                .where(COMMUNITY.PROPERTY_ID.eq(propertyId))
                .fetchOptional(r -> new CommunityInfo(r.value1(), r.value2()));
    }

    /** The seller's account of the unit at the transfer, if the unit has one. */
    @Transactional(readOnly = true)
    public Optional<SellerAccount> sellerAccount(long unitId, LocalDate transfer) {
        LocalDate last = transfer.minusDays(1);
        return dsl.select(UNIT_ACCOUNT.ID, UNIT_ACCOUNT.REFERENCE).from(UNIT_ACCOUNT)
                .where(UNIT_ACCOUNT.UNIT_ID.eq(unitId), UNIT_ACCOUNT.VALID_FROM.le(last),
                        UNIT_ACCOUNT.VALID_TO.isNull().or(UNIT_ACCOUNT.VALID_TO.ge(last)))
                .fetchOptional(r -> new SellerAccount(r.value1(), r.value2(), ledger.openUpTo(r.value1(), last)));
    }

    /**
     * Splits the unit's account at the transfer (decision 106); false if the unit has no account or its account
     * starts on or after the transfer.
     */
    @Transactional
    public boolean split(long communityId, long unitId, LocalDate transfer) {
        var last = repository.lastAccount(unitId);
        if (last.isEmpty() || !transfer.isAfter(last.get().validFrom())
                || (last.get().validTo() != null && last.get().validTo().isBefore(transfer))) {
            return false;
        }
        repository.endUnitAccount(last.get().id(), transfer.minusDays(1));
        repository.insertUnitAccount(communityId, unitId, transfer);
        return true;
    }

    /** Undoes a split: the buyer's account goes if it has no bookings, the seller's is open again. */
    @Transactional
    public void undoSplit(long unitId, LocalDate transfer) {
        Optional<Long> buyer = dsl.select(UNIT_ACCOUNT.ID).from(UNIT_ACCOUNT)
                .where(UNIT_ACCOUNT.UNIT_ID.eq(unitId), UNIT_ACCOUNT.VALID_FROM.eq(transfer))
                .fetchOptional(Record1::value1);
        if (buyer.isEmpty()) {
            return;
        }
        if (dsl.fetchExists(CHARGE, CHARGE.UNIT_ACCOUNT_ID.eq(buyer.get()))
                || dsl.fetchExists(PAYMENT, PAYMENT.UNIT_ACCOUNT_ID.eq(buyer.get()))) {
            throw new ConflictException(ProblemCodes.SALE_NOT_UNDOABLE,
                    "The buyer's unit account has bookings; the sale cannot be undone.");
        }
        dsl.deleteFrom(UNIT_ACCOUNT).where(UNIT_ACCOUNT.ID.eq(buyer.get())).execute();
        dsl.update(UNIT_ACCOUNT).setNull(UNIT_ACCOUNT.VALID_TO)
                .where(UNIT_ACCOUNT.UNIT_ID.eq(unitId), UNIT_ACCOUNT.VALID_TO.eq(transfer.minusDays(1))).execute();
    }
}
