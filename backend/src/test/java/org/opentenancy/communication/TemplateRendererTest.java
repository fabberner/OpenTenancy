package org.opentenancy.communication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;
import java.util.Map;

import org.opentenancy.communication.TemplateRenderer.Paragraph;
import org.opentenancy.communication.TemplateRenderer.Rendered;
import org.opentenancy.communication.TemplateRenderer.Span;
import org.opentenancy.shared.template.TemplateFinding;
import org.opentenancy.shared.template.TemplateFinding.Code;
import org.junit.jupiter.api.Test;

/** Placeholders, paragraphs, bold text and safety of the letter templates (ADR-015). */
class TemplateRendererTest {

    @Test
    void fillsPlaceholdersIntoParagraphsWithBoldText() {
        Rendered letter = TemplateRenderer.render("Ihr Mietverhältnis {{ lease.reference }}", """
                {{recipient.salutation}}

                die Miete beträgt **{{lease.baseRent}}** ab sofort.
                Zweite Zeile.



                Mit freundlichen Grüßen""", Map.of("lease.reference", "M-000001", "lease.baseRent", "750,00 €",
                "recipient.salutation", "Sehr geehrte Frau Schulz,"));

        assertThat(letter.subject()).isEqualTo("Ihr Mietverhältnis M-000001");
        assertThat(letter.paragraphs()).containsExactly(
                new Paragraph(List.of(new Span("Sehr geehrte Frau Schulz,", false))),
                new Paragraph(List.of(new Span("die Miete beträgt ", false), new Span("750,00 €", true),
                        new Span(" ab sofort.\nZweite Zeile.", false))),
                new Paragraph(List.of(new Span("Mit freundlichen Grüßen", false))));
        assertThat(letter.missing()).isEmpty();
        assertThat(letter.plainText()).isEqualTo("""
                Sehr geehrte Frau Schulz,

                die Miete beträgt 750,00 € ab sofort.
                Zweite Zeile.

                Mit freundlichen Grüßen""");
    }

    @Test
    void valuesAreTextNeverFormattingOrMarkup() {
        Rendered letter = TemplateRenderer.render("x", "Hallo {{tenant.names}} **ok", Map.of("tenant.names",
                "**<script>alert(1)</script>** {{organization.name}} $1 \\"));

        // Inserted values are not parsed for bold or placeholders; an unpaired ** stays as text.
        assertThat(letter.paragraphs().getFirst().spans()).containsExactly(
                new Span("Hallo **<script>alert(1)</script>** {{organization.name}} $1 \\ ", false),
                new Span("**ok", false));
        assertThat(letter.html()).contains("&lt;script&gt;").doesNotContain("<script>");
    }

    @Test
    void missingValuesRenderEmptyAndAreReported() {
        Rendered letter = TemplateRenderer.render("{{lease.reference}}", "Ab {{increase.effectiveDate}}.",
                Map.of());

        assertThat(letter.subject()).isEmpty();
        assertThat(letter.plainText()).isEqualTo("Ab .");
        assertThat(letter.missing()).containsExactly("lease.reference", "increase.effectiveDate");
    }

    @Test
    void anEmptyFieldLineIsLeftOutAndNotReported() {
        String body = """
                hiermit beauftragen wir Sie:

                **Ort:** {{ticket.place}}
                **Kostenrahmen:** {{ticket.costLimit}}
                Bitte melden Sie sich.""";

        Rendered without = TemplateRenderer.render("Auftrag", body, Map.of("ticket.place", "WE 01"));
        assertThat(without.plainText()).isEqualTo("hiermit beauftragen wir Sie:\n\nOrt: WE 01\nBitte melden Sie sich.");
        assertThat(without.missing()).isEmpty();

        Rendered with = TemplateRenderer.render("Auftrag", body,
                Map.of("ticket.place", "WE 01", "ticket.costLimit", "300,00 €"));
        assertThat(with.plainText()).contains("Kostenrahmen: 300,00 €");
    }

    @Test
    void sentencesAndLinesOfPlaceholdersOnlyStay() {
        Rendered letter = TemplateRenderer.render("x", """
                {{recipient.salutation}}
                die Miete steigt ab {{increase.effectiveDate}}: neu {{increase.newRent}}.""", Map.of());

        assertThat(letter.plainText()).isEqualTo("\ndie Miete steigt ab : neu .");
        assertThat(letter.missing())
                .containsExactly("recipient.salutation", "increase.effectiveDate", "increase.newRent");
    }

    @Test
    void placeholdersAreWhitelistedPerCategory() {
        String text = "{{recipient.salutation}} {{ticket.reference}} {{increase.newRent}} {{foo.bar}}";

        assertThat(TemplateRenderer.unknown(text, TemplateCategory.CONTRACTOR))
                .containsExactly("increase.newRent", "foo.bar");
        assertThat(TemplateRenderer.unknown(text, TemplateCategory.RENT_INCREASE))
                .containsExactly("ticket.reference", "foo.bar");
        assertThat(TemplateRenderer.unknown("{{lease.reference}}", TemplateCategory.GENERAL))
                .containsExactly("lease.reference");
        assertThat(TemplateRenderer.unknown("{{ not a placeholder }} {{x}}", TemplateCategory.GENERAL)).isEmpty();
    }

    @Test
    void shippedTemplatesUseOnlyTheirPlaceholders() {
        for (ShippedTemplates.Shipped template : ShippedTemplates.ALL) {
            assertThat(TemplateRenderer.unknown(template.subject() + template.body(), template.category()))
                    .as(template.code()).isEmpty();
        }
    }

    @Test
    void findingsOfALetterTextCarryLineAndColumn() {
        List<TemplateFinding> findings = TemplateRenderer.findings("""
                {{recipient.salutation}}

                die Miete für {{ lease.number }} beträgt **{{lease.baseRent}}.
                {{nicht gültig}} und {{ticket.title}}

                **fett** ist gepaart""", TemplateCategory.TENANT);

        assertThat(findings).extracting(TemplateFinding::line, TemplateFinding::column, TemplateFinding::code,
                f -> f.params().getOrDefault("name", "")).containsExactly(
                        tuple(3, 15, Code.UNKNOWN_PLACEHOLDER, "lease.number"),
                        tuple(3, 42, Code.UNPAIRED_BOLD, ""),
                        tuple(4, 1, Code.MALFORMED_PLACEHOLDER, "{{nicht gültig}}"),
                        tuple(4, 22, Code.UNKNOWN_PLACEHOLDER, "ticket.title"));
        assertThat(findings).filteredOn(TemplateFinding::isError).hasSize(2);
        assertThat(TemplateRenderer.findings("Ihr Mietverhältnis {{lease.reference}}", TemplateCategory.TENANT))
                .isEmpty();
    }

    @Test
    void anIndentedEmptyFieldLineIsLeftOutToo() {
        Rendered letter = TemplateRenderer.render("x", "Auftrag\n \t Ort: {{ticket.place}}\n  Ende", Map.of());

        assertThat(letter.plainText()).isEqualTo("Auftrag\n  Ende");
        assertThat(letter.missing()).isEmpty();
    }
}
