package org.opentenancy.processes;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.opentenancy.communication.CorrespondenceLanguages;
import org.opentenancy.jurisdiction.Jurisdiction;
import org.opentenancy.jurisdiction.Jurisdictions;
import org.opentenancy.jurisdiction.LegalArea;
import org.opentenancy.processes.ProcessRepository.Filter;
import org.opentenancy.processes.ProcessRepository.NewStep;
import org.opentenancy.processes.ProcessRepository.ObjectFacts;
import org.opentenancy.processes.ProcessRepository.ProcessView;
import org.opentenancy.processes.ProcessRepository.Schedule;
import org.opentenancy.processes.ProcessRepository.StepView;
import org.opentenancy.shared.api.ConflictException;
import org.opentenancy.shared.api.FieldValidationException;
import org.opentenancy.shared.api.PageQuery;
import org.opentenancy.shared.api.PageResponse;
import org.opentenancy.shared.api.ProblemCodes;
import org.opentenancy.shared.process.ProcessSignal;
import org.opentenancy.shared.process.ProcessStepTaskDone;
import org.opentenancy.tenancy.LeaseChanged;
import org.opentenancy.tickets.ProcessTasks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Running processes (requirement 062, ADR-030, decisions 185-187): starting a template on an object copies its steps;
 * open steps are tasks; steps complete by hand, through their task or automatically by a signal of the linked
 * function; a step waiting for the previous one opens when that one is done or skipped; the process is done when all
 * steps are done or skipped. Moving the reference date (e.g. the lease end) moves the open steps.
 */
@Service
@Transactional
class ProcessService {

    private static final Logger LOG = LoggerFactory.getLogger(ProcessService.class);

    private final ProcessRepository processes;
    private final ProcessTemplateService templates;
    private final ProcessTasks tasks;
    private final CorrespondenceLanguages languages;
    private final Jurisdictions jurisdictions;
    private final MessageSource messages;
    private final Clock clock;

    ProcessService(ProcessRepository processes, ProcessTemplateService templates, ProcessTasks tasks,
            CorrespondenceLanguages languages, Jurisdictions jurisdictions, MessageSource messages, Clock clock) {
        this.jurisdictions = jurisdictions;
        this.messages = messages;
        this.processes = processes;
        this.templates = templates;
        this.tasks = tasks;
        this.languages = languages;
        this.clock = clock;
    }

    /** The object a process runs on. */
    record ObjectRef(String type, long id) {
    }

    LocalDate today() {
        return LocalDate.now(clock);
    }

    // Reading

    @Transactional(readOnly = true)
    ProcessView get(long id) {
        return processes.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @Transactional(readOnly = true)
    List<ProcessView> ofObject(Filter filter) {
        return processes.ofObject(filter);
    }

    @Transactional(readOnly = true)
    PageResponse<ProcessView> page(Filter filter, PageQuery query) {
        return processes.page(filter, query);
    }

    // Starting

    /** A step of the start dialog: its deadline and whether the object looks as if it were already done. */
    record PreviewStep(int position, String title, LocalDate dueDate, String assignee, boolean optional,
            boolean waits, String actionKind, String actionParam, boolean alreadyDone) {
    }

    /** {@code referenceRequired}: the object has no date for the template's reference; the user enters it first. */
    record Preview(LocalDate referenceDate, List<PreviewStep> steps, boolean referenceRequired) {
    }

    /**
     * The steps a start would create, with the "already done" check of the edge cases (requirement 062). Without a
     * reference date (none given, none on the object) there are no steps yet: the dialog asks for the date.
     */
    @Transactional(readOnly = true)
    Preview preview(String templateCode, ObjectRef object, LocalDate referenceDate) {
        ProcessTemplate template = templates.get(templateCode);
        requireFits(template, object);
        ObjectFacts facts = facts(object);
        LocalDate start = today();
        LocalDate reference = referenceDate != null ? referenceDate : derived(template.reference(), facts, start);
        if (reference == null) {
            return new Preview(null, List.of(), true);
        }
        Set<String> done = "LEASE".equals(object.type()) ? processes.leaseDone(object.id()) : Set.of();
        String language = languages.organization().code();
        List<PreviewStep> steps = new ArrayList<>();
        for (int i = 0; i < template.steps().size(); i++) {
            StepDefinition def = template.steps().get(i);
            String kind = def.action() == null ? null : def.action().kind();
            String param = def.action() == null ? null : def.action().param();
            boolean alreadyDone = kind != null && (done.contains(kind) || done.contains(kind + ":" + param));
            steps.add(new PreviewStep(i, def.title(language),
                    ProcessDeadlines.due(start, reference, def.fromStart(), def.offsetDays()), def.assignee(),
                    def.optional(), i > 0 && def.waits(), kind, param, alreadyDone));
        }
        return new Preview(reference, steps, false);
    }

    private static void requireFits(ProcessTemplate template, ObjectRef object) {
        if (!template.objectType().equals(object.type())) {
            throw new ConflictException(ProblemCodes.PROCESS_OBJECT_MISMATCH,
                    "The template is for another kind of object.");
        }
    }

    /** Starts the process and completes the steps the user confirmed as already done (by position). */
    ProcessView start(String templateCode, ObjectRef object, LocalDate referenceDate, long userId,
            Collection<Integer> doneSteps) {
        ProcessView process = start(templateCode, object, referenceDate, userId, (Long) null);
        for (StepView step : process.steps()) {
            if (doneSteps.contains(step.position())) {
                ProcessView current = get(process.id());
                current.steps().stream().filter(s -> s.id() == step.id() && s.open()).findFirst()
                        .ifPresent(s -> done(current, s, "MANUAL", userId, null, null));
            }
        }
        return get(process.id());
    }

    ProcessView start(String templateCode, ObjectRef object, LocalDate referenceDate, Long userId, Long scheduleId) {
        return start(templateCode, object, referenceDate, userId, scheduleId, Map.of());
    }

    /**
     * Starts the template on the object. Steps with a condition named in {@code notApplicable} are skipped
     * automatically with the reason given there (requirement 063, e.g. no WEG or a vacant unit).
     */
    ProcessView start(String templateCode, ObjectRef object, LocalDate referenceDate, Long userId, Long scheduleId,
            Map<String, String> notApplicable) {
        ProcessTemplate template = templates.get(templateCode);
        requireFits(template, object);
        ObjectFacts facts = facts(object);
        if (facts.archived()) {
            throw new ConflictException(ProblemCodes.PROPERTY_ARCHIVED, "The property is archived.");
        }
        LocalDate start = today();
        LocalDate reference = reference(template.reference(), facts, referenceDate, start);
        String language = languages.organization().code();
        Long unitId = "UNIT".equals(object.type()) ? Long.valueOf(object.id())
                : "TICKET".equals(object.type()) ? facts.unitId() : null;
        long id;
        try {
            id = processes.insertProcess(templateCode, template.name(language), object.type(), facts.propertyId(),
                    unitId, "LEASE".equals(object.type()) ? object.id() : null,
                    "TICKET".equals(object.type()) ? object.id() : null,
                    "OWNERSHIP_CHANGE".equals(object.type()) ? object.id() : null, reference, userId,
                    clock.instant(), scheduleId);
        } catch (DuplicateKeyException _) {
            throw new ConflictException(ProblemCodes.PROCESS_ALREADY_RUNNING,
                    "This process is already running on the object.");
        }
        Long responsible = tasks.responsibleUser(facts.propertyId());
        Jurisdiction jurisdiction = jurisdictions.ofProperty(facts.propertyId());
        for (int i = 0; i < template.steps().size(); i++) {
            StepDefinition def = template.steps().get(i);
            boolean waits = i > 0 && def.waits();
            Long assignee = switch (def.assignee()) {
                case "STARTER" -> userId;
                case "USER" -> tasks.assignee(def.assigneeId(), facts.propertyId());
                case "NONE" -> null;
                default -> responsible;
            };
            String referenceKind = def.fromStart() ? "START"
                    : def.reference() != null ? def.reference() : template.reference();
            LocalDate stepReference = referenceKind.equals(template.reference()) ? reference
                    : derived(referenceKind, facts, start);
            // A date not known yet (e.g. the land register entry) counts from the start until it is set.
            LocalDate due = ProcessDeadlines.due(start, stepReference == null ? start : stepReference,
                    def.fromStart(), def.offsetDays());
            String skipReason = def.condition() == null ? null : notApplicable.get(def.condition());
            LegalArea area = StepLaw.area(def.action());
            if (skipReason == null && area != null && !jurisdiction.covers(area)) {
                skipReason = notCovered(jurisdiction);
            }
            long stepId = processes.insertStep(id, new NewStep(i, def.title(language), def.description(language),
                    def.action(), referenceKind, def.offsetDays(), due, def.assignee(), assignee, def.optional(),
                    waits, skipReason != null ? "SKIPPED" : waits ? "WAITING" : "OPEN"));
            if (skipReason != null) {
                processes.setStep(stepId, "SKIPPED", "AUTOMATIC", null, clock.instant(), skipReason, null, null);
            }
        }
        ProcessView created = get(id);
        created.steps().stream().filter(s -> "OPEN".equals(s.status())).forEach(s -> openTask(created, s));
        advance(id);
        return get(id);
    }

    /** "Not covered by the application in Austria", in the organization's language. */
    private String notCovered(Jurisdiction jurisdiction) {
        var locale = languages.organization().locale();
        return messages.getMessage("jurisdiction.notCovered",
                new Object[] {messages.getMessage("jurisdiction." + jurisdiction.name(), null, locale)}, locale);
    }

    private static LocalDate derived(String kind, ObjectFacts facts, LocalDate start) {
        return switch (kind) {
            case "LEASE_START" -> facts.leaseStart();
            case "LEASE_END" -> facts.leaseEnd();
            case "TICKET_DATE" -> facts.ticketDate();
            case "TRANSFER" -> facts.transfer();
            case "CONTRACT_DATE" -> facts.contract();
            case "LAND_REGISTER" -> facts.landRegister();
            case "START" -> start;
            default -> null;
        };
    }

    private LocalDate reference(String kind, ObjectFacts facts, LocalDate given, LocalDate start) {
        LocalDate derived = derived(kind, facts, start);
        LocalDate reference = given != null ? given : derived;
        if (reference == null) {
            throw new FieldValidationException("referenceDate", "NotNull");
        }
        return reference;
    }

    private ObjectFacts facts(ObjectRef object) {
        Optional<ObjectFacts> facts = switch (object.type()) {
            case "LEASE" -> processes.lease(object.id());
            case "UNIT" -> processes.unit(object.id());
            case "PROPERTY" -> processes.property(object.id());
            case "TICKET" -> processes.ticket(object.id());
            case "OWNERSHIP_CHANGE" -> processes.sale(object.id());
            default -> Optional.empty();
        };
        return facts.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    // Steps

    ProcessView complete(long processId, long stepId, long userId) {
        StepView step = openStep(processId, stepId);
        done(get(processId), step, "MANUAL", userId, null, null);
        return get(processId);
    }

    /** Optional steps can be skipped with a reason (decision 186). */
    ProcessView skip(long processId, long stepId, String reason, long userId) {
        StepView step = openStep(processId, stepId);
        if (!step.optional()) {
            throw new FieldValidationException("stepId", "NotOptional");
        }
        if (reason == null || reason.isBlank()) {
            throw new FieldValidationException("reason", "NotBlank");
        }
        processes.setStep(stepId, "SKIPPED", "MANUAL", userId, clock.instant(), reason.strip(), null, null);
        tasks.close(stepId, false, userId);
        advance(processId);
        return get(processId);
    }

    ProcessView reassign(long processId, long stepId, Long assigneeId) {
        StepView step = openStep(processId, stepId);
        processes.setStepAssignee(stepId, assigneeId == null ? "NONE" : "USER", assigneeId);
        if ("OPEN".equals(step.status())) {
            // The open task keeps its ID and source key; a second task for the step would break the unique key.
            tasks.reassign(stepId, assigneeId);
        }
        return get(processId);
    }

    /** Cancels a running process with a reason; its open tasks are cancelled (decision 187). */
    ProcessView cancel(long processId, String reason, Long userId) {
        ProcessView process = get(processId);
        if (!"RUNNING".equals(process.status())) {
            throw new ConflictException(ProblemCodes.PROCESS_STEP_CLOSED, "The process is not running.");
        }
        if (reason == null || reason.isBlank()) {
            throw new FieldValidationException("reason", "NotBlank");
        }
        process.steps().stream().filter(StepView::open).forEach(s -> tasks.close(s.id(), false, userId));
        processes.finish(processId, "CANCELLED", clock.instant(), reason.strip());
        return get(processId);
    }

    // Signals

    /**
     * A linked function was used: the first matching open step of each running process on the object is completed
     * (decision 187). Runs in a savepoint ({@link ProcessSignalListener}), so failures never undo the function.
     */
    @Transactional(propagation = Propagation.NESTED)
    public void apply(ProcessSignal signal) {
        for (ProcessView process : processes.runningFor(signal.propertyId(), signal.unitId(), signal.leaseId(),
                signal.ticketId(), signal.saleId())) {
            StepCompletion.Candidate candidate = new StepCompletion.Candidate(process.id(), process.objectType(),
                    process.propertyId(), process.unitId(), process.leaseId(), process.ticketId(), process.saleId(),
                    process.steps().stream().map(s -> new StepCompletion.Step(s.id(), s.position(), s.status(),
                            s.actionKind(), s.actionParam())).toList());
            StepCompletion.match(candidate, signal).ifPresent(step -> {
                StepView view = process.steps().stream().filter(s -> s.id() == step.id()).findFirst().orElseThrow();
                done(process, view, "AUTOMATIC", null, signal.resultType(), signal.resultId());
            });
        }
    }

    /** The step's task was completed in the task list. */
    @EventListener
    void onTaskDone(ProcessStepTaskDone event) {
        // The open step of the done task, if a running process has it.
        for (var process : processes.ofObject(new Filter("RUNNING", null, null, null, null, null))) {
            var step = process.steps().stream().filter(s -> s.id() == event.stepId() && s.open()).findFirst();
            if (step.isPresent()) {
                done(process, step.get(), "MANUAL", event.userId(), null, null);
                return;
            }
        }
    }

    /** The lease start or end moved: the open steps of its processes move with it (requirement 062). */
    @EventListener
    void onLeaseChanged(LeaseChanged event) {
        for (ProcessView process : processes.ofObject(new Filter("RUNNING", null, null, event.leaseId(), null,
                null))) {
            Optional<ObjectFacts> facts = processes.lease(event.leaseId());
            if (facts.isEmpty()) {
                continue;
            }
            for (StepView step : process.steps()) {
                LocalDate reference = switch (step.referenceKind()) {
                    case "LEASE_START" -> facts.get().leaseStart();
                    case "LEASE_END" -> facts.get().leaseEnd();
                    default -> null;
                };
                if (reference == null || !step.open()) {
                    continue;
                }
                LocalDate due = reference.plusDays(step.offsetDays());
                if (!due.equals(step.dueDate())) {
                    processes.setStepDue(step.id(), due);
                    tasks.move(step.id(), due);
                    processes.setReferenceDate(process.id(), reference);
                }
            }
        }
    }

    // Sales (requirement 063)

    /** The dates of a sale changed: the open steps that count from them move, and their tasks too. */
    void onSaleChanged(long saleId) {
        Optional<ObjectFacts> facts = processes.sale(saleId);
        if (facts.isEmpty()) {
            return;
        }
        for (ProcessView process : processes.ofObject(new Filter("RUNNING", null, null, null, null, null, saleId))) {
            for (StepView step : process.steps()) {
                LocalDate reference = switch (step.referenceKind()) {
                    case "TRANSFER", "CONTRACT_DATE", "LAND_REGISTER" -> derived(step.referenceKind(), facts.get(),
                            today());
                    default -> null;
                };
                if (reference == null || !step.open()) {
                    continue;
                }
                LocalDate due = reference.plusDays(step.offsetDays());
                if (!due.equals(step.dueDate())) {
                    processes.setStepDue(step.id(), due);
                    tasks.move(step.id(), due);
                }
            }
        }
    }

    // Schedules

    @Transactional(readOnly = true)
    List<Schedule> schedules(long propertyId) {
        return processes.schedules(propertyId);
    }

    Schedule addSchedule(long propertyId, String templateCode, LocalDate firstDate, int intervalMonths) {
        ProcessTemplate template = templates.get(templateCode);
        if (!"PROPERTY".equals(template.objectType())) {
            throw new ConflictException(ProblemCodes.PROCESS_OBJECT_MISMATCH,
                    "Only processes of a property can be scheduled.");
        }
        facts(new ObjectRef("PROPERTY", propertyId));
        long id;
        try {
            id = processes.insertSchedule(propertyId, templateCode, firstDate, intervalMonths);
        } catch (DuplicateKeyException _) {
            throw new ConflictException(ProblemCodes.PROCESS_ALREADY_RUNNING,
                    "The template is already scheduled for the property.");
        }
        return processes.schedules(propertyId).stream().filter(s -> s.id() == id).findFirst().orElseThrow();
    }

    void deleteSchedule(long propertyId, long scheduleId) {
        if (processes.schedules(propertyId).stream().noneMatch(s -> s.id() == scheduleId)
                || !processes.deleteSchedule(scheduleId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    /**
     * The schedules whose next date is at most 30 days ahead (decision 185); a date in the past starts at once. The
     * nightly job starts each by itself.
     */
    @Transactional(readOnly = true)
    List<Long> dueScheduleIds() {
        LocalDate today = today();
        return processes.schedules(null).stream()
                .filter(s -> s.active() && !next(s).minusDays(Schedules.LEAD_DAYS).isAfter(today))
                .map(Schedule::id).toList();
    }

    /** Starts the process of a due schedule; returns 1, or 0 while the one of the last date is still running. */
    int startScheduled(long scheduleId) {
        Schedule schedule = processes.schedules(null).stream().filter(s -> s.id() == scheduleId).findFirst()
                .orElse(null);
        if (schedule == null) {
            return 0;
        }
        LocalDate next = next(schedule);
        try {
            start(schedule.templateCode(), new ObjectRef("PROPERTY", schedule.propertyId()), next, null,
                    schedule.id());
        } catch (ConflictException e) {
            // Still running from the last date: the next one starts when it is done.
            LOG.info("Scheduled process {} not started: {}", schedule.id(), e.getMessage());
            return 0;
        }
        processes.setLastStartedFor(schedule.id(), next);
        return 1;
    }

    private static LocalDate next(Schedule schedule) {
        return Schedules.next(schedule.firstDate(), schedule.intervalMonths(), schedule.lastStartedFor());
    }

    // Rules

    private StepView openStep(long processId, long stepId) {
        ProcessView process = get(processId);
        if (!"RUNNING".equals(process.status())) {
            throw new ConflictException(ProblemCodes.PROCESS_STEP_CLOSED, "The process is not running.");
        }
        return process.steps().stream().filter(s -> s.id() == stepId).findFirst()
                .filter(StepView::open)
                .orElseThrow(() -> new ConflictException(ProblemCodes.PROCESS_STEP_CLOSED, "The step is finished."));
    }

    private void done(ProcessView process, StepView step, String completion, Long userId, String resultType,
            Long resultId) {
        Instant now = clock.instant();
        processes.setStep(step.id(), "DONE", completion, userId, now, null, resultType, resultId);
        tasks.close(step.id(), true, userId);
        advance(process.id());
    }

    /** Opens waiting steps whose previous step is finished; finishes the process when nothing is open. */
    private void advance(long processId) {
        ProcessView process = get(processId);
        List<StepView> steps = process.steps();
        for (int i = 1; i < steps.size(); i++) {
            StepView step = steps.get(i);
            StepView previous = steps.get(i - 1);
            if ("WAITING".equals(step.status()) && !previous.open()) {
                processes.openStep(step.id());
                openTask(process, step);
            }
        }
        // A step opened just now still counts as WAITING in this list, so the next one waits for it.
        if (get(processId).steps().stream().noneMatch(StepView::open)) {
            processes.finish(processId, "DONE", clock.instant(), null);
        }
    }

    private void openTask(ProcessView process, StepView step) {
        // Requirement 222 (L15): a user deactivated while the step waited is replaced as for generated tasks.
        Long assignee = "NONE".equals(step.assigneeRule()) ? null
                : tasks.assignee(step.assigneeId(), process.propertyId());
        if (!Objects.equals(assignee, step.assigneeId())) {
            processes.setStepAssignee(step.id(), step.assigneeRule(), assignee);
        }
        long taskId = tasks.open(step.id(), step.title(), step.dueDate(), assignee, process.propertyId(),
                process.unitId(), process.leaseId(), process.ticketId());
        processes.setStepTask(step.id(), taskId);
    }
}
