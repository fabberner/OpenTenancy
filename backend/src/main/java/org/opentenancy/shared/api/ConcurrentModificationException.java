package org.opentenancy.shared.api;

/**
 * The version sent by the client does not match the stored version (ADR-013): someone else saved
 * the record in the meantime. Answered with 409 and code {@link ProblemCodes#CONCURRENT_MODIFICATION}.
 */
public class ConcurrentModificationException extends ConflictException {

    public ConcurrentModificationException() {
        super(ProblemCodes.CONCURRENT_MODIFICATION,
                "The record was changed in the meantime. Reload it and apply the changes again.");
    }
}
