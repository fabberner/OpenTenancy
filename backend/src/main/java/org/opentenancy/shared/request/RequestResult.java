package org.opentenancy.shared.request;

/** What the approval created or changed, e.g. {@code CONTACT} with its ID, for the link on the request. */
public record RequestResult(String type, long id) {
}
