package org.opentenancy.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;

import org.junit.jupiter.api.Test;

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
}
