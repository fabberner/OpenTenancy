package org.opentenancy.organization;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import org.opentenancy.shared.security.Permission;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The permission table of the help chapter "Users and roles" (requirement 039) shows the matrix of
 * {@link RolePermissions}: one row per {@link Permission} in the order of the enum, one column per role in the order
 * of {@link Role}, "✓" for granted and "–" for not granted. When the matrix changes, update the table in both
 * languages.
 */
class HelpPermissionMatrixTest {

    private static final Path HELP = Path.of("..", "frontend", "public", "help-content");
    private static final String START = "<!-- permission-matrix";
    private static final String END = "<!-- /permission-matrix -->";

    @ParameterizedTest
    @ValueSource(strings = {"en", "de"})
    void theHelpShowsThePermissionMatrix(String language) throws IOException {
        List<List<String>> rows = tableRows(Files.readString(HELP.resolve(language).resolve("users-and-roles.md")));
        List<Role> roles = Arrays.asList(Role.values());

        assertThat(rows).as("one row per permission").hasSize(Permission.values().length);
        for (Permission permission : Permission.values()) {
            List<String> marks = rows.get(permission.ordinal());
            assertThat(marks).as("columns of %s", permission).hasSize(roles.size());
            for (Role role : roles) {
                boolean granted = RolePermissions.of(Set.of(role)).contains(permission);
                assertThat(marks.get(roles.indexOf(role))).as("%s of %s (%s)", permission, role, language)
                        .isEqualTo(granted ? "✓" : "–");
            }
        }
    }

    /** The cells after the first column of the data rows between the markers. */
    private static List<List<String>> tableRows(String markdown) {
        String table = markdown.substring(markdown.indexOf(START), markdown.indexOf(END));
        return table.lines()
                .filter(line -> line.startsWith("|"))
                .skip(2)
                .map(line -> Arrays.stream(line.substring(1, line.length() - 1).split("\\|"))
                        .map(String::strip)
                        .skip(1)
                        .toList())
                .toList();
    }
}
