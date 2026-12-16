package org.opentenancy.audit;

import java.time.Instant;
import java.util.Set;

import org.opentenancy.audit.AuditLogRepository.ActorKind;
import org.opentenancy.audit.AuditLogRepository.Change;
import org.opentenancy.audit.AuditLogRepository.ChangeInfo;
import org.opentenancy.shared.api.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * "Created by … on … · Last changed by … on …" for the detail pages (requirement 046, decision 136): open to every
 * staff role, without the changed values (the history with old and new values needs AUDIT_READ). Not part of the
 * portal API, so tenants and owners never see it.
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/change-info")
@Tag(name = "Audit log")
class ChangeInfoController {

    /** Records with a detail page. */
    private static final Set<String> TABLES = Set.of("property", "unit", "contact", "lease", "ticket");

    private final AuditLogRepository log;

    ChangeInfoController(AuditLogRepository log) {
        this.log = log;
    }

    record ChangeResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant at,
            @Schema(requiredMode = RequiredMode.REQUIRED) ActorKind actor,
            @Schema(description = "Name of the user for actor USER") String userName) {

        static ChangeResponse of(Change change) {
            return change == null ? null : new ChangeResponse(change.at(), change.actorKind(), change.userName());
        }
    }

    record ChangeInfoResponse(
            @Schema(description = "Empty for records older than the audit log") ChangeResponse created,
            ChangeResponse lastChanged) {
    }

    @GetMapping("/{table}/{id}")
    @Operation(operationId = "getChangeInfo",
            summary = "When and by whom a record (property, unit, contact, lease, ticket) was created and last changed")
    @Transactional(readOnly = true)
    ChangeInfoResponse changeInfo(@PathVariable String table, @PathVariable long id) {
        if (!TABLES.contains(table)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        ChangeInfo info = log.changeInfo(table, id);
        return new ChangeInfoResponse(ChangeResponse.of(info.created()), ChangeResponse.of(info.lastChanged()));
    }
}
