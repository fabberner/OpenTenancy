package org.opentenancy.shared.template;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.File;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.opentenancy.shared.pdf.PdfRenderer;
import org.opentenancy.shared.pdf.RenderLimit;
import org.opentenancy.shared.template.TemplateFinding.Code;
import org.junit.jupiter.api.Test;

/** Rendering checked templates with prepared data, and the full check with a test render (requirement 054). */
class SafeTemplateEngineTest {

    private final SafeTemplateEngine engine = new SafeTemplateEngine();

    private CheckedTemplate checked(String source) {
        return TemplateChecker.check(source, TemplateCheckerTest.VARIABLES).template().orElseThrow();
    }

    @Test
    void rendersValuesEscapedWithLoopsAndConditions() {
        String html = engine.render(checked("""
                <h1 th:text="${title}">x</h1>
                <ul><li th:each="row : ${rows}">[[${row.item}]]: <b th:text="${row.amount}">0</b></li></ul>
                <p th:if="${fee}">Gebühr</p><p th:unless="${fee}">keine Gebühr</p>"""),
                Map.of("title", "<script>alert(1)</script> & Co", "fee", false,
                        "rows", List.of(Map.of("item", "Miete", "amount", "750,00 €"),
                                Map.of("item", "Vorauszahlung", "amount", "180,00 €"))),
                Locale.GERMANY);

        assertThat(html).contains("<h1>&lt;script&gt;alert(1)&lt;/script&gt; &amp; Co</h1>")
                .contains("<li>Miete: <b>750,00 €</b></li>").contains("<li>Vorauszahlung: <b>180,00 €</b></li>")
                .contains("keine Gebühr").doesNotContain(">Gebühr<");
    }

    @Test
    void valuesAreNeverEvaluatedAgain() {
        String html = engine.render(checked("<p th:text=\"${title}\">x</p><p>[[${title}]]</p>"),
                Map.of("title", "${T(java.lang.Runtime).getRuntime()} [[${x}]] __${y}__"), Locale.GERMANY);

        assertThat(html).isEqualTo("<p>${T(java.lang.Runtime).getRuntime()} [[${x}]] __${y}__</p>"
                + "<p>${T(java.lang.Runtime).getRuntime()} [[${x}]] __${y}__</p>");
    }

    @Test
    void refusesDataThatIsNoTextFlagListOrMap() {
        CheckedTemplate template = checked("<p th:text=\"${title}\">x</p>");
        assertThatThrownBy(() -> engine.render(template, Map.of("title", new File("/")), Locale.GERMANY))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("title");
        assertThatThrownBy(() -> engine.render(template,
                Map.of("rows", List.of(Map.of("item", 42))), Locale.GERMANY))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("rows[0].item");
    }

    @Test
    void exampleDataFillsEveryDeclaredVariable() {
        Map<String, Object> data = ExampleData.of(TemplateCheckerTest.VARIABLES);

        assertThat(data).containsEntry("title", "Zahlungserinnerung").containsEntry("fee", true)
                .containsEntry("recipient", List.of("Frau Mia Schulz", "Frau Mia Schulz"));
        assertThat(data.get("rows")).asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST).hasSize(2);
        assertThat(data).containsEntry("images", Map.of("logo", ExampleData.EXAMPLE_IMAGE));
    }

    @Test
    void validatorRendersAPdfAndReportsLayoutFailures() {
        TemplateValidator validator = new TemplateValidator(engine, new PdfRenderer(),
                new RenderLimit(Duration.ofSeconds(60)));
        String document = """
                <html><head><style>body { font-family: 'Liberation Sans'; }</style></head>
                <body><img th:src="${images.logo}" /><h1 th:text="${title}">x</h1></body></html>""";

        assertThat(validator.validate(document, TemplateCheckerTest.VARIABLES)).isEmpty();
        // HTML entities that are no XML entities cannot be laid out by OpenHTMLtoPDF.
        assertThat(validator.validate("<html><body><p>a&nbsp;b</p></body></html>", TemplateCheckerTest.VARIABLES))
                .extracting(TemplateFinding::code).containsExactly(Code.RENDER_FAILED);
        assertThat(validator.validate("<p th:utext=\"${title}\">x</p>", TemplateCheckerTest.VARIABLES))
                .extracting(TemplateFinding::code).containsExactly(Code.FORBIDDEN_ATTRIBUTE);
    }
}
