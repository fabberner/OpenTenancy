package org.opentenancy.tenancy;

import java.time.LocalDate;
import java.util.List;

import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.tenancy.LeaseTerminationService.Proposal;
import org.opentenancy.tenancy.LeaseTerminationService.Recorded;
import org.opentenancy.tenancy.TenantNoticeCalculator.Basis;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Recording a tenant's notice of termination from the letter (requirement 171, decisions 455–458). The suggested end
 * date follows § 573c BGB and is not legal advice; the user confirms it.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/leases/{id}")
@Tag(name = "Leases")
@PreAuthorize(Permissions.MASTER_DATA_WRITE)
class LeaseTerminationController {

    record TerminationProposalResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long leaseId,
            String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The current tenants")
            List<String> tenants,
            @Schema(description = "The end date the lease has already") LocalDate currentEndDate,
            @Schema(description = "The suggested end; empty without a suggestion (see basis)") LocalDate endDate,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "The third working day of the receipt month (moved off a Saturday)")
            LocalDate deadline,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Notice period in months (0: none)")
            int months,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Received by the deadline: the receipt month counts") boolean inTime,
            @Schema(requiredMode = RequiredMode.REQUIRED) Basis basis,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "The process Termination and move-out runs already") boolean processRunning,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static TerminationProposalResponse of(Proposal p) {
            return new TerminationProposalResponse(p.lease().id(), p.lease().reference(), p.lease().propertyName(),
                    p.tenants(), p.lease().data().endDate(), p.notice().endDate(), p.notice().deadline(),
                    p.notice().months(), p.notice().inTime(), p.notice().basis(), p.processRunning(),
                    p.lease().version());
        }

        @Override
        public String toString() {
            return "TerminationProposalResponse[leaseId=" + leaseId + ", redacted]";
        }
    }

    record TerminationRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull LocalDate receivedOn,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull LocalDate endDate,
            @Schema(description = "The letter; a document of another record is copied to the lease file")
            Long documentId,
            @Schema(description = "Replace an end date the lease has already") boolean replaceEndDate) {
    }

    record TerminationResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long leaseId,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate endDate,
            @Schema(description = "The process started; empty if one was running") Long processId,
            @Schema(description = "The letter in the lease file") Long documentId) {

        static TerminationResponse of(Recorded r) {
            return new TerminationResponse(r.leaseId(), r.endDate(), r.processId(), r.documentId());
        }
    }

    private final LeaseTerminationService service;

    LeaseTerminationController(LeaseTerminationService service) {
        this.service = service;
    }

    @GetMapping("/termination-proposal")
    @Operation(operationId = "getTerminationProposal",
            summary = "The suggested end of the lease after a tenant's notice received on the day (§ 573c BGB, "
                    + "requirement 171)")
    TerminationProposalResponse proposal(@PathVariable long id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate receivedOn) {
        return TerminationProposalResponse.of(service.proposal(id, receivedOn));
    }

    @PostMapping("/termination")
    @Operation(operationId = "recordTermination",
            summary = "Record a tenant's notice: end date, process \"Termination and move-out\", letter in the file")
    TerminationResponse record(@PathVariable long id, @Valid @RequestBody TerminationRequest request,
            UserAuthentication authentication) {
        return TerminationResponse.of(service.record(id, request.version(), request.receivedOn(), request.endDate(),
                request.documentId(), request.replaceEndDate(), authentication.userId()));
    }
}
