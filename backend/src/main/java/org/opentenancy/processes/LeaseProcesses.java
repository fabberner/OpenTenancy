package org.opentenancy.processes;

import java.util.List;

import org.opentenancy.processes.ProcessRepository.Filter;
import org.opentenancy.processes.ProcessService.ObjectRef;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Processes of a lease for other modules (requirement 171): the process "Termination and move-out" started from a
 * tenant's notice with its first step ("Check the termination …") done.
 */
@Component
public class LeaseProcesses {

    /** The shipped template "Termination and move-out". */
    public static final String TERMINATION = "TERMINATION";

    private final ProcessService service;
    private final ProcessRepository processes;

    LeaseProcesses(ProcessService service, ProcessRepository processes) {
        this.service = service;
        this.processes = processes;
    }

    /** Whether a process of the template runs on the lease. */
    @Transactional(readOnly = true)
    public boolean running(long leaseId, String templateCode) {
        return processes.ofObject(new Filter("RUNNING", templateCode, null, leaseId, null, null)).stream()
                .anyMatch(p -> templateCode.equals(p.templateCode()));
    }

    /** Starts the template on the lease with its first step done (by the user); returns the process ID. */
    @Transactional
    public long startWithFirstStepDone(String templateCode, long leaseId, long userId) {
        return service.start(templateCode, new ObjectRef("LEASE", leaseId), null, userId, List.of(0)).id();
    }
}
