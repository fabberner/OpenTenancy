package org.opentenancy.tenancy;

import static org.opentenancy.jooq.Tables.LEASE_OCCUPANT;
import static org.opentenancy.jooq.Tables.LEASE_PERMISSION;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

/** Co-residents and permissions of leases (requirement 061). */
@Repository
class LeaseOccupantRepository {

    private final DSLContext dsl;

    LeaseOccupantRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    /** A person living in the dwelling without being a party of the lease. Personal data. */
    record Occupant(long id, long leaseId, String firstName, String lastName, String relationship,
            LocalDate movedInOn, LocalDate movedOutOn, Long portalRequestId, int version) {

        String name() {
            return firstName + " " + lastName;
        }

        boolean livesThereOn(LocalDate day) {
            return !movedInOn.isAfter(day) && (movedOutOn == null || !movedOutOn.isBefore(day));
        }

        @Override
        public String toString() {
            return "Occupant[id=" + id + ", redacted]";
        }
    }

    /** A permission or refusal of the landlord. Personal data. */
    record Permission(long id, long leaseId, String kind, String persons, String scope, LocalDate validFrom,
            LocalDate validTo, String conditions, String surchargeNote, String decision, String reason,
            Long documentId, Long portalRequestId) {

        @Override
        public String toString() {
            return "Permission[id=" + id + ", kind=" + kind + ", redacted]";
        }
    }

    List<Occupant> occupants(long leaseId) {
        return dsl.selectFrom(LEASE_OCCUPANT).where(LEASE_OCCUPANT.LEASE_ID.eq(leaseId))
                .orderBy(LEASE_OCCUPANT.MOVED_IN_ON, LEASE_OCCUPANT.ID)
                .fetch(r -> new Occupant(r.getId(), r.getLeaseId(), r.getFirstName(), r.getLastName(),
                        r.getRelationship(), r.getMovedInOn(), r.getMovedOutOn(), r.getPortalRequestId(),
                        r.getVersion()));
    }

    Optional<Occupant> occupant(long leaseId, long id) {
        return occupants(leaseId).stream().filter(o -> o.id() == id).findFirst();
    }

    long insertOccupant(long leaseId, String firstName, String lastName, String relationship, LocalDate movedInOn,
            Long portalRequestId) {
        return dsl.insertInto(LEASE_OCCUPANT)
                .set(LEASE_OCCUPANT.LEASE_ID, leaseId)
                .set(LEASE_OCCUPANT.FIRST_NAME, firstName)
                .set(LEASE_OCCUPANT.LAST_NAME, lastName)
                .set(LEASE_OCCUPANT.RELATIONSHIP, relationship)
                .set(LEASE_OCCUPANT.MOVED_IN_ON, movedInOn)
                .set(LEASE_OCCUPANT.PORTAL_REQUEST_ID, portalRequestId)
                .returning(LEASE_OCCUPANT.ID).fetchSingle(LEASE_OCCUPANT.ID);
    }

    boolean moveOut(long id, int version, LocalDate movedOutOn) {
        return dsl.update(LEASE_OCCUPANT).set(LEASE_OCCUPANT.MOVED_OUT_ON, movedOutOn)
                .where(LEASE_OCCUPANT.ID.eq(id), LEASE_OCCUPANT.VERSION.eq(version)).execute() == 1;
    }

    List<Permission> permissions(long leaseId) {
        return dsl.selectFrom(LEASE_PERMISSION).where(LEASE_PERMISSION.LEASE_ID.eq(leaseId))
                .orderBy(LEASE_PERMISSION.VALID_FROM.desc(), LEASE_PERMISSION.ID.desc())
                .fetch(r -> new Permission(r.getId(), r.getLeaseId(), r.getKind(), r.getPersons(), r.getScope(),
                        r.getValidFrom(), r.getValidTo(), r.getConditions(), r.getSurchargeNote(), r.getDecision(),
                        r.getReason(),
                        r.getDocumentId(), r.getPortalRequestId()));
    }

    long insertPermission(long leaseId, String kind, String persons, String scope, LocalDate validFrom,
            LocalDate validTo, String conditions, String surchargeNote, String decision, String reason,
            Long documentId, Long portalRequestId) {
        return dsl.insertInto(LEASE_PERMISSION)
                .set(LEASE_PERMISSION.LEASE_ID, leaseId)
                .set(LEASE_PERMISSION.KIND, kind)
                .set(LEASE_PERMISSION.PERSONS, persons)
                .set(LEASE_PERMISSION.SCOPE, scope)
                .set(LEASE_PERMISSION.VALID_FROM, validFrom)
                .set(LEASE_PERMISSION.VALID_TO, validTo)
                .set(LEASE_PERMISSION.CONDITIONS, conditions)
                .set(LEASE_PERMISSION.SURCHARGE_NOTE, surchargeNote)
                .set(LEASE_PERMISSION.DECISION, decision)
                .set(LEASE_PERMISSION.REASON, reason)
                .set(LEASE_PERMISSION.DOCUMENT_ID, documentId)
                .set(LEASE_PERMISSION.PORTAL_REQUEST_ID, portalRequestId)
                .returning(LEASE_PERMISSION.ID).fetchSingle(LEASE_PERMISSION.ID);
    }
}
