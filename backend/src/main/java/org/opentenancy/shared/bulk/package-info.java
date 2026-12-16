/**
 * Bulk runs (requirement 026, ADR-018): a preview per item, then background processing item by item, each in its own
 * transaction as the user and tenant who started the run. The domain modules contribute one {@link
 * org.opentenancy.shared.bulk.BulkAction} per kind that calls their existing single-item services.
 */
package org.opentenancy.shared.bulk;
