import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter } from '@angular/router';

import {
  Api,
  DashboardResponse,
  MeResponse,
  getDashboard,
  getDashboardCharts,
  finishSetup,
  getMe,
  getSetup,
  listProperties,
} from '../../api';
import { SessionService } from '../../core/auth/session.service';
import { AuthService } from '../../core/auth/auth.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { DONATION_URL } from '../../core/donation/donation';
import { TaskBadgeService } from '../tasks/task-badge.service';
import { DashboardPage } from './dashboard-page';

const figures: DashboardResponse = {
  vacancy: {
    residentialUnits: 4,
    residentialVacant: 1,
    commercialUnits: 1,
    commercialVacant: 0,
    otherUnits: 2,
    otherVacant: 1,
    totalArea: 280,
    vacantArea: 40,
    vacancyRate: 14.3,
    lostBaseRent: 500,
    vacantUnits: [
      {
        unitId: 3,
        unitName: 'WE 02',
        type: 'APARTMENT',
        propertyId: 7,
        propertyName: 'Lindenhof',
        areaSqm: 40,
        lostBaseRent: 500,
      },
    ],
  },
  openItems: { overdueTotal: 2850, leasesInArrears: 2, dunningDrafts: 1, paymentsToCheck: 3 },
  tickets: { openByStatus: { NEW: 2, IN_PROGRESS: 1, WAITING: 0 }, urgent: 1 },
  tasks: { dueForMe: 1, overdue: 2, unassigned: 4 },
  deadlines: [
    { date: '2026-11-30', kind: 'TASK', title: 'Angebot einholen', taskId: 1 },
    { date: '2026-12-10', kind: 'TASK', taskKind: 'METER_CALIBRATION', subject: 'KW-1', taskId: 2 },
    {
      date: '2026-12-31',
      kind: 'LEASE_END',
      leaseId: 5,
      leaseReference: 'M-000003',
      propertyName: 'Lindenhof',
    },
    {
      date: '2026-12-31',
      kind: 'STATEMENT',
      subject: '2025',
      propertyId: 7,
      propertyName: 'Lindenhof',
    },
  ],
};

// Requirement 068: the chart tiles of the last 12 months.
const charts = {
  vacancy: [
    { month: '2026-10', rate: 10 },
    { month: '2026-11', rate: 12.5 },
  ],
  finances: [],
  received: [
    { month: '2026-10', inTime: 900, late: 0, missing: 0 },
    { month: '2026-11', inTime: 450, late: 0, missing: 450 },
  ],
};

const MANAGER: MeResponse['permissions'] = [
  'MASTER_DATA_WRITE',
  'TASK_WRITE',
  'ACCOUNTING_WRITE',
  'REQUEST_DECIDE',
  'DOCUMENT_INBOX',
];

describe('DashboardPage', () => {
  async function render(permissions: MeResponse['permissions'] = MANAGER, data = figures) {
    localStorage.removeItem('ot.dashboard.propertyId');
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listProperties
            ? { items: [{ id: 7, name: 'Lindenhof' }] }
            : fn === getDashboardCharts
              ? charts
              : fn === getMe
                ? { userId: 1, roles: [], permissions }
                : fn === getSetup
                  ? { steps: ['ORGANIZATION', 'USERS'], completed: false }
                  : fn === finishSetup
                    ? { steps: ['ORGANIZATION', 'USERS'], completed: true }
                    : data,
        ),
      ),
    };
    await TestBed.configureTestingModule({
      imports: [DashboardPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: DONATION_URL, useValue: 'https://www.paypal.com/donate/?hosted_button_id=TEST' },
        { provide: AuthService, useValue: { displayName: () => 'Alice Admin' } },
        {
          provide: TaskBadgeService,
          useValue: { openRequests: () => 2, documentInbox: () => 0 },
        },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(DashboardPage);
    await fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve, 0));
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, api, element, byTestId };
  }

  it('shows the progress of the setup and hides it after confirming (requirement 222)', async () => {
    const { fixture, api, byTestId } = await render();
    const session = TestBed.inject(SessionService);
    expect(byTestId('setup-card')).toBeNull();
    expect(api.invoke).not.toHaveBeenCalledWith(getSetup);

    session.setSetupPending(true);
    fixture.detectChanges();
    await fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve, 0));
    fixture.detectChanges();
    expect(byTestId('setup-card-title')?.textContent).toContain('Setup: 2 of 4 steps done');

    byTestId('setup-card-hide')!.click();
    await fixture.whenStable();
    const ok = document.querySelector<HTMLElement>('[data-testid="confirm-ok"]');
    expect(document.body.textContent).toContain('Hide the setup?');
    ok!.click();
    await fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve, 0));
    fixture.detectChanges();
    expect(api.invoke).toHaveBeenCalledWith(finishSetup);
    expect(session.setupPending()).toBe(false);
    expect(byTestId('setup-card')).toBeNull();
  });

  it('shows the charts of the last 12 months, received rent without finance permission', async () => {
    // Requirement 068: without FINANCE_READ the second tile shows expected and received rent.
    const { element } = await render();

    expect(element.querySelector('[data-testid="tile-vacancy-chart"]')).not.toBeNull();
    expect(element.querySelector('[data-testid="tile-money-chart"]')?.textContent).toContain(
      'Expected and received rent',
    );
  });

  it('asks administrators and managers for a donation, not the other roles (decision 582)', async () => {
    localStorage.removeItem('ot.donation.hiddenUntil');
    const manager = await render([...MANAGER, 'DONATION_NOTICE']);
    expect(manager.byTestId('donation-notice')).not.toBeNull();

    TestBed.resetTestingModule();
    const clerk = await render(MANAGER);
    expect(clerk.byTestId('donation-notice')).toBeNull();
  });

  it('shows the key figures in one band with links to the lists', async () => {
    const { byTestId } = await render();
    const text = (id: string) => byTestId(id)?.textContent ?? '';

    expect(text('vacancy-rate')).toContain('14.3 %');
    // Apartments and commercial units, the units of the vacancy rate: 1 of 5.
    expect(text('kpi-vacancy')).toContain('1 of 5 units');
    expect(text('vacancy-residential')).toContain('1 of 4 vacant');
    expect(text('vacancy-lost-rent')).toContain('€500.00');
    expect(text('overdue-total')).toContain('€2,850.00');
    expect(text('leases-in-arrears')).toContain('2 leases in arrears');
    expect(text('tickets-open')).toBe('3');
    expect(text('tasks-overdue')).toBe('2');
    expect(byTestId('kpi-open-items')?.getAttribute('href')).toBe('/accounting/dunning');
    expect(byTestId('kpi-tasks')?.getAttribute('href')).toBe('/tasks?due=OVERDUE');
  });

  it('lists what is to do by urgency with links (requirement 172)', async () => {
    const { byTestId, element } = await render();

    const rows = Array.from(element.querySelectorAll('[data-testid^="todo-"]')).map((row) =>
      row.getAttribute('data-testid'),
    );
    expect(rows).toEqual([
      'todo-myTasks',
      'todo-urgentTickets',
      'todo-overdueTasks',
      'todo-dunningDrafts',
      'todo-payments',
      'todo-requests',
      'todo-newTickets',
      'todo-unassignedTasks',
    ]);
    expect(byTestId('todo-myTasks')?.textContent).toContain('task of yours due');
    expect(byTestId('todo-myTasks')?.getAttribute('href')).toBe('/tasks?scope=MINE&due=OVERDUE');
    expect(byTestId('todo-urgentTickets')?.getAttribute('href')).toBe('/tickets?priority=URGENT');
    expect(byTestId('todo-payments')?.textContent).toContain('payments to assign');
    expect(byTestId('todo-requests')?.getAttribute('href')).toBe('/requests');
    // My task, the urgent ticket, overdue tasks, drafts, payments, requests.
    expect(byTestId('dashboard-greeting')?.textContent).toContain('Alice');
    expect(byTestId('dashboard-greeting')?.textContent).toContain(
      '6 items need your attention today.',
    );
  });

  it('shows no "To do" to readers, and "all done" when nothing is open', async () => {
    const reader = await render(['FINANCE_READ']);
    expect(reader.byTestId('todo')).toBeNull();
    expect(reader.byTestId('figures')).not.toBeNull();
    expect(reader.byTestId('dashboard-greeting')?.textContent).not.toContain('attention');
    TestBed.resetTestingModule();

    const { byTestId } = await render(MANAGER, {
      ...figures,
      openItems: { ...figures.openItems, dunningDrafts: 0, paymentsToCheck: 0 },
      tickets: { openByStatus: {}, urgent: 0 },
      tasks: { dueForMe: 0, overdue: 0, unassigned: 0 },
    });
    // Two open requests remain (from the navigation badge).
    expect(byTestId('todo-requests')).not.toBeNull();
    expect(byTestId('todo-done')).toBeNull();
  });

  it('groups the deadlines by day', async () => {
    const { byTestId } = await render();
    const deadlines = byTestId('deadlines')!.textContent!;

    expect(deadlines).toContain('Angebot einholen');
    expect(deadlines).toContain('KW-1');
    expect(deadlines).toContain('Lease M-000003 ends');
    expect(deadlines).toContain('Utility statement 2025 due');
    expect(byTestId('deadlines')!.querySelectorAll('h3')).toHaveLength(3);
  });

  it('filters by property and remembers the choice', async () => {
    const { fixture, api, element } = await render();

    (fixture.componentInstance as unknown as { choose(id: number | null): void }).choose(7);
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(getDashboard, { propertyId: 7 });
    expect(localStorage.getItem('ot.dashboard.propertyId')).toBe('7');
    expect(element.querySelector('[data-testid="todo-urgentTickets"]')?.getAttribute('href')).toBe(
      '/tickets?priority=URGENT&propertyId=7',
    );
    expect(element.querySelector('[data-testid="kpi-tickets"]')?.getAttribute('href')).toBe(
      '/tickets?propertyId=7',
    );
  });
});
