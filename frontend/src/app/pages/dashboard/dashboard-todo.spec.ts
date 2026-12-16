import { DashboardResponse, DeadlineResponse } from '../../api';
import {
  TodoPermissions,
  attentionCount,
  deadlineDays,
  firstName,
  greetingKey,
  todoItems,
} from './dashboard-todo';

const figures: DashboardResponse = {
  vacancy: {
    residentialUnits: 10,
    residentialVacant: 3,
    commercialUnits: 3,
    commercialVacant: 0,
    otherUnits: 3,
    otherVacant: 1,
    totalArea: 1819.35,
    vacantArea: 264.3,
    vacancyRate: 14.5,
    lostBaseRent: 610,
    vacantUnits: [],
  },
  openItems: { overdueTotal: 11680, leasesInArrears: 3, dunningDrafts: 3, paymentsToCheck: 1 },
  tickets: { openByStatus: { NEW: 7, IN_PROGRESS: 1, WAITING: 0 }, urgent: 1 },
  tasks: { dueForMe: 0, overdue: 13, unassigned: 7 },
  deadlines: [],
};

const everything: TodoPermissions = {
  tickets: true,
  tasks: true,
  accounting: true,
  requests: true,
  documentInbox: true,
};
const noFilter = (params: Record<string, string> = {}) => params;

describe('todoItems (requirement 172)', () => {
  it('orders by urgency and leaves out rows with 0', () => {
    const items = todoItems(figures, { openRequests: 2, documentInbox: 0 }, everything, noFilter);

    // Demo data of organization A: my due tasks (0) and the Paperless inbox (0) are left out.
    expect(items.map((i) => `${i.level}:${i.key}:${i.count}`)).toEqual([
      'urgent:urgentTickets:1',
      'urgent:overdueTasks:13',
      'soon:dunningDrafts:3',
      'soon:payments:1',
      'soon:requests:2',
      'review:newTickets:7',
      'review:unassignedTasks:7',
    ]);
    // Urgent and soon need attention today: 2 + 3.
    expect(attentionCount(items)).toBe(5);
  });

  it('puts my due tasks first', () => {
    const items = todoItems(
      { ...figures, tasks: { dueForMe: 2, overdue: 13, unassigned: 7 } },
      { openRequests: 0, documentInbox: 4 },
      everything,
      noFilter,
    );

    expect(items[0]).toMatchObject({
      key: 'myTasks',
      count: 2,
      link: '/tasks',
      query: { scope: 'MINE', due: 'OVERDUE' },
    });
    expect(items.find((i) => i.key === 'documentInbox')).toMatchObject({
      level: 'review',
      link: '/documents',
      query: { tab: 'inbox' },
    });
  });

  it('shows only what the user may work on (decision 461)', () => {
    // An accountant: tasks, accounting and the inbox, but no tickets and no requests.
    const items = todoItems(
      figures,
      { openRequests: 2, documentInbox: 1 },
      { tickets: false, tasks: true, accounting: true, requests: false, documentInbox: true },
      noFilter,
    );

    expect(items.map((i) => i.key)).toEqual([
      'overdueTasks',
      'dunningDrafts',
      'payments',
      'documentInbox',
      'unassignedTasks',
    ]);
  });

  it('keeps the property filter on the ticket links', () => {
    const items = todoItems(
      figures,
      { openRequests: 0, documentInbox: 0 },
      everything,
      (p = {}) => ({
        ...p,
        propertyId: '7',
      }),
    );

    expect(items.find((i) => i.key === 'urgentTickets')?.query).toEqual({
      priority: 'URGENT',
      propertyId: '7',
    });
    expect(items.find((i) => i.key === 'newTickets')?.query).toEqual({
      status: 'NEW',
      propertyId: '7',
    });
  });

  it('is empty when nothing is open', () => {
    const items = todoItems(
      {
        ...figures,
        openItems: { ...figures.openItems, dunningDrafts: 0, paymentsToCheck: 0 },
        tickets: { openByStatus: {}, urgent: 0 },
        tasks: { dueForMe: 0, overdue: 0, unassigned: 0 },
      },
      { openRequests: 0, documentInbox: 0 },
      everything,
      noFilter,
    );

    expect(items).toEqual([]);
    expect(attentionCount(items)).toBe(0);
  });
});

describe('deadlineDays (decision 462)', () => {
  const statement = (propertyName: string, subject = '2025'): DeadlineResponse => ({
    date: '2026-12-31',
    kind: 'STATEMENT',
    subject,
    propertyName,
  });

  it('groups by day and sums up statements of one year and lease ends of one day', () => {
    // The demo deadlines of organization A.
    const days = deadlineDays([
      {
        date: '2026-12-08',
        kind: 'TASK',
        title: 'Hausmeister wegen Winterdienst anrufen',
        taskId: 1,
      },
      {
        date: '2026-12-20',
        kind: 'TASK',
        taskKind: 'MAINTENANCE',
        subject: 'Rauchwarnmelder',
        taskId: 10,
      },
      statement('Ahornweg 5'),
      statement('Altbau Gartenstraße'),
      statement('Geschäftshaus am Markt'),
      statement('Wohnanlage Lindenhof'),
      { date: '2026-12-31', kind: 'LEASE_END', leaseId: 3, leaseReference: 'M-000003' },
      { date: '2026-12-31', kind: 'LEASE_END', leaseId: 4, leaseReference: 'M-000004' },
    ]);

    expect(days.map((d) => d.date)).toEqual(['2026-12-08', '2026-12-20', '2026-12-31']);
    expect(days[2].rows.map((r) => `${r.kind}:${r.deadlines.length}`)).toEqual([
      'STATEMENT:4',
      'LEASE_END:2',
    ]);
  });

  it('keeps statements of different years and tasks apart', () => {
    const days = deadlineDays([
      statement('Ahornweg 5', '2024'),
      statement('Lindenhof', '2025'),
      { date: '2026-12-31', kind: 'TASK', title: 'A', taskId: 1 },
      { date: '2026-12-31', kind: 'TASK', title: 'B', taskId: 2 },
    ]);

    expect(days).toHaveLength(1);
    expect(days[0].rows.map((r) => r.deadlines.length)).toEqual([1, 1, 1, 1]);
  });
});

describe('greeting', () => {
  it('says morning, day or evening by the hour in Berlin', () => {
    // 6 Dec is winter time: Berlin = UTC + 1.
    expect(greetingKey(new Date('2026-12-06T06:30:00Z'))).toBe('morning');
    expect(greetingKey(new Date('2026-12-06T10:00:00Z'))).toBe('day');
    expect(greetingKey(new Date('2026-12-06T16:59:00Z'))).toBe('day');
    expect(greetingKey(new Date('2026-12-06T17:00:00Z'))).toBe('evening');
    expect(greetingKey(new Date('2026-12-06T01:00:00Z'))).toBe('evening');
  });

  it('greets with the first name, never with a login name', () => {
    expect(firstName('Alice Admin')).toBe('Alice');
    expect(firstName('admin.a')).toBeNull();
    expect(firstName('alice@example.org')).toBeNull();
    expect(firstName(null)).toBeNull();
  });
});
