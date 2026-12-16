package org.opentenancy.communication;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.ConnectException;
import java.time.Duration;
import java.util.Map;

import jakarta.mail.MessagingException;
import jakarta.mail.SendFailedException;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailParseException;
import org.springframework.mail.MailSendException;

/** Which failed emails are tried again, and how their errors are named (requirement 209). */
class EmailFailureTest {

    private static final MailSendException UNREACHABLE = new MailSendException("Mail server connection failed",
            new MessagingException("x", new ConnectException("refused")));

    @Test
    void anUnreachableServerIsTriedForAboutADay() {
        assertThat(EmailFailure.retryAfter(1, UNREACHABLE)).contains(Duration.ofMinutes(1));
        assertThat(EmailFailure.retryAfter(3, UNREACHABLE)).contains(Duration.ofMinutes(30));
        assertThat(EmailFailure.retryAfter(EmailFailure.MAX_ATTEMPTS - 1, UNREACHABLE)).contains(Duration.ofHours(12));
        assertThat(EmailFailure.retryAfter(EmailFailure.MAX_ATTEMPTS, UNREACHABLE)).isEmpty();
        assertThat(EmailFailure.RETRY.stream().reduce(Duration.ZERO, Duration::plus)).isGreaterThan(Duration.ofHours(20));
        assertThat(EmailFailure.server(UNREACHABLE)).isTrue();
        assertThat(EmailFailure.server(new MailAuthenticationException("login"))).isTrue();
        assertThat(EmailFailure.describe(UNREACHABLE)).isEqualTo("ConnectException");
    }

    @Test
    void aRefusedAddressIsNotTriedAgain() throws Exception {
        MailSendException refused = refused(550);
        assertThat(EmailFailure.retryAfter(1, refused)).isEmpty();
        assertThat(EmailFailure.server(refused)).isFalse();
        assertThat(EmailFailure.describe(refused)).isEqualTo(EmailFailure.ADDRESS_REFUSED);
        assertThat(EmailFailure.retryAfter(1, new MailParseException(new AddressException("invalid")))).isEmpty();

        // 4xx: greylisting or a full mailbox, for now.
        MailSendException later = refused(450);
        assertThat(EmailFailure.retryAfter(1, later)).isPresent();
        assertThat(EmailFailure.server(later)).isFalse();
    }

    private static MailSendException refused(int code) throws Exception {
        SendFailedException failed = new SendFailedException("Invalid Addresses");
        failed.setNextException(new SMTPAddressFailedException(new InternetAddress("mia@example.org"), "RCPT TO", code,
                "refused"));
        return new MailSendException(Map.of("message", failed));
    }
}
