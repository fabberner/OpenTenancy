package org.opentenancy.organization;

import java.time.LocalDate;

/**
 * The organization (tenant) of the logged-in user, with its version for optimistic locking.
 *
 * @param accountingStartDate charges are generated from this month on (requirement 007); empty for the start of
 *                            each lease
 * @param senderName          sender name of letters and emails (requirement 019); empty: the name
 * @param replyToEmail        reply-to address of emails; empty: none
 * @param language            language of letters to contacts without their own (de, en; requirement 057)
 * @param ownerPortalCharts   owners of rented units see the page Development in the portal (requirement 073)
 * @param sessionTimeoutMinutes minutes without activity until the automatic logout (requirement 113)
 * @param colourScheme        colour scheme of the staff area and the portal (requirement 126)
 * @param showLettersInPortal letters appear in the portal of their recipients (requirement 136)
 */
record Organization(long id, String name, LocalDate accountingStartDate, String senderName, String replyToEmail,
        String language, boolean ownerPortalCharts, int sessionTimeoutMinutes, String colourScheme, boolean showLettersInPortal,
        int version) {
}
