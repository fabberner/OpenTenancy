package org.opentenancy.shared.template;

import java.util.List;
import java.util.Optional;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;

/**
 * A variable a template may use (ADR-027): its name, kind, descriptions in German and English and an example value
 * for the preview. Maps have fields; lists have the fields of one item (none: a list of texts).
 */
public record TemplateVariable(
        @Schema(requiredMode = RequiredMode.REQUIRED, description = "Name as used in ${…}") String name,
        @Schema(requiredMode = RequiredMode.REQUIRED) Kind kind,
        @Schema(requiredMode = RequiredMode.REQUIRED) String descriptionDe,
        @Schema(requiredMode = RequiredMode.REQUIRED) String descriptionEn,
        @Schema(description = "Example value of a text") String example,
        @Schema(requiredMode = RequiredMode.REQUIRED, description = "Fields of a map or of one list item")
        List<TemplateVariable> fields) {

    /** What a variable holds; decides where a template may use it. */
    public enum Kind {
        /** A formatted text, for {@code th:text}, {@code th:class} and {@code [[…]]}. */
        TEXT,
        /** Yes or no, for {@code th:if} and {@code th:unless}. */
        FLAG,
        /** A list, for {@code th:each}. */
        LIST,
        /** A group of fields, used with a dot ({@code lease.reference}). */
        MAP,
        /** An image of the image library, for {@code th:src} of an {@code img}. */
        IMAGE
    }

    public TemplateVariable {
        fields = List.copyOf(fields);
    }

    public static TemplateVariable text(String name, String de, String en, String example) {
        return new TemplateVariable(name, Kind.TEXT, de, en, example, List.of());
    }

    public static TemplateVariable flag(String name, String de, String en) {
        return new TemplateVariable(name, Kind.FLAG, de, en, null, List.of());
    }

    public static TemplateVariable image(String name, String de, String en) {
        return new TemplateVariable(name, Kind.IMAGE, de, en, null, List.of());
    }

    public static TemplateVariable map(String name, String de, String en, TemplateVariable... fields) {
        return new TemplateVariable(name, Kind.MAP, de, en, null, List.of(fields));
    }

    /** A list of items with the given fields; without fields a list of texts with the example as item. */
    public static TemplateVariable list(String name, String de, String en, String example,
            TemplateVariable... fields) {
        return new TemplateVariable(name, Kind.LIST, de, en, example, List.of(fields));
    }

    Optional<TemplateVariable> field(String fieldName) {
        return fields.stream().filter(f -> f.name.equals(fieldName)).findFirst();
    }

    /** The variable a {@code th:each} over this list declares: a map of the item fields, or a text. */
    TemplateVariable item(String itemName) {
        return fields.isEmpty()
                ? new TemplateVariable(itemName, Kind.TEXT, descriptionDe, descriptionEn, example, List.of())
                : new TemplateVariable(itemName, Kind.MAP, descriptionDe, descriptionEn, null, fields);
    }
}
