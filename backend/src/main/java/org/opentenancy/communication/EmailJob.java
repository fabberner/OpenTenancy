package org.opentenancy.communication;

import java.util.ArrayList;
import java.util.List;

import org.opentenancy.communication.EmailRepository.Email;
import org.opentenancy.communication.EmailSender.Attempt;
import org.opentenancy.communication.EmailSender.Result;
import org.opentenancy.shared.jobs.OperatingProblem;
import org.opentenancy.shared.jobs.OperatingProblems;
import org.opentenancy.shared.logging.LogContext;
import org.opentenancy.shared.tenant.TenantContext;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Sends the queued emails of all organizations (ADR-014, ADR-007); by default every minute. */
@Component
class EmailJob {

    private static final Logger LOG = LoggerFactory.getLogger(EmailJob.class);
    private static final int BATCH = 50;

    private final EmailSender sender;
    private final LetterTemplateService templates;
    private final OperatingProblems problems;
    private final ApplicationEventPublisher events;

    EmailJob(EmailSender sender, LetterTemplateService templates, OperatingProblems problems,
            ApplicationEventPublisher events) {
        this.sender = sender;
        this.templates = templates;
        this.problems = problems;
        this.events = events;
    }

    @Scheduled(fixedDelayString = "${app.mail.dispatch-delay:PT1M}",
            initialDelayString = "${app.mail.dispatch-delay:PT1M}")
    @SchedulerLock(name = "email-dispatch")
    void scheduled() {
        LogContext.job("email-dispatch", this::run);
    }

    /** Returns the number of sent emails. */
    int run() {
        int sent = 0;
        for (long organizationId : templates.organizationIds()) {
            try {
                sent += TenantContext.callWithTenant(organizationId, this::sendDue);
            } catch (RuntimeException e) {
                // One organization must not stop the others; only the ID is logged.
                LOG.error("Email dispatch failed for organization {}", organizationId, e);
            }
        }
        if (sent > 0) {
            LOG.info("Sent {} emails", sent);
        }
        return sent;
    }

    private int sendDue() {
        int sent = 0;
        boolean serverFails = false;
        Long failingMailbox = null;
        List<Email> givenUp = new ArrayList<>();
        for (long id : sender.due(BATCH)) {
            Attempt attempt = sender.send(id);
            sent += attempt.result() == Result.SENT ? 1 : 0;
            if (attempt.result() == Result.GIVEN_UP) {
                givenUp.add(attempt.email());
            }
            // Emails of the application itself do not count: they are no reason to bother somebody who sends none.
            boolean fails = attempt.server() && reported(attempt.email())
                    && attempt.email().attempts() + 1 >= EmailFailure.OVERDUE_ATTEMPTS;
            if (fails) {
                serverFails = true;
                failingMailbox = attempt.mailboxId();
            }
        }
        if (sent > 0) {
            problems.solve(OperatingProblem.EMAIL);
        } else if (serverFails) {
            // The record names the shared mailbox when it sends the emails (requirement 218).
            problems.report(OperatingProblem.EMAIL, 0, failingMailbox);
        }
        List<EmailsNotDelivered.Email> failed = givenUp.stream().filter(EmailJob::reported)
                .map(e -> new EmailsNotDelivered.Email(e.id(), e.source(), e.sourceId(),
                        e.createdBy(), e.leaseId())).toList();
        if (!failed.isEmpty()) {
            events.publishEvent(new EmailsNotDelivered(failed));
        }
        return sent;
    }

    private static boolean reported(Email email) {
        return email.source() != EmailSource.NOTIFICATION && email.source() != EmailSource.INSTALLATION;
    }
}
