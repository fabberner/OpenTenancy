package org.opentenancy.tickets;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.LongPredicate;

import org.opentenancy.accounting.StatementDeadlineQuery;
import org.opentenancy.condominium.BudgetDeadlineQuery;
import org.opentenancy.documents.DocumentValidity;
import org.opentenancy.finance.LoanQuery;
import org.opentenancy.jurisdiction.Jurisdictions;
import org.opentenancy.jurisdiction.LegalArea;
import org.opentenancy.property.PropertyDeadlineQuery;
import org.opentenancy.property.ServiceContractQuery;
import org.opentenancy.property.SubsidyEndConfirmed;
import org.opentenancy.shared.api.ConcurrentModificationException;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.bulk.BulkRunFinished;
import org.opentenancy.shared.process.ProcessStepTaskDone;
import org.opentenancy.tenancy.SubsidyChecks;
import org.opentenancy.tenancy.TenancyDeadlineQuery;
import org.opentenancy.tickets.ComponentRepository.ComponentData;
import org.opentenancy.tickets.ComponentRepository.ComponentView;
import org.opentenancy.tickets.TaskGenerator.Desired;
import org.opentenancy.tickets.TaskGenerator.Facts;
import org.opentenancy.tickets.TaskRepository.Filter;
import org.opentenancy.tickets.TaskRepository.Generated;
import org.opentenancy.tickets.TaskRepository.TaskData;
import org.opentenancy.tickets.TaskRepository.TaskView;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Tasks, their generation from deadlines, and building components (requirement 017). */
@Service
@Transactional
class TaskService {

    private static final String BULK_RUN_KEY = "bulk-run:";
    static final String PORTAL_REQUEST_KEY = "portal-request:";
    private static final String SUBSIDY_OWNER_KEY = "subsidy-owner:";

    private final TaskRepository tasks;
    private final ComponentRepository components;
    private final StatementDeadlineQuery statements;
    private final PropertyDeadlineQuery properties;
    private final TenancyDeadlineQuery tenancy;
    private final Clock clock;

    private final DocumentValidity documents;
    private final SubsidyChecks subsidyChecks;
    private final ApplicationEventPublisher events;
    private final Jurisdictions jurisdictions;
    private final LoanQuery loans;
    private final ServiceContractQuery serviceContracts;
    private final InspectionRepository inspections;
    private final BudgetDeadlineQuery budgets;

    @SuppressWarnings("java:S107") // The task job reads the deadlines of all modules.
    TaskService(TaskRepository tasks, ComponentRepository components, StatementDeadlineQuery statements,
            PropertyDeadlineQuery properties, TenancyDeadlineQuery tenancy, DocumentValidity documents,
            SubsidyChecks subsidyChecks, ApplicationEventPublisher events, Jurisdictions jurisdictions,
            LoanQuery loans, ServiceContractQuery serviceContracts, InspectionRepository inspections,
            BudgetDeadlineQuery budgets, Clock clock) {
        this.inspections = inspections;
        this.budgets = budgets;
        this.loans = loans;
        this.serviceContracts = serviceContracts;
        this.events = events;
        this.jurisdictions = jurisdictions;
        this.documents = documents;
        this.subsidyChecks = subsidyChecks;
        this.tasks = tasks;
        this.components = components;
        this.statements = statements;
        this.properties = properties;
        this.tenancy = tenancy;
        this.clock = clock;
    }

    /** Counts for the navigation badge. */
    record Summary(int dueForMe, int unassigned) {
    }

    LocalDate today() {
        return LocalDate.now(clock);
    }

    // Tasks

    @Transactional(readOnly = true)
    PageResponse<TaskView> list(Filter filter, PageQuery query) {
        return tasks.list(filter, query);
    }

    @Transactional(readOnly = true)
    TaskView get(long id) {
        return tasks.find(id).orElseThrow(TaskService::notFound);
    }

    TaskView create(TaskData data) {
        return get(tasks.insert(validated(data)));
    }

    TaskView update(long id, int version, TaskData data) {
        TaskView task = requireOpen(id);
        boolean generated = "GENERATED".equals(task.source());
        if (!generated && (data.title() == null || data.title().isBlank())) {
            throw new FieldValidationException("title", "NotBlank");
        }
        if (!tasks.update(id, version, generated ? data : validated(data), generated)) {
            throw new ConcurrentModificationException();
        }
        return get(id);
    }

    /**
     * Completes a task; an inspection task records the inspection as "in order" on that date, so the next one is
     * planned from it (decision 54, requirement 175).
     */
    TaskView complete(long id, int version, long userId, LocalDate maintenanceDate) {
        TaskView task = requireOpen(id);
        if (!tasks.setStatus(id, version, TaskStatus.DONE, clock.instant(), userId, false)) {
            throw new ConcurrentModificationException();
        }
        if (task.kind() == TaskKind.INSPECTION && task.inspectionId() != null) {
            LocalDate date = maintenanceDate != null ? maintenanceDate : today();
            if (date.isAfter(today())) {
                throw new FieldValidationException("date", "NotInFuture");
            }
            inspections.complete(task.inspectionId(), date, InspectionRepository.Result.OK, null, null, null);
            generate();
        }
        Long step = tasks.processStep(id);
        if (step != null) {
            events.publishEvent(new ProcessStepTaskDone(step, userId));
        }
        return get(id);
    }

    TaskView cancel(long id, int version, long userId) {
        requireOpen(id);
        if (!tasks.setStatus(id, version, TaskStatus.CANCELLED, clock.instant(), userId, false)) {
            throw new ConcurrentModificationException();
        }
        return get(id);
    }

    TaskView reopen(long id, int version) {
        TaskView task = get(id);
        if (task.status().active()) {
            throw new ConflictException(ProblemCodes.TASK_NOT_OPEN, "The task is open.");
        }
        if (!tasks.setStatus(id, version, TaskStatus.OPEN, null, null, false)) {
            throw new ConcurrentModificationException();
        }
        return get(id);
    }

    /**
     * Moves a task on the board (requirement 094): to open, in progress or waiting – reopening a done or cancelled
     * one – or to done, which is the completion with the maintenance date of maintenance tasks.
     */
    TaskView changeStatus(long id, int version, TaskStatus status, long userId, LocalDate maintenanceDate) {
        if (status == TaskStatus.DONE) {
            return complete(id, version, userId, maintenanceDate);
        }
        if (status == TaskStatus.CANCELLED) {
            return cancel(id, version, userId);
        }
        TaskView task = get(id);
        if (task.status() == status) {
            return task;
        }
        if (!tasks.setStatus(id, version, status, null, null, false)) {
            throw new ConcurrentModificationException();
        }
        return get(id);
    }

    @Transactional(readOnly = true)
    Summary summary(long userId) {
        return new Summary(tasks.countDueFor(userId, today()), tasks.countUnassigned());
    }

    // Generation (decision 51)

    /**
     * Creates the missing generated tasks, updates their subjects and closes the open ones whose reason is gone.
     * Returns the number of new tasks. A task that was ever stored under a source key is never created again.
     * A statement deadline closed by the application is opened again when an email was not delivered (decision 591).
     */
    int generate() {
        List<Desired> desired = TaskGenerator.desired(facts(), today());
        Map<String, Generated> existing = tasks.generated();
        Set<String> wanted = new HashSet<>();
        int created = 0;
        for (Desired d : desired) {
            wanted.add(d.sourceKey());
            Generated stored = existing.get(d.sourceKey());
            if (stored == null) {
                tasks.insertGenerated(d);
                created++;
            } else if (stored.status().active() && !Objects.equals(stored.subject(), d.subject())) {
                tasks.updateSubject(stored.id(), d.subject());
            } else if (stored.autoClosed() && d.kind() == TaskKind.STATEMENT_DEADLINE) {
                tasks.setStatus(stored.id(), null, TaskStatus.OPEN, null, null, false);
            }
        }
        for (Generated stored : existing.values()) {
            if (stored.status().active() && !wanted.contains(stored.sourceKey())
                    && !stored.sourceKey().startsWith(BULK_RUN_KEY)
                    && !stored.sourceKey().startsWith(PORTAL_REQUEST_KEY)
                    && !stored.sourceKey().startsWith(ProcessTasks.KEY)
                    && !stored.sourceKey().startsWith(SUBSIDY_OWNER_KEY)
                    && !stored.sourceKey().startsWith(BackupTasks.KEY)) {
                tasks.setStatus(stored.id(), null, TaskStatus.DONE, clock.instant(), null, true);
            }
        }
        return created;
    }

    /** An owner confirmed the end of a subsidy binding in the portal: the responsible user checks it (decision 144). */
    @EventListener
    void onSubsidyEndConfirmed(SubsidyEndConfirmed event) {
        if (!event.byOwner()) {
            return;
        }
        tasks.insertOwnerConfirmation(event.unitName(),
                SUBSIDY_OWNER_KEY + event.unitId() + ":" + clock.instant().toEpochMilli(),
                tasks.responsibleUser(event.propertyId()).orElse(null), event.propertyId(), event.unitId(), today());
    }

    /** The user who started a bulk run gets a task with the counts when it is done (requirement 026). */
    @EventListener
    void onBulkRunFinished(BulkRunFinished event) {
        tasks.insertNotice(TaskKind.BULK_RUN_FINISHED, event.done() + " / " + event.skipped() + " / " + event.failed(),
                BULK_RUN_KEY + event.runId() + ":" + clock.instant().toEpochMilli(), event.userId(), today());
    }

    /** German legal deadlines only for properties in Germany (requirement 064); cached per run. */
    private LongPredicate covers(LegalArea area) {
        Map<Long, Boolean> cache = new HashMap<>();
        return propertyId -> cache.computeIfAbsent(propertyId, id -> jurisdictions.ofProperty(id).covers(area));
    }

    private Facts facts() {
        LongPredicate subsidy = covers(LegalArea.SUBSIDY);
        LongPredicate registration = covers(LegalArea.REGISTRATION);
        return new Facts(
                statements.deadlines().stream().map(d -> new TaskGenerator.StatementDeadlineFact(d.propertyId(),
                        d.propertyName(), d.periodFrom(), d.periodTo(), d.deadline(), d.done())).toList(),
                properties.calibrations().stream().map(c -> new TaskGenerator.CalibrationFact(c.meterId(),
                        c.officialId(), c.propertyId(), c.unitId(), c.calibratedUntil())).toList(),
                inspections.all().stream().map(i -> new TaskGenerator.InspectionFact(i.id(), subject(i),
                        i.data().propertyId(), i.data().unitId(), i.data().componentId(), i.data().lastDate(),
                        i.plannedOn(), i.data().intervalMonths(), i.data().leadDays(),
                        i.data().responsibleUserId())).toList(),
                tenancy.leaseEnds().stream().map(l -> new TaskGenerator.LeaseEndFact(l.leaseId(),
                        l.reference() == null ? "#" + l.leaseId() : l.reference(), l.propertyId(), l.endDate()))
                        .toList(),
                tenancy.consentDeadlines().stream().map(c -> new TaskGenerator.ConsentFact(c.increaseId(),
                        c.leaseId(), c.reference(), c.propertyId(), c.deadline())).toList(),
                properties.subsidyBindings().stream().filter(s -> subsidy.test(s.propertyId()))
                        .map(s -> new TaskGenerator.SubsidyFact(s.unitId(),
                        s.unitName(), s.propertyId(), s.bindingUntil())).toList(),
                documents.renewals().stream().map(d -> new TaskGenerator.DocumentExpiryFact(d.documentId(),
                        d.fileName(), d.propertyId(), d.unitId(), d.leaseId(), d.validUntil())).toList(),
                subsidyChecks.leasesWithWarnings().stream().filter(w -> subsidy.test(w.propertyId()))
                        .map(w -> new TaskGenerator.WbsCheckFact(w.leaseId(),
                        w.reference(), w.propertyId(), w.checkDate())).toList(),
                tenancy.confirmationsDue(today()).stream().filter(c -> registration.test(c.propertyId()))
                        .map(c -> new TaskGenerator.ConfirmationFact(c.leaseId(),
                        c.reference() == null ? "#" + c.leaseId() : c.reference(), c.propertyId(), c.moveInDate()))
                        .toList(),
                tenancy.subleaseEnds().stream().map(p -> new TaskGenerator.PermissionEndFact(p.permissionId(),
                        p.leaseId(), p.reference() == null ? "#" + p.leaseId() : p.reference(), p.propertyId(),
                        p.validTo())).toList(),
                loans.fixedInterestEnds().stream().map(l -> new TaskGenerator.FixedInterestFact(l.loanId(),
                        l.label(), l.propertyId(), l.fixedUntil())).toList(),
                serviceContracts.noticeDeadlines(today()).stream().map(c -> new TaskGenerator.ContractNoticeFact(
                        c.contractId(), c.label(), c.propertyId(), c.lastNoticeDay())).toList(),
                budgets.missingBudgets().stream().map(b -> new TaskGenerator.BudgetMissingFact(b.communityId(),
                        b.communityName(), b.propertyId(), b.year())).toList());
    }

    /** "Smoke alarm inspection (Haus A · Rauchmelder)": the name with its place, for the task. */
    private static String subject(InspectionRepository.InspectionView i) {
        List<String> place = new ArrayList<>();
        if (i.place() != null) {
            place.add(i.place());
        }
        if (i.componentName() != null) {
            place.add(i.componentName());
        }
        String subject = place.isEmpty() ? i.data().name() : i.data().name() + " (" + String.join(" · ", place) + ")";
        return subject.length() > 200 ? subject.substring(0, 200) : subject;
    }

    // Components

    @Transactional(readOnly = true)
    List<ComponentView> components(long propertyId) {
        components.propertyArchived(propertyId).orElseThrow(TaskService::notFound);
        return components.list(propertyId);
    }

    ComponentView createComponent(long propertyId, ComponentData data) {
        requireChangeable(propertyId);
        validatePlace(propertyId, data);
        long id = components.insert(data);
        generate();
        return components.find(id).orElseThrow();
    }

    ComponentView updateComponent(long propertyId, long id, int version, ComponentData data) {
        requireChangeable(propertyId);
        component(propertyId, id);
        validatePlace(propertyId, data);
        if (!components.update(id, version, data)) {
            throw new ConcurrentModificationException();
        }
        generate();
        return components.find(id).orElseThrow();
    }

    void deleteComponent(long propertyId, long id, int version) {
        requireChangeable(propertyId);
        component(propertyId, id);
        if (!components.delete(id, version)) {
            throw new ConcurrentModificationException();
        }
    }

    private ComponentView component(long propertyId, long id) {
        return components.find(id).filter(c -> c.propertyId() == propertyId).orElseThrow(TaskService::notFound);
    }

    private void validatePlace(long propertyId, ComponentData data) {
        if ((data.buildingId() == null) == (data.unitId() == null)) {
            throw new FieldValidationException("unitId", "OnePlace");
        }
        if (data.buildingId() != null && !components.buildingOfProperty(data.buildingId(), propertyId)) {
            throw new FieldValidationException("buildingId", "UnitOfProperty");
        }
        if (data.unitId() != null && !components.unitOfProperty(data.unitId(), propertyId)) {
            throw new FieldValidationException("unitId", "UnitOfProperty");
        }
    }

    private void requireChangeable(long propertyId) {
        if (components.propertyArchived(propertyId).orElseThrow(TaskService::notFound)) {
            throw new ConflictException(ProblemCodes.PROPERTY_ARCHIVED, "Archived properties are read-only.");
        }
    }

    // Helpers

    /**
     * Checks the references; a lease, unit or ticket also sets its property, so the task appears on the property page.
     */
    private TaskData validated(TaskData data) {
        if (data.assigneeId() != null && !tasks.userExists(data.assigneeId())) {
            throw new FieldValidationException("assigneeId", "UserExists");
        }
        long references = java.util.stream.Stream.of(data.unitId(), data.leaseId(), data.contactId(),
                data.ticketId()).filter(Objects::nonNull).count();
        if (references > 1) {
            throw new FieldValidationException("leaseId", "OneReference");
        }
        Long propertyId = data.propertyId();
        if (data.leaseId() != null) {
            propertyId = tasks.propertyOfLease(data.leaseId())
                    .orElseThrow(() -> new FieldValidationException("leaseId", "LeaseExists"));
        }
        if (data.ticketId() != null) {
            propertyId = tasks.propertyOfTicket(data.ticketId())
                    .orElseThrow(() -> new FieldValidationException("ticketId", "TicketExists"));
        }
        if (data.unitId() != null) {
            propertyId = components.propertyOfUnit(data.unitId())
                    .orElseThrow(() -> new FieldValidationException("unitId", "UnitOfProperty"));
        }
        if (propertyId != null && !tasks.propertyExists(propertyId)) {
            throw new FieldValidationException("propertyId", "PropertyExists");
        }
        if (data.contactId() != null && !tasks.contactExists(data.contactId())) {
            throw new FieldValidationException("contactId", "ContactExists");
        }
        return new TaskData(data.type(), data.title(), data.description(), data.dueDate(), data.assigneeId(),
                propertyId, data.unitId(), data.leaseId(), data.contactId(), data.ticketId());
    }

    private TaskView requireOpen(long id) {
        TaskView task = get(id);
        if (!task.status().active()) {
            throw new ConflictException(ProblemCodes.TASK_NOT_OPEN, "Only open tasks can be changed.");
        }
        return task;
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
