package org.opentenancy.notifications;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.communication.EmailDispatch;
import org.opentenancy.communication.EmailSource;
import org.opentenancy.notifications.NotificationRepository.Stored;
import org.opentenancy.organization.OrganizationNames;
import org.opentenancy.organization.StaffDirectory;
import org.opentenancy.organization.StaffDirectory.StaffMember;
import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.Language;
import org.opentenancy.shared.tenant.TenantContext;
import org.opentenancy.templates.DocumentTemplates.RenderedEmail;
import org.opentenancy.templates.EmailTemplates;
import org.opentenancy.templates.EmailTemplates.NotificationLine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Emails of notifications (requirement 143) for the current organization: right away – occasions of one user that
 * came together within a few minutes in one email – or as the daily summary. The emails name the kind, the number and
 * the link, never titles, texts or names (decision 383); they go through the outbox (ADR-014).
 */
@Component
class NotificationMailer {

    /** An immediate email waits until no new notification came for this long … */
    static final Duration QUIET = Duration.ofMinutes(1);
    /** … but not longer than this after the first one (bundling, requirement 143). */
    static final Duration BUNDLE = Duration.ofMinutes(5);

    private final NotificationRepository notifications;
    private final NotificationService service;
    private final StaffDirectory staff;
    private final EmailDispatch emails;
    private final EmailTemplates templates;
    private final MessageSource messages;
    private final CorrespondenceLanguages languages;
    private final OrganizationNames organizations;
    private final String publicUrl;

    NotificationMailer(NotificationRepository notifications, NotificationService service, StaffDirectory staff,
            EmailDispatch emails, EmailTemplates templates, MessageSource messages,
            CorrespondenceLanguages languages, OrganizationNames organizations,
            @Value("${app.public-url}") String publicUrl) {
        this.notifications = notifications;
        this.service = service;
        this.staff = staff;
        this.emails = emails;
        this.templates = templates;
        this.messages = messages;
        this.languages = languages;
        this.organizations = organizations;
        this.publicUrl = publicUrl.endsWith("/") ? publicUrl.substring(0, publicUrl.length() - 1) : publicUrl;
    }

    /** Sends the immediate emails that are due at {@code now}; returns the number of emails. */
    @Transactional
    int sendImmediate(Instant now) {
        return send(now, now.minus(Duration.ofDays(1)), Delivery.IMMEDIATE, false, pending -> {
            Instant first = pending.getFirst().createdAt();
            Instant last = pending.getLast().createdAt();
            return !last.isAfter(now.minus(QUIET)) || !first.isAfter(now.minus(BUNDLE));
        });
    }

    /**
     * Sends the daily summary of what was not emailed yet: the 24 hours before {@code now}, or longer when the last
     * summary ({@code last}) is longer ago. Returns the number of emails.
     */
    @Transactional
    int sendDigest(Instant now, Instant last) {
        Instant yesterday = now.minus(Duration.ofDays(1));
        return send(now, last.isBefore(yesterday) ? last : yesterday, Delivery.DAILY, true, pending -> true);
    }

    private int send(Instant now, Instant since, Delivery delivery, boolean digest,
            java.util.function.Predicate<List<Stored>> due) {
        Map<Long, List<Stored>> byUser = new LinkedHashMap<>();
        for (Stored n : notifications.pendingEmail(since)) {
            byUser.computeIfAbsent(n.userId(), id -> new ArrayList<>()).add(n);
        }
        int sent = 0;
        for (Map.Entry<Long, List<Stored>> entry : byUser.entrySet()) {
            Map<NotificationKind, Delivery> wanted = service.effective(entry.getKey());
            List<Stored> pending = entry.getValue().stream().filter(n -> wanted.get(n.kind()) == delivery).toList();
            if (pending.isEmpty() || !due.test(pending)) {
                continue;
            }
            Optional<StaffMember> member = staff.active(entry.getKey());
            if (member.isPresent() && member.get().email() != null && !member.get().email().isBlank()) {
                email(member.get(), pending, digest);
                sent++;
            }
            notifications.markEmailed(pending.stream().map(Stored::id).toList(), now);
        }
        return sent;
    }

    private void email(StaffMember member, List<Stored> pending, boolean digest) {
        Language language = Language.of(member.language()).orElseGet(languages::organization);
        Locale locale = language.locale();
        Map<NotificationKind, List<Stored>> byKind = new LinkedHashMap<>();
        pending.forEach(n -> byKind.computeIfAbsent(n.kind(), k -> new ArrayList<>()).add(n));
        List<NotificationLine> lines = new ArrayList<>();
        byKind.forEach((kind, list) -> lines.add(list.size() == 1
                ? new NotificationLine(text("notification.email." + kind + ".one", locale,
                        list.getFirst().params().getOrDefault("number", "")),
                        publicUrl + kind.path(list.getFirst().recordTable(), list.getFirst().recordId()))
                : new NotificationLine(text("notification.email." + kind + ".many", locale,
                        String.valueOf(list.size())),
                        publicUrl + "/notifications?kind=" + kind)));
        String organization = organizations.name(TenantContext.currentTenant().orElseThrow());
        RenderedEmail email = templates.staffNotification(organization, publicUrl + "/notifications", lines, digest,
                locale);
        DocumentLanguage.run(language, () -> emails.toAddress(EmailSource.NOTIFICATION, pending.getFirst().id(),
                member.email(), email.subject(), email.text()));
    }

    private String text(String key, Locale locale, String argument) {
        return messages.getMessage(key, new Object[] {argument}, locale);
    }
}
