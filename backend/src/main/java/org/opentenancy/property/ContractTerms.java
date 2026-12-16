package org.opentenancy.property;

import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;

/**
 * Term and notice of a service contract (requirement 174). Pure: computes when a contract ends by itself, the next
 * possible end by notice and the last day to give notice for it.
 *
 * <ul>
 * <li>A fixed end date ends the contract on that date; no notice is needed.</li>
 * <li>With a minimum term of m months the first term ends at start + m months − 1 day; with an automatic renewal of
 * r months each further term ends r months later; without renewal the contract ends after the minimum term by
 * itself.</li>
 * <li>Without a minimum term the contract runs indefinitely: notice "to the end of the term" ends it after the notice
 * period from any day, notice to the end of a month, quarter or year at the first such end that is at least the
 * notice period away.</li>
 * </ul>
 */
public record ContractTerms(LocalDate start, LocalDate end, Integer minimumTermMonths, int renewalMonths,
        Integer noticeAmount, NoticeUnit noticeUnit, NoticeTo noticeTo) {

    public enum NoticeUnit {
        DAYS,
        WEEKS,
        MONTHS
    }

    public enum NoticeTo {
        TERM,
        MONTH,
        QUARTER,
        YEAR
    }

    /** A possible end by notice and the last day the notice must be received; the latter null when any day works. */
    public record PossibleEnd(LocalDate end, LocalDate lastNoticeDay) {
    }

    public ContractTerms {
        noticeTo = noticeTo == null ? NoticeTo.TERM : noticeTo;
    }

    /** The day the contract ends without notice: the fixed end date or the end of a minimum term without renewal. */
    public LocalDate endWithoutNotice() {
        if (end != null) {
            return end;
        }
        if (minimumTermMonths != null && renewalMonths == 0) {
            return firstTermEnd();
        }
        return null;
    }

    /**
     * The earliest end that a notice received on {@code day} reaches, with the last day of notice for it; null when
     * the contract ends by itself anyway.
     */
    public PossibleEnd nextEnd(LocalDate day) {
        if (endWithoutNotice() != null) {
            return null;
        }
        if (minimumTermMonths != null) {
            LocalDate termEnd = firstTermEnd();
            while (beforeNotice(termEnd).isBefore(day)) {
                termEnd = termEnd.plusDays(1).plusMonths(renewalMonths).minusDays(1);
            }
            return new PossibleEnd(termEnd, beforeNotice(termEnd));
        }
        if (noticeTo == NoticeTo.TERM) {
            return new PossibleEnd(afterNotice(day), null);
        }
        LocalDate periodEnd = periodEnd(day);
        while (beforeNotice(periodEnd).isBefore(day)) {
            periodEnd = periodEnd(periodEnd.plusDays(1));
        }
        return new PossibleEnd(periodEnd, beforeNotice(periodEnd));
    }

    private LocalDate firstTermEnd() {
        return start.plusMonths(minimumTermMonths).minusDays(1);
    }

    /** The first end of a month, quarter or year on or after the day. */
    private LocalDate periodEnd(LocalDate day) {
        return switch (noticeTo) {
            case MONTH, TERM -> day.with(TemporalAdjusters.lastDayOfMonth());
            case QUARTER -> day.withMonth(((day.getMonthValue() - 1) / 3 + 1) * 3)
                    .with(TemporalAdjusters.lastDayOfMonth());
            case YEAR -> day.with(TemporalAdjusters.lastDayOfYear());
        };
    }

    private LocalDate beforeNotice(LocalDate end) {
        if (noticeAmount == null) {
            return end;
        }
        return switch (noticeUnit) {
            case DAYS -> end.minusDays(noticeAmount);
            case WEEKS -> end.minusWeeks(noticeAmount);
            case MONTHS -> end.minusMonths(noticeAmount);
        };
    }

    private LocalDate afterNotice(LocalDate day) {
        if (noticeAmount == null) {
            return day;
        }
        return switch (noticeUnit) {
            case DAYS -> day.plusDays(noticeAmount);
            case WEEKS -> day.plusWeeks(noticeAmount);
            case MONTHS -> day.plusMonths(noticeAmount);
        };
    }
}
