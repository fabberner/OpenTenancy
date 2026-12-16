package org.opentenancy.communication;

/** What an email sends (requirement 019): a letter, the document of another feature or an invitation (022). */
public enum EmailSource {
    LETTER,
    STATEMENT,
    DUNNING_NOTICE,
    HANDOVER_PROTOCOL,
    INVITATION,
    OWNER_STATEMENT,
    /** Portal invitations and notifications (requirement 027). */
    PORTAL,
    /** Invitations to WEG owners' meetings (requirement 031). */
    MEETING,
    /** Proposals of written WEG resolutions (requirement 031). */
    WRITTEN_RESOLUTION,
    /** Backup problems of a self-hosted installation (requirement 083); the source ID is the alert. */
    INSTALLATION,
    /** Notifications of staff (requirement 143); the source ID is the first notification of the email. */
    NOTIFICATION,
    /** Invitations to appointments and booked slots (requirement 177); the source ID is the appointment. */
    APPOINTMENT,
    /** Circulars to the tenants of a property (requirement 178); the source ID is the circular. */
    CIRCULAR,
    /** Emails to applicants of a listing (requirement 180); the source ID is the applicant. */
    APPLICATION,
    /** Pre-notifications of SEPA direct debits (requirement 181); the source ID is the mandate. */
    DIRECT_DEBIT,
    /** Monthly consumption information to tenants without portal (requirement 183); the source ID is the information. */
    CONSUMPTION,
    /** Orders and messages to contractors with their link (requirement 184); the source ID is the ticket. */
    CONTRACTOR,
    /** Documents sent for confirmation by link and reminders (requirement 185); the source ID is the recipient. */
    CONFIRMATION,
    /** Monthly owner reports to owners without portal access (requirement 186); the source ID is the report. */
    OWNER_REPORT,
    /**
     * The notice to a mailbox signed in through Microsoft 365 or Google (requirement 188, decision 549); the source ID
     * is the mailbox.
     */
    MAILBOX
}
