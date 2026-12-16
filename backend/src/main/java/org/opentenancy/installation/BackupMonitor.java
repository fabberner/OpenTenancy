package org.opentenancy.installation;

import static org.opentenancy.jooq.Tables.ORGANIZATION;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.communication.EmailDispatch;
import org.opentenancy.communication.EmailSource;
import org.opentenancy.installation.BackupProblem.Found;
import org.opentenancy.installation.InstallationAlertRepository.Administrator;
import org.opentenancy.installation.InstallationAlertRepository.Alert;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.Language;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.templates.DocumentTemplates.RenderedEmail;
import org.opentenancy.templates.EmailTemplates;
import org.opentenancy.templates.EmailTemplates.BackupProblemText;
import org.opentenancy.tickets.BackupTasks;
import org.jooq.DSLContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Turns the backup problems into alerts, tasks and emails (requirement 083, decision 253): a new problem opens an
 * alert, a task and an email for every active administrator; while problems last, one reminder email every 24 hours
 * lists all of them; a solved problem closes its tasks and sends a "solved" email. Runs only when monitoring is on.
 */
@Component
class BackupMonitor {

    private static final Logger LOG = LoggerFactory.getLogger(BackupMonitor.class);

    private final BackupSettings settings;
    private final BackupStatusReader reader;
    private final InstallationAlertRepository alerts;
    private final BackupTasks tasks;
    private final EmailDispatch emails;
    private final EmailTemplates templates;
    private final CorrespondenceLanguages languages;
    private final MessageSource messages;
    private final DSLContext dsl;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final String publicUrl;
    private final Instant runningSince;

    @SuppressWarnings("java:S107") // The collaborators of the notifications.
    BackupMonitor(BackupSettings settings, BackupStatusReader reader, InstallationAlertRepository alerts,
            BackupTasks tasks, EmailDispatch emails, EmailTemplates templates, CorrespondenceLanguages languages,
            MessageSource messages, DSLContext dsl, TransactionTemplate transactions, Clock clock,
            @Value("${app.public-url}") String publicUrl) {
        this.settings = settings;
        this.reader = reader;
        this.alerts = alerts;
        this.tasks = tasks;
        this.emails = emails;
        this.templates = templates;
        this.languages = languages;
        this.messages = messages;
        this.dsl = dsl;
        this.transactions = transactions;
        this.clock = clock;
        this.publicUrl = publicUrl;
        this.runningSince = clock.instant();
    }

    /** The problems of a snapshot now (empty when monitoring is off). */
    List<Found> problems(BackupSnapshot snapshot) {
        if (!settings.enabled()) {
            return List.of();
        }
        return BackupProblems.evaluate(snapshot, clock.instant(), runningSince, settings.thresholds());
    }

    void check() {
        if (!settings.enabled()) {
            return;
        }
        Instant now = clock.instant();
        Map<BackupProblem, Found> found = new EnumMap<>(BackupProblem.class);
        problems(reader.read()).forEach(f -> found.put(f.problem(), f));
        List<Alert> started = new ArrayList<>();
        List<Alert> solved = new ArrayList<>();
        List<Alert> lasting = new ArrayList<>();
        transactions.executeWithoutResult(status -> {
            for (Alert alert : alerts.open()) {
                Found current = found.remove(alert.problem());
                if (current == null) {
                    alerts.solve(alert.id(), now);
                    solved.add(alert);
                } else {
                    if (current.level() != alert.level()) {
                        alerts.level(alert.id(), current.level());
                    }
                    lasting.add(alert);
                }
            }
            for (Found f : found.values()) {
                long id = alerts.open(f.problem(), f.level(), now);
                started.add(new Alert(id, f.problem(), f.level(), now, now));
            }
        });
        boolean remind = lasting.stream()
                .anyMatch(a -> Duration.between(a.lastNotifiedAt(), now).compareTo(settings.thresholds().reminder()) >= 0);
        if (started.isEmpty() && solved.isEmpty() && !remind) {
            return;
        }
        List<Alert> open = new ArrayList<>(lasting);
        open.addAll(started);
        for (long organization : transactions.execute(status -> alerts.organizationIds())) {
            try {
                TenantContext.callWithTenant(organization, () -> transactions.execute(status -> {
                    notifyOrganization(started, solved, remind ? open : List.of());
                    return null;
                }));
            } catch (RuntimeException e) {
                // One organization must not stop the others; only the ID is logged.
                LOG.error("Backup notifications failed for organization {}", organization, e);
            }
        }
        if (remind) {
            transactions.executeWithoutResult(status -> alerts.notified(open.stream().map(Alert::id).toList(), now));
        }
        LOG.info("Backup problems: {} started, {} solved, reminder {}", started.size(), solved.size(), remind);
    }

    private void notifyOrganization(List<Alert> started, List<Alert> solved, List<Alert> reminder) {
        Language language = languages.organization();
        Locale locale = language.locale();
        String organization = dsl.select(ORGANIZATION.NAME).from(ORGANIZATION).fetchOne(ORGANIZATION.NAME);
        String link = publicUrl + "/settings/backup";
        List<Administrator> administrators = alerts.administrators();
        for (Alert alert : started) {
            List<BackupProblemText> text = List.of(text(alert.problem(), locale));
            RenderedEmail email = templates.backupProblem(organization, link, text, false, locale);
            for (Administrator admin : administrators) {
                tasks.open(alert.id(), text.getFirst().title(), admin.userId());
                send(language, alert.id(), admin, email);
            }
        }
        for (Alert alert : solved) {
            tasks.close(alert.id());
            RenderedEmail email = templates.backupSolved(organization, link, List.of(text(alert.problem(), locale)),
                    locale);
            administrators.forEach(admin -> send(language, alert.id(), admin, email));
        }
        if (!reminder.isEmpty()) {
            RenderedEmail email = templates.backupProblem(organization, link,
                    reminder.stream().map(a -> text(a.problem(), locale)).toList(), true, locale);
            administrators.forEach(admin -> send(language, reminder.getFirst().id(), admin, email));
        }
    }

    private void send(Language language, long alertId, Administrator admin, RenderedEmail email) {
        if (admin.email() == null || admin.email().isBlank()) {
            return;
        }
        DocumentLanguage.run(language,
                () -> emails.toAddress(EmailSource.INSTALLATION, alertId, admin.email(), email.subject(), email.text()));
    }

    private BackupProblemText text(BackupProblem problem, Locale locale) {
        return new BackupProblemText(messages.getMessage("backup.problem." + problem, null, locale),
                messages.getMessage("backup.problem." + problem + ".action", null, locale));
    }
}
