package org.opentenancy.shared.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * The master changelog lists every changeset file explicitly (see the comment there). A file that
 * is not listed would never be applied, so this test compares the directory with the includes.
 */
class ChangelogCompletenessTest {

    private static final Path CHANGELOG_DIR = Path.of("src/main/resources/db/changelog");
    private static final Pattern INCLUDE = Pattern.compile("<include\\s+file=\"changes/([^\"]+)\"");
    private static final Pattern FILE_NAME = Pattern.compile("^\\d{4}-[a-z0-9-]+\\.xml$");

    @Test
    void everyChangesetFileIsIncludedInOrder() throws IOException {
        List<String> files;
        try (Stream<Path> paths = Files.list(CHANGELOG_DIR.resolve("changes"))) {
            files = paths.map(path -> path.getFileName().toString()).sorted().toList();
        }
        String master = Files.readString(CHANGELOG_DIR.resolve("db.changelog-master.xml"));
        List<String> includes = INCLUDE.matcher(master).results().map(match -> match.group(1)).toList();

        assertThat(includes)
                .as("includes in db.changelog-master.xml (sorted by sequence number)")
                .containsExactlyElementsOf(files);
    }

    @Test
    void changesetFilesFollowTheNamingConvention() throws IOException {
        try (Stream<Path> paths = Files.list(CHANGELOG_DIR.resolve("changes"))) {
            assertThat(paths.map(path -> path.getFileName().toString()))
                    .isNotEmpty()
                    .allMatch(name -> FILE_NAME.matcher(name).matches(), "NNNN-<topic>.xml");
        }
    }
}
