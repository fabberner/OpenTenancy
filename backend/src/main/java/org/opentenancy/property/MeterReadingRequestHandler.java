package org.opentenancy.property;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.opentenancy.documents.RequestAttachments;
import org.opentenancy.property.MeterRepository.MeterView;
import org.opentenancy.property.TenantMeters.Plausibility;
import org.opentenancy.property.TenantMeters.TenantMeter;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.request.Approval;
import org.opentenancy.shared.request.RequestObject;
import org.opentenancy.shared.request.RequestResult;
import org.opentenancy.shared.request.RequestType;
import org.opentenancy.shared.request.RequestTypeHandler;
import org.opentenancy.shared.request.Requester;
import org.opentenancy.shared.text.Decimals;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * Meter readings reported by a tenant (requirement 060, decisions 179-182). The data holds, per meter, the reported
 * date and value, the plausibility at submission and the photo; approving stores a reading per approved meter with
 * reader type TENANT_PORTAL, the photo moved to the unit's gallery, optionally with a corrected value.
 *
 * <p>Data: {@code {"readingRequestId": 3, "readings": [{"meterId": 7, "readingDate": "2027-06-30",
 * "value": "1075.500", "confirmed": true, "photoDocumentId": 12}]}}. Decision (optional; default: approve all as
 * reported): {@code {"readings": [{"meterId": 7, "approve": true, "value": "1075.500", "note": "…",
 * "confirmed": true}]}}; a corrected value with an unusual consumption needs {@code confirmed} (requirement 220).
 */
@Component
class MeterReadingRequestHandler implements RequestTypeHandler {

    /** Digits before the decimal point, as for readings recorded by staff. */
    private static final int MAX_INTEGER_DIGITS = 11;

    static final String METER_PICTURE_TYPE = "METER";

    private final TenantMeters tenantMeters;
    private final MeterRepository meters;
    private final ReadingRequestRepository readingRequests;
    private final RequestAttachments attachments;

    MeterReadingRequestHandler(TenantMeters tenantMeters, MeterRepository meters,
            ReadingRequestRepository readingRequests, RequestAttachments attachments) {
        this.tenantMeters = tenantMeters;
        this.meters = meters;
        this.readingRequests = readingRequests;
        this.attachments = attachments;
    }

    @Override
    public RequestType type() {
        return RequestType.METER_READING;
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
        long leaseId = object.leaseId();
        Map<Long, TenantMeter> ofLease = tenantMeters.ofLeases(List.of(leaseId)).stream()
                .collect(Collectors.toMap(TenantMeter::meterId, Function.identity(), (a, _) -> a));
        JsonNode readings = payload == null ? null : payload.get("readings");
        if (readings == null || !readings.isArray() || readings.isEmpty()) {
            throw new FieldValidationException("payload.readings", "NotEmpty");
        }
        ObjectNode stored = JsonNodeFactory.instance.objectNode();
        Long readingRequestId = longValue(payload.get("readingRequestId"));
        if (readingRequestId != null) {
            if (!readingRequests.openFor(readingRequestId, leaseId)) {
                throw new FieldValidationException("payload.readingRequestId", "OpenReadingRequest");
            }
            stored.put("readingRequestId", readingRequestId);
        }
        ArrayNode list = stored.putArray("readings");
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < readings.size(); i++) {
            String field = "payload.readings[" + i + "]";
            JsonNode entry = readings.get(i);
            Long meterId = longValue(entry.get("meterId"));
            TenantMeter meter = meterId == null ? null : ofLease.get(meterId);
            if (meter == null || !seen.add(meterId)) {
                throw new FieldValidationException(field + ".meterId", "MeterOfLease");
            }
            LocalDate date = date(entry.get("readingDate"), field + ".readingDate");
            BigDecimal value = decimal(entry.get("value"), field + ".value");
            Plausibility check = tenantMeters.check(leaseId, meterId, date, value);
            if (check.refused()) {
                throw new FieldValidationException(field + ".value", check.errors().getFirst());
            }
            boolean confirmed = entry.has("confirmed") && entry.get("confirmed").asBoolean();
            if (check.unusual() && !confirmed) {
                throw new FieldValidationException(field + ".value", "UnusualConsumption");
            }
            ObjectNode item = list.addObject();
            item.put("meterId", meterId);
            item.put("officialId", meter.officialId());
            item.put("type", meter.type());
            item.put("measurementUnit", meter.measurementUnit());
            item.put("unitId", meter.unitId());
            item.put("unitName", meter.unitName());
            item.put("readingDate", date.toString());
            item.put("value", value.toPlainString());
            item.put("confirmed", confirmed);
            item.put("level", check.level());
            if (check.factor() != null) {
                item.put("factor", check.factor().toPlainString());
            }
            if (check.lastReadingDate() != null) {
                item.put("lastReadingDate", check.lastReadingDate().toString());
                item.put("lastReadingValue", check.lastReadingValue().toPlainString());
            }
            Long photo = longValue(entry.get("photoDocumentId"));
            if (photo != null) {
                item.put("photoDocumentId", photo);
            }
        }
        return stored;
    }

    @Override
    public RequestResult approve(Approval approval) {
        JsonNode readings = approval.payload().get("readings");
        Long readingRequestId = longValue(approval.payload().get("readingRequestId"));
        boolean special = readingRequestId != null && readingRequests.find(readingRequestId)
                .map(r -> "SPECIAL".equals(r.reason())).orElse(false);
        Long first = null;
        for (int i = 0; i < readings.size(); i++) {
            JsonNode reported = readings.get(i);
            long meterId = reported.get("meterId").asLong();
            JsonNode decision = decisionFor(approval.decision(), meterId);
            if (decision != null && decision.has("approve") && !decision.get("approve").asBoolean()) {
                continue;
            }
            String field = "decision.readings[" + i + "]";
            BigDecimal reportedValue = new BigDecimal(reported.get("value").asString());
            BigDecimal value = decision != null && decision.hasNonNull("value")
                    ? decimal(decision.get("value"), field + ".value") : reportedValue;
            String note = decision != null && decision.hasNonNull("note") ? decision.get("note").asString().strip()
                    : null;
            LocalDate date = LocalDate.parse(reported.get("readingDate").asString());
            MeterView meter = meters.find(meterId)
                    .orElseThrow(() -> new FieldValidationException(field + ".meterId", "MeterOfLease"));
            if (value.compareTo(reportedValue) != 0 && (note == null || note.isEmpty())) {
                throw new FieldValidationException(field + ".note", "NotBlank");
            }
            requirePlausibleForStorage(meter, date, value, field);
            boolean confirmed = decision != null && decision.has("confirmed") && decision.get("confirmed").asBoolean();
            if (value.compareTo(reportedValue) != 0 && !confirmed && ReadingPlausibility
                    .checkOn(tenantMeters.readings(meterId), date, value, meter.measurementUnit()).unusual()) {
                throw new FieldValidationException(field + ".value", "UnusualConsumption");
            }
            String comment = note == null || note.isEmpty() ? (special ? "Interim reading (tenant)" : null) : note;
            Long photo = longValue(reported.get("photoDocumentId"));
            if (photo != null && !attachments.moveTo(approval.requestId(), photo, meter.propertyId(),
                    meter.unitId(), METER_PICTURE_TYPE)) {
                photo = null;
            }
            long id;
            try {
                id = meters.insertTenantReading(meterId, date, value, null,
                        special ? ReadingReason.SPECIAL : ReadingReason.REGULAR, comment, photo,
                        approval.requestId());
            } catch (DuplicateKeyException _) {
                throw new FieldValidationException(field + ".readingDate", "Unique");
            }
            if (first == null) {
                first = id;
            }
        }
        return first == null ? null : new RequestResult("METER_READINGS", first);
    }

    /** The checks of staff readings: within the meter's period, values never decreasing, one reading a day. */
    private void requirePlausibleForStorage(MeterView meter, LocalDate date, BigDecimal value, String field) {
        if (meters.readingOn(meter.id(), date)) {
            throw new FieldValidationException(field + ".readingDate", "Unique");
        }
        boolean outside = (meter.installationDate() != null && date.isBefore(meter.installationDate()))
                || (meter.removedDate() != null && date.isAfter(meter.removedDate()));
        if (outside) {
            throw new FieldValidationException(field + ".readingDate", "WithinMeterPeriod");
        }
        boolean belowPrevious = meters.valueBefore(meter.id(), date, null).filter(p -> value.compareTo(p) < 0)
                .isPresent();
        boolean aboveNext = meters.valueAfter(meter.id(), date, null).filter(n -> value.compareTo(n) > 0)
                .isPresent();
        if (belowPrevious || aboveNext) {
            throw new FieldValidationException(field + ".value", "MonotonicReading");
        }
    }

    private static JsonNode decisionFor(JsonNode decision, long meterId) {
        if (decision == null || !decision.has("readings")) {
            return null;
        }
        for (JsonNode entry : decision.get("readings")) {
            if (entry.has("meterId") && entry.get("meterId").asLong() == meterId) {
                return entry;
            }
        }
        return null;
    }

    private static Long longValue(JsonNode node) {
        return node == null || node.isNull() || !node.canConvertToLong() ? null : node.asLong();
    }

    private static LocalDate date(JsonNode node, String field) {
        try {
            return LocalDate.parse(Optional.ofNullable(node).map(JsonNode::asString).orElse(""));
        } catch (RuntimeException _) {
            throw new FieldValidationException(field, "NotNull");
        }
    }

    private static BigDecimal decimal(JsonNode node, String field) {
        if (node == null || node.isNull()) {
            throw new FieldValidationException(field, "NotNull");
        }
        try {
            BigDecimal value = Decimals.bounded(node.isNumber() ? node.decimalValue()
                    : new BigDecimal(node.asString().strip()));
            if (value.signum() < 0) {
                throw new FieldValidationException(field, "PositiveOrZero");
            }
            if (value.precision() - value.scale() > MAX_INTEGER_DIGITS) {
                throw new FieldValidationException(field, "Number");
            }
            return value;
        } catch (NumberFormatException _) {
            throw new FieldValidationException(field, "Number");
        }
    }
}
