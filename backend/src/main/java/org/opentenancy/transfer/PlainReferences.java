package org.opentenancy.transfer;

import static java.util.Map.entry;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jooq.Field;
import org.jooq.JSONB;
import org.jooq.Table;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * Ids of other rows that the database stores without a foreign key: plain columns, arrays, JSON and the keys of
 * generated tasks. An import gives every row a new id, so an id taken over as it is would point to a row it was never
 * meant for. They are mapped once all rows exist; what cannot be mapped is left out, or – where a value is required –
 * replaced by its negative number, which no row has.
 */
@Component
class PlainReferences {

    /** The new id of a row of a table, or null if it was not imported. */
    @FunctionalInterface
    interface Ids {
        Long id(String table, long old);
    }

    private static final String DOCUMENT = "document";
    private static final String CONTACT = "contact";
    private static final String BUILDING = "building";
    private static final String UNIT = "unit";
    private static final String COST_TYPE = "cost_type";
    private static final String PAYMENT = "payment";
    private static final String LEASE = "lease";

    /** Columns with ids of one table ({@code bigint} or {@code bigint[]}). */
    private static final Map<String, String> COLUMNS = Map.ofEntries(
            entry("circular.building_ids", BUILDING),
            entry("circular.unit_ids", UNIT),
            entry("direct_debit_line.charge_ids", "charge"),
            entry("handover_item.photo_ids", DOCUMENT),
            entry("listing.picture_ids", DOCUMENT),
            entry("owner_statement_item.owner_contact_id", CONTACT),
            entry("owner_statement_line.bill_id", "bill"),
            entry("owner_statement_line.cost_type_id", COST_TYPE),
            entry("owner_statement_line.lease_id", LEASE),
            entry("owner_statement_line.payment_id", PAYMENT),
            entry("process_step.task_id", "task"),
            entry("site_inspection.building_ids", BUILDING));

    /** Columns whose table is named by another column of the row. */
    private static final Map<String, String> DISCRIMINATED = Map.of(
            "confirmation_request.subject_id", "kind",
            "owner_statement_item.source_id", "source_type",
            "portal_request.result_id", "result_type",
            "process_step.result_id", "result_type");

    /** Values of these columns that are not the name of a table. */
    private static final Map<String, String> TARGETS = Map.of(
            "RENT_INCREASE", "rent_increase",
            "SEPA_MANDATE", "sepa_mandate",
            "PAYOUT", PAYMENT);

    /** Numbers that are no ids of this installation: sizes and ids of Paperless-ngx. */
    static final Set<String> NO_REFERENCE = Set.of("applicant_document.size_bytes", "document.size_bytes",
            "document.paperless_document_id", "paperless_assignment.paperless_id",
            "paperless_filing.paperless_document_id");

    /** Names of ids in JSON that differ from the table; the others are the table in camel case and "Id". */
    private static final Map<String, String> JSON_NAMES = Map.of(
            "bankAccount", "managed_bank_account",
            "hotWaterHeatMeter", "meter",
            "occupant", "lease_occupant",
            "owner", CONTACT,
            "photoDocument", DOCUMENT,
            "selectedUnit", UNIT);

    /** Prefixes of the keys of generated tasks ({@code KIND:id:…}) with the table of the id. */
    private static final Map<String, String> TASK_KEYS = Map.ofEntries(
            entry("STATEMENT_DEADLINE", "property"),
            entry("METER_CALIBRATION", "meter"),
            entry("INSPECTION", "inspection"),
            entry("LEASE_END", LEASE),
            entry("DOCUMENT_EXPIRY", DOCUMENT),
            entry("SUBSIDY_BINDING", UNIT),
            entry("SUBSIDY_END_CONFIRM", UNIT),
            entry("LANDLORD_CONFIRMATION_DUE", LEASE),
            entry("SUBLEASE_PERMISSION_END", "lease_permission"),
            entry("LOAN_FIXED_INTEREST_END", "loan"),
            entry("CONTRACT_NOTICE", "service_contract"),
            entry("BUDGET_MISSING", "community"),
            entry("process-step", "process_step"),
            entry("subsidy-owner", UNIT),
            entry("portal-request:request", "portal_request"));

    private static final Pattern TASK_KEY = Pattern.compile("(portal-request:request|[A-Za-z_-]+):(\\d+)(:.*)?");
    private static final Pattern JSON_ID = Pattern.compile("([a-z]\\w*?)Ids?");

    private final ObjectMapper json;

    PlainReferences(ObjectMapper json) {
        this.json = json;
    }

    /** Whether the column holds ids without a foreign key, or JSON that may contain some. */
    static boolean declared(String table, Field<?> field) {
        String column = table + "." + field.getName();
        return field.getType() == JSONB.class || COLUMNS.containsKey(column) || DISCRIMINATED.containsKey(column)
                || column.equals("task.source_key");
    }

    /** The value while other rows are still missing: nothing, or a value no row has. */
    static Object provisional(Field<?> field, Object value) {
        if (value instanceof Long id) {
            return field.getDataType().nullable() ? null : -id;
        }
        if (value instanceof Long[]) {
            return new Long[0];
        }
        // The keys of tasks are unique: with old ids they could collide with the new ones.
        return value instanceof String key ? taskKey(key, (_, _) -> null) : value;
    }

    /** The value with the new ids. */
    Object mapped(Table<?> table, Field<?> field, Object value, JsonNode row, Ids ids) {
        String column = table.getName() + "." + field.getName();
        if (value instanceof JSONB data) {
            return JSONB.valueOf(json.writeValueAsString(column.equals("lease_contract.attachments")
                    ? list(json.readTree(data.data()), DOCUMENT, ids) : json(json.readTree(data.data()), ids)));
        }
        if (value instanceof String key) {
            return taskKey(key, ids);
        }
        if (value instanceof Long[] many) {
            List<Long> result = new ArrayList<>();
            for (Long old : many) {
                Long id = old == null ? null : ids.id(COLUMNS.get(column), old);
                if (id != null) {
                    result.add(id);
                }
            }
            return result.toArray(Long[]::new);
        }
        long old = (Long) value;
        String target = COLUMNS.containsKey(column) ? COLUMNS.get(column)
                : target(row.path(DISCRIMINATED.get(column)).asString(""));
        Long id = ids.id(target, old);
        return id == null ? provisional(field, value) : id;
    }

    private static String target(String name) {
        return TARGETS.getOrDefault(name, name.toLowerCase(java.util.Locale.ROOT));
    }

    private static String taskKey(String key, Ids ids) {
        Matcher parts = TASK_KEY.matcher(key);
        if (!parts.matches() || !TASK_KEYS.containsKey(parts.group(1))) {
            return key;
        }
        long old = Long.parseLong(parts.group(2));
        Long id = ids.id(TASK_KEYS.get(parts.group(1)), old);
        return parts.group(1) + ":" + (id == null ? -old : id) + (parts.group(3) == null ? "" : parts.group(3));
    }

    private static JsonNode json(JsonNode node, Ids ids) {
        if (node instanceof ArrayNode array) {
            ArrayNode result = JsonNodeFactory.instance.arrayNode();
            array.forEach(item -> result.add(json(item, ids)));
            return result;
        }
        if (!(node instanceof ObjectNode object)) {
            return node;
        }
        ObjectNode result = JsonNodeFactory.instance.objectNode();
        object.properties().forEach(e -> {
            Matcher name = JSON_ID.matcher(e.getKey());
            JsonNode value = e.getValue();
            if (!name.matches()) {
                result.set(e.getKey(), json(value, ids));
            } else if (value.isArray()) {
                result.set(e.getKey(), list(value, jsonTarget(name.group(1)), ids));
            } else if (value.isIntegralNumber()) {
                Long id = ids.id(jsonTarget(name.group(1)), value.asLong());
                result.put(e.getKey(), id == null ? -value.asLong() : id);
            } else {
                result.set(e.getKey(), value);
            }
        });
        return result;
    }

    /** A list of ids of one table without those that were not imported. */
    private static ArrayNode list(JsonNode values, String table, Ids ids) {
        ArrayNode result = JsonNodeFactory.instance.arrayNode();
        values.forEach(value -> {
            Long id = value.isIntegralNumber() ? ids.id(table, value.asLong()) : null;
            if (id != null) {
                result.add(id);
            } else if (!value.isIntegralNumber()) {
                result.add(value);
            }
        });
        return result;
    }

    private static String jsonTarget(String name) {
        return JSON_NAMES.getOrDefault(name, name.replaceAll("([A-Z])", "_$1").toLowerCase(java.util.Locale.ROOT));
    }
}
