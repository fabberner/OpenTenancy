package org.opentenancy.processes;

import java.util.Map;
import java.util.Optional;

import org.opentenancy.processes.ProcessRepository.Filter;
import org.opentenancy.processes.ProcessRepository.ProcessView;
import org.opentenancy.processes.ProcessService.ObjectRef;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The process "Change of owner" of a sale (requirement 063): started when the sale is recorded, with the steps that
 * do not apply skipped automatically; cancelled when the sale is undone.
 */
@Component
public class SaleProcesses {

    /** The shipped template of a change of owner. */
    public static final String TEMPLATE = "OWNER_CHANGE";

    /** Conditions of the template's steps (StepDefinition.condition). */
    public static final String WEG = "WEG";
    public static final String WEG_CONSENT = "WEG_CONSENT";
    public static final String LET = "LET";
    public static final String PRE_EMPTION = "PRE_EMPTION";

    private final ProcessService service;
    private final ProcessRepository processes;

    SaleProcesses(ProcessService service, ProcessRepository processes) {
        this.service = service;
        this.processes = processes;
    }

    /** Starts the process; {@code notApplicable} maps the conditions that do not hold to the reason shown. */
    @Transactional
    public long start(long saleId, long userId, Map<String, String> notApplicable) {
        return service.start(TEMPLATE, new ObjectRef("OWNERSHIP_CHANGE", saleId), null, userId, null, notApplicable)
                .id();
    }

    /** The latest process of the sale. */
    @Transactional(readOnly = true)
    public Optional<Long> processOf(long saleId) {
        return latest(saleId).map(ProcessView::id);
    }

    /** A sale can be undone while no step after the first one was done (skipped ones do not count). */
    @Transactional(readOnly = true)
    public boolean undoable(long saleId) {
        return latest(saleId).map(p -> p.steps().stream()
                .noneMatch(s -> s.position() > 0 && "DONE".equals(s.status()))).orElse(true);
    }

    /** Cancels the running process of the sale with the reason. */
    @Transactional
    public void cancel(long saleId, String reason, long userId) {
        latest(saleId).filter(p -> "RUNNING".equals(p.status()))
                .ifPresent(p -> service.cancel(p.id(), reason, userId));
    }

    /** The dates of the sale changed: the deadlines that count from them move. */
    @Transactional
    public void datesChanged(long saleId) {
        service.onSaleChanged(saleId);
    }

    private Optional<ProcessView> latest(long saleId) {
        return processes.ofObject(new Filter(null, null, null, null, null, null, saleId)).stream().findFirst();
    }
}
