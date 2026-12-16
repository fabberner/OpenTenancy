package org.opentenancy.communication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.net.ConnectException;
import java.util.Locale;
import java.util.Properties;

import javax.net.ssl.SSLHandshakeException;

import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetupTest;
import org.opentenancy.communication.EmailTest.Problem;
import jakarta.mail.MessagingException;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/** The test email names the kind of failure (requirement 146). */
class EmailTestTest {

    @Test
    void aWrongPasswordIsAnAuthenticationProblem() {
        GreenMail server = new GreenMail(ServerSetupTest.SMTP.dynamicPort())
                .withConfiguration(GreenMailConfiguration.aConfig().withUser("operator", "right"));
        server.start();
        try {
            JavaMailSenderImpl sender = new JavaMailSenderImpl();
            sender.setHost("localhost");
            sender.setPort(server.getSmtp().getPort());
            sender.setUsername("operator");
            sender.setPassword("wrong");
            Properties properties = new Properties();
            properties.put("mail.smtp.auth", "true");
            sender.setJavaMailProperties(properties);

            EmailTest test = new EmailTest(sender, messages(), "noreply@example.com", "localhost",
                    server.getSmtp().getPort(), NO_ROUTE);

            assertThat(test.send("admin@example.com", Locale.ENGLISH)).contains(Problem.AUTHENTICATION);
            assertThat(server.getReceivedMessages()).isEmpty();
        } finally {
            server.stop();
        }
    }

    @Test
    void aClosedPortIsAConnectionProblemAndNoServerIsNotConfigured() {
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost("localhost");
        sender.setPort(1);
        EmailTest closed = new EmailTest(sender, messages(), "noreply@example.com", "localhost", 1, NO_ROUTE);
        assertThat(closed.send("admin@example.com", Locale.ENGLISH)).contains(Problem.CONNECTION);

        EmailTest none = new EmailTest(mock(JavaMailSenderImpl.class), messages(), "noreply@example.com", "", 587,
                NO_ROUTE);
        assertThat(none.settings().configured()).isFalse();
        assertThat(none.send("admin@example.com", Locale.ENGLISH)).contains(Problem.NOT_CONFIGURED);
        assertThat(new EmailTest(sender, messages(), "x@example.com", "localhost", 25, NO_ROUTE).settings()
                .configured()).isFalse();
        assertThat(new EmailTest(sender, messages(), "x@example.com", "smtp.example.com", 587, NO_ROUTE).settings()
                .configured()).isFalse();
    }

    @Test
    void tlsAndOtherFailuresAreNamed() {
        assertThat(EmailTest.classify(new MailSendException("x",
                new MessagingException("x", new SSLHandshakeException("handshake"))))).isEqualTo(Problem.TLS);
        assertThat(EmailTest.classify(new MailSendException("x", new ConnectException("refused"))))
                .isEqualTo(Problem.CONNECTION);
        assertThat(EmailTest.classify(new MailSendException("554 rejected"))).isEqualTo(Problem.OTHER);
    }

    /** No shared mailbox sends the emails: the installation's server. */
    static final SystemMailRoute NO_ROUTE = new SystemMailRoute() {

        @Override
        public java.util.Optional<Sender> sender() {
            return java.util.Optional.empty();
        }

        @Override
        public java.util.Optional<jakarta.mail.internet.MimeMessage> send(MessageBuilder builder) {
            return java.util.Optional.empty();
        }
    };

    private static StaticMessageSource messages() {
        StaticMessageSource messages = new StaticMessageSource();
        messages.addMessage("email.test.subject", Locale.ENGLISH, "Test");
        messages.addMessage("email.test.text", Locale.ENGLISH, "Test text");
        return messages;
    }
}
