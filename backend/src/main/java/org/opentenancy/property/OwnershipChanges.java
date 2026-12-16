package org.opentenancy.property;

import static org.opentenancy.jooq.Tables.CONTACT;
import static org.opentenancy.jooq.Tables.OWNERSHIP;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.jooq.DSLContext;
import org.jooq.Record;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Changes of ownerships for a sale (requirement 063): the sales module ends the seller's ownership, creates the
 * buyers' and the seller's remaining one, and restores them when the sale is undone. The share check of decision 13
 * stays a warning; overlaps of the same owner and scope are refused as in the ownership form.
 */
@Component
public class OwnershipChanges {

    /** An ownership of a property (unitId null) or a unit; the owner's name is personal data. */
    public record OwnershipRow(long id, long propertyId, Long unitId, long ownerContactId, String ownerName,
            int shareNumerator, int shareDenominator, LocalDate validFrom, LocalDate validTo) {

        /** Valid on the day. */
        public boolean validOn(LocalDate day) {
            return (validFrom == null || !validFrom.isAfter(day)) && (validTo == null || !validTo.isBefore(day));
        }

        @Override
        public String toString() {
            return "OwnershipRow[id=" + id + ", redacted]";
        }
    }

    private final DSLContext dsl;
    private final OwnershipRepository ownerships;
    private final PropertyAccess access;

    OwnershipChanges(DSLContext dsl, OwnershipRepository ownerships, PropertyAccess access) {
        this.dsl = dsl;
        this.ownerships = ownerships;
        this.access = access;
    }

    /** Throws if the property does not exist or is archived; locks its ownerships against parallel changes. */
    @Transactional
    public void lockChangeable(long propertyId) {
        access.requireChangeable(propertyId);
        ownerships.lockProperty(propertyId);
    }

    /** All ownerships of the property, of every scope and time. */
    @Transactional(readOnly = true)
    public List<OwnershipRow> ofProperty(long propertyId) {
        return dsl.select(OWNERSHIP.fields()).select(CONTACT.DISPLAY_NAME).from(OWNERSHIP)
                .join(CONTACT).on(CONTACT.ID.eq(OWNERSHIP.OWNER_CONTACT_ID))
                .where(OWNERSHIP.PROPERTY_ID.eq(propertyId)).orderBy(OWNERSHIP.ID)
                .fetch(OwnershipChanges::row);
    }

    @Transactional(readOnly = true)
    public Optional<OwnershipRow> find(long ownershipId) {
        return dsl.select(OWNERSHIP.fields()).select(CONTACT.DISPLAY_NAME).from(OWNERSHIP)
                .join(CONTACT).on(CONTACT.ID.eq(OWNERSHIP.OWNER_CONTACT_ID))
                .where(OWNERSHIP.ID.eq(ownershipId)).fetchOptional(OwnershipChanges::row);
    }

    /** A new ownership; refused (validFrom NoOverlap) if the owner already owns the scope in the period. */
    @Transactional
    public long create(long propertyId, Long unitId, long ownerContactId, int shareNumerator, int shareDenominator,
            LocalDate validFrom, LocalDate validTo) {
        OwnershipData data = new OwnershipData(unitId, ownerContactId, shareNumerator, shareDenominator, validFrom,
                validTo);
        if (ownerships.overlaps(propertyId, data, null)) {
            throw new org.opentenancy.shared.api.FieldValidationException("buyers", "NoOverlap");
        }
        return ownerships.insert(propertyId, data);
    }

    @Transactional
    public void setValidTo(long ownershipId, LocalDate validTo) {
        dsl.update(OWNERSHIP).set(OWNERSHIP.VALID_TO, validTo).where(OWNERSHIP.ID.eq(ownershipId)).execute();
    }

    @Transactional
    public void delete(long ownershipId) {
        dsl.deleteFrom(OWNERSHIP).where(OWNERSHIP.ID.eq(ownershipId)).execute();
    }

    private static OwnershipRow row(Record r) {
        return new OwnershipRow(r.get(OWNERSHIP.ID), r.get(OWNERSHIP.PROPERTY_ID), r.get(OWNERSHIP.UNIT_ID),
                r.get(OWNERSHIP.OWNER_CONTACT_ID), r.get(CONTACT.DISPLAY_NAME), r.get(OWNERSHIP.SHARE_NUMERATOR),
                r.get(OWNERSHIP.SHARE_DENOMINATOR), r.get(OWNERSHIP.VALID_FROM), r.get(OWNERSHIP.VALID_TO));
    }
}
