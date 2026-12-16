package org.opentenancy.shared.jobs;

/** A technical problem is new in the bound organization; the notifications tell its administrators. */
public record OperatingProblemStarted(long id, OperatingProblem problem) {
}
