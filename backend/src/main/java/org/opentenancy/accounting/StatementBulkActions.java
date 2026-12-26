package org.opentenancy.accounting;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.opentenancy.accounting.StatementRepository.Run;
import org.opentenancy.accounting.StatementRepository.RunStatus;
import org.opentenancy.accounting.StatementRepository.StatementRow;
import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.bulk.BulkAction;
import org.opentenancy.shared.bulk.BulkKind;
import org.opentenancy.shared.bulk.BulkOutcome;
import org.opentenancy.shared.bulk.BulkParameters;
import org.opentenancy.shared.bulk.BulkTarget;
import org.opentenancy.shared.language.Language;
import org.opentenancy.shared.pdf.PdfRenderer;
import org.opentenancy.shared.security.Permission;
import org.springframework.stereotype.Component;

/**
 * Bulk runs of utility statements (requirement 026): create and calculate runs for many properties, finalize them,
 * write or email their letters, record the sending, and accept the proposed prepayments. Each item calls {@link
 * StatementService} or {@link StatementSendingService} like the single action.
 */
final class StatementBulkActions {

    private static final String RUN_EXISTS = "RUN_EXISTS";
    private static final String NOTHING_TO_DO = "NOTHING_TO_DO";

    private StatementBulkActions() {
    }

    /** Statements of a run that still have to be sent: those of leases with a billed balance, not sent yet. */
    static List<StatementRow> toSend(List<StatementRow> statements) {
        return statements.stream().filter(s -> s.leaseId() != null && s.billed() && "DRAFT".equals(s.status()))
                .toList();
    }

    /** The details with the letters of the statements per language of their lease (requirement 217, L55). */
    static Map<String, String> withLetters(Map<String, String> details, List<StatementRow> lettered,
            StatementSendingService sending) {
        int english = (int) lettered.stream().filter(s -> sending.letterLanguage(s.leaseId()) == Language.EN)
                .count();
        return BulkOutcome.withLetters(details, lettered.size() - english, english);
    }

    /**
     * The details with the jurisdiction of a property outside Germany: the shipped statement refers to German law, so
     * the dialog warns before the run (requirement 217, L62, decision 202). Nothing is added for Germany.
     */
    static Map<String, String> withJurisdiction(Map<String, String> details, Run run,
            StatementSendingService sending) {
        Jurisdiction jurisdiction = sending.jurisdiction(run.propertyId());
        if (jurisdiction == Jurisdiction.DE) {
            return details;
        }
        Map<String, String> all = new LinkedHashMap<>(details);
        all.put("jurisdiction", jurisdiction.name());
        return all;
    }

    /** Base of the actions on existing runs: labels, status checks and counts. */
    abstract static class RunAction implements BulkAction {

        protected final StatementService runs;
        private final StatementRepository statements;

        RunAction(StatementService runs, StatementRepository statements) {
            this.runs = runs;
            this.statements = statements;
        }

        @Override
        public BulkTarget target() {
            return BulkTarget.STATEMENT_RUN;
        }

        @Override
        public Permission permission() {
            return Permission.ACCOUNTING_APPROVE;
        }

        @Override
        public Map<Long, String> labels(List<Long> targetIds) {
            Map<Long, String> labels = new LinkedHashMap<>();
            for (long id : targetIds) {
                find(id).ifPresent(run -> labels.put(id, run.propertyName() + " · " + run.periodFrom() + " – "
                        + run.periodTo()));
            }
            return labels;
        }

        /** Without exceptions: a failing service call would mark the surrounding transaction for rollback. */
        Optional<Run> find(long id) {
            return statements.run(id);
        }

        /** Why the run cannot be processed, or null. */
        String skip(Run run, RunStatus required) {
            if (run.status() == required) {
                return null;
            }
            return required == RunStatus.FINAL ? ProblemCodes.STATEMENT_RUN_NOT_FINAL
                    : ProblemCodes.STATEMENT_RUN_FINAL;
        }
    }

    /** Creates and calculates the runs of a period for many properties. */
    @Component
    static class CreateRuns implements BulkAction {

        private final StatementService runs;
        private final StatementRepository statements;

        CreateRuns(StatementService runs, StatementRepository statements) {
            this.runs = runs;
            this.statements = statements;
        }

        @Override
        public BulkKind kind() {
            return BulkKind.STATEMENT_RUNS;
        }

        @Override
        public BulkTarget target() {
            return BulkTarget.PROPERTY;
        }

        @Override
        public Permission permission() {
            return Permission.STATEMENT_PREPARE;
        }

        @Override
        public void validate(BulkParameters parameters) {
            LocalDate from = parameters.requiredDate("periodFrom");
            LocalDate to = parameters.requiredDate("periodTo");
            if (to.isBefore(from) || !to.isBefore(from.plusYears(1))) {
                throw BulkParameters.invalid("periodTo", "StatementPeriod");
            }
        }

        /** All properties with activated leases in the period and no run for it. */
        @Override
        public List<Long> defaultSelection(BulkParameters parameters) {
            return statements.propertiesWithoutRun(parameters.requiredDate("periodFrom"),
                    parameters.requiredDate("periodTo"));
        }

        @Override
        public Map<Long, String> labels(List<Long> targetIds) {
            return statements.propertyNames(targetIds);
        }

        @Override
        public BulkOutcome preview(BulkParameters parameters, long propertyId) {
            String skip = skip(parameters, propertyId);
            return skip != null ? BulkOutcome.skipped(skip) : BulkOutcome.ready(Map.of());
        }

        @Override
        public BulkOutcome execute(BulkParameters parameters, long propertyId) {
            String skip = skip(parameters, propertyId);
            if (skip != null) {
                return BulkOutcome.skipped(skip);
            }
            Run created = runs.create(propertyId, parameters.requiredDate("periodFrom"),
                    parameters.requiredDate("periodTo"));
            Run calculated = runs.calculate(created.id());
            return BulkOutcome.done(calculated.id(), Map.of("statements",
                    String.valueOf(calculated.statementCount()), "warnings",
                    String.valueOf(calculated.warnings().size())));
        }

        private String skip(BulkParameters parameters, long propertyId) {
            if (statements.propertyArchived(propertyId).orElse(true)) {
                return ProblemCodes.PROPERTY_ARCHIVED;
            }
            return statements.runExists(propertyId, parameters.requiredDate("periodFrom")) ? RUN_EXISTS : null;
        }
    }

    /** Calculates once more and finalizes draft runs. */
    @Component
    static class Finalize extends RunAction {

        Finalize(StatementService runs, StatementRepository statements) {
            super(runs, statements);
        }

        @Override
        public BulkKind kind() {
            return BulkKind.STATEMENT_FINALIZE;
        }

        @Override
        public BulkOutcome preview(BulkParameters parameters, long runId) {
            Run run = runs.get(runId);
            String skip = skipFinalizing(run);
            return skip != null ? BulkOutcome.skipped(skip) : BulkOutcome.ready(counts(run));
        }

        @Override
        public BulkOutcome execute(BulkParameters parameters, long runId) {
            Run run = runs.get(runId);
            String skip = skipFinalizing(run);
            if (skip != null) {
                return BulkOutcome.skipped(skip);
            }
            Run finalized = runs.finalizeRun(runId, run.version());
            return BulkOutcome.done(runId, counts(finalized));
        }

        private String skipFinalizing(Run run) {
            String skip = skip(run, RunStatus.DRAFT);
            return skip == null && runs.incomplete(run.id()) ? ProblemCodes.STATEMENT_INCOMPLETE : skip;
        }

        private static Map<String, String> counts(Run run) {
            return Map.of("statements", String.valueOf(run.statementCount()), "warnings",
                    String.valueOf(run.warnings().size()));
        }
    }

    /**
     * The letters of final runs: by post all written and merged into one PDF for printing; by email each statement
     * still to be sent is emailed, which records today as its sending date.
     */
    @Component
    static class Letters extends RunAction {

        private final StatementSendingService sending;

        Letters(StatementService runs, StatementRepository statements, StatementSendingService sending) {
            super(runs, statements);
            this.sending = sending;
        }

        enum Channel {
            POST,
            EMAIL
        }

        @Override
        public BulkKind kind() {
            return BulkKind.STATEMENT_LETTERS;
        }

        @Override
        public void validate(BulkParameters parameters) {
            parameters.enumValue("channel", Channel.class, Channel.POST);
        }

        @Override
        public void requireReady(BulkParameters parameters) {
            sending.requireTemplates(channel(parameters) == Channel.EMAIL);
        }

        @Override
        public BulkOutcome preview(BulkParameters parameters, long runId) {
            Run run = runs.get(runId);
            String skip = skip(run, RunStatus.FINAL);
            if (skip != null) {
                return BulkOutcome.skipped(skip);
            }
            int open = toSend(runs.statements(runId)).size();
            if (channel(parameters) == Channel.EMAIL && open == 0) {
                return BulkOutcome.skipped(NOTHING_TO_DO);
            }
            return BulkOutcome.ready(withJurisdiction(Map.of("statements", String.valueOf(open)), run, sending));
        }

        @Override
        public BulkOutcome execute(BulkParameters parameters, long runId) {
            Run run = runs.get(runId);
            String skip = skip(run, RunStatus.FINAL);
            if (skip != null) {
                return BulkOutcome.skipped(skip);
            }
            if (channel(parameters) == Channel.POST) {
                sending.letters(runId);
                return BulkOutcome.done(runId, withLetters(Map.of("channel", Channel.POST.name()),
                        sending.withLetter(runId), sending));
            }
            List<StatementRow> open = toSend(runs.statements(runId));
            if (open.isEmpty()) {
                return BulkOutcome.skipped(NOTHING_TO_DO);
            }
            int withoutEmail = 0;
            for (StatementRow statement : open) {
                if (!sending.email(statement.id(), statement.version()).withoutEmail().isEmpty()) {
                    withoutEmail++;
                }
            }
            return BulkOutcome.done(runId, withLetters(Map.of("channel", Channel.EMAIL.name(), "emailed",
                    String.valueOf(open.size()), "withoutEmail", String.valueOf(withoutEmail)), open, sending));
        }

        /** By post: the letters of all runs as one PDF for printing. */
        @Override
        public Optional<Document> document(BulkParameters parameters, List<Long> runIds) {
            if (channel(parameters) != Channel.POST) {
                return Optional.empty();
            }
            List<byte[]> files = new ArrayList<>();
            for (long runId : runIds) {
                byte[] letters = sending.letters(runId);
                if (letters.length > 0) {
                    files.add(letters);
                }
            }
            return files.isEmpty() ? Optional.empty()
                    : Optional.of(new Document("utility-statements.pdf", PdfRenderer.merge(files)));
        }

        private static Channel channel(BulkParameters parameters) {
            return parameters.enumValue("channel", Channel.class, Channel.POST);
        }
    }

    /** Records one sending date for all statements of final runs that are not sent yet. */
    @Component
    static class Sending extends RunAction {

        private final StatementSendingService sending;

        Sending(StatementService runs, StatementRepository statements, StatementSendingService sending) {
            super(runs, statements);
            this.sending = sending;
        }

        @Override
        public BulkKind kind() {
            return BulkKind.STATEMENT_SENDING;
        }

        @Override
        public void validate(BulkParameters parameters) {
            parameters.requiredDate("sentDate");
        }

        @Override
        public void requireReady(BulkParameters parameters) {
            sending.requireTemplates(false);
        }

        @Override
        public BulkOutcome preview(BulkParameters parameters, long runId) {
            Run run = runs.get(runId);
            String skip = skip(run, RunStatus.FINAL);
            if (skip != null) {
                return BulkOutcome.skipped(skip);
            }
            int open = toSend(runs.statements(runId)).size();
            return open == 0 ? BulkOutcome.skipped(NOTHING_TO_DO)
                    : BulkOutcome.ready(withJurisdiction(Map.of("statements", String.valueOf(open)), run, sending));
        }

        @Override
        public BulkOutcome execute(BulkParameters parameters, long runId) {
            Run run = runs.get(runId);
            String skip = skip(run, RunStatus.FINAL);
            if (skip != null) {
                return BulkOutcome.skipped(skip);
            }
            List<StatementRow> open = toSend(runs.statements(runId));
            if (open.isEmpty()) {
                return BulkOutcome.skipped(NOTHING_TO_DO);
            }
            LocalDate sentDate = parameters.requiredDate("sentDate");
            for (StatementRow statement : open) {
                sending.send(statement.id(), statement.version(), sentDate);
            }
            return BulkOutcome.done(runId, withLetters(Map.of("statements", String.valueOf(open.size())), open,
                    sending));
        }
    }

    /** Accepts the proposed prepayments of the statements of final runs before they are sent. */
    @Component
    static class AcceptPrepayments extends RunAction {

        AcceptPrepayments(StatementService runs, StatementRepository statements) {
            super(runs, statements);
        }

        @Override
        public BulkKind kind() {
            return BulkKind.PREPAYMENT_ACCEPTANCE;
        }

        @Override
        public BulkOutcome preview(BulkParameters parameters, long runId) {
            Run run = runs.get(runId);
            String skip = skip(run, RunStatus.FINAL);
            if (skip != null) {
                return BulkOutcome.skipped(skip);
            }
            int open = proposals(runId).size();
            return open == 0 ? BulkOutcome.skipped(NOTHING_TO_DO)
                    : BulkOutcome.ready(Map.of("statements", String.valueOf(open)));
        }

        @Override
        public BulkOutcome execute(BulkParameters parameters, long runId) {
            Run run = runs.get(runId);
            String skip = skip(run, RunStatus.FINAL);
            if (skip != null) {
                return BulkOutcome.skipped(skip);
            }
            List<StatementRow> open = proposals(runId);
            if (open.isEmpty()) {
                return BulkOutcome.skipped(NOTHING_TO_DO);
            }
            for (StatementRow statement : open) {
                runs.acceptPrepayment(statement.id(), statement.version(), statement.proposedPrepayment());
            }
            return BulkOutcome.done(runId, Map.of("statements", String.valueOf(open.size())));
        }

        /** Statements not sent yet with a proposal that differs from the accepted amount. */
        private List<StatementRow> proposals(long runId) {
            return toSend(runs.statements(runId)).stream()
                    .filter(s -> s.proposedPrepayment() != null && (s.acceptedPrepayment() == null
                            || s.acceptedPrepayment().compareTo(s.proposedPrepayment()) != 0))
                    .toList();
        }
    }
}
