package org.opentenancy.transfer;

import static org.opentenancy.jooq.Tables.AGENDA_ITEM;
import static org.opentenancy.jooq.Tables.CONFIRMATION_REQUEST;
import static org.opentenancy.jooq.Tables.LEASE_CONTRACT;
import static org.opentenancy.jooq.Tables.OWNER_STATEMENT_ITEM;
import static org.opentenancy.jooq.Tables.PORTAL_REQUEST;
import static org.assertj.core.api.Assertions.assertThat;

import org.jooq.Field;
import org.jooq.JSONB;
import org.jooq.Table;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Ids without foreign key in an import: every table maps 7 to its own new id, nothing else was imported. */
class PlainReferencesTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private final PlainReferences references = new PlainReferences(json);

    private static Long id(String table, long old) {
        return old != 7 ? null : switch (table) {
            case "cost_type" -> 70L;
            case "meter" -> 71L;
            case "document" -> 72L;
            case "payment" -> 73L;
            case "bill" -> 74L;
            case "sepa_mandate" -> 75L;
            case "reserve" -> 76L;
            default -> null;
        };
    }

    private Object mapped(Table<?> table, Field<?> field, Object value, String row) {
        return references.mapped(table, field, value, json.readTree(row), PlainReferencesTest::id);
    }

    private String mappedJson(Table<?> table, Field<JSONB> field, String value) {
        return ((JSONB) mapped(table, field, JSONB.valueOf(value), "{}")).data();
    }

    @Test
    void mapsTheIdsInsideJson() {
        assertThat(mappedJson(AGENDA_ITEM, AGENDA_ITEM.KEY_CHANGE, "{\"costTypeId\":7,\"allocationKey\":\"MEA\"}"))
                .isEqualTo("{\"costTypeId\":70,\"allocationKey\":\"MEA\"}");
        assertThat(mappedJson(AGENDA_ITEM, AGENDA_ITEM.SPECIAL_LEVY, "{\"amount\":7,\"reserveId\":null}"))
                .isEqualTo("{\"amount\":7,\"reserveId\":null}");
        assertThat(mappedJson(PORTAL_REQUEST, PORTAL_REQUEST.PAYLOAD,
                "{\"readings\":[{\"meterId\":7,\"value\":7,\"photoDocumentId\":7},{\"meterId\":8}]}"))
                .isEqualTo("{\"readings\":[{\"meterId\":71,\"value\":7,\"photoDocumentId\":72},{\"meterId\":-8}]}");
        assertThat(mappedJson(LEASE_CONTRACT, LEASE_CONTRACT.ATTACHMENTS, "[7,8]")).isEqualTo("[72]");
    }

    @Test
    void theKindOfTheRowNamesTheTable() {
        Field<Long> source = OWNER_STATEMENT_ITEM.SOURCE_ID;
        assertThat(mapped(OWNER_STATEMENT_ITEM, source, 7L, "{\"source_type\": \"BILL\"}")).isEqualTo(74L);
        assertThat(mapped(OWNER_STATEMENT_ITEM, source, 7L, "{\"source_type\": \"PAYOUT\"}")).isEqualTo(73L);
        // Required: a number no row has. Optional: nothing.
        assertThat(mapped(OWNER_STATEMENT_ITEM, source, 8L, "{\"source_type\": \"BILL\"}")).isEqualTo(-8L);
        Field<Long> subject = CONFIRMATION_REQUEST.SUBJECT_ID;
        assertThat(mapped(CONFIRMATION_REQUEST, subject, 7L, "{\"kind\": \"SEPA_MANDATE\"}")).isEqualTo(75L);
        assertThat(mapped(CONFIRMATION_REQUEST, subject, 8L, "{\"kind\": \"SEPA_MANDATE\"}")).isNull();
    }
}
