package org.opentenancy.property;

import java.time.Instant;
import java.time.LocalDate;

/** A unit with its values and – for subsidized apartments – the confirmation of the end of the binding. */
record Unit(long id, UnitData data, int version, SubsidyEnd subsidyEnd, Long coverDocumentId) {

    Unit(long id, UnitData data, int version) {
        this(id, data, version, SubsidyEnd.NONE, null);
    }

    /**
     * The last confirmation of the end of a subsidy binding (requirement 048, decision 143): when the binding ended
     * (empty after an extension), when and by whom it was confirmed – a user or an owner in the portal.
     */
    record SubsidyEnd(LocalDate endedOn, Instant confirmedAt, String confirmedByUser, boolean confirmedInPortal,
            String note) {

        static final SubsidyEnd NONE = new SubsidyEnd(null, null, null, false, null);
    }

    /** The binding has passed but nobody confirmed its end yet: checks continue until then. */
    boolean subsidyEndPending(LocalDate today) {
        return data.subsidizedHousing() && data.subsidyBindingUntil() != null
                && data.subsidyBindingUntil().isBefore(today);
    }
}
