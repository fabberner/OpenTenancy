package org.opentenancy.processes;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.opentenancy.processes.StepCompletion.Candidate;
import org.opentenancy.processes.StepCompletion.Step;
import org.opentenancy.shared.process.ProcessSignal;
import org.junit.jupiter.api.Test;

/** Which step a signal completes and the deadlines of steps (requirement 062). */
class StepCompletionTest {

    private static final Candidate MOVE_OUT = new Candidate(1, "LEASE", 7, null, 30L, null, List.of(
            new Step(11, 0, "DONE", "OPEN_PAGE", "lease:overview"),
            new Step(12, 1, "OPEN", "WRITE_LETTER", "TENANT_LETTER"),
            new Step(13, 2, "OPEN", "WRITE_LETTER", "APPOINTMENT"),
            new Step(16, 5, "WAITING", "HANDOVER", "MOVE_OUT")));

    @Test
    void aLetterWithTheTemplateCompletesTheMatchingStepOfTheSameLease() {
        assertThat(StepCompletion.match(MOVE_OUT, ProcessSignal.lease("WRITE_LETTER", "TENANT_LETTER", 30, "LETTER",
                5L))).map(Step::id).contains(12L);
        assertThat(StepCompletion.match(MOVE_OUT, ProcessSignal.lease("WRITE_LETTER", "APPOINTMENT", 30, "LETTER",
                5L))).map(Step::id).contains(13L);
    }

    @Test
    void anotherLeaseOrAnotherTemplateCompletesNothing() {
        assertThat(StepCompletion.match(MOVE_OUT, ProcessSignal.lease("WRITE_LETTER", "TENANT_LETTER", 31, "LETTER",
                5L))).isEmpty();
        assertThat(StepCompletion.match(MOVE_OUT, ProcessSignal.lease("WRITE_LETTER", "CONTACT_LETTER", 30,
                "LETTER", 5L))).isEmpty();
    }

    @Test
    void aStepWaitingForThePreviousOneIsNotCompleted() {
        assertThat(StepCompletion.match(MOVE_OUT, ProcessSignal.lease("HANDOVER", "MOVE_OUT", 30, "PROTOCOL", 2L)))
                .isEmpty();
    }

    @Test
    void propertyProcessesTakeSignalsFromThingsInTheProperty() {
        Candidate inspection = new Candidate(2, "PROPERTY", 7, null, null, null,
                List.of(new Step(21, 0, "OPEN", "CREATE_TICKET", null)));
        assertThat(StepCompletion.match(inspection, ProcessSignal.ticket("CREATE_TICKET", null, 9, 7L, null)))
                .map(Step::id).contains(21L);
        assertThat(StepCompletion.match(inspection, ProcessSignal.ticket("CREATE_TICKET", null, 9, 8L, null)))
                .isEmpty();
    }

    @Test
    void deadlinesCountCalendarDaysFromTheReferenceOrTheStart() {
        // Termination and move-out of a lease ending 31.03.2027, started on 10.01.2027.
        LocalDate start = LocalDate.of(2027, 1, 10);
        LocalDate end = LocalDate.of(2027, 3, 31);
        assertThat(ProcessDeadlines.due(start, end, false, -30)).isEqualTo(LocalDate.of(2027, 3, 1));
        assertThat(ProcessDeadlines.due(start, end, false, 0)).isEqualTo(end);
        assertThat(ProcessDeadlines.due(start, end, true, 7)).isEqualTo(LocalDate.of(2027, 1, 17));
        // The lease end moves to 30.04.2027: the open steps move by 30 days.
        assertThat(ProcessDeadlines.due(start, LocalDate.of(2027, 4, 30), false, -30))
                .isEqualTo(LocalDate.of(2027, 3, 31));
    }
}
