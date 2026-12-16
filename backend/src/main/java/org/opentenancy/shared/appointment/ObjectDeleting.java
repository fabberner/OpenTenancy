package org.opentenancy.shared.appointment;

/**
 * An object that appointments can belong to is about to be deleted (requirement 216, decision 614), published by the
 * owning module before the row is deleted, inside the deleting transaction: the appointments module cancels the
 * upcoming planned appointments of the object and tells the invited contacts. Holds no personal data.
 *
 * @param objectType {@link #PROPERTY}, {@link #UNIT}, {@link #LEASE}, {@link #INSPECTION} or
 *        {@link #HANDOVER_PROTOCOL}
 */
public record ObjectDeleting(String objectType, long objectId) {

    public static final String PROPERTY = "PROPERTY";
    public static final String UNIT = "UNIT";
    public static final String LEASE = "LEASE";
    public static final String INSPECTION = "INSPECTION";
    public static final String HANDOVER_PROTOCOL = "HANDOVER_PROTOCOL";
}
