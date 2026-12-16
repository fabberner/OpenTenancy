package org.opentenancy.processes;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.opentenancy.processes.ProcessTemplateRepository.Stored;
import org.opentenancy.processes.ShippedProcessTemplates.Shipped;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.ProblemCodes;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Process templates of an organization (requirement 062, decision 184): the shipped templates, own copies of them
 * (with reset and the hint of a newer shipped version, decision 158) and own templates.
 */
@Service
@Transactional
class ProcessTemplateService {

    static final List<String> OBJECT_TYPES = List.of("LEASE", "UNIT", "PROPERTY", "TICKET", "OWNERSHIP_CHANGE");
    static final List<String> REFERENCES = List.of("START", "LEASE_START", "LEASE_END", "TICKET_DATE", "DATE",
            "TRANSFER", "CONTRACT_DATE", "LAND_REGISTER");

    private final ShippedProcessTemplates shipped;
    private final ProcessTemplateRepository stored;
    private final ProcessRepository processes;

    ProcessTemplateService(ShippedProcessTemplates shipped, ProcessTemplateRepository stored,
            ProcessRepository processes) {
        this.shipped = shipped;
        this.stored = stored;
        this.processes = processes;
    }

    /** What an editor saves: name, description and steps in one language. */
    record TemplateData(String objectType, String reference, String name, String description,
            List<StepDefinition> steps, String language) {
    }

    @Transactional(readOnly = true)
    List<ProcessTemplate> list() {
        List<ProcessTemplate> all = new ArrayList<>();
        List<Stored> own = stored.all();
        for (Shipped s : shipped.all()) {
            all.add(own.stream().filter(o -> o.code().equals(s.code())).findFirst()
                    .map(o -> fromStored(o, true)).orElseGet(() -> fromShipped(s)));
        }
        own.stream().filter(o -> shipped.find(o.code()).isEmpty()).forEach(o -> all.add(fromStored(o, false)));
        return all;
    }

    @Transactional(readOnly = true)
    ProcessTemplate get(String code) {
        return find(code).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @Transactional(readOnly = true)
    Optional<ProcessTemplate> find(String code) {
        Optional<Stored> own = stored.find(code);
        if (own.isPresent()) {
            return Optional.of(fromStored(own.get(), shipped.find(code).isPresent()));
        }
        return shipped.find(code).map(this::fromShipped);
    }

    /** A new own template. */
    ProcessTemplate create(TemplateData data) {
        validate(data);
        String code = "OWN_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        stored.insert(code, data.objectType(), data.reference(), data.name(), data.description(),
                shipped.stepsJson(data.steps()), null, data.language());
        return get(code);
    }

    /** Saves a template: the first change of a shipped one creates the own copy. */
    ProcessTemplate save(String code, Integer version, TemplateData data) {
        validate(data);
        Optional<Stored> own = stored.find(code);
        Optional<Shipped> original = shipped.find(code);
        if (own.isEmpty()) {
            Shipped s = original.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            if (!s.objectType().equals(data.objectType()) || !s.reference().equals(data.reference())) {
                throw new FieldValidationException("objectType", "ShippedObjectType");
            }
            stored.insert(code, s.objectType(), s.reference(), data.name(), data.description(),
                    shipped.stepsJson(data.steps()), shipped.hash(code), data.language());
        } else if (version == null || !stored.update(code, version, data.name(), data.description(),
                shipped.stepsJson(data.steps()), data.language())) {
            throw new ConcurrentModificationException();
        }
        return get(code);
    }

    /** Back to the shipped version (deletes the own copy). */
    ProcessTemplate reset(String code) {
        if (shipped.find(code).isEmpty()) {
            throw new ConflictException(ProblemCodes.PROCESS_TEMPLATE_NOT_SHIPPED, "Only shipped templates are reset.");
        }
        stored.delete(code);
        return get(code);
    }

    /** Deletes an own template unless a process runs with it. */
    void delete(String code) {
        if (shipped.find(code).isPresent()) {
            throw new ConflictException(ProblemCodes.PROCESS_TEMPLATE_NOT_SHIPPED,
                    "Shipped templates cannot be deleted; reset them instead.");
        }
        if (processes.runningWithTemplate(code)) {
            throw new ConflictException(ProblemCodes.PROCESS_TEMPLATE_IN_USE, "A process runs with the template.");
        }
        if (!stored.delete(code)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    private static void validate(TemplateData data) {
        if (!OBJECT_TYPES.contains(data.objectType())) {
            throw new FieldValidationException("objectType", "Choice");
        }
        if (!REFERENCES.contains(data.reference())) {
            throw new FieldValidationException("reference", "Choice");
        }
        if (data.steps().isEmpty()) {
            throw new FieldValidationException("steps", "NotEmpty");
        }
        for (int i = 0; i < data.steps().size(); i++) {
            StepDefinition step = data.steps().get(i);
            if (step.title(data.language()).isBlank()) {
                throw new FieldValidationException("steps[" + i + "].title", "NotBlank");
            }
            if (!List.of("RESPONSIBLE", "STARTER", "NONE", "USER").contains(step.assignee())
                    || ("USER".equals(step.assignee()) && step.assigneeId() == null)) {
                throw new FieldValidationException("steps[" + i + "].assignee", "Choice");
            }
            if (step.reference() != null && !REFERENCES.contains(step.reference())) {
                throw new FieldValidationException("steps[" + i + "].reference", "Choice");
            }
        }
    }

    private ProcessTemplate fromShipped(Shipped s) {
        return new ProcessTemplate(s.code(), s.objectType(), s.reference(), s.name(), s.description(), s.steps(),
                true, false, false, null);
    }

    private ProcessTemplate fromStored(Stored o, boolean isShipped) {
        Map<String, String> name = Map.of(o.language(), o.name());
        Map<String, String> description = o.description() == null ? Map.of() : Map.of(o.language(), o.description());
        boolean newer = isShipped && o.shippedHash() != null && !o.shippedHash().equals(shipped.hash(o.code()));
        return new ProcessTemplate(o.code(), o.objectType(), o.reference(), name, description,
                shipped.steps(o.stepsJson()), isShipped, isShipped, newer, o.version());
    }
}
