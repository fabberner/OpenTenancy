package org.opentenancy.shared.text;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The text of an HTML email (requirement 158). */
class HtmlTextTest {

    @Test
    void keepsLineBreaksAndDropsMarkup() {
        assertThat(HtmlText.toText("<style>p{}</style><p>Guten Tag,</p><p>Miete &amp; Kosten<br/>&#8364; 5</p>"))
                .isEqualTo("Guten Tag,\nMiete & Kosten\n€ 5");
    }

    @Test
    void removesSpacesAtTheEndOfLinesOnly() {
        assertThat(HtmlText.toText("a b \t <br>  c\t<br> \t <br>d  e")).isEqualTo("a b\n  c\n\nd  e");
    }

    @Test
    void aLongRunOfSpacesInsideALineIsReadQuickly() {
        String spaces = " ".repeat(100_000);

        String text = assertTimeoutPreemptively(Duration.ofSeconds(2), () -> HtmlText.toText("a" + spaces + "b"));

        assertThat(text).isEqualTo("a" + spaces + "b");
    }

    @Test
    void dropsInvisibleElementsAndKeepsWhatIsNeverClosed() {
        assertThat(HtmlText.toText("<HEAD><title>x</title></head>a<script src='s'>1 < 2</SCRIPT>b<style>p{}</style>c"))
                .isEqualTo("abc");
        assertThat(HtmlText.toText("a<script>b<style>c</style>d<script>e")).isEqualTo("abde");
        assertThat(HtmlText.toText("5 > 3 <b>und</b> 2 < 3")).isEqualTo("5 > 3 und 2 < 3");
    }

    @ParameterizedTest
    @ValueSource(strings = {"<", "<script>", "<script", "<head><style>", "<script></script>", "< ", "&#"})
    void anEmailMadeToBeSlowIsReadQuickly(String part) {
        String html = part.repeat(1_000_000 / part.length());

        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> HtmlText.toText(html));
    }

    @Test
    void decodesNumericEntities() {
        assertThat(HtmlText.toText("&#8364; &#x20AC; &#X20ac; &#128512; &#36;1")).isEqualTo("€ € € 😀 $1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"&#99999999999;", "&#1114112;", "&#x110000;", "&#12ab;", "&#0;", "&#xD800;"})
    void anEntityWithoutACharacterStaysAsText(String entity) {
        assertThat(HtmlText.toText("<p>a" + entity + "b</p>")).isEqualTo("a" + entity + "b");
    }
}
