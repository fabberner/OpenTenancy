package org.opentenancy.property;

import java.time.Clock;
import java.time.LocalDate;

import org.opentenancy.property.UnitRepository.UnitWithProperty;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Confirms the end of a subsidy binding (requirement 048, decisions 143-144): after the binding date the management
 * (permission SUBSIDY_CONFIRM) or a current owner of the unit in the portal confirms that the binding ended – the
 * apartment is then no longer subsidized – or that it was extended to a new date. One confirmation is enough.
 */
@Service
public class SubsidyEnds {

    public enum Outcome {
        ENDED,
        EXTENDED
    }

    /** What was confirmed; {@code version} of the unit as loaded. */
    public record Confirmation(Outcome outcome, LocalDate extendedUntil, String note, int version) {

        @Override
        public String toString() {
            return "Confirmation[" + outcome + ", redacted]";
        }
    }

    private final UnitRepository units;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    SubsidyEnds(UnitRepository units, ApplicationEventPublisher events, Clock clock) {
        this.units = units;
        this.events = events;
        this.clock = clock;
    }

    /** By a user of the management. */
    @Transactional
    public void confirmByStaff(long unitId, Confirmation confirmation, long userId) {
        confirm(requireUnit(unitId), confirmation, userId, null);
    }

    /** By an owner in the portal; the caller has checked that the portal user owns the unit. */
    @Transactional
    public void confirmByOwner(long unitId, Confirmation confirmation, long portalAccountId) {
        confirm(requireUnit(unitId), confirmation, null, portalAccountId);
    }

    /** The property of a unit, to check the scope of a portal user. */
    @Transactional(readOnly = true)
    public long propertyOf(long unitId) {
        return requireUnit(unitId).propertyId();
    }

    private UnitWithProperty requireUnit(long unitId) {
        return units.findWithProperty(unitId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private void confirm(UnitWithProperty found, Confirmation c, Long userId, Long portalAccountId) {
        Unit unit = found.unit();
        LocalDate today = LocalDate.now(clock);
        if (!unit.subsidyEndPending(today)) {
            throw new ConflictException(ProblemCodes.SUBSIDY_END_NOT_PENDING,
                    "The subsidy binding has not ended yet or was confirmed already.");
        }
        LocalDate bindingUntil = unit.data().subsidyBindingUntil();
        String note = c.note() == null || c.note().isBlank() ? null : c.note().strip();
        boolean changed;
        if (c.outcome() == Outcome.EXTENDED) {
            if (c.extendedUntil() == null || !c.extendedUntil().isAfter(bindingUntil)) {
                throw new FieldValidationException("extendedUntil", "AfterBindingEnd");
            }
            changed = units.extendSubsidy(unit.id(), c.version(), c.extendedUntil(), userId, portalAccountId, note);
        } else {
            changed = units.endSubsidy(unit.id(), c.version(), bindingUntil, userId, portalAccountId, note);
        }
        if (!changed) {
            throw new ConcurrentModificationException();
        }
        events.publishEvent(new SubsidyEndConfirmed(unit.id(), unit.data().name(), found.propertyId(),
                c.outcome().name(), portalAccountId));
    }
}
