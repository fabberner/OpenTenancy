package org.opentenancy.shared.request;

import tools.jackson.databind.JsonNode;

/**
 * One request type (ADR-029), implemented in the module that owns its effect. The portal module stores the request,
 * runs the status rules and calls the handler: on submission to check the data, and on approval to carry out the
 * effect in the same transaction. Handlers throw {@code FieldValidationException} or {@code ConflictException} for
 * invalid data.
 */
public interface RequestTypeHandler {

    RequestType type();

    /** Whether the requester may use the type (decision 168). */
    boolean allowedFor(Requester requester);

    /** Checks the data entered in the portal and returns what is stored. */
    JsonNode validate(Requester requester, RequestObject object, JsonNode payload);

    /** Only users who may give legal declarations decide this type (decision 171). */
    default boolean legalDeclaration() {
        return false;
    }

    /** Carries out the approval; the data is checked again, because it may have changed since submission. */
    RequestResult approve(Approval approval);

    /**
     * Carries out a rejection where it has an effect, e.g. the refusal letter of a sublease (requirement 061); the
     * decision data holds the reason given as answer under {@code "answer"}. Nothing by default.
     */
    default RequestResult reject(Approval rejection) {
        return null;
    }
}
