package org.opentenancy.organization;

/** Roles of a user within their organization (see docs/domain-model.md). */
public enum Role {
    ADMIN,
    MANAGER,
    CLERK,
    ACCOUNTANT,
    READONLY
}
