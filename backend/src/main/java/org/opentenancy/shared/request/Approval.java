package org.opentenancy.shared.request;

import tools.jackson.databind.JsonNode;

/**
 * An approval to carry out: the stored request, the decision data of the reviewer (type-specific, may be empty) and
 * the deciding user. Payloads hold personal data.
 */
public record Approval(long requestId, long contactId, RequestObject object, JsonNode payload, JsonNode decision,
        long userId) {

    @Override
    public String toString() {
        return "Approval[requestId=" + requestId + ", redacted]";
    }
}
