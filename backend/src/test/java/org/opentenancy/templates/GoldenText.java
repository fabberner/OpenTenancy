package org.opentenancy.templates;

import static org.assertj.core.api.Assertions.fail;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

/**
 * Golden texts of the generated documents (requirement 217, L38; requirement 056): the extracted text of a PDF is
 * compared with {@code src/test/resources/golden/<type.file()>.<language>.txt}, so a change to a shipped template or a
 * language file shows up as a failing test until the golden file is updated. With {@code -DupdateGolden=true} the file
 * is written instead; a wanted change then shows up as a diff of the golden file.
 * <p>
 * Values that change from run to run (today's date, organization names with a random suffix, generated numbers) are
 * passed as placeholders: {@code Map.of("today", "15.12.2026")} turns every "15.12.2026" into "{today}".
 */
public final class GoldenText {

    static final Path FOLDER = Path.of("src/test/resources/golden");
    private static final int DIFF_LINES = 30;

    private GoldenText() {
    }

    /** Compares the text of the PDF with the golden file of the type and language. */
    public static void assertMatches(DocumentType type, String language, byte[] pdf,
            Map<String, String> volatileValues) {
        assertMatches(type, language, text(pdf), volatileValues);
    }

    /** Compares the extracted text of a PDF with the golden file of the type and language. */
    public static void assertMatches(DocumentType type, String language, String pdfText,
            Map<String, String> volatileValues) {
        Path file = file(type, language);
        if (Boolean.getBoolean("updateGolden")) {
            write(file, normalize(pdfText, volatileValues));
            return;
        }
        if (!Files.exists(file)) {
            fail("No golden file " + file + "; run the test with -DupdateGolden=true and review the file.");
        }
        // The values are filled into the golden text, not the other way round: today can be equal to another date of the
        // document, e.g. the start of a period on 1 January.
        String expected = fill(read(file), volatileValues);
        String actual = normalize(pdfText, Map.of());
        // Line breaks depend on the width of the values that change (a random organization name wraps differently),
        // so only the words and their order count; the file keeps its lines to be readable.
        if (!words(expected).equals(words(actual))) {
            fail("The text of " + type + " (" + language + ") differs from " + file + " (- golden, + actual):\n"
                    + diff(expected, actual)
                    + "\nIf the change is wanted, run the test with -DupdateGolden=true and review the diff.");
        }
    }

    /**
     * A date that changes from run to run in the formats of the letters ({@code LetterFormat}): "15.12.2026" as
     * {@code {key}}, "15/12/2026" as {@code {key:en}}, "15 December 2026" as {@code {key:long-en}}.
     */
    public static Map<String, String> dates(String key, LocalDate date) {
        return Map.of(key, DateTimeFormatter.ofPattern("dd.MM.yyyy").format(date),
                key + ":en", DateTimeFormatter.ofPattern("dd/MM/yyyy").format(date),
                key + ":long-en", DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.UK).format(date));
    }

    /** Several maps of values in one. */
    @SafeVarargs
    public static Map<String, String> values(Map<String, String>... maps) {
        Map<String, String> all = new LinkedHashMap<>();
        for (Map<String, String> map : maps) {
            all.putAll(map);
        }
        return all;
    }

    static Path file(DocumentType type, String language) {
        return FOLDER.resolve(type.file() + "." + language + ".txt");
    }

    /** Line endings, non-breaking spaces, trailing spaces and empty lines at the end; then the placeholders. */
    static String normalize(String text, Map<String, String> volatileValues) {
        String result = text.replace("\r\n", "\n").replace('\r', '\n').replace(' ', ' ').replace(' ', ' ');
        List<Map.Entry<String, String>> values = new ArrayList<>(volatileValues.entrySet());
        // Longer values first, so a date inside a longer value does not break it apart.
        values.sort(Comparator.comparingInt((Map.Entry<String, String> e) -> e.getValue().length()).reversed());
        for (Map.Entry<String, String> value : values) {
            if (!value.getValue().isEmpty()) {
                result = result.replace(value.getValue(), "{" + value.getKey() + "}");
            }
        }
        List<String> lines = new ArrayList<>(result.lines().map(String::stripTrailing).toList());
        while (!lines.isEmpty() && lines.getLast().isEmpty()) {
            lines.removeLast();
        }
        return String.join("\n", lines) + "\n";
    }

    /** The golden text with the values of this run in place of the placeholders. */
    static String fill(String golden, Map<String, String> volatileValues) {
        String result = golden;
        for (Map.Entry<String, String> value : volatileValues.entrySet()) {
            result = result.replace("{" + value.getKey() + "}", value.getValue());
        }
        return normalize(result, Map.of());
    }

    static String words(String text) {
        return text.strip().replaceAll("\\s+", " ");
    }

    /** The differing lines by position, with their numbers. */
    static String diff(String expected, String actual) {
        List<String> a = expected.lines().toList();
        List<String> b = actual.lines().toList();
        StringBuilder out = new StringBuilder();
        int shown = 0;
        for (int i = 0; i < Math.max(a.size(), b.size()) && shown < DIFF_LINES; i++) {
            String left = i < a.size() ? a.get(i) : null;
            String right = i < b.size() ? b.get(i) : null;
            if (left == null || !left.equals(right)) {
                if (left != null) {
                    out.append(String.format("%4d - %s%n", i + 1, left));
                }
                if (right != null) {
                    out.append(String.format("%4d + %s%n", i + 1, right));
                }
                shown++;
            }
        }
        return out.toString();
    }

    private static String text(byte[] pdf) {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(document);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void write(Path file, String text) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, text, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
