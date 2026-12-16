package org.opentenancy.documents;

import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.HOUSING_ENTITLEMENT;
import static org.opentenancy.jooq.Tables.LEASE;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Validity of documents for other modules (requirement 047): renewals of energy certificates and insurance policies
 * for the task generator, and the housing entitlement certificates (WBS) of contacts for the check of subsidized
 * housing (requirement 048). Read-only.
 */
@Component
public class DocumentValidity {

    /** A document of a property (or its unit or lease) that has to be renewed. */
    public record Renewal(long documentId, String fileName, long propertyId, Long unitId, Long leaseId,
            LocalDate validUntil) {
    }

    /** The details of a WBS (decision 139); sensitive, never logged. */
    public record HousingEntitlement(long documentId, long contactId, LocalDate issuedOn, LocalDate validUntil,
            int householdSize, BigDecimal maxRooms, BigDecimal maxAreaSqm) {

        @Override
        public String toString() {
            return "HousingEntitlement[documentId=" + documentId + ", redacted]";
        }
    }

    private final DSLContext dsl;

    DocumentValidity(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** Energy certificates and insurance policies with a validity, of properties, units or leases. */
    @Transactional(readOnly = true)
    public List<Renewal> renewals() {
        Field<Long> property = DSL.coalesce(DOCUMENT.PROPERTY_ID, LEASE.PROPERTY_ID);
        return dsl.select(DOCUMENT.ID, DOCUMENT.FILE_NAME, property, DOCUMENT.UNIT_ID, DOCUMENT.LEASE_ID,
                        DOCUMENT.VALID_UNTIL)
                .from(DOCUMENT)
                .leftJoin(LEASE).on(LEASE.ID.eq(DOCUMENT.LEASE_ID))
                .where(DOCUMENT.VALID_UNTIL.isNotNull(), property.isNotNull(),
                        DOCUMENT.CATEGORY.in(DocumentCategory.ENERGY_CERTIFICATE.name(),
                                DocumentCategory.INSURANCE.name()))
                .fetch(r -> new Renewal(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6()));
    }

    /** The WBS of the contacts (any validity). */
    @Transactional(readOnly = true)
    public List<HousingEntitlement> housingEntitlements(Collection<Long> contactIds) {
        if (contactIds.isEmpty()) {
            return List.of();
        }
        return dsl.selectFrom(HOUSING_ENTITLEMENT)
                .where(HOUSING_ENTITLEMENT.CONTACT_ID.in(contactIds))
                .fetch(r -> new HousingEntitlement(r.getDocumentId(), r.getContactId(), r.getIssuedOn(),
                        r.getValidUntil(), r.getHouseholdSize(), r.getMaxRooms(), r.getMaxAreaSqm()));
    }
}
