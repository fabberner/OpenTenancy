package org.opentenancy.templates;

import java.util.List;

/**
 * The generated documents that are adaptable templates (requirement 056, decision 156): the shipped file in
 * {@code templates/pdf/} or {@code templates/email/}, the group in the template list, and the required content (decision 157) – variables whose
 * content must stay in the document, so a template without them cannot be saved.
 */
public enum DocumentType {

    LETTER("letter", Group.LETTERS, List.of("subject", "paragraphs")),
    DUNNING_LETTER("dunning-letter", Group.LETTERS, List.of("rows", "total", "deadline")),
    UTILITY_STATEMENT("utility-statement", Group.LETTERS, List.of("rows", "totalCosts", "prepayments", "balance")),
    OWNER_STATEMENT("owner-statement", Group.LETTERS, List.of("summary")),
    /** Monthly report to an owner: rent, arrears, vacancy, tickets, bills, inspections (requirement 186). */
    OWNER_REPORT("owner-report", Group.LETTERS, List.of("sections", "totals")),
    UNIT_STATEMENT("unit-statement", Group.WEG, List.of("lines", "settlement")),
    COMMUNITY_STATEMENT("community-statement", Group.WEG, List.of("lines")),
    MEETING_INVITATION("meeting-invitation", Group.WEG, List.of("items")),
    MEETING_MINUTES("meeting-minutes", Group.WEG, List.of("items", "attendance")),
    RESOLUTION_REGISTER("resolution-register", Group.WEG, List.of("resolutions")),
    HANDOVER_PROTOCOL("handover-protocol", Group.PROTOCOLS, List.of("rooms", "meters", "participants")),
    /** § 19 (3) BMG: landlord, event and date, address, persons (requirement 061, decision 177). */
    LANDLORD_CONFIRMATION("landlord-confirmation", Group.PROTOCOLS,
            List.of("landlords", "event", "date", "address", "persons")),
    /**
     * Lease contract for residential leases in Germany (requirement 065, decision 209): parties, object, term, rent,
     * operating costs, deposit, clauses, signatures.
     */
    LEASE_CONTRACT_DE("lease-contract-de", Group.CONTRACTS, List.of("landlords", "tenants", "address", "rentRows")),
    /** Framework lease contract for Austria with the notice "no legally checked text" (decision 210). */
    LEASE_CONTRACT_AT("lease-contract-at", Group.CONTRACTS, List.of("landlords", "tenants", "address", "rentRows")),
    /** Framework lease contract for Switzerland with the notice "no legally checked text" (decision 210). */
    LEASE_CONTRACT_CH("lease-contract-ch", Group.CONTRACTS, List.of("landlords", "tenants", "address", "rentRows")),
    /** House rules of a property from the sample (requirement 079, decision 248). */
    HOUSE_RULES("house-rules", Group.CONTRACTS, List.of("sections")),
    /** Exposé of a listing with pictures, key data and the energy details of § 87 GEG (requirement 180). */
    EXPOSE("expose", Group.CONTRACTS, List.of("title", "facts", "energy")),
    /** Accompanying text of emails with a document (statement, dunning letter, protocol, …). */
    EMAIL_DOCUMENT("document", Group.EMAILS, List.of("message")),
    EMAIL_STAFF_INVITATION("staff-invitation", Group.EMAILS, List.of("link")),
    /** Invitation of a tenant to the portal (requirement 150: owners have their own). */
    EMAIL_PORTAL_INVITATION("portal-invitation", Group.EMAILS, List.of("link")),
    /** Invitation of an owner to the portal (requirement 150, decision 398). */
    EMAIL_OWNER_PORTAL_INVITATION("owner-portal-invitation", Group.EMAILS, List.of("link")),
    /** New document, news on a damage report, subsidy binding; the unsubscribe hint is added by the application. */
    EMAIL_PORTAL_NOTIFICATION("portal-notification", Group.EMAILS, List.of("link")),
    /** Backup problems of a self-hosted installation, at their start and as daily reminder (requirement 083). */
    EMAIL_BACKUP_PROBLEM("backup-problem", Group.EMAILS, List.of("link", "problems")),
    /** A backup problem is solved (requirement 083). */
    EMAIL_BACKUP_SOLVED("backup-solved", Group.EMAILS, List.of("link", "problems")),
    /** Notifications of staff, right away or as the daily summary (requirement 143): kind, number and link only. */
    EMAIL_STAFF_NOTIFICATION("staff-notification", Group.EMAILS, List.of("link", "lines")),
    /** Emails to applicants of a listing with their personal link (requirement 180). */
    EMAIL_APPLICANT("applicant", Group.EMAILS, List.of("link")),
    /** Rejection of an applicant, without reasons (requirement 180, decision 504). */
    EMAIL_APPLICATION_REJECTED("application-rejected", Group.EMAILS, List.of());

    /** Groups of the template list. */
    public enum Group {
        LETTERS,
        WEG,
        PROTOCOLS,
        CONTRACTS,
        EMAILS
    }

    private final String file;
    private final Group group;
    private final List<String> required;

    DocumentType(String file, Group group, List<String> required) {
        this.file = file;
        this.group = group;
        this.required = required;
    }

    /** Name of the shipped template in {@link #folder()} (without ".html"). */
    public String file() {
        return file;
    }

    /** Folder of the shipped template below {@code templates/}: {@code pdf} or {@code email}. */
    public String folder() {
        return group == Group.EMAILS ? "email" : "pdf";
    }

    /** Emails: the subject is the text of the template's {@code <title>}, the body becomes plain text. */
    public boolean email() {
        return group == Group.EMAILS;
    }

    public Group group() {
        return group;
    }

    /** Letters to a recipient get the address field of the letter layout; the others the letterhead only. */
    public boolean addressed() {
        return group == Group.LETTERS;
    }

    /** Top-level variables the template must use in an expression. */
    public List<String> required() {
        return required;
    }
}
