package org.opentenancy.templates;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

/**
 * Every PDF document type has its golden text (requirement 217, L38): German for all, English also for the letter, the
 * dunning letter and the utility statement. So a new document type cannot be added without one.
 */
class GoldenFilesTest {

    private static final Set<DocumentType> ENGLISH = Set.of(DocumentType.LETTER, DocumentType.DUNNING_LETTER,
            DocumentType.UTILITY_STATEMENT);

    @Test
    void everyPdfDocumentTypeHasItsGoldenTexts() {
        List<String> missing = new ArrayList<>();
        for (DocumentType type : DocumentType.values()) {
            if (!"pdf".equals(type.folder())) {
                continue;
            }
            for (String language : ENGLISH.contains(type) ? List.of("de", "en") : List.of("de")) {
                if (!Files.isRegularFile(GoldenText.file(type, language))) {
                    missing.add(GoldenText.file(type, language).toString());
                }
            }
        }
        assertThat(missing).as("golden files").isEmpty();
    }

    @Test
    void textsAreNormalizedAndCompared() {
        assertThat(GoldenText.normalize("Datum 15.12.2026  \r\nHausverwaltung 1a2b\n\n\n",
                Map.of("today", "15.12.2026", "organization", "Hausverwaltung 1a2b")))
                .isEqualTo("Datum {today}\n{organization}\n");
        // On 1 January "today" is also the start of the period: only the placeholder is filled.
        assertThat(GoldenText.fill("01.01.2027 – 31.03.2027\nBerlin, {today}\n", Map.of("today", "01.01.2027")))
                .isEqualTo("01.01.2027 – 31.03.2027\nBerlin, 01.01.2027\n");
        assertThat(GoldenText.diff("a\nb\nc\n", "a\nx\nc\nd\n")).contains("2 - b", "2 + x", "4 + d")
                .doesNotContain("1 - a");
        // A value of another width wraps differently; the words count.
        assertThat(GoldenText.words("Name {organization}\n{today}\n")).isEqualTo(GoldenText.words(
                "Name\n{organization} {today}\n"));
    }
}
