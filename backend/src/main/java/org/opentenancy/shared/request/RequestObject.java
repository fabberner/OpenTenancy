package org.opentenancy.shared.request;

/** What a request is about: a lease (tenants) or a property or unit (owners); the property is always set. */
public record RequestObject(long propertyId, Long unitId, Long leaseId) {
}
