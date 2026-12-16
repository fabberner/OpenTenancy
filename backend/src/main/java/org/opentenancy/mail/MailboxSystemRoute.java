package org.opentenancy.mail;

import java.time.Clock;
import java.util.Optional;

import org.opentenancy.communication.SystemMailRoute;
import org.opentenancy.mail.MailConnector.Credentials;
import org.opentenancy.mail.MailConnector.MailProblem;
import org.opentenancy.mail.MailboxRepository.Mailbox;
import jakarta.mail.internet.MimeMessage;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sends the emails of the application through the shared mailbox an administrator chose (requirement 218): its SMTP
 * server with its sign-in, OAuth included. A refused sign-in is also recorded at the mailbox, so the inbox and the
 * settings show it as for reading. No copy goes into its "Sent" folder (decision 626).
 */
@Component
class MailboxSystemRoute implements SystemMailRoute {

    private final MailboxRepository mailboxes;
    private final MailboxService service;
    private final MailConnector connector;
    private final TransactionTemplate transactions;
    private final Clock clock;

    MailboxSystemRoute(MailboxRepository mailboxes, MailboxService service, MailConnector connector,
            PlatformTransactionManager transactionManager, Clock clock) {
        this.mailboxes = mailboxes;
        this.service = service;
        this.connector = connector;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    @Override
    public Optional<Sender> sender() {
        return chosen().map(m -> new Sender(m.id(), m.address()));
    }

    @Override
    public Optional<MimeMessage> send(MessageBuilder builder) {
        Optional<Mailbox> chosen = chosen();
        if (chosen.isEmpty()) {
            return Optional.empty();
        }
        Mailbox mailbox = chosen.get();
        Credentials credentials;
        try {
            credentials = transactions.execute(status -> service.credentials(mailbox));
        } catch (MailProblem e) {
            throw failure(mailbox, e);
        } catch (RuntimeException e) {
            // No sign-in, no key or an unreadable password: the mailbox cannot send at all.
            throw new MailAuthenticationException("The shared mailbox cannot sign in", e);
        }
        try {
            return Optional.of(connector.send(mailbox, credentials,
                    session -> builder.build(session, mailbox.address())));
        } catch (MailProblem e) {
            throw failure(mailbox, e);
        }
    }

    private RuntimeException failure(Mailbox mailbox, MailProblem e) {
        if (e.kind() == MailProblem.Kind.AUTHENTICATION) {
            transactions.executeWithoutResult(status -> mailboxes.checked(mailbox.id(), clock.instant(),
                    MailProblem.Kind.AUTHENTICATION.name()));
            return new MailAuthenticationException(e);
        }
        // The cause stays: EmailFailure recognises refused addresses in it.
        return new MailSendException("The shared mailbox did not take the email",
                e.getCause() == null ? e : e.getCause());
    }

    private Optional<Mailbox> chosen() {
        return transactions.execute(status -> mailboxes.systemSender());
    }
}
