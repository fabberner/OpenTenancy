package org.opentenancy.portal;

import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.request.Approval;
import org.opentenancy.shared.request.RequestObject;
import org.opentenancy.shared.request.RequestResult;
import org.opentenancy.shared.request.RequestType;
import org.opentenancy.shared.request.RequestTypeHandler;
import org.opentenancy.shared.request.Requester;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * "Other request" (requirement 059): free text for anything without its own type, also the former message to the
 * management from the profile. Approving means "done"; the answer is the result.
 */
@Component
class OtherRequestHandler implements RequestTypeHandler {

    private static final int MAX_TEXT = 4000;

    @Override
    public RequestType type() {
        return RequestType.OTHER;
    }

    @Override
    public boolean allowedFor(Requester requester) {
        return requester.tenant() || requester.owner();
    }

    @Override
    public JsonNode validate(Requester requester, RequestObject object, JsonNode payload) {
        JsonNode value = payload == null ? null : payload.get("text");
        String text = value == null || !value.isString() ? "" : value.asString().strip();
        if (text.isEmpty()) {
            throw new FieldValidationException("payload.text", "NotBlank");
        }
        if (text.length() > MAX_TEXT) {
            throw new FieldValidationException("payload.text", "Size");
        }
        ObjectNode stored = JsonNodeFactory.instance.objectNode();
        stored.put("text", text);
        return stored;
    }

    @Override
    public RequestResult approve(Approval approval) {
        return null;
    }
}
