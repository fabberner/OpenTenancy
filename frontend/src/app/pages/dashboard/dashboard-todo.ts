import { DashboardResponse, DeadlineResponse } from '../../api';

/** How soon something on the overview needs attention (requirement 172): the colour of its dot. */
export type TodoLevel = 'urgent' | 'soon' | 'review';

/** One row of "To do": a count with its text, its area and the list it opens. */
export interface TodoItem {
  readonly key: TodoKey;
  readonly count: number;
  readonly level: TodoLevel;
  /** The area in the navigation (nav.<area>). */
  readonly area: 'tasks' | 'tickets' | 'accounting' | 'requests' | 'documents';
  readonly link: string;
  readonly query?: Record<string, string>;
}

export type TodoKey =
  | 'myTasks'
  | 'urgentTickets'
  | 'overdueTasks'
  | 'dunningDrafts'
  | 'payments'
  | 'requests'
  | 'documentInbox'
  | 'newTickets'
  | 'unassignedTasks';

/** What the user may work on (decision 461): only those rows are shown. */
export interface TodoPermissions {
  readonly tickets: boolean;
  readonly tasks: boolean;
  readonly accounting: boolean;
  readonly requests: boolean;
  readonly documentInbox: boolean;
}

/** Counts that come from the navigation badges rather than the dashboard figures. */
export interface TodoCounts {
  readonly openRequests: number;
  readonly documentInbox: number;
}

/**
 * The rows of "To do" by urgency (requirement 172, decisions 459–462): my due tasks first, then urgent tickets and
 * overdue tasks; dunning drafts, payments and requests; last what is only to be looked at. Rows with 0 are left out.
 */
export function todoItems(
  d: DashboardResponse,
  counts: TodoCounts,
  may: TodoPermissions,
  withProperty: (params?: Record<string, string>) => Record<string, string>,
): TodoItem[] {
  const all: (TodoItem & { allowed: boolean })[] = [
    {
      key: 'myTasks',
      count: d.tasks.dueForMe,
      area: 'tasks',
      level: 'urgent',
      link: '/tasks',
      query: { scope: 'MINE', due: 'OVERDUE' },
      allowed: may.tasks,
    },
    {
      key: 'urgentTickets',
      count: d.tickets.urgent,
      area: 'tickets',
      level: 'urgent',
      link: '/tickets',
      query: withProperty({ priority: 'URGENT' }),
      allowed: may.tickets,
    },
    {
      key: 'overdueTasks',
      count: d.tasks.overdue,
      area: 'tasks',
      level: 'urgent',
      link: '/tasks',
      query: { due: 'OVERDUE' },
      allowed: may.tasks,
    },
    {
      key: 'dunningDrafts',
      count: d.openItems.dunningDrafts,
      area: 'accounting',
      level: 'soon',
      link: '/accounting/dunning',
      allowed: may.accounting,
    },
    {
      key: 'payments',
      count: d.openItems.paymentsToCheck,
      area: 'accounting',
      level: 'soon',
      link: '/accounting',
      allowed: may.accounting,
    },
    {
      key: 'requests',
      count: counts.openRequests,
      area: 'requests',
      level: 'soon',
      link: '/requests',
      allowed: may.requests,
    },
    {
      key: 'documentInbox',
      count: counts.documentInbox,
      area: 'documents',
      level: 'review',
      link: '/documents',
      query: { tab: 'inbox' },
      allowed: may.documentInbox,
    },
    {
      key: 'newTickets',
      count: d.tickets.openByStatus['NEW'] ?? 0,
      area: 'tickets',
      level: 'review',
      link: '/tickets',
      query: withProperty({ status: 'NEW' }),
      allowed: may.tickets,
    },
    {
      key: 'unassignedTasks',
      count: d.tasks.unassigned,
      area: 'tasks',
      level: 'review',
      link: '/tasks',
      query: { scope: 'UNASSIGNED' },
      allowed: may.tasks,
    },
  ];
  return all
    .filter((item) => item.allowed && item.count > 0)
    .map((item): TodoItem => ({
      key: item.key,
      count: item.count,
      level: item.level,
      area: item.area,
      link: item.link,
      ...(item.query ? { query: item.query } : {}),
    }));
}

/** Rows that need attention today (urgent and soon), for the line under the heading. */
export function attentionCount(items: readonly TodoItem[]): number {
  return items.filter((item) => item.level !== 'review').length;
}

/** A deadline row: one deadline, or several of the same kind on the same day (decision 462). */
export interface DeadlineRow {
  readonly kind: DeadlineResponse['kind'];
  readonly deadlines: readonly DeadlineResponse[];
}

/** The deadlines of one day. */
export interface DeadlineDay {
  readonly date: string;
  readonly rows: readonly DeadlineRow[];
}

/** Kinds that are summed up when several fall on the same day: statements of one year, lease ends. */
function groupKey(d: DeadlineResponse): string | null {
  switch (d.kind) {
    case 'STATEMENT':
      return `STATEMENT:${d.subject ?? ''}`;
    case 'LEASE_END':
      return 'LEASE_END';
    default:
      return null;
  }
}

/** Groups the deadlines (sorted by date) by day and sums up statements of one year and lease ends of one day. */
export function deadlineDays(deadlines: readonly DeadlineResponse[]): DeadlineDay[] {
  const days: {
    date: string;
    rows: { kind: DeadlineResponse['kind']; deadlines: DeadlineResponse[] }[];
  }[] = [];
  for (const deadline of deadlines) {
    let day = days.at(-1);
    if (day?.date !== deadline.date) {
      day = { date: deadline.date, rows: [] };
      days.push(day);
    }
    const key = groupKey(deadline);
    const row = key ? day.rows.find((r) => groupKey(r.deadlines[0]) === key) : undefined;
    if (row) {
      row.deadlines.push(deadline);
    } else {
      day.rows.push({ kind: deadline.kind, deadlines: [deadline] });
    }
  }
  return days;
}

/** Morning until 11, day until 18, then evening; the hour in Europe/Berlin. */
export function greetingKey(now: Date): 'morning' | 'day' | 'evening' {
  const hour = Number(
    new Intl.DateTimeFormat('en-GB', {
      hour: '2-digit',
      hourCycle: 'h23',
      timeZone: 'Europe/Berlin',
    }).format(now),
  );
  if (hour >= 4 && hour < 11) {
    return 'morning';
  }
  return hour >= 11 && hour < 18 ? 'day' : 'evening';
}

/** The first name for the greeting: the first word of the display name; a login name (with a dot) is not used. */
export function firstName(displayName: string | null): string | null {
  const first = displayName?.trim().split(/\s+/)[0];
  return first && !first.includes('.') && !first.includes('@') ? first : null;
}
