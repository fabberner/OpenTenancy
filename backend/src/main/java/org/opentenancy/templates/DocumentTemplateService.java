package org.opentenancy.templates;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.pdf.PageFrame;
import org.opentenancy.shared.pdf.PdfRenderer;
import org.opentenancy.shared.pdf.RenderLimit;
import org.opentenancy.shared.template.ExampleData;
import org.opentenancy.shared.template.SafeTemplateEngine;
import org.opentenancy.shared.template.TemplateChecker;
import org.opentenancy.shared.template.TemplateFinding;
import org.opentenancy.shared.template.TemplateFinding.Code;
import org.opentenancy.shared.template.TemplateInvalidException;
import org.opentenancy.shared.template.TemplateValidator;
import org.opentenancy.templates.DocumentTemplateRepository.Stored;
import org.opentenancy.templates.LetterFrames.InfoRow;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The document templates of the organization (requirement 056, decisions 156-159): the list with the status per
 * language, own copies (checked before saving), reset to the shipped template, and a preview with example data in
 * the letter layout of the organization.
 */
@Service
@Transactional
class DocumentTemplateService {

    /** Languages templates exist in (requirement 057). */
    static final List<String> LANGUAGES = List.of("de", "en");

    enum Status {
        /** The shipped template is used. */
        SHIPPED,
        /** An own copy is used. */
        CHANGED,
        /** An own copy based on an older shipped version (decision 158). */
        OUTDATED,
        /** The own copy does not pass the check any more; documents of the type cannot be created (decision 159). */
        BROKEN
    }

    record LanguageStatus(String language, Status status, OffsetDateTime updatedAt, String updatedBy,
            Integer version) {
    }

    record TemplateSummary(DocumentType type, List<LanguageStatus> languages) {
    }

    record Template(DocumentType type, String language, String body, boolean own, Status status, Integer version) {

        @Override
        public String toString() {
            return "Template[" + type + ", " + language + ", " + status + "]";
        }
    }

    private final DocumentTemplateRepository repository;
    private final DocumentTemplates templates;
    private final SafeTemplateEngine engine;
    private final PdfRenderer pdf;
    private final LetterFrames frames;
    private final RenderLimit limit;

    DocumentTemplateService(DocumentTemplateRepository repository, DocumentTemplates templates,
            SafeTemplateEngine engine, PdfRenderer pdf, LetterFrames frames, RenderLimit limit) {
        this.repository = repository;
        this.templates = templates;
        this.engine = engine;
        this.pdf = pdf;
        this.frames = frames;
        this.limit = limit;
    }

    @Transactional(readOnly = true)
    List<TemplateSummary> list() {
        List<Stored> stored = repository.list();
        List<TemplateSummary> summaries = new ArrayList<>();
        for (DocumentType type : DocumentType.values()) {
            List<LanguageStatus> languages = new ArrayList<>();
            for (String language : LANGUAGES) {
                Optional<Stored> own = stored.stream()
                        .filter(s -> s.type() == type && s.language().equals(language)).findFirst();
                languages.add(own.map(s -> new LanguageStatus(language, status(s), s.updatedAt(), s.updatedBy(),
                        s.version())).orElseGet(() -> new LanguageStatus(language, Status.SHIPPED, null, null, null)));
            }
            summaries.add(new TemplateSummary(type, languages));
        }
        return summaries;
    }

    @Transactional(readOnly = true)
    Template get(DocumentType type, String language) {
        return repository.find(type, language(language))
                .map(s -> new Template(type, s.language(), s.body(), true, status(s), s.version()))
                .orElseGet(() -> new Template(type, language(language), templates.shipped(type), false,
                        Status.SHIPPED, null));
    }

    /** Saves an own copy after the check; the first copy of a type and language has no version. */
    Template save(DocumentType type, String language, String body, Integer version) {
        String lang = language(language);
        List<TemplateFinding> findings = check(type, body);
        if (findings.stream().anyMatch(TemplateFinding::isError)) {
            throw new TemplateInvalidException(Map.of("body", findings));
        }
        String hash = templates.shippedHash(type);
        boolean saved = version == null ? repository.insert(type, lang, body, hash)
                : repository.update(type, lang, body, hash, version);
        if (!saved) {
            throw new ConcurrentModificationException();
        }
        return get(type, lang);
    }

    /** Back to the shipped template (deletes the own copy). */
    void reset(DocumentType type, String language, int version) {
        if (!repository.delete(type, language(language), version)) {
            throw new ConcurrentModificationException();
        }
    }

    /**
     * The template language, the required content and a test render with example data; a test render over the time
     * limit is a warning (decision 618).
     */
    @Transactional(readOnly = true)
    List<TemplateFinding> check(DocumentType type, String body) {
        List<TemplateFinding> findings = new ArrayList<>(templates.check(type, body));
        if (findings.stream().noneMatch(TemplateFinding::isError)) {
            try {
                preview(type, body, Locale.GERMANY);
            } catch (RuntimeException e) {
                findings.add(RenderLimit.isTimeout(e) ? TemplateValidator.finding(e)
                        : TemplateFinding.error(1, 1, Code.RENDER_FAILED, Map.of("reason", reason(e))));
            }
        }
        return List.copyOf(findings);
    }

    /** A preview: page images of a document, or subject and text of an email. */
    record Preview(List<String> pages, String subject, String text) {

        @Override
        public String toString() {
            return "Preview[pages=" + pages.size() + "]";
        }
    }

    /**
     * The document with example data in the organization's letter layout as PNG data URIs, or the subject and text
     * of an email. Rendering has the time limit of previews (requirement 217, L6).
     */
    @Transactional(readOnly = true)
    Preview preview(DocumentType type, String body, Locale locale) {
        TemplateChecker.Result result = TemplateChecker.check(body, templates.variables(type));
        if (!result.ok()) {
            throw new TemplateInvalidException(Map.of("body", result.findings()));
        }
        Map<String, Object> data = ExampleData.of(templates.variables(type));
        if (type.email()) {
            EmailText.Email email = limit.call(() -> EmailText.of(engine.render(result.template().orElseThrow(), data,
                    locale)));
            return new Preview(List.of(), email.subject(), email.text());
        }
        boolean german = Locale.GERMAN.getLanguage().equals(locale.getLanguage());
        List<InfoRow> info = List.of(InfoRow.date(german ? "01.03.2027" : "01/03/2027", locale));
        PageFrame frame = type.addressed()
                ? frames.letter(german ? List.of("Frau", "Mia Beispiel", "Musterweg 3", "10115 Berlin")
                        : List.of("Ms Mia Example", "Musterweg 3", "10115 Berlin"), info, locale)
                : frames.document(info, locale);
        return new Preview(limit.call(() -> PdfPages.images(pdf.pdf(PdfRenderer.framed(
                engine.render(result.template().orElseThrow(), data, locale), frame)))), null, null);
    }

    private Status status(Stored stored) {
        if (!TemplateChecker.check(stored.body(), templates.variables(stored.type())).ok()) {
            return Status.BROKEN;
        }
        return stored.shippedHash().equals(templates.shippedHash(stored.type())) ? Status.CHANGED : Status.OUTDATED;
    }

    private static String language(String language) {
        if (!LANGUAGES.contains(language)) {
            throw new org.opentenancy.shared.api.FieldValidationException("language", "Unsupported");
        }
        return language;
    }

    private static String reason(Throwable e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage();
        message = message.lines().findFirst().orElse("");
        return message.length() > 200 ? message.substring(0, 200) + "…" : message;
    }
}
