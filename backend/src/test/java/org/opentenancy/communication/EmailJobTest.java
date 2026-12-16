package org.opentenancy.communication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.opentenancy.communication.EmailRepository.Email;
import org.opentenancy.communication.EmailSender.Attempt;
import org.opentenancy.communication.EmailSender.Result;
import org.opentenancy.shared.jobs.OperatingProblem;
import org.opentenancy.shared.jobs.OperatingProblems;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** When the email job tells somebody about failures (requirement 209, decision 591). */
class EmailJobTest {

    private final EmailSender sender = mock(EmailSender.class);
    private final LetterTemplateService templates = mock(LetterTemplateService.class);
    private final OperatingProblems problems = mock(OperatingProblems.class);
    private final List<Object> events = new ArrayList<>();
    private final EmailJob job = new EmailJob(sender, templates, problems, events::add);

    @BeforeEach
    void oneOrganization() {
        when(templates.organizationIds()).thenReturn(List.of(1L));
    }

    @Test
    void repeatedServerFailuresAreAProblemUntilAnEmailIsSent() {
        when(sender.due(anyInt())).thenReturn(List.of(5L));
        when(sender.send(5)).thenReturn(attempt(Result.NOT_SENT, EmailSource.LETTER, 1, true));
        job.run();
        verify(problems, never()).report(any(), anyInt(), any());

        when(sender.send(5)).thenReturn(attempt(Result.NOT_SENT, EmailSource.LETTER, 2, true));
        job.run();
        verify(problems).report(OperatingProblem.EMAIL, 0, null);
        verify(problems, never()).solve(any());

        when(sender.send(5)).thenReturn(attempt(Result.SENT, EmailSource.LETTER, 3, false));
        assertThat(job.run()).isEqualTo(1);
        verify(problems).solve(OperatingProblem.EMAIL);
        assertThat(events).isEmpty();
    }

    @Test
    void theProblemNamesTheSharedMailboxThatSendsTheEmails() {
        // Requirement 218: the record of the problem is the mailbox.
        when(sender.due(anyInt())).thenReturn(List.of(5L));
        Attempt failed = attempt(Result.NOT_SENT, EmailSource.LETTER, 2, true);
        when(sender.send(5)).thenReturn(new Attempt(failed.result(), failed.email(), true, 42L));
        job.run();
        verify(problems).report(OperatingProblem.EMAIL, 0, 42L);
    }

    @Test
    void emailsGivenUpAreReportedTogetherButNotThoseOfTheApplicationItself() {
        when(sender.due(anyInt())).thenReturn(List.of(5L, 6L, 7L));
        when(sender.send(5)).thenReturn(attempt(Result.GIVEN_UP, EmailSource.STATEMENT, 6, false));
        when(sender.send(6)).thenReturn(attempt(Result.GIVEN_UP, EmailSource.NOTIFICATION, 6, true));
        when(sender.send(7)).thenReturn(attempt(Result.GIVEN_UP, EmailSource.DUNNING_NOTICE, 0, false));
        job.run();

        assertThat(events).singleElement().isInstanceOfSatisfying(EmailsNotDelivered.class,
                event -> assertThat(event.emails()).extracting(EmailsNotDelivered.Email::source)
                        .containsExactly(EmailSource.STATEMENT, EmailSource.DUNNING_NOTICE));
        verify(problems, never()).report(any(), anyInt(), any());
    }

    private static Attempt attempt(Result result, EmailSource source, int attemptsBefore, boolean server) {
        return new Attempt(result, new Email(5, source, 9, 3L, null, null, null, List.of("mia@example.org"), "Subject",
                "Text", List.of(), EmailStatus.QUEUED, attemptsBefore, null, Instant.EPOCH, null, 0, 2L), server);
    }
}
