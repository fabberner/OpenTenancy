package org.opentenancy.processes;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.processes.ProcessRepository.Filter;
import org.opentenancy.processes.ProcessRepository.ProcessView;
import org.opentenancy.processes.ProcessRepository.Schedule;
import org.opentenancy.processes.ProcessRepository.StepView;
import org.opentenancy.processes.ProcessService.ObjectRef;
import org.opentenancy.processes.ProcessTemplateService.TemplateData;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.security.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Process templates, running processes and schedules (requirement 062, decisions 184-188). */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Processes")
class ProcessController {

    private final ProcessService service;
    private final ProcessTemplateService templates;

    ProcessController(ProcessService service, ProcessTemplateService templates) {
        this.service = service;
        this.templates = templates;
    }

    // Templates

    record ProcessStepAction(
            @Schema(description = "WRITE_LETTER, HANDOVER, UPLOAD_DOCUMENT, OPEN_PAGE, …") String kind,
            @Schema(description = "Template code, protocol kind, document category, page, …") String param) {
    }

    record ProcessTemplateStep(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 200) String title,
            @Size(max = 2000) String description,
            @Schema(requiredMode = RequiredMode.REQUIRED) int offsetDays,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean fromStart,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean optional,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean waits,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "RESPONSIBLE, STARTER, USER or NONE")
            @NotNull String assignee,
            Long assigneeId,
            ProcessStepAction action,
            @Schema(description = "Reference date of this step if it differs from the template's, e.g. LAND_REGISTER")
            String reference,
            @Schema(description = "When the step applies, e.g. WEG or LET; otherwise it is skipped automatically")
            String condition) {

        static ProcessTemplateStep of(StepDefinition s, String language) {
            return new ProcessTemplateStep(s.title(language), s.description(language), s.offsetDays(), s.fromStart(),
                    s.optional(), s.waits(), s.assignee(), s.assigneeId(),
                    s.action() == null ? null : new ProcessStepAction(s.action().kind(), s.action().param()),
                    s.reference(), s.condition());
        }

        StepDefinition definition(String language) {
            return new StepDefinition(Map.of(language, title.strip()),
                    description == null || description.isBlank() ? Map.of() : Map.of(language, description.strip()),
                    offsetDays, optional, waits, fromStart, assignee, assigneeId,
                    action == null || action.kind() == null || action.kind().isBlank() ? null
                            : new StepDefinition.Action(action.kind(), action.param() == null
                                    || action.param().isBlank() ? null : action.param().strip()),
                    reference == null || reference.isBlank() ? null : reference,
                    condition == null || condition.isBlank() ? null : condition);
        }
    }

    record ProcessTemplateResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) String code,
            @Schema(requiredMode = RequiredMode.REQUIRED) String objectType,
            @Schema(requiredMode = RequiredMode.REQUIRED) String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            String description,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean shipped,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "An own copy of a shipped template")
            boolean changed,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean newerShipped,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ProcessTemplateStep> steps,
            Integer version) {

        static ProcessTemplateResponse of(ProcessTemplate t, String language) {
            return new ProcessTemplateResponse(t.code(), t.objectType(), t.reference(), t.name(language),
                    t.description().isEmpty() ? null : StepDefinition.text(t.description(), language), t.shipped(),
                    t.changed(), t.newerShipped(), t.steps().stream().map(s -> ProcessTemplateStep.of(s, language)).toList(),
                    t.version());
        }
    }

    record ProcessTemplateRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED)
            @NotNull @Pattern(regexp = "LEASE|UNIT|PROPERTY|TICKET|OWNERSHIP_CHANGE") String objectType,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull String reference,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 200) String name,
            @Size(max = 2000) String description,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotEmpty @Size(max = 50) List<@Valid ProcessTemplateStep> steps,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "de or en")
            @NotNull @Pattern(regexp = "de|en") String language,
            @Schema(description = "Required for changes of an own copy or template") Integer version) {

        TemplateData data() {
            return new TemplateData(objectType, reference, name.strip(), description == null || description.isBlank()
                    ? null : description.strip(), steps.stream().map(s -> s.definition(language)).toList(), language);
        }
    }

    @GetMapping("/process-templates")
    @Operation(operationId = "listProcessTemplates", summary = "Process templates: shipped, own copies and own ones")
    List<ProcessTemplateResponse> listTemplates(@RequestParam(defaultValue = "de") String language) {
        return templates.list().stream().map(t -> ProcessTemplateResponse.of(t, language)).toList();
    }

    @GetMapping("/process-templates/{code}")
    @Operation(operationId = "getProcessTemplate", summary = "A process template with its steps")
    ProcessTemplateResponse getTemplate(@PathVariable String code, @RequestParam(defaultValue = "de") String language) {
        return ProcessTemplateResponse.of(templates.get(code), language);
    }

    @PostMapping("/process-templates")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(Permissions.PROCESS_TEMPLATE_WRITE)
    @Operation(operationId = "createProcessTemplate", summary = "Create an own process template")
    ProcessTemplateResponse createTemplate(@Valid @RequestBody ProcessTemplateRequest request) {
        return ProcessTemplateResponse.of(templates.create(request.data()), request.language());
    }

    @PutMapping("/process-templates/{code}")
    @PreAuthorize(Permissions.PROCESS_TEMPLATE_WRITE)
    @Operation(operationId = "saveProcessTemplate",
            summary = "Save a template; the first change of a shipped template creates an own copy")
    ProcessTemplateResponse saveTemplate(@PathVariable String code, @Valid @RequestBody ProcessTemplateRequest request) {
        return ProcessTemplateResponse.of(templates.save(code, request.version(), request.data()), request.language());
    }

    @PostMapping("/process-templates/{code}/reset")
    @PreAuthorize(Permissions.PROCESS_TEMPLATE_WRITE)
    @Operation(operationId = "resetProcessTemplate", summary = "Return to the shipped version of a template")
    ProcessTemplateResponse resetTemplate(@PathVariable String code, @RequestParam(defaultValue = "de") String language) {
        return ProcessTemplateResponse.of(templates.reset(code), language);
    }

    @DeleteMapping("/process-templates/{code}")
    @PreAuthorize(Permissions.PROCESS_TEMPLATE_WRITE)
    @Operation(operationId = "deleteProcessTemplate", summary = "Delete an own template no process runs with")
    ResponseEntity<Void> deleteTemplate(@PathVariable String code) {
        templates.delete(code);
        return ResponseEntity.noContent().build();
    }

    // Processes

    record ProcessStepResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) int position,
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            String description,
            String actionKind,
            String actionParam,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate dueDate,
            Long assigneeId,
            String assigneeName,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean optional,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean waits,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "WAITING, OPEN, DONE or SKIPPED")
            String status,
            @Schema(description = "MANUAL or AUTOMATIC") String completion,
            String completedBy,
            Instant completedAt,
            String skipReason,
            String resultType,
            Long resultId,
            Long taskId) {

        static ProcessStepResponse of(StepView s) {
            return new ProcessStepResponse(s.id(), s.position(), s.title(), s.description(), s.actionKind(), s.actionParam(),
                    s.dueDate(), s.assigneeId(), s.assigneeName(), s.optional(), s.waits(), s.status(),
                    s.completion(), s.completedBy(), s.completedAt(), s.skipReason(), s.resultType(), s.resultId(),
                    s.taskId());
        }
    }

    record ProcessResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String templateCode,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            @Schema(requiredMode = RequiredMode.REQUIRED) String objectType,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            @Schema(requiredMode = RequiredMode.REQUIRED) String propertyName,
            Long unitId,
            String unitName,
            Long leaseId,
            String leaseReference,
            Long ticketId,
            Integer ticketNumber,
            @Schema(description = "The sale of a change of owner (requirement 063)") Long saleId,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate referenceDate,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "RUNNING, DONE or CANCELLED") String status,
            String startedBy,
            @Schema(requiredMode = RequiredMode.REQUIRED) Instant startedAt,
            Instant finishedAt,
            String cancelReason,
            @Schema(requiredMode = RequiredMode.REQUIRED) long done,
            @Schema(requiredMode = RequiredMode.REQUIRED) int total,
            @Schema(description = "Due date of the next open step") LocalDate nextDue,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ProcessStepResponse> steps) {

        static ProcessResponse of(ProcessView p) {
            LocalDate nextDue = p.steps().stream().filter(s -> "OPEN".equals(s.status())).map(StepView::dueDate)
                    .min(LocalDate::compareTo).orElse(null);
            return new ProcessResponse(p.id(), p.templateCode(), p.name(), p.objectType(), p.propertyId(),
                    p.propertyName(), p.unitId(), p.unitName(), p.leaseId(), p.leaseReference(), p.ticketId(),
                    p.ticketNumber(), p.saleId(), p.referenceDate(), p.status(), p.startedBy(), p.startedAt(), p.finishedAt(),
                    p.cancelReason(), p.done(), p.steps().size(), nextDue,
                    p.steps().stream().map(ProcessStepResponse::of).toList());
        }
    }

    record ProcessStartRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank String templateCode,
            @Schema(requiredMode = RequiredMode.REQUIRED)
            @NotNull @Pattern(regexp = "LEASE|UNIT|PROPERTY|TICKET") String objectType,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Long objectId,
            @Schema(description = "Reference date; derived from the object if empty (e.g. the lease end)")
            LocalDate referenceDate,
            @Schema(description = "Positions of the steps confirmed as already done") List<Integer> doneSteps) {
    }

    record ProcessPreviewStep(
            @Schema(requiredMode = RequiredMode.REQUIRED) int position,
            @Schema(requiredMode = RequiredMode.REQUIRED) String title,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate dueDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) String assignee,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean optional,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean waits,
            String actionKind,
            String actionParam,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The object looks as if it were done")
            boolean alreadyDone) {
    }

    record ProcessPreviewResponse(
            @Schema(description = "Empty while the reference date is required and not given") LocalDate referenceDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) List<ProcessPreviewStep> steps,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "The object has no date for the reference: enter the reference date") boolean referenceRequired) {
    }

    record ProcessReasonRequest(@Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank @Size(max = 2000) String reason) {
    }

    record ProcessAssigneeRequest(@Schema(description = "Empty: nobody") Long assigneeId) {
    }

    @GetMapping("/processes")
    @Operation(operationId = "listProcesses", summary = "Processes, running ones by default; searchable by name, "
            + "property and lease")
    PageResponse<ProcessResponse> list(@Valid @ParameterObject PageQuery query,
            @RequestParam(required = false) @Pattern(regexp = "RUNNING|DONE|CANCELLED") String status,
            @RequestParam(required = false) String templateCode,
            @RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) Long leaseId,
            @RequestParam(required = false) Long unitId,
            @RequestParam(required = false) Long ticketId,
            @RequestParam(required = false) Long saleId,
            @RequestParam(required = false)
            @Schema(description = "Only processes with an open or waiting step assigned to this user")
            Long assigneeId) {
        return service.page(new Filter(status, templateCode, propertyId, leaseId, unitId, ticketId, saleId,
                assigneeId), query)
                .map(ProcessResponse::of);
    }

    @GetMapping("/processes/{id}")
    @Operation(operationId = "getProcess", summary = "A process with its steps")
    ProcessResponse get(@PathVariable long id) {
        return ProcessResponse.of(service.get(id));
    }

    @PostMapping("/processes")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(Permissions.PROCESS_RUN)
    @Operation(operationId = "startProcess", summary = "Start a process template on a lease, unit, property or ticket")
    ProcessResponse start(@Valid @RequestBody ProcessStartRequest request, UserAuthentication authentication) {
        return ProcessResponse.of(service.start(request.templateCode(), new ObjectRef(request.objectType(),
                request.objectId()), request.referenceDate(), authentication.user().userId(),
                request.doneSteps() == null ? List.of() : request.doneSteps()));
    }

    @GetMapping("/processes/preview")
    @Operation(operationId = "previewProcess",
            summary = "The steps a start would create, with deadlines and the steps that look already done")
    ProcessPreviewResponse preview(@RequestParam String templateCode,
            @RequestParam @Pattern(regexp = "LEASE|UNIT|PROPERTY|TICKET") String objectType,
            @RequestParam long objectId, @RequestParam(required = false) LocalDate referenceDate) {
        var preview = service.preview(templateCode, new ObjectRef(objectType, objectId), referenceDate);
        return new ProcessPreviewResponse(preview.referenceDate(), preview.steps().stream()
                .map(s -> new ProcessPreviewStep(s.position(), s.title(), s.dueDate(), s.assignee(), s.optional(),
                        s.waits(), s.actionKind(), s.actionParam(), s.alreadyDone())).toList(),
                preview.referenceRequired());
    }

    @PostMapping("/processes/{id}/steps/{stepId}/completion")
    @PreAuthorize(Permissions.PROCESS_RUN)
    @Operation(operationId = "completeProcessStep", summary = "Complete a step by hand")
    ProcessResponse complete(@PathVariable long id, @PathVariable long stepId, UserAuthentication authentication) {
        return ProcessResponse.of(service.complete(id, stepId, authentication.user().userId()));
    }

    @PostMapping("/processes/{id}/steps/{stepId}/skip")
    @PreAuthorize(Permissions.PROCESS_RUN)
    @Operation(operationId = "skipProcessStep", summary = "Skip an optional step with a reason")
    ProcessResponse skip(@PathVariable long id, @PathVariable long stepId, @Valid @RequestBody ProcessReasonRequest request,
            UserAuthentication authentication) {
        return ProcessResponse.of(service.skip(id, stepId, request.reason(), authentication.user().userId()));
    }

    @PutMapping("/processes/{id}/steps/{stepId}/assignee")
    @PreAuthorize(Permissions.PROCESS_RUN)
    @Operation(operationId = "reassignProcessStep", summary = "Give an open step to another user or nobody")
    ProcessResponse reassign(@PathVariable long id, @PathVariable long stepId,
            @Valid @RequestBody ProcessAssigneeRequest request) {
        return ProcessResponse.of(service.reassign(id, stepId, request.assigneeId()));
    }

    @PostMapping("/processes/{id}/cancellation")
    @PreAuthorize(Permissions.PROCESS_RUN)
    @Operation(operationId = "cancelProcess", summary = "Cancel a running process with a reason")
    ProcessResponse cancel(@PathVariable long id, @Valid @RequestBody ProcessReasonRequest request,
            UserAuthentication authentication) {
        return ProcessResponse.of(service.cancel(id, request.reason(), authentication.user().userId()));
    }

    // Schedules

    record ProcessScheduleRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotBlank String templateCode,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull LocalDate firstDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull @Min(1) @Max(60) Integer intervalMonths) {
    }

    record ProcessScheduleResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) String templateCode,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate firstDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) int intervalMonths,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate nextDate,
            LocalDate lastStartedFor) {

        static ProcessScheduleResponse of(Schedule s) {
            return new ProcessScheduleResponse(s.id(), s.templateCode(), s.firstDate(), s.intervalMonths(),
                    Schedules.next(s.firstDate(), s.intervalMonths(), s.lastStartedFor()), s.lastStartedFor());
        }
    }

    @GetMapping("/properties/{propertyId}/process-schedules")
    @Operation(operationId = "listProcessSchedules", summary = "Yearly and half-yearly processes of a property")
    List<ProcessScheduleResponse> schedules(@PathVariable long propertyId) {
        return service.schedules(propertyId).stream().map(ProcessScheduleResponse::of).toList();
    }

    @PostMapping("/properties/{propertyId}/process-schedules")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(Permissions.PROCESS_TEMPLATE_WRITE)
    @Operation(operationId = "addProcessSchedule",
            summary = "Schedule a property process; it starts 30 days before each date")
    ProcessScheduleResponse addSchedule(@PathVariable long propertyId, @Valid @RequestBody ProcessScheduleRequest request) {
        return ProcessScheduleResponse.of(service.addSchedule(propertyId, request.templateCode(), request.firstDate(),
                request.intervalMonths()));
    }

    @DeleteMapping("/properties/{propertyId}/process-schedules/{scheduleId}")
    @PreAuthorize(Permissions.PROCESS_TEMPLATE_WRITE)
    @Operation(operationId = "deleteProcessSchedule", summary = "Delete a schedule")
    ResponseEntity<Void> deleteSchedule(@PathVariable long propertyId, @PathVariable long scheduleId) {
        service.deleteSchedule(propertyId, scheduleId);
        return ResponseEntity.noContent().build();
    }
}
