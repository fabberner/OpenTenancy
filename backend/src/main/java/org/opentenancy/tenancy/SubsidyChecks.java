package org.opentenancy.tenancy;

import static org.opentenancy.jooq.Tables.DOCUMENT;
import static org.opentenancy.jooq.Tables.LEASE;
import static org.opentenancy.jooq.Tables.LEASE_PARTY;
import static org.opentenancy.jooq.Tables.LEASE_SUBSIDY_EXEMPTION;
import static org.opentenancy.jooq.Tables.LEASE_UNIT;
import static org.opentenancy.jooq.Tables.OCCUPANCY_PERIOD;
import static org.opentenancy.jooq.Tables.UNIT;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.opentenancy.documents.DocumentValidity;
import org.opentenancy.jooq.tables.records.LeaseSubsidyExemptionRecord;
import org.opentenancy.jurisdiction.Jurisdictions;
import org.opentenancy.jurisdiction.LegalArea;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.tenancy.SubsidyCheck.Facts;
import org.opentenancy.tenancy.SubsidyCheck.SubsidizedUnit;
import org.opentenancy.tenancy.SubsidyCheck.Warning;
import org.opentenancy.tenancy.SubsidyCheck.Wbs;
import org.jooq.DSLContext;
import org.jooq.Record2;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Loads the facts of the WBS check of leases (requirement 048) and keeps the exemptions of the housing office. Reads
 * units (module {@code property}) and WBS details (module {@code documents}).
 */
@Component
public class SubsidyChecks {

    private static final String TENANT = "TENANT";

    /** The exemption of a lease by the housing office (decision 142). */
    public record Exemption(LocalDate grantedOn, String reason, Long documentId, int version) {
    }

    /** The result of the check: whether the lease has subsidized apartments, the warnings and the exemption. */
    record Result(boolean subsidized, List<Warning> warnings, Exemption exemption) {
    }

    /** A lease with warnings, for the generated task. */
    public record LeaseWarning(long leaseId, String reference, long propertyId, LocalDate checkDate) {
    }

    private final DSLContext dsl;
    private final LeaseRepository leases;
    private final DocumentValidity documents;
    private final Jurisdictions jurisdictions;
    private final Clock clock;

    SubsidyChecks(DSLContext dsl, LeaseRepository leases, DocumentValidity documents, Jurisdictions jurisdictions,
            Clock clock) {
        this.dsl = dsl;
        this.jurisdictions = jurisdictions;
        this.leases = leases;
        this.documents = documents;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    Result check(long leaseId) {
        var lease = dsl.select(LEASE.START_DATE, LEASE.CONTRACT_DATE).from(LEASE).where(LEASE.ID.eq(leaseId))
                .fetchOptional().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        List<SubsidizedUnit> units = dsl.select(UNIT.NUMBER_OF_ROOMS, UNIT.AREA_SQM, UNIT.SUBSIDY_BINDING_UNTIL)
                .from(LEASE_UNIT).join(UNIT).on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID))
                .where(LEASE_UNIT.LEASE_ID.eq(leaseId), UNIT.SUBSIDIZED_HOUSING.isTrue())
                .fetch(r -> new SubsidizedUnit(r.value1(), r.value2(), r.value3()));
        Exemption exemption = exemption(leaseId).orElse(null);
        // WBS and binding are German housing law (decision 195 ff.): no check elsewhere.
        if (units.isEmpty() || !jurisdictions.ofLease(leaseId).covers(LegalArea.SUBSIDY)) {
            return new Result(false, List.of(), exemption);
        }
        LocalDate start = lease.value1();
        LocalDate checkDate = lease.value2() != null ? lease.value2() : start;
        List<Long> tenants = dsl.select(LEASE_PARTY.CONTACT_ID).from(LEASE_PARTY)
                .where(LEASE_PARTY.LEASE_ID.eq(leaseId), LEASE_PARTY.ROLE.eq(TENANT)).fetch(LEASE_PARTY.CONTACT_ID);
        List<Wbs> wbs = documents.housingEntitlements(tenants).stream()
                .map(w -> new Wbs(w.issuedOn(), w.validUntil(), w.householdSize(), w.maxRooms(), w.maxAreaSqm()))
                .toList();
        List<Warning> warnings = SubsidyCheck.check(new Facts(units, checkDate, start, persons(leaseId, checkDate),
                wbs, exemption != null));
        return new Result(true, warnings, exemption);
    }

    /** The persons of the lease on the day: the last period starting on or before it, else the first; 0 without. */
    private int persons(long leaseId, LocalDate day) {
        List<Record2<LocalDate, Integer>> periods = dsl
                .select(OCCUPANCY_PERIOD.VALID_FROM, OCCUPANCY_PERIOD.NUMBER_OF_PERSONS)
                .from(OCCUPANCY_PERIOD).where(OCCUPANCY_PERIOD.LEASE_ID.eq(leaseId))
                .orderBy(OCCUPANCY_PERIOD.VALID_FROM).fetch();
        if (periods.isEmpty()) {
            return 0;
        }
        int persons = periods.getFirst().value2();
        for (Record2<LocalDate, Integer> p : periods) {
            if (!p.value1().isAfter(day)) {
                persons = p.value2();
            }
        }
        return persons;
    }

    /** Activated leases of subsidized apartments that have not ended and show warnings – for the task generator. */
    @Transactional(readOnly = true)
    public List<LeaseWarning> leasesWithWarnings() {
        LocalDate today = LocalDate.now(clock);
        List<LeaseWarning> result = new ArrayList<>();
        dsl.selectDistinct(LEASE.ID, LEASE.REFERENCE, LEASE.PROPERTY_ID, LEASE.START_DATE, LEASE.CONTRACT_DATE)
                .from(LEASE).join(LEASE_UNIT).on(LEASE_UNIT.LEASE_ID.eq(LEASE.ID))
                .join(UNIT).on(UNIT.ID.eq(LEASE_UNIT.UNIT_ID))
                .where(UNIT.SUBSIDIZED_HOUSING.isTrue(), LEASE.ACTIVATED_AT.isNotNull(),
                        LEASE.END_DATE.isNull().or(LEASE.END_DATE.ge(today)))
                .fetch()
                .forEach(r -> {
                    if (!check(r.value1()).warnings().isEmpty()) {
                        result.add(new LeaseWarning(r.value1(), r.value2() == null ? "#" + r.value1() : r.value2(),
                                r.value3(), r.value5() != null ? r.value5() : r.value4()));
                    }
                });
        return result;
    }

    /** IDs of the leases among {@code leaseIds} with warnings, for the warning icon of the lease list. */
    @Transactional(readOnly = true)
    List<Long> withWarnings(List<Long> leaseIds) {
        return leaseIds.stream().filter(id -> !check(id).warnings().isEmpty()).toList();
    }

    Optional<Exemption> exemption(long leaseId) {
        return dsl.selectFrom(LEASE_SUBSIDY_EXEMPTION).where(LEASE_SUBSIDY_EXEMPTION.LEASE_ID.eq(leaseId))
                .fetchOptional(r -> new Exemption(r.getGrantedOn(), r.getReason(), r.getDocumentId(), r.getVersion()));
    }

    @Transactional
    Exemption saveExemption(long leaseId, LocalDate grantedOn, String reason, Long documentId, Integer version) {
        requireChangeable(leaseId);
        if (documentId != null && !dsl.fetchExists(DOCUMENT, DOCUMENT.ID.eq(documentId))) {
            throw new FieldValidationException("documentId", "DocumentExists");
        }
        LeaseSubsidyExemptionRecord existing = dsl.selectFrom(LEASE_SUBSIDY_EXEMPTION)
                .where(LEASE_SUBSIDY_EXEMPTION.LEASE_ID.eq(leaseId)).fetchOne();
        if (existing == null) {
            dsl.insertInto(LEASE_SUBSIDY_EXEMPTION).set(LEASE_SUBSIDY_EXEMPTION.LEASE_ID, leaseId)
                    .set(LEASE_SUBSIDY_EXEMPTION.GRANTED_ON, grantedOn).set(LEASE_SUBSIDY_EXEMPTION.REASON, reason)
                    .set(LEASE_SUBSIDY_EXEMPTION.DOCUMENT_ID, documentId).execute();
        } else if (version == null || !version.equals(existing.getVersion()) || dsl.update(LEASE_SUBSIDY_EXEMPTION)
                .set(LEASE_SUBSIDY_EXEMPTION.GRANTED_ON, grantedOn).set(LEASE_SUBSIDY_EXEMPTION.REASON, reason)
                .set(LEASE_SUBSIDY_EXEMPTION.DOCUMENT_ID, documentId)
                .where(LEASE_SUBSIDY_EXEMPTION.LEASE_ID.eq(leaseId), LEASE_SUBSIDY_EXEMPTION.VERSION.eq(version))
                .execute() != 1) {
            throw new ConcurrentModificationException();
        }
        return exemption(leaseId).orElseThrow();
    }

    @Transactional
    void deleteExemption(long leaseId, int version) {
        requireChangeable(leaseId);
        if (dsl.deleteFrom(LEASE_SUBSIDY_EXEMPTION).where(LEASE_SUBSIDY_EXEMPTION.LEASE_ID.eq(leaseId),
                LEASE_SUBSIDY_EXEMPTION.VERSION.eq(version)).execute() != 1) {
            throw new ConcurrentModificationException();
        }
    }

    private void requireChangeable(long leaseId) {
        leases.lock(leaseId);
        Lease lease = leases.find(leaseId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (lease.propertyArchived()) {
            throw new ConflictException(ProblemCodes.PROPERTY_ARCHIVED,
                    "The property is archived. Restore it before changing it.");
        }
    }
}
