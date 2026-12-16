package org.opentenancy.communication;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.AddressException;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;

/** What a failed attempt to send an email means for the next one (requirement 209, decision 590). */
final class EmailFailure {

    /** About 21 hours in all: long enough for a server that is down for a day or a night. */
    static final List<Duration> RETRY = List.of(Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(30),
            Duration.ofHours(2), Duration.ofHours(6), Duration.ofHours(12));
    static final int MAX_ATTEMPTS = RETRY.size() + 1;
    /** From the third failed attempt on an email counts as not delivered, although it is still tried. */
    static final int OVERDUE_ATTEMPTS = 3;

    static final String ADDRESS_REFUSED = "AddressRefused";
    private static final int PERMANENT = 500;

    private EmailFailure() {
    }

    /** The wait after the given failed attempt; empty when it was the last one or trying again is pointless. */
    static Optional<Duration> retryAfter(int attempt, Exception e) {
        return attempt >= MAX_ATTEMPTS || refused(e) ? Optional.empty() : Optional.of(RETRY.get(attempt - 1));
    }

    /** Whether the server takes no email at all: not reachable, or the login was refused. */
    static boolean server(Exception e) {
        return e instanceof MailAuthenticationException
                || (e instanceof MailSendException send && send.getMessageExceptions().length == 0 && !refused(e));
    }

    /**
     * The kind of error: {@link #ADDRESS_REFUSED}, or the class of the root cause. Never addresses or texts, which
     * messages can contain.
     */
    static String describe(Exception e) {
        if (refused(e)) {
            return ADDRESS_REFUSED;
        }
        Throwable root = e instanceof MailSendException send && send.getMessageExceptions().length > 0
                ? send.getMessageExceptions()[0] : e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getClass().getSimpleName();
    }

    /** Whether the address is invalid or the mail server refused it for good (SMTP 5xx). */
    static boolean refused(Throwable e) {
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<Throwable> open = new ArrayDeque<>(List.of(e));
        while (!open.isEmpty()) {
            Throwable current = open.pop();
            if (!seen.add(current)) {
                continue;
            }
            if (current instanceof AddressException
                    || (current instanceof SMTPAddressFailedException address && address.getReturnCode() >= PERMANENT)) {
                return true;
            }
            if (current.getCause() != null) {
                open.add(current.getCause());
            }
            if (current instanceof MessagingException messaging && messaging.getNextException() != null) {
                open.add(messaging.getNextException());
            }
            if (current instanceof MailSendException send) {
                open.addAll(Arrays.asList(send.getMessageExceptions()));
            }
        }
        return false;
    }
}
