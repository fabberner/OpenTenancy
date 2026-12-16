import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { Router, provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  ProcessTemplateResponse,
  listLeases,
  listProcessTemplates,
  listProcesses,
  listProperties,
  listUnits,
  previewProcess,
  startProcess,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { ProcessObjectDialog } from './process-object-dialog';
import { ProcessStartDialog } from './process-start-dialog';
import { ProcessesPage } from './processes-page';
import { isDisabled } from '../../../testing/disabled';

const template = (code: string, objectType: string, reference: string): ProcessTemplateResponse =>
  ({
    code,
    objectType,
    reference,
    name: code,
    shipped: true,
    changed: false,
    newerShipped: false,
    steps: [],
    version: 0,
  }) as unknown as ProcessTemplateResponse;

const steps = [
  {
    position: 0,
    title: 'Ableseaufforderung',
    dueDate: '2027-03-17',
    assignee: 'RESPONSIBLE',
    optional: false,
    waits: false,
    alreadyDone: false,
  },
];

describe('ProcessStartDialog', () => {
  const close = vi.fn();

  async function render() {
    close.mockReset();
    const api = {
      invoke: vi.fn((fn: unknown, params?: { referenceDate?: string }) => {
        switch (fn) {
          case listProcessTemplates:
            return Promise.resolve([
              template('METER_READING', 'PROPERTY', 'DATE'),
              template('OWN_CHECK', 'PROPERTY', 'DATE'),
            ]);
          case previewProcess:
            return Promise.resolve(
              params?.referenceDate
                ? { referenceDate: params.referenceDate, steps, referenceRequired: false }
                : { steps: [], referenceRequired: true },
            );
          case startProcess:
            return Promise.resolve({ id: 42 });
          default:
            return Promise.resolve(null);
        }
      }),
    };
    await TestBed.configureTestingModule({
      imports: [ProcessStartDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MatDialogRef, useValue: { close } },
        {
          provide: MAT_DIALOG_DATA,
          useValue: { object: { type: 'PROPERTY', id: 7 }, templateCode: 'METER_READING' },
        },
        { provide: SaveFeedback, useValue: { saved: vi.fn(), failed: vi.fn() } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ProcessStartDialog);
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, api, element, byTestId };
  }

  it('asks for a missing date as a required field, not as an error', async () => {
    const { byTestId, element } = await render();

    expect(element.textContent).toContain('Reading date');
    expect(byTestId('process-start-reference')!.hasAttribute('required')).toBe(true);
    expect(byTestId('process-start-reference-hint')!.textContent).toContain('Required');
    expect(byTestId('process-start-error')).toBeNull();
    expect(byTestId('process-start-preview')).toBeNull();
    expect((byTestId('process-start-save') as HTMLButtonElement).disabled).toBe(true);
  });

  it('shows the steps and starts once the date is entered', async () => {
    const { fixture, api, byTestId } = await render();
    (
      fixture.componentInstance as unknown as { referenceDate: { set(v: string): void } }
    ).referenceDate.set('2027-03-31');
    await fixture.whenStable();
    fixture.detectChanges();

    expect(byTestId('process-start-preview')!.textContent).toContain('Ableseaufforderung');
    expect(byTestId('process-start-reference-hint')!.textContent).not.toContain('Required');
    const save = byTestId('process-start-save') as HTMLButtonElement;
    expect(save.disabled).toBe(false);
    save.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(startProcess, {
      body: {
        templateCode: 'METER_READING',
        objectType: 'PROPERTY',
        objectId: 7,
        referenceDate: '2027-03-31',
        doneSteps: [],
      },
    });
    expect(close).toHaveBeenCalledWith({ id: 42 });
  });
});

describe('ProcessObjectDialog', () => {
  const close = vi.fn();

  async function render() {
    close.mockReset();
    const api = {
      invoke: vi.fn((fn: unknown) => {
        switch (fn) {
          case listLeases:
            return Promise.resolve({
              items: [
                {
                  id: 3,
                  reference: 'M-000001',
                  tenantNames: ['Schulz, Jonas'],
                  propertyName: 'Lindenhof',
                  unitNames: ['W1'],
                },
              ],
            });
          case listProperties:
            return Promise.resolve({
              items: [
                {
                  id: 7,
                  name: 'Lindenhof',
                  address: { street: 'Lindenstraße', houseNumber: '12', city: 'Berlin' },
                },
              ],
            });
          case listUnits:
            return Promise.resolve([{ id: 11, name: 'W1' }]);
          default:
            return Promise.resolve({ items: [] });
        }
      }),
    };
    await TestBed.configureTestingModule({
      imports: [ProcessObjectDialog, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MatDialogRef, useValue: { close } },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ProcessObjectDialog);
    await fixture.whenStable();
    const component = fixture.componentInstance as unknown as {
      chooseType(type: string): void;
      pick(option: { id: number; label: string }): void;
      options(): { id: number; label: string; hint?: string }[];
      unitId: { set(v: number): void };
    };
    const element = fixture.nativeElement as HTMLElement;
    const next = () =>
      element.querySelector<HTMLButtonElement>('[data-testid="process-object-next"]')!;
    return { fixture, api, component, next };
  }

  it('finds a lease and returns it', async () => {
    const { fixture, api, component, next } = await render();
    expect(api.invoke).toHaveBeenCalledWith(listLeases, { size: 10 });
    expect(component.options()[0]).toEqual({
      id: 3,
      label: 'Schulz, Jonas',
      hint: 'M-000001 · Lindenhof · W1',
    });
    expect(isDisabled(next())).toBe(true);

    component.pick(component.options()[0]);
    fixture.detectChanges();
    next().click();
    expect(close).toHaveBeenCalledWith({ type: 'LEASE', id: 3 });
  });

  it('finds a unit through its property', async () => {
    const { fixture, api, component, next } = await render();
    component.chooseType('UNIT');
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(listProperties, { size: 10 });

    component.pick(component.options()[0]);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(api.invoke).toHaveBeenCalledWith(listUnits, { propertyId: 7 });
    expect(isDisabled(next())).toBe(true);

    component.unitId.set(11);
    fixture.detectChanges();
    next().click();
    expect(close).toHaveBeenCalledWith({ type: 'UNIT', id: 11 });
  });
});

describe('ProcessesPage', () => {
  async function render(canRun: boolean) {
    const dialog = {
      open: vi
        .fn()
        .mockReturnValueOnce({ afterClosed: () => of({ type: 'LEASE', id: 3 }) })
        .mockReturnValueOnce({ afterClosed: () => of({ id: 42 }) }),
    };
    const api = {
      invoke: vi.fn((fn: unknown) => {
        switch (fn) {
          case listProcesses:
            return Promise.resolve({ items: [], page: 0, size: 20, totalItems: 0 });
          case listProcessTemplates:
            return Promise.resolve([]);
          default:
            return Promise.resolve({ items: [] });
        }
      }),
    };
    await TestBed.configureTestingModule({
      imports: [ProcessesPage, translocoTesting()],
      providers: [
        provideRouter([]),
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
        {
          provide: CurrentUserService,
          useValue: { canRunProcesses: () => canRun, userId: () => 9 },
        },
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(ProcessesPage);
    await fixture.whenStable();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, dialog, byTestId, api };
  }

  it('filters by the assignee of a step still to do, kept in the URL (requirement 221)', async () => {
    const { fixture, byTestId, api } = await render(true);
    expect(byTestId('process-assignee-filter')).not.toBeNull();
    const processes = (
      fixture.componentInstance as unknown as {
        processes: { setFilter(name: string, values: string[]): void };
      }
    ).processes;

    processes.setFilter('assignee', ['me']);
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenLastCalledWith(
      listProcesses,
      expect.objectContaining({ assigneeId: 9 }),
    );
    expect(TestBed.inject(Router).url).toContain('assignee=me');

    processes.setFilter('assignee', ['4']);
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenLastCalledWith(
      listProcesses,
      expect.objectContaining({ assigneeId: 4 }),
    );
  });

  it('starts a process for a chosen object and opens it', async () => {
    const { fixture, dialog, byTestId } = await render(true);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    expect(byTestId('process-empty-hint')!.textContent).toContain('Start process');

    byTestId('process-start')!.click();
    await fixture.whenStable();

    expect(dialog.open).toHaveBeenNthCalledWith(1, ProcessObjectDialog, expect.anything());
    expect(dialog.open).toHaveBeenNthCalledWith(
      2,
      ProcessStartDialog,
      expect.objectContaining({ data: { object: { type: 'LEASE', id: 3 } } }),
    );
    expect(navigate).toHaveBeenCalledWith(['/processes', 42]);
  });

  it('offers no start without the permission', async () => {
    const { byTestId } = await render(false);
    expect(byTestId('process-start')).toBeNull();
  });
});
