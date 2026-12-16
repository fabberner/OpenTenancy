package org.opentenancy.shared.logging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Business events at INFO (requirement 128): what happened, with ids and counts only – never names, addresses,
 * emails, IBANs or free texts. Request id, organization and user come from the log context. The logger
 * {@code org.opentenancy.events} can be filtered or routed separately.
 */
public final class BusinessEvents {

    private static final Logger LOG = LoggerFactory.getLogger("org.opentenancy.events");

    private BusinessEvents() {
    }

    /** A utility statement was sent (its letter written, its balance charged). */
    public static void statementSent(long statementId, long runId) {
        LOG.info("Statement {} of run {} sent", statementId, runId);
    }

    /** A sent statement was emailed; tenants without email address get the letter by post. */
    public static void statementEmailed(long statementId, int withoutEmail) {
        LOG.info("Statement {} emailed, {} tenants without email address", statementId, withoutEmail);
    }

    public static void bulkRunStarted(long runId, String kind) {
        LOG.info("Bulk run {} ({}) started", runId, kind);
    }

    public static void bulkRunFinished(long runId, String kind, int done, int skipped, int failed) {
        LOG.info("Bulk run {} ({}) finished: {} done, {} skipped, {} failed", runId, kind, done, skipped, failed);
    }

    public static void paymentsImported(long bankAccountId, long importId, int payments, int allocated) {
        LOG.info("Bank statement {} imported for account {}: {} payments, {} allocated", importId, bankAccountId,
                payments, allocated);
    }

    public static void userInvited(long invitationId) {
        LOG.info("Invitation {} sent", invitationId);
    }

    public static void rolesChanged(long userId, String roles) {
        LOG.info("Roles of user {} changed to {}", userId, roles);
    }

    /** A portal invitation by email or an access code for a letter ({@code kind} EMAIL or CODE). */
    public static void portalAccessGranted(long contactId, String kind) {
        LOG.info("Portal access for contact {} granted by {}", contactId, kind);
    }
}
