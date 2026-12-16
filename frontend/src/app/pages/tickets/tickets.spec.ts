import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormGroup } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { Router, provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  getContractorOrder,
  TicketEventResponse,
  TicketResponse,
  commentTicket,
  createTicket,
  getProperty,
  getTicket,
  listBills,
  listComponents,
  listCostTypes,
  listProperties,
  listTicketEvents,
  listTickets,
  listUnits,
  listUsers,
  orderTicket,
  updateTicket,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { BillDialog } from '../bills/bill-dialog';
import { TicketDetailPage } from './ticket-detail-page';
import { TicketDialog } from './ticket-dialog';
import { TicketOrderDialog } from './ticket-order-dialog';
import { TicketsPage } from './tickets-page';
import { eventText, statusAction, ticketPlace } from './tickets';

const heating: TicketResponse = {
  id: 2,
  reference: 'T-000002',
  propertyId: 7,
  propertyName: 'Lindenhof',
  propertyArchived: false,
  buildingId: 11,
  buildingName: 'Haus A',
  componentId: 3,
  componentName: 'Gas-Brennwertkessel',
  title: 'Heizung ausgefallen',
  description: 'Kalte Heizkörper',
  priority: 'URGENT',
  status: 'IN_PROGRESS',
  nextStatuses: ['WAITING', 'DONE', 'CANCELLED'],
  reportedAt: '2026-11-18',
  vendorContactId: 20,
  vendorName: 'Heizungsbau Krüger GmbH',
  costLimit: 800,
  orderedAt: '2026-11-18T10:00:00Z',
  billCount: 1,
  billTotal: 238,
  source: 'STAFF',
  version: 3,
};
const events: TicketEventResponse[] = [
  {
    id: 3,
    type: 'STATUS',
    oldValue: 'NEW',
    newValue: 'IN_PROGRESS',
    createdAt: '2026-11-18T10:00:00Z',
    authorName: 'Mia Manager',
    visibleToReporter: false,
    fromPortal: false,
  },
  {
    id: 2,
    type: 'ORDERED',
    newValue: '800.00',
    text: 'Schlüssel im Büro',
    createdAt: '2026-11-18T10:00:00Z',
    visibleToReporter: false,
    fromPortal: false,
  },
  {
    id: 1,
    type: 'CREATED',
    createdAt: '2026-11-18T09:00:00Z',
    visibleToReporter: false,
    fromPortal: false,
  },
];
const feedback = { saved: vi.fn(), failed: vi.fn() };

async function setup<T>(component: Type<T>, providers: unknown[]) {
  await TestBed.configureTestingModule({
    imports: [component, translocoTesting()],
    providers: [
      provideRouter([]),
      { provide: SaveFeedback, useValue: feedback },
      { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ...(providers as never[]),
    ],
  }).compileComponents();
  return TestBed.createComponent(component);
}

function click(element: HTMLElement, testId: string): void {
  element.querySelector<HTMLElement>(`[data-testid="${testId}"]`)!.click();
}

describe('ticket helpers', () => {
  it('describe the place and the history', () => {
    expect(ticketPlace(heating)).toBe('Haus A · Gas-Brennwertkessel');
    expect(ticketPlace({ ...heating, unitName: 'WE 01', componentName: undefined })).toBe('WE 01');
    const format = { status: (s: string) => `<${s}>`, money: (a: number) => `${a.toFixed(2)} €` };
    expect(eventText(events[0], format)).toEqual({
      key: 'tickets.events.STATUS',
      params: { old: '<NEW>', new: '<IN_PROGRESS>' },
    });
    expect(eventText(events[1], format)).toEqual({
      key: 'tickets.events.ORDEREDWithLimit',
      params: { old: '', new: '800.00 €' },
    });
    expect(
      eventText(
        {
          id: 4,
          type: 'VENDOR',
          oldValue: 'X',
          createdAt: '',
          visibleToReporter: false,
          fromPortal: false,
        },
        format,
      ).key,
    ).toBe('tickets.events.VENDORRemoved');
  });

  it('reopen closed tickets', () => {
    expect(statusAction(heating, 'DONE')).toBe('DONE');
    expect(statusAction({ ...heating, status: 'DONE' }, 'IN_PROGRESS')).toBe('REOPEN');
  });
});

describe('TicketsPage', () => {
  it('lists open tickets first and filters by status', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listTickets
            ? { items: [heating], page: 0, size: 20, totalItems: 1 }
            : { items: [], page: 0, size: 100, totalItems: 0 },
        ),
      ),
    };
    const fixture = await setup(TicketsPage, [
      { provide: Api, useValue: api },
      { provide: MatDialog, useValue: { open: vi.fn() } },
      { provide: CurrentUserService, useValue: { canEditMasterData: () => true } },
    ]);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;

    expect(api.invoke).toHaveBeenCalledWith(
      listTickets,
      expect.objectContaining({ page: 0, size: 20, open: true }),
    );
    expect(api.invoke).toHaveBeenCalledWith(
      listProperties,
      expect.objectContaining({ size: 100, sort: 'name' }),
    );
    const row = element.querySelector('[data-testid="ticket-2"]')!;
    expect(row.textContent).toContain('T-000002');
    expect(row.textContent).toContain('Haus A · Gas-Brennwertkessel');
    expect(row.textContent).toContain('Urgent');
    expect(row.textContent).toContain('Heizungsbau Krüger GmbH');

    // Requirement 121: the whole row opens the ticket.
    const router = TestBed.inject(Router);
    const navigate = vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
    expect(row.classList).toContain('ot-row-link');
    (row.querySelector('td:last-child') as HTMLElement).click();
    expect(String(navigate.mock.calls[0][0])).toBe('/tickets/2');

    (
      fixture.componentInstance as unknown as {
        tickets: { setFilter(name: string, values: string[]): void };
      }
    ).tickets.setFilter('status', ['WAITING']);
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(
      listTickets,
      expect.objectContaining({ page: 0, size: 20, status: 'WAITING' }),
    );
  });
});

describe('TicketsPage filters (requirement 221)', () => {
  it('filters by the assignee in list and board, kept in the URL, and shows the avatar', async () => {
    const api = {
      invoke: vi.fn((fn: unknown) =>
        Promise.resolve(
          fn === listTickets
            ? {
                items: [{ ...heating, assigneeId: 5, assigneeName: 'Mia Manager' }],
                page: 0,
                size: 20,
                totalItems: 1,
              }
            : fn === listUsers
              ? [{ id: 5, displayName: 'Mia Manager', active: true }]
              : { items: [], page: 0, size: 100, totalItems: 0 },
        ),
      ),
    };
    const fixture = await setup(TicketsPage, [
      { provide: Api, useValue: api },
      { provide: MatDialog, useValue: { open: vi.fn() } },
      {
        provide: CurrentUserService,
        useValue: { canEditMasterData: () => true, userId: () => 9 },
      },
    ]);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const assignee = element.querySelector('[data-testid="ticket-assignee-2"]')!;
    expect(assignee.textContent).toContain('Mia Manager');
    expect(assignee.querySelector('ot-avatar')).not.toBeNull();

    const page = fixture.componentInstance as unknown as {
      tickets: { setFilter(name: string, values: string[]): void };
      boardFilter(): Record<string, unknown>;
    };
    page.tickets.setFilter('assignee', ['me']);
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenLastCalledWith(
      listTickets,
      expect.objectContaining({ assigneeId: 9 }),
    );
    expect(page.boardFilter()).toEqual(expect.objectContaining({ assigneeId: 9 }));
    expect(TestBed.inject(Router).url).toContain('assignee=me');

    page.tickets.setFilter('assignee', ['none']);
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenLastCalledWith(
      listTickets,
      expect.objectContaining({ unassigned: true }),
    );
    expect(page.boardFilter()).toEqual(expect.objectContaining({ unassigned: true }));
  });
});

describe('TicketDialog', () => {
  function apiMock() {
    return {
      invoke: vi.fn((fn: unknown) => {
        switch (fn) {
          case listUsers:
            return Promise.resolve([{ id: 5, displayName: 'Mia Manager' }]);
          case listProperties:
            return Promise.resolve({ items: [{ id: 7, name: 'Lindenhof' }] });
          case getProperty:
            return Promise.resolve({ id: 7, buildings: [{ id: 11, name: 'Haus A' }] });
          case listUnits:
            return Promise.resolve([{ id: 12, name: 'WE 01' }]);
          case listComponents:
            return Promise.resolve([{ id: 3, name: 'Kessel', place: 'Haus A' }]);
          default:
            return Promise.resolve({ items: [], id: 9 });
        }
      }),
    };
  }

  it('starts from a document and links it to the new ticket (requirement 170)', async () => {
    const api = apiMock();
    const fixture = await setup(TicketDialog, [
      { provide: Api, useValue: api },
      { provide: MatDialogRef, useValue: { close: vi.fn() } },
      {
        provide: MAT_DIALOG_DATA,
        useValue: {
          propertyId: 7,
          fromDocument: {
            title: 'Mängelanzeige Fahrradkeller',
            description: 'Das Schloss klemmt.',
            reporter: { id: 30, displayName: 'Schulz, Jonas' },
            documentId: 44,
            fileName: 'Scan_0042.pdf',
            linkedTickets: ['T-000003'],
          },
        },
      },
    ]);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('[data-testid="ticket-from-document"]')?.textContent).toContain(
      'T-000003',
    );

    click(element, 'ticket-save');
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(createTicket, {
      body: expect.objectContaining({
        propertyId: 7,
        title: 'Mängelanzeige Fahrradkeller',
        description: 'Das Schloss klemmt.',
        reportedByContactId: 30,
        documentId: 44,
      }),
    });
  });

  it('records a damage report of a unit with reporter and assignee', async () => {
    const api = apiMock();
    const dialogRef = { close: vi.fn() };
    const fixture = await setup(TicketDialog, [
      { provide: Api, useValue: api },
      { provide: MatDialogRef, useValue: dialogRef },
      { provide: MAT_DIALOG_DATA, useValue: { propertyId: 7, unitId: 12 } },
    ]);
    await fixture.whenStable();
    const form = (fixture.componentInstance as unknown as { form: FormGroup }).form;

    form.patchValue({
      title: ' Wasserhahn tropft ',
      priority: 'HIGH',
      reporter: { id: 30, displayName: 'Schulz, Jonas' },
      assigneeId: 5,
      reportedAt: '2026-11-17',
    });
    click(fixture.nativeElement, 'ticket-save');
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(createTicket, {
      body: {
        propertyId: 7,
        unitId: 12,
        title: 'Wasserhahn tropft',
        priority: 'HIGH',
        reportedByContactId: 30,
        reportedAt: '2026-11-17',
        assigneeId: 5,
      },
    });
    expect(dialogRef.close).toHaveBeenCalledWith({ items: [], id: 9 });
  });

  it('keeps the cost limit and requires chosen contacts when editing', async () => {
    const api = apiMock();
    const fixture = await setup(TicketDialog, [
      { provide: Api, useValue: api },
      { provide: MatDialogRef, useValue: { close: vi.fn() } },
      { provide: MAT_DIALOG_DATA, useValue: { ticket: heating } },
    ]);
    await fixture.whenStable();
    const form = (fixture.componentInstance as unknown as { form: FormGroup }).form;

    form.patchValue({ vendor: 'Krüger' });
    click(fixture.nativeElement, 'ticket-save');
    await fixture.whenStable();
    expect(api.invoke).not.toHaveBeenCalledWith(updateTicket, expect.anything());

    form.patchValue({ vendor: { id: 20, displayName: 'Heizungsbau Krüger GmbH' } });
    click(fixture.nativeElement, 'ticket-save');
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(updateTicket, {
      id: 2,
      body: {
        propertyId: 7,
        buildingId: 11,
        componentId: 3,
        title: 'Heizung ausgefallen',
        description: 'Kalte Heizkörper',
        priority: 'URGENT',
        reportedAt: '2026-11-18',
        vendorContactId: 20,
        costLimit: 800,
        version: 3,
      },
    });
  });
});

describe('TicketOrderDialog', () => {
  it('orders the contractor with cost limit and note', async () => {
    const api = { invoke: vi.fn().mockResolvedValue({ items: [] }) };
    const fixture = await setup(TicketOrderDialog, [
      { provide: Api, useValue: api },
      { provide: MatDialogRef, useValue: { close: vi.fn() } },
      { provide: MAT_DIALOG_DATA, useValue: { ...heating, vendorContactId: undefined } },
    ]);
    await fixture.whenStable();
    const form = (fixture.componentInstance as unknown as { form: FormGroup }).form;

    click(fixture.nativeElement, 'order-save');
    await fixture.whenStable();
    expect(api.invoke).not.toHaveBeenCalledWith(orderTicket, expect.anything());

    form.patchValue({
      vendor: { id: 21, displayName: 'Sanitär Meyer GmbH' },
      costLimit: 250,
      note: ' Schlüssel beim Hausmeister ',
    });
    click(fixture.nativeElement, 'order-save');
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(orderTicket, {
      id: 2,
      body: { vendorContactId: 21, costLimit: 250, note: 'Schlüssel beim Hausmeister', version: 3 },
    });
  });

  it('refuses a cost limit above the server limit with a clear message (requirement 121)', async () => {
    const api = { invoke: vi.fn().mockResolvedValue({ items: [] }) };
    const fixture = await setup(TicketOrderDialog, [
      { provide: Api, useValue: api },
      { provide: MatDialogRef, useValue: { close: vi.fn() } },
      { provide: MAT_DIALOG_DATA, useValue: { ...heating, vendorContactId: undefined } },
    ]);
    await fixture.whenStable();
    const form = (fixture.componentInstance as unknown as { form: FormGroup }).form;
    form.patchValue({
      vendor: { id: 21, displayName: 'Sanitär Meyer GmbH' },
      costLimit: 12345678901,
    });

    click(fixture.nativeElement, 'order-save');
    await fixture.whenStable();
    expect(api.invoke).not.toHaveBeenCalledWith(orderTicket, expect.anything());
    expect(form.get('costLimit')!.errors).toEqual({ integerDigits: { max: 10 } });
  });
});

describe('TicketDetailPage', () => {
  async function render(canEdit = true) {
    const dialog = { open: vi.fn() };
    const api = {
      invoke: vi.fn((fn: unknown) => {
        switch (fn) {
          case getTicket:
            return Promise.resolve(heating);
          case listTicketEvents:
            return Promise.resolve(events);
          case listBills:
            return Promise.resolve({
              items: [
                {
                  id: 40,
                  invoiceDate: '2026-11-19',
                  invoiceNumber: 'R-77',
                  vendorName: 'Heizungsbau Krüger GmbH',
                  grossAmount: 238,
                  status: 'RECORDED',
                },
              ],
            });
          case listCostTypes:
            return Promise.resolve([]);
          case commentTicket:
            return Promise.resolve(heating);
          case getContractorOrder:
            // Requirement 184: no link sent yet.
            return Promise.resolve(undefined);
          default:
            return Promise.resolve({ items: [], page: 0, size: 20, totalItems: 0 });
        }
      }),
    };
    const fixture = await setup(TicketDetailPage, [
      { provide: Api, useValue: api },
      { provide: MatDialog, useValue: dialog },
      {
        provide: CurrentUserService,
        useValue: {
          canEditMasterData: () => canEdit,
          canEditAccounting: () => canEdit,
          canEditTasks: () => canEdit,
          canRunProcesses: () => canEdit,
          canReadAuditLog: () => false,
        },
      },
    ]);
    fixture.componentRef.setInput('id', '2');
    await fixture.whenStable();
    return { fixture, api, dialog, element: fixture.nativeElement as HTMLElement };
  }

  it('shows data, history and the bill total', async () => {
    const { element } = await render();

    expect(element.querySelector('[data-testid="ticket-heading"]')?.textContent).toContain(
      'T-000002 · Heizung ausgefallen',
    );
    expect(element.querySelector('[data-testid="ticket-status"]')?.textContent).toContain(
      'In progress',
    );
    const history = element.querySelector('[data-testid="ticket-events"]')!.textContent!;
    expect(history).toContain('Status changed from New to In progress');
    expect(history).toContain('Contractor ordered, cost limit');
    expect(history).toContain('Schlüssel im Büro');
    expect(history).toContain('Mia Manager');
    expect(element.querySelector('[data-testid="ticket-bills"]')?.textContent).toContain('R-77');
    expect(element.querySelector('[data-testid="ticket-bill-total"]')?.textContent).toContain(
      '238',
    );
  });

  it('adds comments and records the contractor invoice as bill of the ticket', async () => {
    const { fixture, api, dialog, element } = await render();
    const page = fixture.componentInstance as unknown as { comment: { setValue(v: string): void } };

    page.comment.setValue(' Monteur kommt morgen ');
    fixture.detectChanges();
    click(element, 'ticket-comment-save');
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(commentTicket, {
      id: 2,
      body: { text: 'Monteur kommt morgen', visibleToReporter: false },
    });

    dialog.open.mockReturnValue({ afterClosed: () => of(undefined) });
    click(element, 'ticket-bill-add');
    await fixture.whenStable();
    expect(dialog.open).toHaveBeenCalledWith(BillDialog, {
      data: {
        properties: [{ id: 7, name: 'Lindenhof' }],
        costTypes: [],
        ticket: { id: 2, vendor: { id: 20, displayName: 'Heizungsbau Krüger GmbH' } },
      },
    });
  });

  it('is read-only for readers', async () => {
    const { element } = await render(false);

    expect(element.querySelector('[data-testid="ticket-status-menu"]')).toBeNull();
    expect(element.querySelector('[data-testid="ticket-comment"]')).toBeNull();
    expect(element.querySelector('[data-testid="ticket-bill-add"]')).toBeNull();
  });
});
