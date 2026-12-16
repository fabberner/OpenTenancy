package org.opentenancy.shared.process;

/** The task of a process step was completed in the task list (requirement 062): the step is done too. */
public record ProcessStepTaskDone(long stepId, long userId) {
}
