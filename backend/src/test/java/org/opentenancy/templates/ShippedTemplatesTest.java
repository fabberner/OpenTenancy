package org.opentenancy.templates;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.opentenancy.shared.template.TemplateChecker;
import org.opentenancy.shared.template.TemplateFinding;
import org.opentenancy.shared.template.TemplateInference;
import org.opentenancy.shared.template.TemplateVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Every shipped document template passes the restricted template language (ADR-027, requirement 056). */
class ShippedTemplatesTest {

    static String shipped(DocumentType type) throws IOException {
        try (InputStream in = ShippedTemplatesTest.class.getClassLoader()
                .getResourceAsStream("templates/" + type.folder() + "/" + type.file() + ".html")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @ParameterizedTest
    @EnumSource(DocumentType.class)
    void shippedTemplatesAreValid(DocumentType type) throws IOException {
        String source = shipped(type);
        List<TemplateVariable> variables = TemplateInference.infer(source, (path, locale) -> path);

        List<TemplateFinding> findings = TemplateChecker.check(source, variables).findings();

        assertThat(findings).as(type.name()).isEmpty();
    }

    /** The shipped template uses its required content (decision 157); otherwise it could not be saved again. */
    @ParameterizedTest
    @EnumSource(DocumentType.class)
    void shippedTemplatesHaveTheirRequiredContent(DocumentType type) throws IOException {
        String source = shipped(type);
        for (String required : type.required()) {
            assertThat(source).as(type + " uses " + required).containsPattern("\\$\\{\\s*" + required + "\\b");
        }
    }

    /** Every variable is described in German and English, for the editor and the help. */
    @ParameterizedTest
    @EnumSource(DocumentType.class)
    void everyVariableIsDescribed(DocumentType type) throws IOException {
        List<String> undescribed = new ArrayList<>();
        for (TemplateVariable v : TemplateInference.infer(shipped(type), (path, locale) -> path)) {
            collect(type, v, v.name(), undescribed);
        }
        assertThat(undescribed).isEmpty();
    }

    private static void collect(DocumentType type, TemplateVariable v, String path, List<String> undescribed) {
        for (Locale locale : List.of(Locale.GERMAN, Locale.ENGLISH)) {
            if (VariableDescriptions.find(type.file(), path, locale).isEmpty()) {
                undescribed.add(type.file() + "." + path + " (" + locale + ")");
            }
        }
        v.fields().forEach(f -> collect(type, f, path + "." + f.name(), undescribed));
    }
}
