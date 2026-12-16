package org.opentenancy.tenancy;

import java.time.LocalDate;
import java.util.List;

import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.request.Approval;
import org.opentenancy.shared.request.Payloads;
import org.opentenancy.shared.request.RequestObject;
import org.opentenancy.shared.request.RequestResult;
import org.opentenancy.shared.request.RequestType;
import org.opentenancy.shared.request.RequestTypeHandler;
import org.opentenancy.shared.request.Requester;
import org.opentenancy.shared.validation.PersonName;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * A co-resident moves in or out (requirement 061, decisions 174, 175): name, relationship and date, no date of birth.
 * Approval records the person and changes the number of persons from the date; persons other than spouse, registered
 * partner or child get a permission letter (§ 540 BGB).
 *
 * <p>Data: {@code {"event": "MOVE_IN", "firstName": "…", "lastName": "…", "relationship": "PARTNER",
 * "date": "2027-07-01"}} or {@code {"event": "MOVE_OUT", "occupantId": 4, "date": "2027-09-30"}}.
 */
@Component
class CoResidentRequestHandler implements RequestTypeHandler {

    static final List<String> RELATIONSHIPS = List.of("SPOUSE", "PARTNER", "CHILD", "RELATIVE", "OTHER");

    private final OccupantService occupants;
    private final LeaseOccupantRepository repository;

    CoResidentRequestHandler(OccupantService occupants, LeaseOccupantRepository repository) {
        this.occupants = occupants;
        this.repository = repository;
    }

    @Override
    public RequestType type() {
        return RequestType.CO_RESIDENT;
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
        String event = Payloads.choice(payload, "event", List.of("MOVE_IN", "MOVE_OUT"), true);
        LocalDate date = Payloads.date(payload, "date", true);
        ObjectNode stored = JsonNodeFactory.instance.objectNode();
        stored.put("event", event);
        stored.put("date", date.toString());
        if ("MOVE_IN".equals(event)) {
            String firstName = name(payload, "firstName");
            String lastName = name(payload, "lastName");
            String relationship = Payloads.choice(payload, "relationship", RELATIONSHIPS, true);
            stored.put("firstName", firstName);
            stored.put("lastName", lastName);
            stored.put("relationship", relationship);
            stored.put("needsPermission", OccupantService.NEEDS_PERMISSION.contains(relationship));
        } else {
            long occupantId = Payloads.id(payload, "occupantId", true);
            LeaseOccupantRepository.Occupant occupant = repository.occupant(object.leaseId(), occupantId)
                    .filter(o -> o.movedOutOn() == null)
                    .orElseThrow(() -> new FieldValidationException("payload.occupantId", "CurrentOccupant"));
            stored.put("occupantId", occupantId);
            stored.put("firstName", occupant.firstName());
            stored.put("lastName", occupant.lastName());
            stored.put("version", occupant.version());
        }
        return stored;
    }

    @Override
    public RequestResult approve(Approval approval) {
        JsonNode p = approval.payload();
        long leaseId = approval.object().leaseId();
        LocalDate date = LocalDate.parse(p.get("date").asString());
        if ("MOVE_IN".equals(p.get("event").asString())) {
            long id = occupants.moveIn(leaseId, p.get("firstName").asString(), p.get("lastName").asString(),
                    p.get("relationship").asString(), date, approval.requestId());
            return new RequestResult("OCCUPANT", id);
        }
        long occupantId = p.get("occupantId").asLong();
        int version = repository.occupant(leaseId, occupantId).map(LeaseOccupantRepository.Occupant::version)
                .orElseThrow(() -> new FieldValidationException("payload.occupantId", "CurrentOccupant"));
        occupants.moveOut(leaseId, occupantId, version, date);
        return new RequestResult("OCCUPANT", occupantId);
    }

    private static String name(JsonNode payload, String field) {
        String value = Payloads.text(payload, field, 100, true);
        if (!value.matches(PersonName.REGEXP)) {
            throw new FieldValidationException("payload." + field, "PersonName");
        }
        return value;
    }
}
