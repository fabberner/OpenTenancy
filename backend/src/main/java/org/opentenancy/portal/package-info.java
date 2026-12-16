/**
 * Portal access and the tenant portal (requirement 027, ADR-019): portal accounts of contacts, invitations and access
 * codes, and the portal API under {@code /api/v1/portal}. Portal users are no application users; every portal query
 * is restricted to the contact's relations ({@link org.opentenancy.portal.PortalScope}) on top of row-level
 * security. Reads the other modules only through their public portal query components.
 */
package org.opentenancy.portal;
