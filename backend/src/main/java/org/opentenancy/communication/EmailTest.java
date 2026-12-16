package org.opentenancy.communication;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.Locale;

import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.internet.MimeMessage;
import javax.net.ssl.SSLException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * The test email of the organization settings (requirement 146): sent at once, past the outbox, to the administrator's
 * own address, so that a wrong SMTP configuration shows up right away. When a shared mailbox sends the emails of the
 * organization, the test email takes the same way (requirement 218). Failures are named by their kind – never with
 * the server's message, which can quote the user name.
 */
@Component
class EmailTest {

    private static final Logger LOG = LoggerFactory.getLogger(EmailTest.class);

    /** Why the test email failed. */
    enum Problem {
        /** The server refused the user name or password. */
        AUTHENTICATION,
        /** The server could not be reached: wrong host or port, or a firewall. */
        CONNECTION,
        /** The TLS handshake failed: STARTTLS on port 465 or SSL on 587, or an unknown certificate. */
        TLS,
        /** No SMTP server is configured. */
        NOT_CONFIGURED,
        /** Something else; see the log. */
        OTHER
    }

    /** The configuration as the settings page shows it: no user name, no password. */
    record Settings(String from, String host, int port, boolean configured) {
    }

    private final JavaMailSender mail;
    private final MessageSource messages;
    private final Settings settings;
    private final SystemMailRoute route;

    EmailTest(JavaMailSender mail, MessageSource messages, @Value("${app.mail.from}") String from,
            @Value("${spring.mail.host:}") String host, @Value("${spring.mail.port:25}") int port,
            SystemMailRoute route) {
        this.route = route;
        this.mail = mail;
        this.messages = messages;
        // Empty, the placeholder of .env.example or the local default port 25: emails cannot go out.
        boolean configured = host != null && !host.isBlank() && !host.contains("example.")
                && !("localhost".equals(host) && port == 25);
        this.settings = new Settings(from, host, port, configured);
    }

    Settings settings() {
        return settings;
    }

    /** Sends the test email; empty if it went out, else the problem. */
    java.util.Optional<Problem> send(String to, Locale locale) {
        boolean throughMailbox = route.sender().isPresent();
        if (!throughMailbox && !settings.configured()) {
            return java.util.Optional.of(Problem.NOT_CONFIGURED);
        }
        try {
            if (throughMailbox) {
                route.send((session, address) -> message(new MimeMessage(session), address, to, locale));
            } else {
                mail.send(message(mail.createMimeMessage(), settings.from(), to, locale));
            }
            LOG.info("Test email sent");
            return java.util.Optional.empty();
        } catch (MailException | jakarta.mail.MessagingException e) {
            Problem problem = classify(e);
            LOG.warn("Test email failed: {} ({})", problem, e.getClass().getSimpleName());
            return java.util.Optional.of(problem);
        }
    }

    private MimeMessage message(MimeMessage message, String from, String to, Locale locale)
            throws jakarta.mail.MessagingException {
        MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
        helper.setFrom(from);
        helper.setTo(to);
        helper.setSubject(messages.getMessage("email.test.subject", null, locale));
        helper.setText(messages.getMessage("email.test.text", null, locale));
        return message;
    }

    /** The kind of failure from the exception and its causes. */
    static Problem classify(Throwable error) {
        if (error instanceof MailAuthenticationException) {
            return Problem.AUTHENTICATION;
        }
        for (Throwable t = error; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof AuthenticationFailedException) {
                return Problem.AUTHENTICATION;
            }
            if (t instanceof SSLException) {
                return Problem.TLS;
            }
            if (t instanceof ConnectException || t instanceof UnknownHostException
                    || t instanceof SocketTimeoutException) {
                return Problem.CONNECTION;
            }
            if (t instanceof jakarta.mail.MessagingException me && me.getNextException() != null
                    && me.getNextException() != t) {
                Problem next = classify(me.getNextException());
                if (next != Problem.OTHER) {
                    return next;
                }
            }
        }
        return Problem.OTHER;
    }
}
