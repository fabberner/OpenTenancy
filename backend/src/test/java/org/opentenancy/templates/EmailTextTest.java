package org.opentenancy.templates;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Subject and plain text of rendered email templates (requirement 056). */
class EmailTextTest {

    @Test
    void subjectFromTheTitleAndParagraphsSeparatedByBlankLines() {
        EmailText.Email email = EmailText.of("""
                <!DOCTYPE html><html><head><meta charset="UTF-8" />
                <title>Einladung:  Demo &amp; Co</title></head>
                <body>
                  <!-- comment -->
                  <p>Guten Tag,</p>
                  <p>bitte öffnen Sie <strong>den Link</strong>:<br/>https://example.com/x?a=1&amp;b=2</p>
                  <ul><li>eins</li><li>zwei</li></ul>
                  <p>Mit freundlichen Grüßen</p>
                </body></html>""");

        assertThat(email.subject()).isEqualTo("Einladung: Demo & Co");
        assertThat(email.text()).isEqualTo("""
                Guten Tag,

                bitte öffnen Sie den Link:
                https://example.com/x?a=1&b=2

                eins

                zwei

                Mit freundlichen Grüßen""");
        assertThat(email.toString()).doesNotContain("Demo");
    }

    @Test
    void textWithoutBodyOrTitle() {
        EmailText.Email email = EmailText.of("<p>Nur Text</p>");

        assertThat(email.subject()).isEmpty();
        assertThat(email.text()).isEqualTo("Nur Text");
    }
}
