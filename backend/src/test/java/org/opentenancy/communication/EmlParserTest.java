package org.opentenancy.communication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.opentenancy.communication.EmlParser.ParsedEmail;
import org.opentenancy.communication.EmlParser.UnreadableEmailException;
import org.junit.jupiter.api.Test;

/** Requirement 093: reading `.eml` files for notes. */
class EmlParserTest {

    private static byte[] eml(String text) {
        return text.replace("\n", "\r\n").getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void readsAPlainTextEmailWithEncodedHeaders() {
        ParsedEmail email = EmlParser.parse(eml("""
                From: =?UTF-8?Q?J=C3=BCrgen_M=C3=BCller?= <juergen@example.com>
                To: Hausverwaltung <info@example.com>, Zweite <zwei@example.com>
                Subject: =?UTF-8?Q?Heizung_f=C3=A4llt_aus?=
                Date: Mon, 30 Nov 2026 08:15:00 +0100
                MIME-Version: 1.0
                Content-Type: text/plain; charset=UTF-8
                Content-Transfer-Encoding: quoted-printable

                Guten Tag,=0A=0Adie Heizung in der Wohnung ist kalt. Gr=C3=BC=C3=9Fe
                """));

        assertThat(email.subject()).isEqualTo("Heizung fällt aus");
        assertThat(email.fromName()).isEqualTo("Jürgen Müller");
        assertThat(email.fromAddress()).isEqualTo("juergen@example.com");
        assertThat(email.to()).contains("info@example.com").contains("zwei@example.com");
        assertThat(email.sentAt()).isEqualTo(Instant.parse("2026-11-30T07:15:00Z"));
        assertThat(email.text()).startsWith("Guten Tag,").contains("ist kalt. Grüße");
        assertThat(email.attachments()).isEmpty();
    }

    @Test
    void prefersThePlainTextAndKeepsAttachments() {
        ParsedEmail email = EmlParser.parse(eml("""
                From: anna@example.com
                Subject: Rechnung
                MIME-Version: 1.0
                Content-Type: multipart/mixed; boundary="outer"

                --outer
                Content-Type: multipart/alternative; boundary="inner"

                --inner
                Content-Type: text/plain; charset=UTF-8

                Anbei die Rechnung.
                --inner
                Content-Type: text/html; charset=UTF-8

                <p>Anbei <b>die</b> Rechnung.</p>
                --inner--
                --outer
                Content-Type: application/pdf; name="Rechnung.pdf"
                Content-Disposition: attachment; filename="Rechnung.pdf"
                Content-Transfer-Encoding: base64

                JVBERi0xLjQK
                --outer--
                """));

        assertThat(email.text()).isEqualTo("Anbei die Rechnung.");
        assertThat(email.attachments()).hasSize(1);
        assertThat(email.attachments().getFirst().fileName()).isEqualTo("Rechnung.pdf");
        assertThat(email.attachments().getFirst().mimeType()).isEqualTo("application/pdf");
        assertThat(new String(email.attachments().getFirst().content(), StandardCharsets.US_ASCII))
                .startsWith("%PDF-1.4");
    }

    @Test
    void convertsHtmlToTextWithoutScripts() {
        ParsedEmail email = EmlParser.parse(eml("""
                From: anna@example.com
                Subject: Nur HTML
                MIME-Version: 1.0
                Content-Type: text/html; charset=UTF-8

                <html><head><style>p{color:red}</style></head><body><script>alert(1)</script>
                <p>Erste Zeile&nbsp;&amp; mehr</p><p>Zweite&#33; &euro; &#x263A;</p></body></html>
                """));

        assertThat(email.text()).isEqualTo("Erste Zeile & mehr\nZweite! € ☺");
        assertThat(email.text()).doesNotContain("alert").doesNotContain("color");
    }

    @Test
    void refusesFilesThatAreNoEmail() {
        assertThatThrownBy(() -> EmlParser.parse(new byte[0])).isInstanceOf(UnreadableEmailException.class);
        assertThatThrownBy(() -> EmlParser.parse("%PDF-1.4 not an email".getBytes(StandardCharsets.US_ASCII)))
                .isInstanceOf(UnreadableEmailException.class);
    }
}
