package org.opentenancy.templates;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.pdf.PageFrame;
import org.opentenancy.shared.pdf.PdfRenderer;
import org.opentenancy.shared.template.CheckedTemplate;
import org.opentenancy.shared.template.SafeTemplateEngine;
import org.opentenancy.shared.template.TemplateChecker;
import org.opentenancy.shared.template.TemplateFinding;
import org.opentenancy.shared.template.TemplateFinding.Code;
import org.opentenancy.shared.template.TemplateInference;
import org.opentenancy.shared.template.TemplateVariable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Generated documents from their templates (requirement 056, ADR-027): the organization's own copy of a document type
 * in the language of the document, else the shipped template. The variables of a type are read from its shipped
 * template; an own copy that no longer passes the check stops the document (decision 159).
 */
@Service
@Transactional(readOnly = true)
public class DocumentTemplates {

    private final DocumentTemplateRepository templates;
    private final SafeTemplateEngine engine;
    private final PdfRenderer pdf;
    private final boolean strict;
    private final Map<DocumentType, String> shipped = new EnumMap<>(DocumentType.class);
    private final Map<DocumentType, List<TemplateVariable>> variables = new EnumMap<>(DocumentType.class);
    private final Map<DocumentType, CheckedTemplate> checkedShipped = new EnumMap<>(DocumentType.class);

    DocumentTemplates(DocumentTemplateRepository templates, SafeTemplateEngine engine, PdfRenderer pdf,
            @Value("${app.templates.strict:false}") boolean strict) {
        this.templates = templates;
        this.engine = engine;
        this.pdf = pdf;
        this.strict = strict;
        for (DocumentType type : DocumentType.values()) {
            String source = load(type);
            shipped.put(type, source);
            List<TemplateVariable> declared = TemplateInference.infer(source,
                    (path, locale) -> VariableDescriptions.describe(type.file(), path, locale));
            variables.put(type, declared);
            checkedShipped.put(type, TemplateChecker.check(source, declared).template()
                    .orElseThrow(() -> new IllegalStateException("Shipped template is invalid: " + type)));
        }
    }

    /** The document as PDF, in the frame of the letter layout. */
    public byte[] render(DocumentType type, Map<String, Object> data, Locale locale, PageFrame frame) {
        if (strict) {
            requireDeclared(type, data);
        }
        return pdf.pdf(PdfRenderer.framed(engine.render(template(type, language(locale)), data, locale), frame));
    }

    /** Subject and plain text of an email from its template (requirement 056). */
    public RenderedEmail email(DocumentType type, Map<String, Object> data, Locale locale) {
        if (!type.email()) {
            throw new IllegalArgumentException("Not an email template: " + type);
        }
        if (strict) {
            requireDeclared(type, data);
        }
        EmailText.Email email = EmailText.of(engine.render(template(type, language(locale)), data, locale));
        return new RenderedEmail(email.subject(), email.text());
    }

    /** A rendered email: subject and plain text. */
    public record RenderedEmail(String subject, String text) {

        @Override
        public String toString() {
            return "RenderedEmail[redacted]";
        }
    }

    /** The HTML of the document without frame, e.g. for tests. */
    public String html(DocumentType type, Map<String, Object> data, Locale locale) {
        return engine.render(template(type, language(locale)), data, locale);
    }

    /** The variables a template of the type may use. */
    public List<TemplateVariable> variables(DocumentType type) {
        return variables.get(type);
    }

    String shipped(DocumentType type) {
        return shipped.get(type);
    }

    /** SHA-256 of the shipped template, to recognize copies based on an older shipped version (decision 158). */
    public String shippedHash(DocumentType type) {
        return hash(shipped.get(type));
    }

    /** All findings of a source for the type: the template language and the required content (decision 157). */
    List<TemplateFinding> check(DocumentType type, String source) {
        List<TemplateFinding> findings = new ArrayList<>(TemplateChecker.check(source, variables(type)).findings());
        for (String required : type.required()) {
            if (!Pattern.compile("\\$\\{\\s*" + Pattern.quote(required) + "\\b").matcher(source).find()) {
                findings.add(TemplateFinding.error(1, 1, Code.MISSING_REQUIRED, Map.of("name", required)));
            }
        }
        return List.copyOf(findings);
    }

    /**
     * Checks the organization's own copies of the type in every language, so a run stops before its first document
     * instead of failing document by document (requirement 217, L41): {@code TEMPLATE_BROKEN} with the properties
     * {@code template} (the type) and {@code language}.
     */
    // A refusal must not mark the caller's transaction rollback-only (the dunning approval answers 409).
    @Transactional(readOnly = true, noRollbackFor = ConflictException.class)
    public void requireUsable(DocumentType type) {
        for (String language : DocumentTemplateService.LANGUAGES) {
            template(type, language);
        }
    }

    private CheckedTemplate template(DocumentType type, String language) {
        return templates.body(type, language).map(own -> {
            TemplateChecker.Result result = TemplateChecker.check(own, variables(type));
            return result.template().orElseThrow(() -> new ConflictException(ProblemCodes.TEMPLATE_BROKEN,
                    "The template " + type.name() + " (" + language + ") has errors and must be fixed in the "
                            + "settings.").with("template", type.name()).with("language", language));
        }).orElseGet(() -> checkedShipped.get(type));
    }

    static String language(Locale locale) {
        return Locale.ENGLISH.getLanguage().equals(locale.getLanguage()) ? "en" : "de";
    }

    /**
     * Tests only (app.templates.strict): the data carries every variable the template declares, so a renamed key
     * in a data builder cannot silently empty a document.
     */
    private void requireDeclared(DocumentType type, Map<String, Object> data) {
        List<String> missing = new ArrayList<>();
        missing(variables(type), data, "", missing);
        if (!missing.isEmpty()) {
            throw new IllegalStateException("Data of " + type + " lacks declared variables: " + missing);
        }
    }

    private static void missing(List<TemplateVariable> declared, Map<?, ?> data, String prefix,
            List<String> missing) {
        for (TemplateVariable v : declared) {
            if (!data.containsKey(v.name())) {
                missing.add(prefix + v.name());
                continue;
            }
            Object value = data.get(v.name());
            if (v.kind() == TemplateVariable.Kind.MAP && value instanceof Map<?, ?> map) {
                missing(v.fields(), map, prefix + v.name() + ".", missing);
            } else if (v.kind() == TemplateVariable.Kind.LIST && !v.fields().isEmpty()
                    && value instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof Map<?, ?> map) {
                        missing(v.fields(), map, prefix + v.name() + "[].", missing);
                    }
                }
            }
        }
    }

    private static String load(DocumentType type) {
        String resource = "templates/" + type.folder() + "/" + type.file() + ".html";
        try (InputStream in = DocumentTemplates.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Missing " + resource);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String hash(String source) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(source.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
