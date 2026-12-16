package org.opentenancy.shared.request;

/** Who sends a request: a contact that is a tenant, an owner or both (decision 168). */
public record Requester(long contactId, boolean tenant, boolean owner) {
}
