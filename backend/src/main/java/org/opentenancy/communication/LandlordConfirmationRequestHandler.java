package org.opentenancy.communication;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.request.Approval;
import org.opentenancy.shared.request.Payloads;
import org.opentenancy.shared.request.RequestObject;
import org.opentenancy.shared.request.RequestResult;
import org.opentenancy.shared.request.RequestType;
import org.opentenancy.shared.request.RequestTypeHandler;
import org.opentenancy.shared.request.Requester;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * A tenant asks for the landlord confirmation (§ 19 BMG, requirement 061, decision 177): move-in or move-out, the
 * date and the persons to name (tenants and recorded co-residents). Approval creates and shares the confirmation.
 *
 * <p>Data: {@code {"event": "MOVE_IN", "date": "2027-03-01", "persons": ["Jonas Schulz", "Mia Schulz"]}}.
 */
@Component
class LandlordConfirmationRequestHandler implements RequestTypeHandler {

    private final LandlordConfirmations confirmations;

    LandlordConfirmationRequestHandler(LandlordConfirmations confirmations) {
        this.confirmations = confirmations;
    }

    @Override
    public RequestType type() {
        return RequestType.LANDLORD_CONFIRMATION;
    }

    @Override
    public boolean allowedFor(Requester requester) {
        return requester.tenant();
    }

    @Override
    public JsonNode validate(Requester requester, RequestObject object, JsonNode payload) {
        if (object.leaseId() == null) {
            throw new FieldValidationException("leaseId", "NotNull");
        }
        confirmations.requireGermany(object.leaseId());
        String event = Payloads.choice(payload, "event", LandlordConfirmations.EVENTS, true);
        LocalDate date = Payloads.date(payload, "date", true);
        List<String> persons = persons(payload);
        if (persons.isEmpty() || !confirmations.persons(object.leaseId(), date).containsAll(persons)) {
            throw new FieldValidationException("payload.persons", "PersonOfLease");
        }
        ObjectNode stored = JsonNodeFactory.instance.objectNode();
        stored.put("event", event);
        stored.put("date", date.toString());
        ArrayNode list = stored.putArray("persons");
        persons.forEach(list::add);
        return stored;
    }

    @Override
    public RequestResult approve(Approval approval) {
        JsonNode p = approval.payload();
        long document = confirmations.create(approval.object().leaseId(), p.get("event").asString(),
                LocalDate.parse(p.get("date").asString()), persons(p));
        return new RequestResult("DOCUMENT", document);
    }

    private static List<String> persons(JsonNode payload) {
        JsonNode node = payload == null ? null : payload.get("persons");
        List<String> persons = new ArrayList<>();
        if (node != null && node.isArray()) {
            node.forEach(n -> persons.add(n.asString().strip()));
        }
        return persons;
    }
}
