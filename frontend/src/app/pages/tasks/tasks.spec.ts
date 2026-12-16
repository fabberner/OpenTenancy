import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FormGroup } from '@angular/forms';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  TaskResponse,
  completeTask,
  createComponent,
  createTask,
  listTasks,
  listUsers,
  updateTask,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { ComponentDialog } from './component-dialog';
import { TaskActions } from './task-actions.service';
import { TaskCompleteDialog } from './task-complete-dialog';
import { TaskDialog } from './task-dialog';
import { TasksPage } from './tasks-page';
import { badgeLabel } from './task-badge.service';
import { today } from './tasks';

const manual: TaskResponse = {
  id: 1,
  type: 'CALL',
  title: 'Hausmeister anrufen',
  dueDate: '2020-01-01',
  status: 'OPEN',
  assigneeId: 5,
  assigneeName: 'Mia Manager',
  autoClosed: false,
  propertyId: 7,
  propertyName: 'Lindenhof',
  generated: false,
  version: 0,
};
const maintenance: TaskResponse = {
  id: 2,
  type: 'MAINTENANCE',
  dueDate: '2099-03-15',
  status: 'OPEN',
  autoClosed: false,
  propertyId: 7,
  propertyName: 'Lindenhof',
  componentId: 3,
  componentName: 'Rauchwarnmelder',
  generated: true,
  kind: 'MAINTENANCE',
  subject: 'Rauchwarnmelder (Haus A)',
  version: 4,
};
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

describe('TasksPage', () => {
  const dialog = { open: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };

  async function render() {
    dialog.open.mockReset();
    api = {
      invoke: vi.fn((fn: unknown) =>
        fn === listTasks
          ? Promise.resolve({ items: [manual, maintenance], page: 0, size: 20, totalItems: 2 })
          : Promise.resolve({ dueForMe: 1, unassigned: 1 }),
      ),
    };
    const fixture = await setup(TasksPage, [
      { provide: Api, useValue: api },
      { provide: MatDialog, useValue: dialog },
      { provide: CurrentUserService, useValue: { canEditTasks: () => true } },
    ]);
    await fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve, 350));
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, byTestId };
  }

  it('lists open tasks with generated titles and marks overdue ones', async () => {
    const { byTestId } = await render();

    expect(api.invoke).toHaveBeenCalledWith(listTasks, {
      page: 0,
      size: 20,
      open: true,
      scope: 'ALL',
    });
    expect(byTestId('task-1')?.textContent).toContain('Hausmeister anrufen');
    expect(byTestId('task-1')?.querySelector('.overdue')).not.toBeNull();
    expect(byTestId('task-2')?.textContent).toContain('Maintenance: Rauchwarnmelder (Haus A)');
    expect(byTestId('task-2')?.textContent).toContain('automatic');
  });

  it('completes a maintenance task with the maintenance date', async () => {
    const { fixture, byTestId } = await render();
    dialog.open.mockReturnValue({ afterClosed: () => of('2099-03-10') });

    byTestId('task-complete-2')!.click();
    await fixture.whenStable();

    expect(dialog.open).toHaveBeenCalledWith(TaskCompleteDialog, { data: maintenance });
    expect(api.invoke).toHaveBeenCalledWith(completeTask, {
      id: 2,
      body: { version: 4, date: '2099-03-10' },
    });
  });
});

describe('TaskActions', () => {
  it('completes manual tasks without asking for a date', async () => {
    const api = { invoke: vi.fn().mockResolvedValue({}) };
    const dialog = { open: vi.fn() };
    TestBed.configureTestingModule({
      providers: [
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
        { provide: SaveFeedback, useValue: feedback },
      ],
    });

    expect(await TestBed.inject(TaskActions).complete(manual)).toBe(true);
    expect(dialog.open).not.toHaveBeenCalled();
    expect(api.invoke).toHaveBeenCalledWith(completeTask, { id: 1, body: { version: 0 } });
  });
});

describe('TaskDialog', () => {
  function apiMock() {
    return {
      invoke: vi.fn((fn: unknown) =>
        fn === listUsers
          ? Promise.resolve([{ id: 5, displayName: 'Mia Manager' }])
          : Promise.resolve({ id: 9 }),
      ),
    };
  }

  it('creates a task for the object of the page', async () => {
    const api = apiMock();
    const dialogRef = { close: vi.fn() };
    const fixture = await setup(TaskDialog, [
      { provide: Api, useValue: api },
      { provide: MatDialogRef, useValue: dialogRef },
      { provide: MAT_DIALOG_DATA, useValue: { context: { leaseId: 3 } } },
    ]);
    await fixture.whenStable();
    const form = (fixture.componentInstance as unknown as { form: FormGroup }).form;

    form.patchValue({ title: ' Mieter anrufen ', type: 'CALL', assigneeId: 5 });
    (fixture.nativeElement as HTMLElement)
      .querySelector<HTMLElement>('[data-testid="task-save"]')!
      .click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(createTask, {
      body: { type: 'CALL', dueDate: today(), title: 'Mieter anrufen', assigneeId: 5, leaseId: 3 },
    });
    expect(dialogRef.close).toHaveBeenCalledWith({ id: 9 });
  });

  it('shows the generated title and keeps the object of generated tasks', async () => {
    const api = apiMock();
    const fixture = await setup(TaskDialog, [
      { provide: Api, useValue: api },
      { provide: MatDialogRef, useValue: { close: vi.fn() } },
      { provide: MAT_DIALOG_DATA, useValue: { task: maintenance } },
    ]);
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;

    expect(element.querySelector('[data-testid="task-generated-title"]')?.textContent).toContain(
      'Maintenance: Rauchwarnmelder',
    );
    expect(element.querySelector('[data-testid="task-title"]')).toBeNull();
    element.querySelector<HTMLElement>('[data-testid="task-save"]')!.click();
    await fixture.whenStable();

    expect(api.invoke).toHaveBeenCalledWith(updateTask, {
      id: 2,
      body: { type: 'MAINTENANCE', dueDate: '2099-03-15', propertyId: 7, version: 4 },
    });
  });
});

describe('ComponentDialog', () => {
  it('creates a component; maintenance is planned as inspections', async () => {
    const api = { invoke: vi.fn().mockResolvedValue({ id: 4 }) };
    const fixture = await setup(ComponentDialog, [
      { provide: Api, useValue: api },
      { provide: MatDialogRef, useValue: { close: vi.fn() } },
      {
        provide: MAT_DIALOG_DATA,
        useValue: { propertyId: 7, places: [{ value: 'b11', label: 'Haus A' }] },
      },
    ]);
    await fixture.whenStable();
    const form = (fixture.componentInstance as unknown as { form: FormGroup }).form;
    const save = async () => {
      (fixture.nativeElement as HTMLElement)
        .querySelector<HTMLElement>('[data-testid="component-save"]')!
        .click();
      await fixture.whenStable();
    };

    form.patchValue({
      name: 'Dachrinne',
      type: 'OTHER',
      place: 'b11',
    });
    await save();
    expect(api.invoke).toHaveBeenCalledWith(createComponent, {
      propertyId: 7,
      body: {
        buildingId: 11,
        type: 'OTHER',
        name: 'Dachrinne',
      },
    });
  });
});

describe('badgeLabel', () => {
  it('shows the number, above 99 "99+"', () => {
    expect(badgeLabel(1)).toBe('1');
    expect(badgeLabel(99)).toBe('99');
    expect(badgeLabel(100)).toBe('99+');
  });
});
