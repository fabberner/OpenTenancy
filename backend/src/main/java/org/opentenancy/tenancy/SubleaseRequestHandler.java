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
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * Sublease permission (§§ 540, 553 BGB, requirement 061, decision 176): a legal declaration of the landlord, decided
 * by administrators and property managers only. Approval writes the permission letter (with optional conditions),
 * rejection the refusal letter with the reason; both are stored on the lease.
 *
 * <p>Data: {@code {"scope": "PART", "persons": "Ana Lima", "from": "2027-09-01", "to": "2028-08-31",
 * "reason": "…", "furnished": true, "rent": "350"}}; decision: {@code {"conditions": "…"}}.
 */
@Component
class SubleaseRequestHandler implements RequestTypeHandler {

    private final OccupantService occupants;

    SubleaseRequestHandler(OccupantService occupants) {
        this.occupants = occupants;
    }

    @Override
    public RequestType type() {
        return RequestType.SUBLEASE;
    }

    @Override
    public boolean allowedFor(Requester requester) {
        return requester.tenant();
    }

    @Override
    public boolean legalDeclaration() {
        return true;
    }

    @Override
    public JsonNode validate(Requester requester, RequestObject object, JsonNode payload) {
        if (object.leaseId() == null) {
            throw new FieldValidationException("leaseId", "NotNull");
        }
        LocalDate from = Payloads.date(payload, "from", true);
        LocalDate to = Payloads.date(payload, "to", false);
        if (to != null && to.isBefore(from)) {
            throw new FieldValidationException("payload.to", "NotBeforeFrom");
        }
        ObjectNode stored = JsonNodeFactory.instance.objectNode();
        stored.put("scope", Payloads.choice(payload, "scope", List.of("PART", "WHOLE"), true));
        stored.put("persons", Payloads.text(payload, "persons", 500, true));
        stored.put("from", from.toString());
        if (to != null) {
            stored.put("to", to.toString());
        }
        stored.put("reason", Payloads.text(payload, "reason", 2000, true));
        stored.put("furnished", Payloads.flag(payload, "furnished"));
        String rent = Payloads.text(payload, "rent", 20, false);
        if (rent != null) {
            stored.put("rent", rent);
        }
        return stored;
    }

    @Override
    public RequestResult approve(Approval approval) {
        String conditions = Payloads.text(approval.decision(), "conditions", 2000, false);
        String surchargeNote = Payloads.text(approval.decision(), "surchargeNote", 500, false);
        return new RequestResult("PERMISSION", decide(approval, true, conditions, surchargeNote, null));
    }

    @Override
    public RequestResult reject(Approval rejection) {
        String reason = Payloads.text(rejection.decision(), "answer", 4000, true);
        return new RequestResult("PERMISSION", decide(rejection, false, null, null, reason));
    }

    private long decide(Approval approval, boolean granted, String conditions, String surchargeNote,
            String reason) {
        JsonNode p = approval.payload();
        return occupants.decideSublease(approval.object().leaseId(), granted, p.get("persons").asString(),
                p.get("scope").asString(), LocalDate.parse(p.get("from").asString()),
                p.has("to") ? LocalDate.parse(p.get("to").asString()) : null, conditions, surchargeNote, reason,
                approval.requestId());
    }
}
