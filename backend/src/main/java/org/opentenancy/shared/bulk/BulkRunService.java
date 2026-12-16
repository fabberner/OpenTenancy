package org.opentenancy.shared.bulk;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.bulk.BulkAction.Document;
import org.opentenancy.shared.bulk.BulkRunRepository.Item;
import org.opentenancy.shared.bulk.BulkRunRepository.ItemStatus;
import org.opentenancy.shared.bulk.BulkRunRepository.NewItem;
import org.opentenancy.shared.bulk.BulkRunRepository.Run;
import org.opentenancy.shared.bulk.BulkRunRepository.RunStatus;
import org.opentenancy.shared.logging.BusinessEvents;
import org.opentenancy.shared.security.Permission;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.server.ResponseStatusException;

/**
 * Preview, start, stop and retry of bulk runs and the processing of their items (requirement 026, ADR-018). Every
 * item is previewed and executed in a transaction of its own, so a failing item neither stops the run nor undoes the
 * items already done.
 */
@Service
class BulkRunService {

    /** At most this many items per run (decision Q18). */
    static final int MAX_ITEMS = 1000;
    /** Unconfirmed previews are removed after a day. */
    static final Duration PREVIEW_LIFETIME = Duration.ofDays(1);

    private static final Logger LOG = LoggerFactory.getLogger(BulkRunService.class);

    private final Map<BulkKind, BulkAction> actions = new EnumMap<>(BulkKind.class);
    private final BulkRunRepository runs;
    private final TransactionTemplate transaction;
    private final TransactionTemplate readOnly;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    BulkRunService(List<BulkAction> actions, BulkRunRepository runs, PlatformTransactionManager transactions,
            ApplicationEventPublisher events, Clock clock) {
        actions.forEach(a -> this.actions.put(a.kind(), a));
        this.runs = runs;
        this.transaction = new TransactionTemplate(transactions);
        this.readOnly = new TransactionTemplate(transactions);
        this.readOnly.setReadOnly(true);
        this.events = events;
        this.clock = clock;
    }

    // Reading

    PageResponse<Run> list(BulkKind kind, PageQuery query) {
        return readOnly.execute(s -> runs.list(kind, query));
    }

    Run get(long id) {
        return readOnly.execute(s -> runs.find(id)).orElseThrow(BulkRunService::notFound);
    }

    PageResponse<Item> items(long runId, ItemStatus status, PageQuery query) {
        get(runId);
        return readOnly.execute(s -> runs.items(runId, status, query));
    }

    /** The file of the run, e.g. the letters for printing; empty if the kind produces none or nothing is done. */
    Optional<Document> document(long runId) {
        Run run = get(runId);
        BulkAction action = action(run.kind());
        return transaction.execute(s -> {
            List<Long> results = runs.resultIds(runId);
            return results.isEmpty() ? Optional.<Document>empty()
                    : action.document(new BulkParameters(run.parameters()), results);
        });
    }

    // Preview, start, stop, retry

    /**
     * Computes what the run would do per target and stores it as a preview; nothing else is saved. Without selection
     * the action's default selection applies.
     */
    Run preview(BulkKind kind, Map<String, String> values, List<Long> selection,
            Collection<String> authorities) {
        BulkAction action = action(kind);
        requirePermission(action, authorities);
        BulkParameters parameters = new BulkParameters(values);
        action.validate(parameters);
        readOnly.executeWithoutResult(s -> action.requireReady(parameters));
        List<Long> targets = selection == null || selection.isEmpty()
                ? readOnly.execute(s -> action.defaultSelection(parameters))
                : List.copyOf(new LinkedHashSet<>(selection));
        if (targets.isEmpty()) {
            throw new FieldValidationException("selection", "NotEmpty");
        }
        if (targets.size() > MAX_ITEMS) {
            throw new FieldValidationException("selection", "MaxItems");
        }
        Map<Long, String> labels = readOnly.execute(s -> action.labels(targets));
        if (!labels.keySet().containsAll(targets)) {
            throw new FieldValidationException("selection", "TargetExists");
        }
        List<NewItem> items = new ArrayList<>();
        for (long target : targets) {
            NewItem item;
            try {
                BulkOutcome outcome = readOnly.execute(s -> action.preview(parameters, target));
                item = new NewItem(action.target(), target, labels.get(target),
                        outcome.status() == BulkOutcome.Status.SKIPPED ? ItemStatus.SKIPPED : ItemStatus.PENDING,
                        outcome.code(), outcome.details());
            } catch (RuntimeException e) {
                item = new NewItem(action.target(), target, labels.get(target), ItemStatus.SKIPPED, code(e),
                        details(e));
            }
            items.add(item);
        }
        long id = transaction.execute(s -> runs.insertRun(kind, parameters.values(), items));
        return get(id);
    }

    /** Confirms the preview (or continues a stopped run): the runner processes the pending items. */
    Run start(long id, int version, long userId, Collection<String> authorities) {
        Run run = get(id);
        BulkAction action = action(run.kind());
        requirePermission(action, authorities);
        // A template broken since the preview stops the start (requirement 217).
        readOnly.executeWithoutResult(s -> action.requireReady(new BulkParameters(run.parameters())));
        transaction.executeWithoutResult(s -> {
            runs.lock(id);
            if (!runs.queue(id, version, List.of(RunStatus.PREVIEW, RunStatus.STOPPED), userId, clock.instant())) {
                throw statusOrVersion(id, version);
            }
        });
        BusinessEvents.bulkRunStarted(id, run.kind().name());
        return get(id);
    }

    /** Stops after the current item; items done stay done. */
    Run stop(long id, Collection<String> authorities) {
        Run run = get(id);
        requirePermission(action(run.kind()), authorities);
        transaction.executeWithoutResult(s -> {
            runs.lock(id);
            if (!runs.setStatus(id, List.of(RunStatus.QUEUED, RunStatus.RUNNING), RunStatus.STOPPED,
                    clock.instant())) {
                throw new ConflictException(ProblemCodes.BULK_RUN_STATUS, "Only queued or running runs can be stopped.");
            }
        });
        return get(id);
    }

    /** Processes a failed item once more; the run is queued again if it had finished. */
    Item retry(long runId, long itemId, Collection<String> authorities) {
        Run run = get(runId);
        requirePermission(action(run.kind()), authorities);
        transaction.executeWithoutResult(s -> {
            runs.lock(runId);
            runs.item(runId, itemId).orElseThrow(BulkRunService::notFound);
            if (run.status() == RunStatus.PREVIEW || !runs.resetFailed(itemId)) {
                throw new ConflictException(ProblemCodes.BULK_RUN_STATUS, "Only failed items can be retried.");
            }
            runs.setStatus(runId, List.of(RunStatus.DONE, RunStatus.STOPPED, RunStatus.FAILED), RunStatus.QUEUED,
                    null);
        });
        return readOnly.execute(s -> runs.item(runId, itemId)).orElseThrow();
    }

    // Processing (runner)

    /** Queued and running runs of the current organization with the user who started them. */
    List<Run> runnable() {
        return readOnly.execute(s -> runs.runnable().stream().map(runs::find).flatMap(Optional::stream).toList());
    }

    List<Long> organizationIds() {
        return readOnly.execute(s -> runs.organizationIds());
    }

    int deleteOldPreviews() {
        Integer deleted = transaction.execute(s -> runs.deletePreviewsBefore(clock.instant().minus(PREVIEW_LIFETIME)));
        return deleted == null ? 0 : deleted;
    }

    /**
     * Processes pending items of the run until none is left, the run is stopped or the time budget is used up (the
     * next job continues). Must run as the user who started the run.
     */
    void process(long runId, Duration budget) {
        Instant until = clock.instant().plus(budget);
        transaction.executeWithoutResult(s -> runs.setStatus(runId, List.of(RunStatus.QUEUED), RunStatus.RUNNING,
                null));
        Run run = get(runId);
        BulkAction action = action(run.kind());
        BulkParameters parameters = new BulkParameters(run.parameters());
        try {
            readOnly.executeWithoutResult(s -> action.requireReady(parameters));
        } catch (RuntimeException e) {
            // E.g. a template broken since the start: the run stops before the next item (requirement 217).
            LOG.warn("Bulk run {} stopped: {}", runId, code(e));
            fail(runId, code(e));
            return;
        }
        while (clock.instant().isBefore(until)) {
            if (!processNext(runId, action, parameters)) {
                finish(runId);
                return;
            }
        }
    }

    /**
     * Claims and executes the next pending item in one transaction; a failure rolls it back and marks the item
     * failed. False if no item is left (or the run was stopped).
     */
    private boolean processNext(long runId, BulkAction action, BulkParameters parameters) {
        AtomicReference<Item> claimed = new AtomicReference<>();
        try {
            return Boolean.TRUE.equals(transaction.execute(s -> {
                Optional<Item> next = runs.claimNext(runId);
                if (next.isEmpty()) {
                    return false;
                }
                Item item = next.get();
                claimed.set(item);
                BulkOutcome outcome = action.execute(parameters, item.targetId());
                runs.updateItem(item.id(), outcome.status() == BulkOutcome.Status.SKIPPED ? ItemStatus.SKIPPED
                        : ItemStatus.DONE, outcome.code(), outcome.resultId(), outcome.details());
                return true;
            }));
        } catch (RuntimeException e) {
            Item item = claimed.get();
            if (item == null) {
                throw e;
            }
            // Only IDs and the exception class are logged; messages may contain personal data.
            LOG.warn("Bulk run {} item {} failed: {}", runId, item.id(), e.getClass().getSimpleName());
            transaction.executeWithoutResult(s -> runs.fail(item.id(), code(e), details(e)));
            return true;
        }
    }

    /** Marks the run done, unless it was stopped meanwhile, and tells the user by a task. */
    private void finish(long runId) {
        transaction.executeWithoutResult(s -> {
            runs.lock(runId);
            // Another worker may still process the last item; it finishes the run then.
            if (!runs.hasPending(runId)
                    && runs.setStatus(runId, List.of(RunStatus.RUNNING), RunStatus.DONE, clock.instant())) {
                Run run = runs.find(runId).orElseThrow();
                BusinessEvents.bulkRunFinished(runId, run.kind().name(), run.counts().done(),
                        run.counts().skipped(), run.counts().failed());
                tellStarter(run);
            }
        });
    }

    /** Marks a run failed that cannot be processed at all, e.g. because its kind is gone. */
    void fail(long runId) {
        fail(runId, null);
    }

    /** Marks the run failed; with a code, its pending items fail with that code (e.g. TEMPLATE_BROKEN). */
    private void fail(long runId, String code) {
        transaction.executeWithoutResult(s -> {
            runs.lock(runId);
            if (runs.setStatus(runId, List.of(RunStatus.QUEUED, RunStatus.RUNNING), RunStatus.FAILED,
                    clock.instant())) {
                if (code != null) {
                    runs.failPending(runId, code);
                }
                tellStarter(runs.find(runId).orElseThrow());
            }
        });
    }

    /** The user who started the run gets a task; what was not processed counts as failed (requirement 211). */
    private void tellStarter(Run run) {
        if (run.startedBy() != null) {
            events.publishEvent(new BulkRunFinished(run.id(), run.startedBy(), run.kind(), run.counts().done(),
                    run.counts().skipped(), run.counts().failed() + run.counts().pending()));
        }
    }

    // Helpers

    private BulkAction action(BulkKind kind) {
        BulkAction action = actions.get(kind);
        if (action == null) {
            throw new IllegalStateException("No bulk action for " + kind);
        }
        return action;
    }

    private static void requirePermission(BulkAction action, Collection<String> authorities) {
        if (!authorities.contains(Permission.BULK_EXECUTE.name())
                || !authorities.contains(action.permission().name())) {
            throw new AccessDeniedException("Missing permission for bulk run " + action.kind());
        }
    }

    /** The error code of a failed item: the problem code or validation code of the single action. */
    static String code(RuntimeException e) {
        if (e instanceof FieldValidationException validation) {
            return validation.code();
        }
        if (e instanceof ErrorResponseException response) {
            Map<String, Object> properties = response.getBody().getProperties();
            if (properties != null && properties.get("code") != null) {
                return properties.get("code").toString();
            }
            return response.getStatusCode().value() == HttpStatus.NOT_FOUND.value() ? "NOT_FOUND" : "ERROR";
        }
        return "ERROR";
    }

    private static Map<String, String> details(RuntimeException e) {
        return e instanceof FieldValidationException validation ? Map.of("field", validation.field()) : Map.of();
    }

    private RuntimeException statusOrVersion(long id, int version) {
        return get(id).version() != version ? new ConcurrentModificationException()
                : new ConflictException(ProblemCodes.BULK_RUN_STATUS, "The run has already been started.");
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
