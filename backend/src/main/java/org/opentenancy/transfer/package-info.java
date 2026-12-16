/**
 * Full export and import of an organization (requirement 155, ADR-048): every tenant table from the database
 * metadata, as CSV for people and JSON for another installation, with the document files; on request automatically into
 * a folder of the installation (requirement 206, ADR-063).
 */
package org.opentenancy.transfer;
