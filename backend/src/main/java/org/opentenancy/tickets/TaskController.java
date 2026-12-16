package org.opentenancy.tickets;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.opentenancy.organization.UserAuthentication;
import org.opentenancy.shared.api.ApiPaths;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.security.Permissions;
import org.opentenancy.tickets.ComponentRepository.ComponentData;
import org.opentenancy.tickets.ComponentRepository.ComponentView;
import org.opentenancy.tickets.TaskRepository.Due;
import org.opentenancy.tickets.TaskRepository.Filter;
import org.opentenancy.tickets.TaskRepository.Scope;
import org.opentenancy.tickets.TaskRepository.TaskData;
import org.opentenancy.tickets.TaskRepository.TaskView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Tasks and building components (requirement 017). */
@RestController
@RequestMapping(ApiPaths.BASE)
@Tag(name = "Tasks")
class TaskController {

    private final TaskService service;

    TaskController(TaskService service) {
        this.service = service;
    }

    record TaskRequest(
            @NotNull TaskType type,
            @Schema(description = "Required for manual tasks; ignored for generated ones") @Size(max = 200) String title,
            @Size(max = 4000) String description,
            @NotNull LocalDate dueDate,
            Long assigneeId,
            @Schema(description = "At most one of unitId, leaseId, contactId and ticketId; propertyId alone or with "
                    + "unitId") Long propertyId,
            Long unitId,
            Long leaseId,
            Long contactId,
            @Schema(description = "A follow-up of the ticket") Long ticketId,
            @Schema(description = "Required for updates") Integer version) {

        TaskData data() {
            return new TaskData(type, blankToNull(title), blankToNull(description), dueDate, assigneeId, propertyId,
                    unitId, leaseId, contactId, ticketId);
        }

        @Override
        public String toString() {
            return "TaskRequest[type=" + type + ", dueDate=" + dueDate + ", redacted]";
        }
    }

    record TaskResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) TaskType type,
            @Schema(description = "Empty for generated tasks: use kind and subject") String title,
            String description,
            @Schema(requiredMode = RequiredMode.REQUIRED) LocalDate dueDate,
            @Schema(requiredMode = RequiredMode.REQUIRED) TaskStatus status,
            Long assigneeId,
            String assigneeName,
            Instant doneAt,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Closed because its reason is gone")
            boolean autoClosed,
            Long propertyId,
            String propertyName,
            Long unitId,
            String unitName,
            Long leaseId,
            String leaseReference,
            Long contactId,
            String contactName,
            Long componentId,
            String componentName,
            Long ticketId,
            @Schema(description = "T-000001") String ticketReference,
            @Schema(requiredMode = RequiredMode.REQUIRED) boolean generated,
            TaskKind kind,
            String subject,
            @Schema(description = "The request from the portal the task reviews (requirement 059)")
            Long portalRequestId,
            @Schema(description = "The process of a process step task (requirement 062)") Long processId,
            @Schema(description = "The inspection of an inspection task (requirement 175)") Long inspectionId,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static TaskResponse of(TaskView t) {
            return new TaskResponse(t.id(), t.type(), t.title(), t.description(), t.dueDate(), t.status(),
                    t.assigneeId(), t.assigneeName(), t.doneAt(), t.autoClosed(), t.propertyId(), t.propertyName(),
                    t.unitId(), t.unitName(), t.leaseId(), t.leaseReference(), t.contactId(), t.contactName(),
                    t.componentId(), t.componentName(), t.ticketId(),
                    t.ticketNumber() == null ? null : TicketRepository.TicketView.reference(t.ticketNumber()),
                    "GENERATED".equals(t.source()), t.kind(), t.subject(),
                    t.portalRequestId(), t.processId(), t.inspectionId(), t.version());
        }

        @Override
        public String toString() {
            return "TaskResponse[id=" + id + ", status=" + status + ", redacted]";
        }
    }

    record TaskCompletionRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version,
            @Schema(description = "Inspection tasks: date of the inspection (result in order), default today")
            LocalDate date) {
    }

    record TaskVersionRequest(@Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version) {
    }

    record TaskStatusRequest(
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull TaskStatus status,
            @Schema(requiredMode = RequiredMode.REQUIRED) @NotNull Integer version,
            @Schema(description = "Inspection tasks moved to DONE: date of the inspection, default today")
            LocalDate date) {
    }

    record TaskSummaryResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "My open tasks due today or overdue")
            int dueForMe,
            @Schema(requiredMode = RequiredMode.REQUIRED) int unassigned) {
    }

    record ComponentRequest(
            @Schema(description = "Exactly one of buildingId and unitId") Long buildingId,
            Long unitId,
            @NotNull ComponentType type,
            @NotBlank @Size(max = 100) String name,
            @Size(max = 200) String location,
            @Min(1800) @Max(2200) Integer yearOfInstallation,
            LocalDate warrantyUntil,
            @Size(max = 2000) String description,
            @Schema(description = "Required for updates") Integer version) {

        ComponentData data() {
            return new ComponentData(buildingId, unitId, type, name.strip(), blankToNull(location),
                    yearOfInstallation, warrantyUntil, blankToNull(description));
        }
    }

    record ComponentResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) long id,
            @Schema(requiredMode = RequiredMode.REQUIRED) long propertyId,
            Long buildingId,
            Long unitId,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "Name of the building or unit") String place,
            @Schema(requiredMode = RequiredMode.REQUIRED) ComponentType type,
            @Schema(requiredMode = RequiredMode.REQUIRED) String name,
            String location,
            Integer yearOfInstallation,
            @Schema(description = "The next due date of the component's inspections (requirement 175)")
            LocalDate nextInspection,
            @Schema(requiredMode = RequiredMode.REQUIRED) int inspections,
            LocalDate warrantyUntil,
            String description,
            @Schema(requiredMode = RequiredMode.REQUIRED) int version) {

        static ComponentResponse of(ComponentView c) {
            return new ComponentResponse(c.id(), c.propertyId(), c.buildingId(), c.unitId(), c.place(), c.type(),
                    c.name(), c.location(), c.yearOfInstallation(), c.nextInspection(), c.inspections(),
                    c.warrantyUntil(), c.description(), c.version());
        }
    }

    // Tasks

    @GetMapping("/tasks")
    @Operation(operationId = "listTasks", summary = "Open or closed tasks, searchable by title, subject and description",
            description = "Sortable by dueDate, doneAt, title.")
    @Transactional(readOnly = true)
    PageResponse<TaskResponse> list(@Valid @ParameterObject PageQuery query,
            @RequestParam(defaultValue = "true") boolean open,
            @RequestParam(defaultValue = "ALL") Scope scope,
            @RequestParam(required = false) Due due,
            @RequestParam(required = false) TaskType type,
            @RequestParam(required = false) Long propertyId,
            @RequestParam(required = false) @Schema(description = "Tasks of the unit and of its leases") Long unitId,
            @RequestParam(required = false) Long leaseId,
            @RequestParam(required = false) Long contactId,
            @RequestParam(required = false) Long ticketId,
            @RequestParam(required = false) @Schema(description = "Only this status instead of open/closed (board)")
            TaskStatus status,
            @RequestParam(required = false) @Schema(description = "Only tasks done since this many days (board)")
            @Min(1) @Max(365) Integer doneWithinDays,
            UserAuthentication authentication) {
        Instant doneSince = doneWithinDays == null ? null
                : service.today().minusDays(doneWithinDays).atStartOfDay(java.time.ZoneId.of("Europe/Berlin"))
                        .toInstant();
        Filter filter = new Filter(open, scope, authentication.user().userId(), due, service.today(), type,
                propertyId, unitId, leaseId, contactId, ticketId, status, doneSince);
        return service.list(filter, query).map(TaskResponse::of);
    }

    @GetMapping("/tasks/summary")
    @Operation(operationId = "getTaskSummary", summary = "Counts of my due tasks and of unassigned tasks")
    TaskSummaryResponse summary(UserAuthentication authentication) {
        TaskService.Summary summary = service.summary(authentication.user().userId());
        return new TaskSummaryResponse(summary.dueForMe(), summary.unassigned());
    }

    @GetMapping("/tasks/{id}")
    @Operation(operationId = "getTask", summary = "One task")
    TaskResponse get(@PathVariable long id) {
        return TaskResponse.of(service.get(id));
    }

    @PostMapping("/tasks")
    @PreAuthorize(Permissions.TASK_WRITE)
    @Operation(operationId = "createTask", summary = "Create a task")
    ResponseEntity<TaskResponse> create(@Valid @RequestBody TaskRequest request) {
        if (request.title() == null || request.title().isBlank()) {
            throw new FieldValidationException("title", "NotBlank");
        }
        TaskResponse created = TaskResponse.of(service.create(request.data()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/tasks/" + created.id())).body(created);
    }

    @PutMapping("/tasks/{id}")
    @PreAuthorize(Permissions.TASK_WRITE)
    @Operation(operationId = "updateTask",
            summary = "Change a task; generated tasks keep their title and reference")
    TaskResponse update(@PathVariable long id, @Valid @RequestBody TaskRequest request) {
        if (request.version() == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        return TaskResponse.of(service.update(id, request.version(), request.data()));
    }

    @PostMapping("/tasks/{id}/completion")
    @PreAuthorize(Permissions.TASK_WRITE)
    @Operation(operationId = "completeTask",
            summary = "Complete a task; maintenance tasks record the maintenance date at the component")
    TaskResponse complete(@PathVariable long id, @Valid @RequestBody TaskCompletionRequest request,
            UserAuthentication authentication) {
        return TaskResponse.of(service.complete(id, request.version(), authentication.user().userId(),
                request.date()));
    }

    @PostMapping("/tasks/{id}/cancellation")
    @PreAuthorize(Permissions.TASK_WRITE)
    @Operation(operationId = "cancelTask", summary = "Cancel a task")
    TaskResponse cancel(@PathVariable long id, @Valid @RequestBody TaskVersionRequest request,
            UserAuthentication authentication) {
        return TaskResponse.of(service.cancel(id, request.version(), authentication.user().userId()));
    }

    @PutMapping("/tasks/{id}/status")
    @PreAuthorize(Permissions.TASK_WRITE)
    @Operation(operationId = "changeTaskStatus",
            summary = "Move a task on the board: open, in progress, waiting (also reopening) or done (completion)")
    TaskResponse changeStatus(@PathVariable long id, @Valid @RequestBody TaskStatusRequest request,
            UserAuthentication authentication) {
        return TaskResponse.of(service.changeStatus(id, request.version(), request.status(),
                authentication.user().userId(), request.date()));
    }

    @PostMapping("/tasks/{id}/reopening")
    @PreAuthorize(Permissions.TASK_WRITE)
    @Operation(operationId = "reopenTask", summary = "Open a done or cancelled task again")
    TaskResponse reopen(@PathVariable long id, @Valid @RequestBody TaskVersionRequest request) {
        return TaskResponse.of(service.reopen(id, request.version()));
    }

    // Components

    @GetMapping("/properties/{propertyId}/components")
    @Operation(operationId = "listComponents", summary = "Building components of the property with maintenance")
    List<ComponentResponse> components(@PathVariable long propertyId) {
        return service.components(propertyId).stream().map(ComponentResponse::of).toList();
    }

    @PostMapping("/properties/{propertyId}/components")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "createComponent", summary = "Add a component to a building or unit")
    ResponseEntity<ComponentResponse> createComponent(@PathVariable long propertyId,
            @Valid @RequestBody ComponentRequest request) {
        ComponentResponse created = ComponentResponse.of(service.createComponent(propertyId, request.data()));
        return ResponseEntity.created(URI.create(ApiPaths.BASE + "/properties/" + propertyId + "/components/"
                + created.id())).body(created);
    }

    @PutMapping("/properties/{propertyId}/components/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "updateComponent", summary = "Change a component")
    ComponentResponse updateComponent(@PathVariable long propertyId, @PathVariable long id,
            @Valid @RequestBody ComponentRequest request) {
        if (request.version() == null) {
            throw new FieldValidationException("version", "NotNull");
        }
        return ComponentResponse.of(service.updateComponent(propertyId, id, request.version(), request.data()));
    }

    @DeleteMapping("/properties/{propertyId}/components/{id}")
    @PreAuthorize(Permissions.MASTER_DATA_WRITE)
    @Operation(operationId = "deleteComponent", summary = "Delete a component with its maintenance tasks")
    ResponseEntity<Void> deleteComponent(@PathVariable long propertyId, @PathVariable long id,
            @RequestParam int version) {
        service.deleteComponent(propertyId, id, version);
        return ResponseEntity.noContent().build();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
