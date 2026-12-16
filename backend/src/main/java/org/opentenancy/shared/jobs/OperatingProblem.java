package org.opentenancy.shared.jobs;

/**
 * Technical problems administrators see on the overview until they are solved (requirement 208, decision 589): one
 * per nightly job and per connection; texts and links are in the frontend ({@code core/problems}).
 */
public enum OperatingProblem {
    /** Rents and prepayments were not charged; the record is a lease. */
    CHARGES,
    /** House money was not charged; the record is a WEG community. */
    HOUSE_MONEY,
    /** Dunning proposals were not written; the record is a lease (none for a unit account). */
    DUNNING,
    /** Tasks were not created or closed. */
    TASKS,
    /** Scheduled processes were not started. */
    PROCESSES,
    /** Notifications about due tasks and statement deadlines were not written. */
    REMINDERS,
    /** The daily summary of notifications was not sent. */
    SUMMARY,
    /** Consumption information was not created. */
    CONSUMPTION,
    /** Monthly owner reports were not created. */
    OWNER_REPORTS,
    /** Reminders of online confirmations were not sent. */
    CONFIRMATIONS,
    /** Applicant data due for deletion was not deleted. */
    APPLICANT_DELETION,
    /** Portal accounts of former tenants and owners were not deactivated. */
    PORTAL_DEACTIVATION,
    /** The mail server takes no emails (requirement 209). */
    EMAIL,
    /** The automatic export into the folder (requirement 206, 210). */
    EXPORT,
    /** Files of documents are missing in the storage; noticed by an export (requirement 210). */
    DOCUMENT_FILES,
    /** Stored passwords cannot be read, because APP_SECRET_KEY is missing or changed (requirement 211). */
    SECRET_KEY,
    /** Paperless-ngx has not answered for an hour (requirement 211). */
    PAPERLESS,
    /** The text recognition has not answered for an hour (requirement 211). */
    TEXT_RECOGNITION
}
