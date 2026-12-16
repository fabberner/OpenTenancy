package org.opentenancy.dashboard;

import static org.opentenancy.jooq.Tables.PROPERTY;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.opentenancy.accounting.OpenItemsQuery;
import org.opentenancy.accounting.OpenItemsQuery.OpenItems;
import org.opentenancy.accounting.StatementDeadlineQuery;
import org.opentenancy.tenancy.TenancyDeadlineQuery;
import org.opentenancy.tenancy.VacancyQuery;
import org.opentenancy.tenancy.VacancyQuery.Vacancy;
import org.opentenancy.tickets.OperationsQuery;
import org.opentenancy.tickets.OperationsQuery.Tasks;
import org.opentenancy.tickets.OperationsQuery.Tickets;
import org.jooq.DSLContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Composes the dashboard (requirement 021, decisions 68 and 69): vacancy, open items, payments to check, tickets,
 * tasks and the deadlines of the next 60 days, optionally of one property. Calculated on request.
 */
@Service
@Transactional(readOnly = true)
class DashboardService {

    static final int DEADLINE_DAYS = 60;

    private final VacancyQuery vacancy;
    private final OpenItemsQuery openItems;
    private final OperationsQuery operations;
    private final StatementDeadlineQuery statements;
    private final TenancyDeadlineQuery tenancy;
    private final DSLContext dsl;
    private final Clock clock;

    DashboardService(VacancyQuery vacancy, OpenItemsQuery openItems, OperationsQuery operations,
            StatementDeadlineQuery statements, TenancyDeadlineQuery tenancy, DSLContext dsl, Clock clock) {
        this.vacancy = vacancy;
        this.openItems = openItems;
        this.operations = operations;
        this.statements = statements;
        this.tenancy = tenancy;
        this.dsl = dsl;
        this.clock = clock;
    }

    enum DeadlineKind {
        TASK,
        STATEMENT,
        LEASE_END,
        CONSENT
    }

    /** One entry of the deadline list; the IDs say where it links to. */
    record Deadline(LocalDate date, DeadlineKind kind, String title, String taskKind, String subject, Long taskId,
            Long propertyId, String propertyName, Long leaseId, String leaseReference) {
    }

    record Dashboard(Vacancy vacancy, OpenItems openItems, Tickets tickets, Tasks tasks, List<Deadline> deadlines) {
    }

    Dashboard dashboard(Long propertyId, long userId) {
        LocalDate today = LocalDate.now(clock);
        return new Dashboard(vacancy.today(propertyId), openItems.summary(propertyId),
                operations.tickets(propertyId), operations.tasks(propertyId, userId),
                deadlines(propertyId, today, today.plusDays(DEADLINE_DAYS)));
    }

    /** Tasks, statement deadlines, lease ends and consent deadlines from today to {@code until}, by date. */
    List<Deadline> deadlines(Long propertyId, LocalDate today, LocalDate until) {
        Map<Long, String> names = dsl.select(PROPERTY.ID, PROPERTY.NAME).from(PROPERTY)
                .fetchMap(PROPERTY.ID, PROPERTY.NAME);
        List<Deadline> deadlines = new ArrayList<>();
        operations.deadlines(propertyId, until).forEach(t -> deadlines.add(new Deadline(t.dueDate(),
                DeadlineKind.TASK, t.title(), t.kind(), t.subject(), t.taskId(), t.propertyId(), t.propertyName(),
                t.leaseId(), t.leaseReference())));
        statements.deadlines().stream()
                .filter(s -> !s.done() && within(s.deadline(), today, until) && matches(propertyId, s.propertyId()))
                .forEach(s -> deadlines.add(new Deadline(s.deadline(), DeadlineKind.STATEMENT, null, null,
                        String.valueOf(s.periodFrom().getYear()), null, s.propertyId(), s.propertyName(), null,
                        null)));
        tenancy.leaseEnds().stream()
                .filter(l -> within(l.endDate(), today, until) && matches(propertyId, l.propertyId()))
                .forEach(l -> deadlines.add(new Deadline(l.endDate(), DeadlineKind.LEASE_END, null, null, null,
                        null, l.propertyId(), names.get(l.propertyId()), l.leaseId(), l.reference())));
        tenancy.consentDeadlines().stream()
                .filter(c -> within(c.deadline(), today, until) && matches(propertyId, c.propertyId()))
                .forEach(c -> deadlines.add(new Deadline(c.deadline(), DeadlineKind.CONSENT, null, null, null, null,
                        c.propertyId(), names.get(c.propertyId()), c.leaseId(), c.reference())));
        deadlines.sort(Comparator.comparing(Deadline::date).thenComparing(Deadline::kind));
        return deadlines;
    }

    private static boolean within(LocalDate date, LocalDate from, LocalDate until) {
        return date != null && !date.isBefore(from) && !date.isAfter(until);
    }

    private static boolean matches(Long propertyId, long actual) {
        return propertyId == null || propertyId == actual;
    }
}
