package org.opentenancy.shared.template;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.opentenancy.shared.template.TemplateFinding.Code;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The restricted template language (ADR-027, requirement 054): allowed constructs, the attack catalogue, positions. */
class TemplateCheckerTest {

    static final List<TemplateVariable> VARIABLES = List.of(
            TemplateVariable.map("lease", "Mietvertrag", "Lease",
                    TemplateVariable.text("reference", "Nummer", "Reference", "M-000001")),
            TemplateVariable.list("rows", "Posten", "Items", null,
                    TemplateVariable.text("item", "Posten", "Item", "Nettokaltmiete"),
                    TemplateVariable.text("amount", "Betrag", "Amount", "750,00 €")),
            TemplateVariable.list("recipient", "Anschrift", "Address", "Frau Mia Schulz"),
            TemplateVariable.flag("fee", "Mit Gebühr", "With fee"),
            TemplateVariable.text("title", "Titel", "Title", "Zahlungserinnerung"),
            TemplateVariable.map("images", "Bilder", "Images",
                    TemplateVariable.image("logo", "Logo", "Logo")));

    private static TemplateChecker.Result check(String source) {
        return TemplateChecker.check(source, VARIABLES);
    }

    private static List<Code> errors(String source) {
        return check(source).findings().stream().filter(TemplateFinding::isError).map(TemplateFinding::code)
                .toList();
    }

    @Test
    void refusesLoopsNestedTooDeeply() {
        String four = "<th:block th:each=\"r : ${rows}\">".repeat(4) + "x" + "</th:block>".repeat(4);
        String five = "<th:block th:each=\"r : ${rows}\">".repeat(5) + "x" + "</th:block>".repeat(5);

        assertThat(errors(four)).isEmpty();
        assertThat(errors(five)).containsExactly(Code.TOO_MANY_NESTED_LOOPS);
        // Loops after each other are not nested.
        assertThat(errors(four + four)).isEmpty();
    }

    @Test
    void acceptsTheAllowedConstructs() {
        TemplateChecker.Result result = check("""
                <!DOCTYPE html>
                <html xmlns:th="http://www.thymeleaf.org" lang="de">
                <head><meta charset="UTF-8" /><style>h1 { color: #003366; } .logo { background: url('data:image/png;base64,AA'); }</style></head>
                <body>
                  <img th:src="${images.logo}" alt="Logo" />
                  <h1 th:text="${title}" class="title">Titel</h1>
                  <div th:each="line : ${recipient}" th:text="${line}">Zeile</div>
                  <p>Vertrag [[${lease.reference}]]<br/>neue Zeile</p>
                  <table><tr th:each="row : ${rows}" th:if="${row.amount}" th:class="${row.item}">
                    <td th:text="${row.item}">Posten</td><td data-th-text="${row.amount}">0</td></tr></table>
                  <th:block th:if="${fee}"><p>Gebühr</p></th:block>
                  <p th:unless="not ${fee}">ohne</p>
                  <a href="https://example.com">Link</a> <a href="mailto:info@example.com">Mail</a>
                  <!-- ein Kommentar -->
                </body>
                </html>""");

        assertThat(result.findings()).isEmpty();
        assertThat(result.ok()).isTrue();
    }

    /** Everything that would let a template evaluate code, load resources or run scripts. */
    @ParameterizedTest
    @ValueSource(strings = {
        "<p th:text=\"${lease.reference.toString()}\">x</p>",
        "<p th:text=\"${T(java.lang.Runtime).getRuntime().exec('id')}\">x</p>",
        "<p th:text=\"${@environment.getProperty('x')}\">x</p>",
        "<p th:text=\"${#ctx}\">x</p>",
        "<p th:text=\"#{key}\">x</p>",
        "<p th:text=\"*{reference}\">x</p>",
        "<p th:text=\"${title} + 'x'\">x</p>",
        "<p th:text=\"'literal'\">x</p>",
        "<p th:text=\"|Hallo ${title}|\">x</p>",
        "<p th:text=\"__${title}__\">x</p>",
        "<p th:text=\"${__${title}__}\">x</p>",
        "<p th:text=\"${title ?: 'x'}\">x</p>",
        "<p th:text=\"${new java.io.File('/')}\">x</p>",
        "<p th:if=\"${title == 'x'}\">x</p>",
        "<p th:if=\"${title} and ${fee}\">x</p>",
        "<p>[[${title.length()}]]</p>",
        "<p>[[${T(java.lang.System).exit(0)}]]</p>",
        "<p>[[#{key}]]</p>",
        "<tr th:each=\"row, stat : ${rows}\"><td>x</td></tr>",
        "<tr th:each=\"row : ${rows.subList(0,1)}\"><td>x</td></tr>",
    })
    void refusesExpressionsThatAreNoPlainPath(String source) {
        assertThat(errors(source)).containsAnyOf(Code.FORBIDDEN_EXPRESSION, Code.UNKNOWN_VARIABLE);
        assertThat(check(source).ok()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "<p th:utext=\"${title}\">x</p>",
        "<p TH:UTEXT=\"${title}\">x</p>",
        "<p data-th-utext=\"${title}\">x</p>",
        "<div th:insert=\"~{other :: part}\">x</div>",
        "<div th:replace=\"~{other}\">x</div>",
        "<div th:include=\"other\">x</div>",
        "<div th:fragment=\"part\">x</div>",
        "<div th:with=\"x=${title}\">x</div>",
        "<div th:attr=\"onclick=${title}\">x</div>",
        "<div th:onclick=\"${title}\">x</div>",
        "<a th:href=\"@{http://evil.example}\">x</a>",
        "<div th:inline=\"javascript\">x</div>",
        "<div th:object=\"${lease}\">x</div>",
        "<div th:switch=\"${title}\">x</div>",
        "<p onclick=\"alert(1)\">x</p>",
        "<p th:src=\"${images.logo}\">x</p>",
    })
    void refusesOtherThymeleafAndEventAttributes(String source) {
        assertThat(errors(source)).contains(Code.FORBIDDEN_ATTRIBUTE);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "<script>alert(1)</script>",
        "<link rel=\"stylesheet\" href=\"https://evil.example/x.css\" />",
        "<iframe src=\"data:image/png;base64,AA\"></iframe>",
        "<object data=\"x\"></object>",
        "<embed src=\"x\" />",
        "<form><input name=\"x\" /></form>",
        "<base href=\"https://evil.example/\" />",
        "<th:remove>x</th:remove>",
    })
    void refusesActiveElements(String source) {
        assertThat(errors(source)).contains(Code.FORBIDDEN_ELEMENT);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "<p>[(${title})]</p>",
        "<style>p { color: red; } [[${title}]]</style>",
    })
    void refusesUnescapedAndCssInlining(String source) {
        assertThat(errors(source)).contains(Code.FORBIDDEN_INLINE);
    }

    @Test
    void refusesPrototypeOnlyCommentBlocksThatHideMarkup() {
        assertThat(errors("<!--/*/ <p th:utext=\"${title}\">x</p> /*/-->")).contains(Code.FORBIDDEN_COMMENT);
    }

    /**
     * Thymeleaf removes parser-level comments before it parses, wherever they stand, so text on both sides would join
     * into an expression the check never saw as one. They are refused everywhere.
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "<!--/* ein Thymeleaf-Kommentar */-->",
        "<p>[[${<!--/* x */-->title.length()}]]</p>",
        "<p>[<!--/* x */-->[${title.length()}]]</p>",
        "<p>[<!--/* x */-->(${title})]</p>",
        "<p th:text=\"${title<!--/* x */-->}\">x</p>",
        "<p title=\"<!--/* x */-->\">x</p>",
        "<style>p { color: red; } <!--/* x */--></style>",
        "<p><![CDATA[ <!--/* x */--> ]]></p>",
    })
    void refusesThymeleafCommentsWhichTheRendererRemovesBeforeParsing(String source) {
        assertThat(errors(source)).contains(Code.FORBIDDEN_COMMENT);
        assertThat(check(source).ok()).isFalse();
    }

    @Test
    void thymeleafCommentsAreReportedOnceWithTheirPosition() {
        assertThat(check("<p>a</p>\n  <!--/* x */--> <!--/*/ y /*/-->").findings())
                .extracting(TemplateFinding::line, TemplateFinding::column, TemplateFinding::code)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(2, 3, Code.FORBIDDEN_COMMENT),
                        org.assertj.core.groups.Tuple.tuple(2, 18, Code.FORBIDDEN_COMMENT));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "<style>@import url('https://evil.example/x.css');</style>",
        "<style>@font-face { font-family: x; src: url('https://evil.example/x.ttf'); }</style>",
        "<p style=\"width: expression(alert(1))\">x</p>",
    })
    void refusesCssImportsFontsAndExpressions(String source) {
        assertThat(errors(source)).contains(Code.FORBIDDEN_CSS);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "<style>body { background: url(https://evil.example/track.png); }</style>",
        "<p style=\"background: url('file:///etc/passwd')\">x</p>",
        "<img src=\"https://evil.example/track.png\" />",
        "<img src=\"file:///etc/passwd\" />",
        "<a href=\"javascript:alert(1)\">x</a>",
        "<img srcset=\"https://evil.example/a.png 2x\" />",
        // Every way of writing url(…) (requirement 107: the pattern changed to one without backtracking).
        "<style>.a { background: url(\"https://evil.example/a(1).png\"); }</style>",
        "<style>.a { background: URL( 'https://evil.example/a.png' ); }</style>",
        "<style>.a { background: url( https://evil.example/a.png ); }</style>",
        "<style>.a { background: url(\"data:image/png;base64,AA\" x); }</style>",
    })
    void refusesExternalUrls(String source) {
        assertThat(errors(source)).contains(Code.FORBIDDEN_URL);
    }

    @Test
    void reportsUnknownVariablesAndWrongKindsWithTheirName() {
        List<TemplateFinding> findings = check("""
                <p th:text="${lease.number}">x</p>
                <p th:text="${rows}">x</p>
                <p th:text="${rows.item}">x</p>
                <p th:text="${fee}">x</p>
                <tr th:each="row : ${title}"><td>x</td></tr>
                <p th:text="${row.item}">outside the loop</p>""").findings();

        assertThat(findings).extracting(TemplateFinding::code, f -> f.params().get("name")).containsExactly(
                org.assertj.core.groups.Tuple.tuple(Code.UNKNOWN_VARIABLE, "lease.number"),
                org.assertj.core.groups.Tuple.tuple(Code.WRONG_KIND, "rows"),
                org.assertj.core.groups.Tuple.tuple(Code.WRONG_KIND, "rows.item"),
                org.assertj.core.groups.Tuple.tuple(Code.WRONG_KIND, "fee"),
                org.assertj.core.groups.Tuple.tuple(Code.WRONG_KIND, "title"),
                org.assertj.core.groups.Tuple.tuple(Code.UNKNOWN_VARIABLE, "row.item"));
    }

    @Test
    void findingsCarryLineAndColumn() {
        List<TemplateFinding> findings = check("""
                <html>
                <body>
                  <p>Betrag:
                     [[${lease.number}]]</p>
                  <p th:utext="${title}">x</p>
                </body>
                </html>""").findings();

        assertThat(findings).extracting(TemplateFinding::line, TemplateFinding::column, TemplateFinding::code)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(4, 6, Code.UNKNOWN_VARIABLE),
                        org.assertj.core.groups.Tuple.tuple(5, 6, Code.FORBIDDEN_ATTRIBUTE));
    }

    @Test
    void reportsUnclosedAndMisnestedElements() {
        List<TemplateFinding> findings = check("""
                <div>
                  <p>offen
                </div>
                <span>x</span></b>""").findings();

        assertThat(findings).extracting(TemplateFinding::code, f -> f.params().get("name")).containsExactly(
                org.assertj.core.groups.Tuple.tuple(Code.UNEXPECTED_CLOSE, "div"),
                org.assertj.core.groups.Tuple.tuple(Code.UNEXPECTED_CLOSE, "b"));
        assertThat(check("<div><p>x</p>").findings()).extracting(TemplateFinding::code, TemplateFinding::line)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(Code.UNCLOSED_ELEMENT, 1));
    }

    @Test
    void refusesTooLargeTemplates() {
        assertThat(errors("x".repeat(TemplateChecker.MAX_LENGTH + 1))).containsExactly(Code.TOO_LARGE);
    }

    @Test
    void loopVariablesShadowAndEndWithTheirElement() {
        assertThat(check("""
                <table><tr th:each="title : ${rows}"><td th:text="${title.item}">x</td></tr></table>
                <p th:text="${title}">x</p>""").findings()).isEmpty();
        assertThat(check("<ul><li th:each=\"line : ${recipient}\">[[${line}]]</li></ul>").findings()).isEmpty();
    }

    @Test
    void positionCountsLinesAndColumns() {
        assertThat(TemplateChecker.position("ab\ncd", 4, 3, 5)).containsExactly(4, 2);
        assertThat(Map.of()).isEmpty();
    }
}
