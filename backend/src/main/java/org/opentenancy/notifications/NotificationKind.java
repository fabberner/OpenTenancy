package org.opentenancy.notifications;

import org.opentenancy.shared.security.Permission;

/**
 * The occasions of notifications (requirement 144, decision 380): the record they point to, the permission a
 * recipient needs and the delivery when neither the user nor the organization chose one.
 */
public enum NotificationKind {
    /** A damage report from the portal. */
    TICKET_NEW("ticket", Permission.TASK_WRITE, Delivery.IMMEDIATE),
    /** A request from the portal. */
    REQUEST_NEW("portal_request", Permission.REQUEST_DECIDE, Delivery.IMMEDIATE),
    /** A new comment on a ticket. */
    TICKET_REPLY("ticket", Permission.TASK_WRITE, Delivery.IMMEDIATE),
    /** A new message on a request. */
    REQUEST_REPLY("portal_request", Permission.REQUEST_DECIDE, Delivery.IMMEDIATE),
    /** A task is due tomorrow. */
    TASK_DUE("task", Permission.TASK_WRITE, Delivery.DAILY),
    /** A task is overdue. */
    TASK_OVERDUE("task", Permission.TASK_WRITE, Delivery.DAILY),
    /** The deadline of a utility statement is four weeks away. */
    STATEMENT_DEADLINE("property", Permission.STATEMENT_PREPARE, Delivery.DAILY),
    /** The dunning run found rent arrears of a property. */
    RENT_ARREARS("property", Permission.ACCOUNTING_WRITE, Delivery.DAILY),
    /** New documents in the document inbox from Paperless-ngx (requirement 164); the record is the newest one. */
    DOCUMENT_INBOX_NEW("paperless_document", Permission.DOCUMENT_INBOX, Delivery.IMMEDIATE),
    /** Invited to an appointment, or a tenant booked an offered slot (requirement 177). */
    APPOINTMENT("appointment", Permission.TASK_WRITE, Delivery.IMMEDIATE),

    // Portal users (requirement 145): the bell of the portal; their emails follow the switches of the portal profile.
    /** A document was shared with the portal user. */
    PORTAL_DOCUMENT("document", null, Delivery.OFF),
    /** A letter to the portal user is in the portal. */
    PORTAL_LETTER("document", null, Delivery.OFF),
    /** The status of a damage report or request changed. */
    PORTAL_STATUS("record", null, Delivery.OFF),
    /** The management replied to a damage report or request. */
    PORTAL_REPLY("record", null, Delivery.OFF),
    /** The management asks for meter readings. */
    PORTAL_READING("reading_request", null, Delivery.OFF),
    /** The management offers appointments to choose from (requirement 177). */
    PORTAL_APPOINTMENT("appointment_offer", null, Delivery.OFF),
    /** A circular of the management is in the portal (requirement 178). */
    PORTAL_CIRCULAR("circular", null, Delivery.OFF),
    /** The consumption data of a metering company failed three nights in a row (requirement 183). */
    METERING_FAILED("metering_service", Permission.ORGANIZATION_ADMIN, Delivery.IMMEDIATE),
    /** The contractor accepted, declined, proposed dates, wrote or reported done (requirement 184). */
    CONTRACTOR_UPDATE("ticket", Permission.TASK_WRITE, Delivery.IMMEDIATE),
    /** The automatic export into the folder failed (requirement 206). */
    EXPORT_FAILED("data_transfer", Permission.ORGANIZATION_ADMIN, Delivery.IMMEDIATE),
    /** A nightly job failed repeatedly (requirement 208); the overview shows the open problems. */
    OPERATING_PROBLEM("operating_problem", Permission.ORGANIZATION_ADMIN, Delivery.IMMEDIATE),
    /** Emails could not be delivered (requirement 209); the record is the first one. */
    EMAIL_FAILED("outgoing_email", Permission.LETTER_WRITE, Delivery.IMMEDIATE),
    /** The invitation of a colleague could not be delivered (requirement 209). */
    INVITATION_FAILED("invitation", Permission.USER_ADMIN, Delivery.IMMEDIATE),
    /** The export or import a user started failed (requirement 210). */
    TRANSFER_FAILED("data_transfer", Permission.ORGANIZATION_ADMIN, Delivery.IMMEDIATE),
    /** Nobody answered an online confirmation in time (requirement 211); the record is its lease or contact. */
    CONFIRMATION_EXPIRED("lease", Permission.TASK_WRITE, Delivery.IMMEDIATE),
    /** Owner reports must go by post (requirement 211); the record is the month, e.g. 202611. */
    OWNER_REPORT_BY_POST("month", Permission.MASTER_DATA_WRITE, Delivery.DAILY),
    /** Consumption information must go by post (requirement 211); the record is the month, e.g. 202611. */
    CONSUMPTION_BY_POST("month", Permission.MASTER_DATA_WRITE, Delivery.DAILY);

    private final String recordTable;
    private final Permission permission;
    private final Delivery defaultDelivery;

    NotificationKind(String recordTable, Permission permission, Delivery defaultDelivery) {
        this.recordTable = recordTable;
        this.permission = permission;
        this.defaultDelivery = defaultDelivery;
    }

    public String recordTable() {
        return recordTable;
    }

    /** What a recipient must be allowed to do; checked when the notification is written (requirement 144). */
    public Permission permission() {
        return permission;
    }

    public Delivery defaultDelivery() {
        return defaultDelivery;
    }

    /** Occasions of staff: they have preferences and emails through the jobs; portal kinds do not. */
    public boolean staff() {
        return permission != null;
    }

    /** The page of the record, relative to the application. */
    public String path(long recordId) {
        return path(recordTable, recordId);
    }

    /** The same for kinds whose records can be in another table. */
    public String path(String recordTable, long recordId) {
        return switch (this) {
            case TICKET_NEW, TICKET_REPLY, CONTRACTOR_UPDATE -> "/tickets/" + recordId;
            case REQUEST_NEW, REQUEST_REPLY -> "/requests/" + recordId;
            case TASK_DUE, TASK_OVERDUE -> "/tasks";
            case STATEMENT_DEADLINE -> "/accounting/statements/deadlines";
            case RENT_ARREARS -> "/accounting/dunning";
            case DOCUMENT_INBOX_NEW -> "/documents?tab=inbox";
            case APPOINTMENT -> "/calendar";
            case PORTAL_DOCUMENT, PORTAL_LETTER -> "/portal/documents";
            case PORTAL_STATUS, PORTAL_REPLY -> "/portal";
            case PORTAL_READING -> "/portal/meter-readings";
            case PORTAL_APPOINTMENT -> "/portal/appointments";
            case PORTAL_CIRCULAR -> "/portal/notices";
            case METERING_FAILED -> "/settings/metering";
            case EXPORT_FAILED, TRANSFER_FAILED -> "/settings";
            case OPERATING_PROBLEM -> "/";
            case EMAIL_FAILED -> "/correspondence?tab=emails";
            case INVITATION_FAILED -> "/settings/users";
            case CONFIRMATION_EXPIRED -> ("contact".equals(recordTable) ? "/contacts/" : "/leases/") + recordId;
            case OWNER_REPORT_BY_POST -> "/accounting/owner-reports";
            case CONSUMPTION_BY_POST -> "/settings/metering";
        };
    }
}
