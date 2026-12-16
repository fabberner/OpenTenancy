package org.opentenancy.audit;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.audit.AuditLogRepository.Entry;
import org.opentenancy.audit.AuditLogRepository.FieldChange;
import org.opentenancy.audit.AuditLogRepository.Filter;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The audit log and the history of a record (requirement 025): administrators and property managers (decision 136). */
@RestController
@RequestMapping(ApiPaths.BASE + "/audit-log")
@Tag(name = "Audit log")
@PreAuthorize(Permissions.AUDIT_READ)
@Validated
class AuditLogController {

    private static final String TABLE_NAME = "[a-z_]{1,63}";

    private final AuditLogRepository log;
    private final AuditUndoService undo;

    AuditLogController(AuditLogRepository log, AuditUndoService undo) {
        this.log = log;
        this.undo = undo;
    }

    private AuditEntryResponse response(Entry e) {
        return AuditEntryResponse.of(e, undo.undoableFields(e));
    }

    record FieldChangeResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) String field,
            @Schema(description = "JSON value; masked values are objects with \"masked\" (MASK, LAST4, LENGTH)")
            Object oldValue,
            @Schema(description = "JSON value; masked values are objects with \"masked\" (MASK, LAST4, LENGTH)")
            Object newValue,
            @Schema(description = "Name of the record the old value refers to (references such as property_id)")
            String oldLabel,
            @Schema(description = "Name of the record the new value refers to") String newLabel) {

        static FieldChangeResponse of(FieldChange c) {
            return new FieldChangeResponse(c.field(), c.oldValue(), c.newValue(), c.oldLabel(), c.newLabel());
        }

        @Override
        public String toString() {
            return "FieldChangeResponse[field=" + field + ", redacted]";
        }
    }

    record AuditEntryResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant occurredAt,
            @Schema(description = "Empty for jobs and migrations") Long userId,
            String userName,
            @Schema(description = "Contact of the portal account that acted (tenant or owner in the portal)")
            Long portalContactId,
            @Schema(requiredMode = RequiredMode.REQUIRED, allowableValues = {"INSERT", "UPDATE", "DELETE", "UNDO"})
            String action,
            @Schema(requiredMode = RequiredMode.REQUIRED) String table,
            Long recordId,
            @Schema(description = "Short name of the record where one exists") String recordLabel,
            String parentTable,
            Long parentId,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<FieldChangeResponse> changes,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "Fields that can be set back with undo (requirement 124); empty if none")
            List<String> undoableFields,
            @Schema(description = "UNDO entries: the entry that was undone (requirement 132)") Long undoesEntryId,
            @Schema(description = "When this entry was undone; empty if it stands (requirement 132)")
            Instant undoneAt,
            @Schema(description = "Who undid this entry") String undoneByName,
            @Schema(description = "The UNDO entry that undid this entry") Long undoneByEntryId) {

        static AuditEntryResponse of(Entry e, List<String> undoableFields) {
            return new AuditEntryResponse(e.id(), e.occurredAt(), e.userId(), e.userName(), e.portalContactId(),
                    e.action(), e.table(),
                    e.recordId(), e.recordLabel(), e.parentTable(), e.parentId(),
                    e.changes().stream().map(FieldChangeResponse::of).toList(), undoableFields, e.undoes(),
                    e.undone() == null ? null : e.undone().at(), e.undone() == null ? null : e.undone().userName(),
                    e.undone() == null ? null : e.undone().entryId());
        }

        @Override
        public String toString() {
            return "AuditEntryResponse[id=" + id + ", redacted]";
        }
    }

    @GetMapping
    @Operation(operationId = "listAuditLog", summary = "Changes of the organization's data, newest first")
    @Transactional(readOnly = true)
    PageResponse<AuditEntryResponse> list(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) @Pattern(regexp = TABLE_NAME) String table,
            @RequestParam(required = false) @Pattern(regexp = "INSERT|UPDATE|DELETE|UNDO") String action,
            @RequestParam(required = false) Long recordId) {
        return log.list(new Filter(from, to, userId, table, action, recordId), query).map(this::response);
    }

    @GetMapping("/tables")
    @Operation(operationId = "listAuditLogTables", summary = "Tables that appear in the audit log")
    @Transactional(readOnly = true)
    List<String> tables() {
        return log.tables();
    }

    @GetMapping("/records/{table}/{id}")
    @Operation(operationId = "getRecordHistory",
            summary = "History of a record and its child records (e.g. rent terms of a lease)")
    @Transactional(readOnly = true)
    List<AuditEntryResponse> history(@PathVariable @Pattern(regexp = TABLE_NAME) String table,
            @PathVariable long id) {
        return log.history(table, id).stream().map(this::response).toList();
    }

    @PostMapping("/entries/{id}/undo")
    @PreAuthorize(Permissions.AUDIT_UNDO)
    @Operation(operationId = "undoAuditEntry",
            summary = "Set the fields of a change of master data back to their old values (requirement 124)")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void undo(@PathVariable long id) {
        undo.undo(id);
    }
}
