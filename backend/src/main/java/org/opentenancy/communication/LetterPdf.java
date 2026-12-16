package org.opentenancy.communication;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.opentenancy.communication.TemplateRenderer.Rendered;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.pdf.PdfRenderer;
import org.opentenancy.templates.DocumentTemplates;
import org.opentenancy.templates.DocumentType;
import org.opentenancy.templates.LetterFrames;
import org.opentenancy.templates.LetterFrames.InfoRow;
import org.springframework.stereotype.Component;

/**
 * Places a rendered letter (ADR-015) into {@code letter.html} and the letter layout of the organization
 * (requirement 055): letterhead, address field with sender line, date and footer come from the layout.
 */
@Component
class LetterPdf {

    private final DocumentTemplates templates;
    private final LetterFrames frames;
    private final PdfRenderer pdf;

    LetterPdf(DocumentTemplates templates, LetterFrames frames, PdfRenderer pdf) {
        this.templates = templates;
        this.frames = frames;
        this.pdf = pdf;
    }

    /** Checks the letter template and the layout before a run of letters (requirement 217, L41). */
    void requireUsable() {
        templates.requireUsable(DocumentType.LETTER);
        frames.requireUsable();
    }

    /**
     * Stairwell notices of a circular (requirement 178): one A4 page per building in large print with the text, the
     * organization and how to reach it; no names of tenants. A fixed layout, not a customizable template.
     */
    byte[] notice(Rendered text, List<String> buildings, String organization, String contact, LocalDate date) {
        Map<String, Object> variables = new java.util.HashMap<>(variables(text));
        variables.put("buildings", buildings);
        variables.put("organization", organization);
        variables.put("contact", contact == null ? "" : contact);
        variables.put("date", LetterFacts.date(date));
        return pdf.render("circular-notice", variables, DocumentLanguage.locale());
    }

    byte[] render(List<String> recipient, LocalDate date, Rendered letter) {
        return templates.render(DocumentType.LETTER, variables(letter), DocumentLanguage.locale(),
                frames.letter(recipient, List.of(InfoRow.date(LetterFacts.date(date), DocumentLanguage.locale())),
                        DocumentLanguage.locale()));
    }

    private static Map<String, Object> variables(Rendered letter) {
        // Maps instead of records: the template engine reads properties of maps reliably.
        List<Map<String, Object>> paragraphs = letter.paragraphs().stream()
                .map(p -> Map.<String, Object>of("spans", p.spans().stream()
                        .map(s -> Map.<String, Object>of("text", s.text(), "bold", s.bold())).toList()))
                .toList();
        return Map.of("subject", letter.subject(), "paragraphs", paragraphs);
    }
}
