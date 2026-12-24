package org.opentenancy.shared.jobs;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;
import java.util.function.ToIntFunction;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A job that runs at a fixed time per organization (requirement 208). {@link NightlyJobs} runs it with the
 * organization bound and without a transaction. A run may come late or twice: it must create nothing a second time.
 */
public interface NightlyJob {

    /** The name in the log and of the lock. */
    String name();

    /** When the job runs (Europe/Berlin); "-" switches it off. */
    String cron();

    /** What administrators see when the job fails. */
    OperatingProblem problem();

    /** Does the work for the bound organization. An exception or a failed record makes the run fail. */
    Outcome run(Due due);

    /** Whether the job also runs right after the application started (demo data in development). */
    default boolean onStart() {
        return false;
    }

    /**
     * What is due: the days the job should have run and did not, oldest first and at least one, and until when the
     * last complete run reached.
     */
    record Due(List<LocalDate> days, Instant since) {

        public Due {
            days = List.copyOf(days);
        }
    }

    /**
     * The result: what was done, how many records failed and the first of them; {@code aborted} when the job failed
     * as a whole.
     */
    record Outcome(int done, int failed, Long failedRecord, boolean aborted) {

        static final Outcome JOB_ABORTED = new Outcome(0, 0, null, true);

        public static Outcome of(int done) {
            return new Outcome(done, 0, null, false);
        }

        boolean complete() {
            return failed == 0 && !aborted;
        }

        /** Works on every record by itself: one faulty record does not stop the others (decision 588). */
        public static Outcome each(Collection<Long> ids, ToIntFunction<Long> work) {
            return each(ids, Function.identity(), work);
        }

        /** As {@link #each(Collection, ToIntFunction)}; {@code id} names the record to the administrators. */
        public static <T> Outcome each(Collection<T> records, Function<T, Long> id, ToIntFunction<T> work) {
            Logger log = LoggerFactory.getLogger(NightlyJob.class);
            int done = 0;
            int failed = 0;
            Long first = null;
            for (T entry : records) {
                try {
                    done += work.applyAsInt(entry);
                } catch (RuntimeException e) {
                    // Only the ID is logged; the job and the organization are in the log context.
                    log.error("Record {} failed", id.apply(entry), e);
                    failed++;
                    first = first == null ? id.apply(entry) : first;
                }
            }
            return new Outcome(done, failed, first, false);
        }

        public Outcome plus(Outcome other) {
            return new Outcome(done + other.done, failed + other.failed,
                    failedRecord == null ? other.failedRecord : failedRecord, aborted || other.aborted);
        }
    }
}
