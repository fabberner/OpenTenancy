package org.opentenancy.shared.security;

/**
 * Authorization expressions for {@code @PreAuthorize} on controller methods, one per {@link Permission} (ADR-016).
 * Reading is allowed to every role by the security filter chain; these expressions restrict changes.
 */
public final class Permissions {

    public static final String MASTER_DATA_WRITE = "hasAuthority('MASTER_DATA_WRITE')";
    public static final String LEASE_APPROVE = "hasAuthority('LEASE_APPROVE')";
    public static final String ACCOUNTING_WRITE = "hasAuthority('ACCOUNTING_WRITE')";
    public static final String ACCOUNTING_APPROVE = "hasAuthority('ACCOUNTING_APPROVE')";
    public static final String STATEMENT_PREPARE = "hasAuthority('STATEMENT_PREPARE')";
    public static final String METER_READING_WRITE = "hasAuthority('METER_READING_WRITE')";
    public static final String TASK_WRITE = "hasAuthority('TASK_WRITE')";
    public static final String LETTER_WRITE = "hasAuthority('LETTER_WRITE')";
    public static final String TEMPLATE_WRITE = "hasAuthority('TEMPLATE_WRITE')";
    public static final String TEMPLATE_DESIGN = "hasAuthority('TEMPLATE_DESIGN')";
    public static final String ACCOUNTING_SETTINGS = "hasAuthority('ACCOUNTING_SETTINGS')";
    public static final String PERSONAL_DATA_READ = "hasAuthority('PERSONAL_DATA_READ')";
    public static final String DATEV_EXPORT = "hasAuthority('DATEV_EXPORT')";
    public static final String AUDIT_READ = "hasAuthority('AUDIT_READ')";
    public static final String AUDIT_UNDO = "hasAuthority('AUDIT_UNDO')";
    public static final String BULK_EXECUTE = "hasAuthority('BULK_EXECUTE')";
    public static final String PORTAL_INVITE = "hasAuthority('PORTAL_INVITE')";
    public static final String PORTAL_ADMIN = "hasAuthority('PORTAL_ADMIN')";
    public static final String CONDOMINIUM_WRITE = "hasAuthority('CONDOMINIUM_WRITE')";
    public static final String ORGANIZATION_ADMIN = "hasAuthority('ORGANIZATION_ADMIN')";
    public static final String USER_ADMIN = "hasAuthority('USER_ADMIN')";
    public static final String INSTALLATION_STATUS_READ = "hasAuthority('INSTALLATION_STATUS_READ')";
    public static final String SELECTION_LISTS_WRITE = "hasAuthority('SELECTION_LISTS_WRITE')";
    public static final String CONTACT_IMPORT = "hasAuthority('CONTACT_IMPORT')";
    public static final String CONTACT_EXPORT = "hasAuthority('CONTACT_EXPORT')";
    public static final String SUBSIDY_CONFIRM = "hasAuthority('SUBSIDY_CONFIRM')";
    public static final String REQUEST_DECIDE = "hasAuthority('REQUEST_DECIDE')";
    public static final String REQUEST_DECIDE_LEGAL = "hasAuthority('REQUEST_DECIDE_LEGAL')";
    public static final String PROCESS_RUN = "hasAuthority('PROCESS_RUN')";
    public static final String PROCESS_TEMPLATE_WRITE = "hasAuthority('PROCESS_TEMPLATE_WRITE')";
    public static final String SALE_RECORD = "hasAuthority('SALE_RECORD')";

    private Permissions() {
    }
    public static final String FINANCE_READ = "hasAuthority('FINANCE_READ')";
    public static final String REPORT_EXPORT = "hasAuthority('REPORT_EXPORT')";
    public static final String DOCUMENT_INBOX = "hasAuthority('DOCUMENT_INBOX')";
}
