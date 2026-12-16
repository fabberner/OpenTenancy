package org.opentenancy.audit;

import org.opentenancy.audit.AuditLogRepository.Entry;
import org.opentenancy.audit.AuditLogRepository.FieldChange;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.audit.UndoTarget;
import org.opentenancy.shared.audit.UndoValues;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.jooq.impl.DSL;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Undoes a single change of master data from the history (requirement 124, ADR-044): the fields of the entry are set
 * back to their old values through the domain module ({@link UndoTarget}), with its validation and version check. A
 * field changed again since is refused; masked fields cannot be set back. The audit log records the undo with the
 * action {@code UNDO} and the entry it undid (requirement 132); an undone entry cannot be undone again, an undo can
 * (that applies the change again).
 */
@Service
class AuditUndoService {

    private final AuditLogRepository log;
    private final DSLContext dsl;
    private final ObjectMapper json;
    private final Map<String, UndoTarget> targets;

    AuditUndoService(AuditLogRepository log, DSLContext dsl, ObjectMapper json, List<UndoTarget> targets) {
        this.log = log;
        this.dsl = dsl;
        this.json = json;
        this.targets = targets.stream().collect(Collectors.toMap(UndoTarget::table, Function.identity()));
    }

    /** The fields of an entry that can be undone: a change of master data, not masked, not undone; else empty. */
    List<String> undoableFields(Entry entry) {
        UndoTarget target = targets.get(entry.table());
        if (target == null || !("UPDATE".equals(entry.action()) || "UNDO".equals(entry.action()))
                || entry.recordId() == null || entry.undone() != null) {
            return List.of();
        }
        return entry.changes().stream()
                .filter(c -> target.columns().contains(c.field()) && !masked(c.oldValue()) && !masked(c.newValue()))
                .map(FieldChange::field).toList();
    }

    @Transactional
    void undo(long entryId) {
        Entry entry = log.find(entryId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (entry.undone() != null) {
            throw new ConflictException(ProblemCodes.AUDIT_ALREADY_UNDONE, "This change was undone already");
        }
        List<String> fields = undoableFields(entry);
        if (fields.isEmpty()) {
            throw new ConflictException(ProblemCodes.AUDIT_NOT_UNDOABLE, "This change cannot be undone");
        }
        JsonNode current = currentRow(entry.table(), entry.recordId());
        Map<String, Object> oldValues = new LinkedHashMap<>();
        for (FieldChange c : entry.changes()) {
            if (!fields.contains(c.field())) {
                continue;
            }
            if (!same(current.get(c.field()), c.newValue())) {
                throw changedAgain(entry, c.field());
            }
            oldValues.put(c.field(), c.oldValue());
        }
        // The audit trigger writes this change as UNDO of the entry (changesets 0112, 0115), for this transaction.
        setting("ot.audit_action", "UNDO");
        setting("ot.audit_undoes", Long.toString(entryId));
        targets.get(entry.table()).undo(entry.recordId(), new UndoValues(oldValues));
        setting("ot.audit_action", "");
        setting("ot.audit_undoes", "");
    }

    private void setting(String name, String value) {
        dsl.select(DSL.function("set_config", String.class, DSL.val(name), DSL.val(value), DSL.val(true))).fetch();
    }

    /** Names the field and the later entry that changed it, so the history can show it (requirement 132). */
    private ConflictException changedAgain(Entry entry, String field) {
        ConflictException conflict = new ConflictException(ProblemCodes.AUDIT_CHANGED_AGAIN,
                "A field was changed again since");
        conflict.getBody().setProperty("field", field);
        log.laterChange(entry, Set.of(field))
                .ifPresent(later -> conflict.getBody().setProperty("laterEntryId", later.id()));
        return conflict;
    }

    /** The record as JSON, like the audit trigger sees it; the table comes from a known undo target. */
    private JsonNode currentRow(String table, long recordId) {
        JSONB row = dsl.select(DSL.field("to_jsonb(t)", JSONB.class))
                .from(DSL.table(DSL.name(table)).as("t"))
                .where(DSL.field(DSL.name("t", "id"), Long.class).eq(recordId))
                .fetchOne(0, JSONB.class);
        if (row == null) {
            throw new ConflictException(ProblemCodes.AUDIT_NOT_UNDOABLE, "The record no longer exists");
        }
        return json.readTree(row.data());
    }

    private boolean same(JsonNode now, Object expected) {
        JsonNode value = json.valueToTree(expected);
        if (now == null || now.isNull()) {
            return value == null || value.isNull();
        }
        if (now.isNumber() && value.isNumber()) {
            return new BigDecimal(now.asString()).compareTo(new BigDecimal(value.asString())) == 0;
        }
        return now.equals(value);
    }

    private static boolean masked(Object value) {
        return value instanceof Map<?, ?> map && map.containsKey("masked");
    }
}
