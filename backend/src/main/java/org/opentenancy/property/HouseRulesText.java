package org.opentenancy.property;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * The text of house rules as the user edits it (requirement 173, decision 466): sections with a heading and a text.
 * Paragraphs are separated by blank lines; lines starting with "-", "*" or "•" are items of a list.
 */
final class HouseRulesText {

    static final int MAX_SECTIONS = 40;
    static final int MAX_TITLE = 200;
    static final int MAX_TEXT = 10_000;

    /** The first line break is atomic: otherwise a single "\r\n" would count as two. */
    private static final Pattern BLANK_LINES = Pattern.compile("(?>\\R)\\s*\\R");
    /** Matched against a stripped line; further spaces after the dash are stripped from the item. */
    private static final Pattern ITEM = Pattern.compile("[-*•]\\s(.*)");

    private HouseRulesText() {
    }

    /** One section: its heading and its text. */
    @Schema(name = "HouseRulesSection")
    record Section(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = MAX_TITLE) String title,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Paragraphs separated by blank lines; lines starting with \"-\" are list items")
            @NotNull @Size(max = MAX_TEXT) String text) {
    }

    /** A section of the generated sample: the paragraphs joined by blank lines. */
    static Section of(String title, List<String> paragraphs) {
        return new Section(title, String.join("\n\n", paragraphs));
    }

    /**
     * The template data of a section: its title, its blocks (a paragraph with {@code text}, or a list with
     * {@code items}) and, for templates written before lists, all blocks as plain {@code paragraphs}.
     */
    static Map<String, Object> templateData(Section section) {
        List<Map<String, Object>> blocks = blocks(section.text());
        List<String> paragraphs = new ArrayList<>();
        for (Map<String, Object> block : blocks) {
            if (block.get("items") instanceof List<?> items) {
                items.forEach(item -> paragraphs.add("• " + item));
            } else {
                paragraphs.add((String) block.get("text"));
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("title", section.title().strip());
        data.put("blocks", blocks);
        data.put("paragraphs", paragraphs);
        return data;
    }

    /** The paragraphs and lists of a text, in their order; lines of a paragraph are joined by spaces. */
    static List<Map<String, Object>> blocks(String text) {
        List<Map<String, Object>> blocks = new ArrayList<>();
        for (String chunk : BLANK_LINES.split(text == null ? "" : text.strip())) {
            List<String> paragraph = new ArrayList<>();
            List<String> items = new ArrayList<>();
            for (String line : chunk.lines().map(String::strip).filter(l -> !l.isEmpty()).toList()) {
                var item = ITEM.matcher(line);
                if (item.matches()) {
                    flushParagraph(blocks, paragraph);
                    items.add(item.group(1).strip());
                } else {
                    flushItems(blocks, items);
                    paragraph.add(line);
                }
            }
            flushParagraph(blocks, paragraph);
            flushItems(blocks, items);
        }
        return blocks;
    }

    private static void flushParagraph(List<Map<String, Object>> blocks, List<String> lines) {
        if (!lines.isEmpty()) {
            blocks.add(block(String.join(" ", lines), null));
            lines.clear();
        }
    }

    private static void flushItems(List<Map<String, Object>> blocks, List<String> items) {
        if (!items.isEmpty()) {
            blocks.add(block(null, List.copyOf(items)));
            items.clear();
        }
    }

    /** A block with both variables the template declares: the text of a paragraph or the items of a list. */
    static Map<String, Object> block(String text, List<String> items) {
        Map<String, Object> block = new LinkedHashMap<>();
        block.put("text", text);
        block.put("items", items);
        return block;
    }
}
