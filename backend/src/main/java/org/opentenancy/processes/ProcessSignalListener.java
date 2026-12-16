package org.opentenancy.processes;

import org.opentenancy.shared.process.ProcessSignal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Receives the signals of the modules (ADR-030). The service applies them in a savepoint; a failure is logged without
 * personal data and never undoes the function that sent the signal.
 */
@Component
class ProcessSignalListener {

    private static final Logger LOG = LoggerFactory.getLogger(ProcessSignalListener.class);

    private final ProcessService service;

    ProcessSignalListener(ProcessService service) {
        this.service = service;
    }

    @EventListener
    void onSignal(ProcessSignal signal) {
        try {
            service.apply(signal);
        } catch (RuntimeException e) {
            LOG.warn("Process signal {} could not be applied: {}", signal.action(), e.getClass().getSimpleName());
        }
    }
}
