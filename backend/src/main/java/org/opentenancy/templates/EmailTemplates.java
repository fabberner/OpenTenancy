package org.opentenancy.templates;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import org.opentenancy.templates.DocumentTemplates.RenderedEmail;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

/**
 * The invitation and notification emails from their templates (requirement 056): the data of each template with the
 * texts of the language file ({@code email.*}). The unsubscribe hint of portal notifications is added here, so a
 * template cannot remove it.
 */
@Component
public class EmailTemplates {

    /** What a portal notification is about. */
    public enum Notification {
        DOCUMENT,
        TICKET,
        SUBSIDY,
        /** A request was answered, decided or needs information (requirement 059). */
        REQUEST,
        /** The management asks for meter readings (requirement 060). */
        READING,
        /** Reminder of a reading request after its deadline (requirement 060). */
        READING_REMINDER,
        /** The management replied to a request or damage report (requirement 145). */
        REPLY,
        /** A new letter in the portal (requirement 145). */
        LETTER,
        /** Appointments offered to choose from (requirement 177). */
        APPOINTMENT,
        /** A circular of the management, e.g. a water shut-off (requirement 178). */
        CIRCULAR
    }

    private final DocumentTemplates templates;
    private final MessageSource messages;

    EmailTemplates(DocumentTemplates templates, MessageSource messages) {
        this.templates = templates;
        this.messages = messages;
    }

    public RenderedEmail staffInvitation(String organization, String link, int days, Locale locale) {
        Map<String, Object> text = new LinkedHashMap<>();
        text.put("subject", text("email.staffInvitation.subject", locale, organization));
        text.put("greeting", text("email.greeting", locale));
        text.put("intro", text("email.staffInvitation.intro", locale, organization, String.valueOf(days)));
        text.put("ignore", text("email.ignore", locale));
        text.put("regards", text("email.regards", locale));
        return templates.email(DocumentType.EMAIL_STAFF_INVITATION, data(organization, link, text), locale);
    }

    /** The invitation to the portal, with its own template and text for owners (requirement 150, decision 398). */
    public RenderedEmail portalInvitation(String organization, String link, int days, boolean owner, Locale locale) {
        Map<String, Object> text = new LinkedHashMap<>();
        String kind = owner ? "email.ownerPortalInvitation." : "email.portalInvitation.";
        text.put("subject", text(kind + "subject", locale, organization));
        text.put("greeting", text("email.greeting", locale));
        text.put("intro", text(kind + "intro", locale, organization));
        text.put("request", text("email.portalInvitation.request", locale, organization, String.valueOf(days)));
        text.put("ignore", text("email.ignore", locale));
        text.put("regards", text("email.regards", locale));
        return templates.email(owner ? DocumentType.EMAIL_OWNER_PORTAL_INVITATION : DocumentType.EMAIL_PORTAL_INVITATION,
                data(organization, link, text), locale);
    }

    public RenderedEmail portalNotification(Notification kind, String organization, String link, Locale locale) {
        Map<String, Object> text = new LinkedHashMap<>();
        text.put("greeting", text("email.greeting", locale));
        text.put("regards", text("email.regards", locale));
        Map<String, Object> data = data(organization, link, text);
        data.put("heading", text("email.portal." + kind + ".subject", locale));
        data.put("message", text("email.portal." + kind + ".message", locale));
        RenderedEmail email = templates.email(DocumentType.EMAIL_PORTAL_NOTIFICATION, data, locale);
        return new RenderedEmail(email.subject(),
                email.text() + "\n\n" + text("email.portal.unsubscribe", locale));
    }

    /** One line of a notification email: the kind with number or count, and its link (requirement 143). */
    public record NotificationLine(String text, String link) {
    }

    /**
     * Notifications of staff (requirement 143): right away or as the daily summary ({@code digest}). The lines name
     * kind, number and link only (decision 383); the hint where to change the settings is always added.
     */
    public RenderedEmail staffNotification(String organization, String link, java.util.List<NotificationLine> lines,
            boolean digest, Locale locale) {
        Map<String, Object> text = new LinkedHashMap<>();
        String kind = digest ? "digest" : "immediate";
        text.put("subject", text("email.staffNotification." + kind + ".subject", locale));
        text.put("greeting", text("email.greeting", locale));
        text.put("intro", text("email.staffNotification." + kind + ".intro", locale));
        text.put("outro", text("email.staffNotification.outro", locale));
        text.put("regards", text("email.regards", locale));
        Map<String, Object> data = data(organization, link, text);
        data.put("lines", lines.stream().map(line -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("text", line.text());
            item.put("link", line.link());
            return item;
        }).toList());
        RenderedEmail email = templates.email(DocumentType.EMAIL_STAFF_NOTIFICATION, data, locale);
        return new RenderedEmail(email.subject(),
                email.text() + "\n\n" + text("email.staffNotification.settings", locale));
    }

    /**
     * Several portal notifications of one action for one person in one email (requirement 145): only the number, the
     * unsubscribe hint as in single notifications.
     */
    public RenderedEmail portalBundle(int count, String organization, String link, Locale locale) {
        Map<String, Object> text = new LinkedHashMap<>();
        text.put("greeting", text("email.greeting", locale));
        text.put("regards", text("email.regards", locale));
        Map<String, Object> data = data(organization, link, text);
        data.put("heading", text("email.portal.BUNDLE.subject", locale));
        data.put("message", text("email.portal.BUNDLE.message", locale, String.valueOf(count)));
        RenderedEmail email = templates.email(DocumentType.EMAIL_PORTAL_NOTIFICATION, data, locale);
        return new RenderedEmail(email.subject(),
                email.text() + "\n\n" + text("email.portal.unsubscribe", locale));
    }

    /** What an email to an applicant is about (requirement 180). */
    public enum ApplicantEmail {
        CONFIRMATION, VIEWINGS, DISCLOSURE, DOCUMENTS
    }

    /** An email to an applicant of a listing with the personal link of the application (requirement 180). */
    public RenderedEmail applicant(ApplicantEmail kind, String listing, String organization, String link,
            Locale locale) {
        Map<String, Object> text = new LinkedHashMap<>();
        text.put("greeting", text("email.greeting", locale));
        text.put("privacy", text("email.applicant.privacy", locale));
        text.put("regards", text("email.regards", locale));
        Map<String, Object> data = data(organization, link, text);
        data.put("heading", text("email.applicant." + kind + ".subject", locale));
        data.put("listing", listing);
        data.put("message", text("email.applicant." + kind + ".message", locale));
        return templates.email(DocumentType.EMAIL_APPLICANT, data, locale);
    }

    /** The rejection of an applicant, without reasons (requirement 180, decision 504). */
    public RenderedEmail applicationRejected(String listing, String organization, Locale locale) {
        Map<String, Object> text = new LinkedHashMap<>();
        text.put("subject", text("email.applicationRejected.subject", locale));
        text.put("greeting", text("email.greeting", locale));
        text.put("rejection", text("email.applicationRejected.text", locale));
        text.put("deletion", text("email.applicationRejected.deletion", locale));
        text.put("regards", text("email.regards", locale));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("organization", organization);
        data.put("listing", listing);
        data.put("text", text);
        return templates.email(DocumentType.EMAIL_APPLICATION_REJECTED, data, locale);
    }

    /** A problem in a backup email: its title and what to do (requirement 083). */
    public record BackupProblemText(String title, String action) {
    }

    /**
     * Backup problems of the installation (requirement 083): {@code reminder} for the daily email while problems
     * last, else the start of a new problem. Names no credentials, paths or personal data.
     */
    public RenderedEmail backupProblem(String organization, String link, java.util.List<BackupProblemText> problems,
            boolean reminder, Locale locale) {
        Map<String, Object> text = new LinkedHashMap<>();
        String kind = reminder ? "reminder" : "problem";
        text.put("subject", text("email.backup." + kind + ".subject", locale));
        text.put("greeting", text("email.greeting", locale));
        text.put("intro", text("email.backup." + kind + ".intro", locale));
        text.put("outro", text("email.backup.outro", locale));
        text.put("regards", text("email.regards", locale));
        Map<String, Object> data = data(organization, link, text);
        data.put("problems", problemData(problems));
        return templates.email(DocumentType.EMAIL_BACKUP_PROBLEM, data, locale);
    }

    /** A backup problem is solved (requirement 083). */
    public RenderedEmail backupSolved(String organization, String link, java.util.List<BackupProblemText> problems,
            Locale locale) {
        Map<String, Object> text = new LinkedHashMap<>();
        text.put("subject", text("email.backup.solved.subject", locale));
        text.put("greeting", text("email.greeting", locale));
        text.put("intro", text("email.backup.solved.intro", locale));
        text.put("regards", text("email.regards", locale));
        Map<String, Object> data = data(organization, link, text);
        data.put("problems", problemData(problems));
        return templates.email(DocumentType.EMAIL_BACKUP_SOLVED, data, locale);
    }

    /** Template data are texts, flags, lists and maps. */
    private static java.util.List<Map<String, Object>> problemData(java.util.List<BackupProblemText> problems) {
        return problems.stream().map(p -> {
            Map<String, Object> problem = new LinkedHashMap<>();
            problem.put("title", p.title());
            problem.put("action", p.action());
            return problem;
        }).toList();
    }

    private static Map<String, Object> data(String organization, String link, Map<String, Object> text) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("organization", organization);
        data.put("link", link);
        data.put("text", text);
        return data;
    }

    private String text(String key, Locale locale, String... args) {
        return messages.getMessage(key, args, locale);
    }
}
