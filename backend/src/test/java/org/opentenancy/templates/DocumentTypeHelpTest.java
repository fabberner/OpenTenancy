package org.opentenancy.templates;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Every document template type has a name in the language files of the frontend and a row under that name in the list
 * of the help chapter "Templates" (requirement 056, requirement 217 L68).
 */
class DocumentTypeHelpTest {

    private static final Path FRONTEND = Path.of("../frontend/public");

    @ParameterizedTest
    @ValueSource(strings = {"en", "de"})
    void everyTypeHasANameAndARowInTheHelpList(String language) throws IOException {
        JsonNode types = JsonMapper.builder().build()
                .readTree(Files.readString(FRONTEND.resolve("i18n/" + language + ".json")))
                .path("templates").path("types");
        String help = Files.readString(FRONTEND.resolve("help-content/" + language + "/templates.md"));
        int start = help.indexOf("{#list}");
        assertThat(start).as("section {#list}").isPositive();
        int end = help.indexOf("\n## ", start);
        String list = help.substring(start, end < 0 ? help.length() : end);

        for (DocumentType type : DocumentType.values()) {
            String name = types.path(type.name()).path("name").asString("");
            assertThat(name).as("templates.types.%s.name in %s.json", type, language).isNotBlank();
            assertThat(Pattern.compile("\\| " + Pattern.quote(name) + " +\\|").matcher(list).find())
                    .as("row of %s (%s) in %s/templates.md#list", type, name, language).isTrue();
        }
    }
}
