package org.opentenancy.communication;

import java.util.Optional;

import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

/**
 * The way of the application's emails through a shared mailbox (requirement 218, decisions 624–626): when an
 * administrator chose one, the emails of the organization leave through its SMTP server instead of the installation's.
 * Declared here, implemented by the module {@code mail}; requires the organization to be bound.
 */
public interface SystemMailRoute {

    /** The chosen mailbox; the address is the sender of the emails. */
    record Sender(long mailboxId, String address) {

        @Override
        public String toString() {
            return "Sender[mailboxId=" + mailboxId + ", redacted]";
        }
    }

    /** Builds the email in the session of the mailbox, from its address. */
    @FunctionalInterface
    interface MessageBuilder {
        MimeMessage build(Session session, String fromAddress) throws MessagingException;
    }

    /** The mailbox that sends the emails of the bound organization; empty: the installation's mail server. */
    Optional<Sender> sender();

    /**
     * Sends the email through the chosen mailbox and returns it as sent; empty when none is chosen. A refused sign-in
     * is a {@link org.springframework.mail.MailAuthenticationException}, every other failure a
     * {@link org.springframework.mail.MailSendException}; there is no fallback to the installation's server.
     */
    Optional<MimeMessage> send(MessageBuilder builder);
}
