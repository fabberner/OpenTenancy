package org.opentenancy.paperless;

import java.time.Instant;
import java.util.List;

import org.opentenancy.paperless.PaperlessConnectionRepository.Connection;
import org.opentenancy.paperless.PaperlessConnectionRepository.Settings;
import org.opentenancy.paperless.PaperlessConnectionService.CheckResult;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The optional Paperless-ngx connection of the organization (requirement 163, ADR-050): every staff user learns
 * whether one exists; administrators set it up.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/paperless")
@Tag(name = "Paperless")
class PaperlessConnectionController {

    record PaperlessStatusResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Whether the organization connected a Paperless-ngx; without one nothing of it is shown")
            boolean connected,
            @Schema(description = "Address of Paperless-ngx, for links to its documents") String webUrl,
            @Schema(description = "Last successful fetch of the document inbox") Instant lastFetchAt,
            @Schema(description = "Problem of the last fetch: AUTHENTICATION, CONNECTION, VERSION, NOT_FOUND or OTHER")
            String lastProblem) {
    }

    record PaperlessConnectionRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED, example = "https://paperless.example.org")
            @NotBlank @Size(max = 500) String baseUrl,
            @Schema(description = "Required when connecting; empty keeps the stored one") @Size(max = 200)
            String token,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 128) String inboxTag,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 128) String filedTag,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 128) String ignoredTag,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 128) String invoiceNumberField,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 128) String amountField,
            @Schema(description = "Required when changing an existing connection") Integer version) {

        Settings settings() {
            return new Settings(inboxTag.strip(), filedTag.strip(), ignoredTag.strip(), invoiceNumberField.strip(),
                    amountField.strip());
        }

        @Override
        public String toString() {
            return "PaperlessConnectionRequest[redacted]";
        }
    }

    record PaperlessConnectionResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean connected,
            String baseUrl,
            @Schema(requiredMode = RequiredMode.REQUIRED) String inboxTag,
            @Schema(requiredMode = RequiredMode.REQUIRED) String filedTag,
            @Schema(requiredMode = RequiredMode.REQUIRED) String ignoredTag,
            @Schema(requiredMode = RequiredMode.REQUIRED) String invoiceNumberField,
            @Schema(requiredMode = RequiredMode.REQUIRED) String amountField,
            @Schema(description = "API version found at the last check") Integer apiVersion,
            @Schema(description = "Paperless-ngx version found at the last check") String serverVersion,
            Instant lastCheckedAt,
            @Schema(description = "AUTHENTICATION, CONNECTION, VERSION, NOT_FOUND or OTHER") String lastProblem,
            Integer version) {

        static PaperlessConnectionResponse of(Connection c) {
            Settings s = c.settings();
            return new PaperlessConnectionResponse(true, c.baseUrl(), s.inboxTag(), s.filedTag(), s.ignoredTag(),
                    s.invoiceNumberField(), s.amountField(), c.apiVersion(), c.serverVersion(), c.lastCheckedAt(),
                    c.lastProblem(), c.version());
        }

        static PaperlessConnectionResponse none() {
            Settings s = Settings.DEFAULTS;
            return new PaperlessConnectionResponse(false, null, s.inboxTag(), s.filedTag(), s.ignoredTag(),
                    s.invoiceNumberField(), s.amountField(), null, null, null, null, null);
        }
    }

    record PaperlessCheckResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) int apiVersion,
            String serverVersion,
            @Schema(description = "Documents with the inbox tag; empty when Paperless has no such tag yet")
            Integer inboxDocuments,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Tags not found in Paperless; the filed and ignored tags are created on first use")
            List<String> missingTags) {

        static PaperlessCheckResponse of(CheckResult r) {
            return new PaperlessCheckResponse(r.apiVersion(), r.serverVersion(), r.inboxDocuments(), r.missingTags());
        }
    }

    private final PaperlessConnectionService service;
    private final PaperlessInboxService inbox;

    PaperlessConnectionController(PaperlessConnectionService service, PaperlessInboxService inbox) {
        this.service = service;
        this.inbox = inbox;
    }

    @GetMapping("/status")
    @Operation(operationId = "getPaperlessStatus", summary = "Whether the organization connected a Paperless-ngx")
    PaperlessStatusResponse status() {
        return service.find().map(c -> {
            var state = inbox.state();
            return new PaperlessStatusResponse(true, c.baseUrl(), state.lastFetchAt(), state.lastProblem());
        }).orElseGet(() -> new PaperlessStatusResponse(false, null, null, null));
    }

    @GetMapping("/connection")
    @PreAuthorize(Permissions.ORGANIZATION_ADMIN)
    @Operation(operationId = "getPaperlessConnection",
            summary = "The connection without its token; the defaults when there is none")
    PaperlessConnectionResponse connection() {
        return service.find().map(PaperlessConnectionResponse::of).orElseGet(PaperlessConnectionResponse::none);
    }

    @PostMapping("/connection/test")
    @PreAuthorize(Permissions.ORGANIZATION_ADMIN)
    @Operation(operationId = "testPaperlessConnection",
            summary = "Try address and token before saving; an empty token uses the stored one")
    PaperlessCheckResponse test(@Valid @RequestBody PaperlessConnectionRequest request) {
        return PaperlessCheckResponse.of(service.test(request.baseUrl(), request.token(), request.settings()));
    }

    @PutMapping("/connection")
    @PreAuthorize(Permissions.ORGANIZATION_ADMIN)
    @Operation(operationId = "savePaperlessConnection", summary = "Connect Paperless-ngx or change the connection")
    PaperlessConnectionResponse save(@Valid @RequestBody PaperlessConnectionRequest request) {
        return PaperlessConnectionResponse.of(service.save(request.baseUrl(), request.token(), request.settings(),
                request.version()));
    }

    @PostMapping("/connection/check")
    @PreAuthorize(Permissions.ORGANIZATION_ADMIN)
    @Operation(operationId = "checkPaperlessConnection", summary = "Check the stored connection and record the result")
    PaperlessCheckResponse check() {
        return PaperlessCheckResponse.of(service.checkStored());
    }

    @DeleteMapping("/connection")
    @PreAuthorize(Permissions.ORGANIZATION_ADMIN)
    @Operation(operationId = "deletePaperlessConnection",
            summary = "Remove the connection; documents filed from Paperless stay")
    ResponseEntity<Void> delete(@RequestParam int version) {
        service.delete(version);
        return ResponseEntity.noContent().build();
    }
}
