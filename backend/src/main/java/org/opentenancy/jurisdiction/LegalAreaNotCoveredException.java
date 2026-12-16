package org.opentenancy.jurisdiction;

import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.ProblemCodes;

/** A function needs legal rules that are not implemented for the property's jurisdiction (requirement 064). */
public class LegalAreaNotCoveredException extends ConflictException {

    public LegalAreaNotCoveredException(Jurisdiction jurisdiction, LegalArea area) {
        super(ProblemCodes.LEGAL_AREA_NOT_COVERED,
                "The legal rules of " + area + " are not implemented for " + jurisdiction + ".");
        getBody().setProperty("jurisdiction", jurisdiction.name());
        getBody().setProperty("area", area.name());
    }
}
