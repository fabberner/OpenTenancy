/**
 * The audit log (requirement 025, ADR-017): every change of the business tables, written by the database trigger
 * {@code audit_log_row()}. This module only reads the log, maintains its partitions and serves it to administrators.
 */
package org.opentenancy.audit;
