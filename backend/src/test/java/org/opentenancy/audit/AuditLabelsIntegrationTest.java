package org.opentenancy.audit;

import static org.assertj.core.api.Assertions.assertThat;

import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * The history speaks the user's language (requirement 124): every audited table has a name, and every column that
 * appears in the history of a property, unit, contact or lease has a label – in both languages of the frontend.
 */
@IntegrationTest
class AuditLabelsIntegrationTest {

    private static final String RECORDS = "('property', 'unit', 'contact', 'lease')";

    @Autowired
    private TestDatabase database;

    @Autowired
    private ObjectMapper json;

    @ParameterizedTest
    @ValueSource(strings = {"en", "de"})
    void everyAuditedTableHasAName(String language) throws Exception {
        JsonNode tables = audit(language).get("tables");
        List<String> audited = database.asOwner().fetch("""
                SELECT DISTINCT c.relname FROM pg_trigger t JOIN pg_class c ON c.oid = t.tgrelid
                WHERE t.tgname = 'audit_log' ORDER BY 1
                """).getValues(0, String.class);

        assertThat(audited).isNotEmpty().allSatisfy(table -> assertThat(tables.has(table)).as(table).isTrue());
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "de"})
    void everyColumnOfTheMainHistoriesHasALabel(String language) throws Exception {
        JsonNode fields = audit(language).get("fields");
        List<String> columns = database.asOwner().fetch("""
                WITH t AS (SELECT table_name FROM audit_parent WHERE parent_table IN %1$s
                           UNION SELECT unnest(ARRAY%2$s))
                SELECT DISTINCT c.column_name FROM information_schema.columns c JOIN t ON t.table_name = c.table_name
                WHERE c.table_schema = 'public'
                  AND c.column_name NOT IN ('id', 'tenant_id', 'created_at', 'created_by', 'updated_at', 'updated_by',
                                            'version')
                  AND NOT EXISTS (SELECT 1 FROM audit_column_rule r WHERE r.table_name = c.table_name
                                  AND r.column_name = c.column_name AND r.rule = 'EXCLUDE')
                ORDER BY 1
                """.formatted(RECORDS, RECORDS.replace('(', '[').replace(')', ']'))).getValues(0, String.class);

        assertThat(columns).isNotEmpty()
                .allSatisfy(column -> assertThat(fields.has(column)).as(column).isTrue());
    }

    @Test
    void bothLanguagesNameTheSameFields() throws Exception {
        assertThat(names(audit("de").get("fields"))).isEqualTo(names(audit("en").get("fields")));
    }

    private JsonNode audit(String language) throws Exception {
        return json.readTree(Files.readString(Path.of("../frontend/public/i18n/" + language + ".json"))).get("audit");
    }

    private static List<String> names(JsonNode node) {
        return node.propertyNames().stream().sorted().toList();
    }
}
