import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import {
  Api,
  ProcessResponse,
  ProcessStepResponse,
  ProcessTemplateResponse,
  completeProcessStep,
  getProcessTemplate,
  listProcesses,
  listUsers,
  saveProcessTemplate,
  skipProcessStep,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatDate } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { LetterActions } from '../letters/letter-actions.service';
import { ProcessTemplatePage } from '../settings/process-template-page';
import { ProcessSection } from './process-section';
import { ACTION_KINDS, addDays, objectFilter, overdue, progress, stepAction } from './processes';

const feedback = { saved: vi.fn(), failed: vi.fn() };

function step(position: number, patch: Partial<ProcessStepResponse> = {}): ProcessStepResponse {
  return {
    id: 100 + position,
    position,
    title: `Step ${position + 1}`,
    dueDate: '2027-03-31',
    optional: false,
    waits: false,
    status: 'OPEN',
    ...patch,
  };
}

const termination: ProcessResponse = {
  id: 7,
  templateCode: 'TERMINATION',
  name: 'Termination and move-out',
  objectType: 'LEASE',
  propertyId: 1,
  propertyName: 'Lindenhof',
  leaseId: 3,
  leaseReference: 'MV-0003',
  referenceDate: '2027-03-31',
  status: 'RUNNING',
  startedAt: '2027-01-02T08:00:00Z',
  done: 1,
  total: 3,
  nextDue: '2027-03-01',
  steps: [
    step(0, {
      status: 'DONE',
      completion: 'AUTOMATIC',
      resultType: 'LETTER',
      completedAt: '2027-01-03T09:00:00Z',
    }),
    step(1, {
      actionKind: 'WRITE_LETTER',
      actionParam: 'APPOINTMENT',
      dueDate: '2027-03-01',
      optional: true,
    }),
    step(2, { actionKind: 'HANDOVER', actionParam: 'MOVE_OUT', status: 'WAITING', waits: true }),
  ],
};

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

function byTestId(element: HTMLElement, testId: string): HTMLElement | null {
  return element.querySelector<HTMLElement>(`[data-testid="${testId}"]`);
}

describe('process helpers', () => {
  it('link each action to its function', () => {
    expect(stepAction(termination, termination.steps[1])).toEqual({
      letter: { leaseId: 3 },
      templateCode: 'APPOINTMENT',
    });
    expect(stepAction(termination, termination.steps[2])).toEqual({
      link: ['/leases', 3],
      queryParams: { tab: 'meters' },
    });
    // Requirement 216: the keys are taken back in the key register of the property.
    expect(stepAction(termination, step(3, { actionKind: 'RETURN_KEYS' }))).toEqual({
      link: ['/properties', 1],
      queryParams: { tab: 'keys' },
    });
    expect(ACTION_KINDS['RETURN_KEYS']).toEqual([]);
    const property: ProcessResponse = {
      ...termination,
      objectType: 'PROPERTY',
      leaseId: undefined,
    };
    expect(stepAction(property, step(0, { actionKind: 'WRITE_LETTER' }))).toEqual({
      serialLetter: 1,
    });
    expect(
      stepAction(property, step(0, { actionKind: 'OPEN_PAGE', actionParam: 'property:costs' })),
    ).toEqual({ link: ['/properties', 1], queryParams: { tab: 'costs' } });
    expect(
      stepAction(property, step(0, { actionKind: 'STATEMENT_RUN', actionParam: 'create' })),
    ).toEqual({
      link: ['/accounting/statements'],
      queryParams: { propertyId: 1 },
    });
    expect(stepAction(property, step(0))).toBeNull();
  });

  it('compute progress, overdue steps, filters and deadlines', () => {
    expect(progress(termination)).toBe(33);
    expect(overdue(termination.steps[1], '2027-03-02')).toBe(true);
    expect(overdue(termination.steps[1], '2027-03-01')).toBe(false);
    expect(overdue(termination.steps[2], '2028-01-01')).toBe(false);
    expect(objectFilter({ type: 'UNIT', id: 5 })).toEqual({ unitId: 5 });
    expect(objectFilter({ type: 'PROPERTY', id: 1 })).toEqual({ propertyId: 1 });
    // 31.03.2027 − 30 days = 01.03.2027; across a leap day: 2028-02-28 + 2 = 2028-03-01.
    expect(addDays('2027-03-31', -30)).toBe('2027-03-01');
    expect(addDays('2028-02-28', 2)).toBe('2028-03-01');
  });
});

describe('ProcessSection', () => {
  async function render(canRun: boolean, suggestion: string | null = null) {
    const api = {
      invoke: vi.fn((fn: unknown) => {
        switch (fn) {
          case listProcesses:
            return Promise.resolve({ items: [termination], page: 0, size: 50, totalItems: 1 });
          case listUsers:
            return Promise.resolve([{ id: 9, displayName: 'Mara Manager' }]);
          case completeProcessStep:
          case skipProcessStep:
            return Promise.resolve({ ...termination, done: 2 });
          default:
            return Promise.resolve({ items: [] });
        }
      }),
    };
    const letters = { write: vi.fn().mockResolvedValue(true), serial: vi.fn() };
    const dialog = { open: vi.fn(() => ({ afterClosed: () => of('Not needed') })) };
    const fixture = await setup(ProcessSection, [
      { provide: Api, useValue: api },
      { provide: LetterActions, useValue: letters },
      { provide: MatDialog, useValue: dialog },
      { provide: CurrentUserService, useValue: { canRunProcesses: () => canRun } },
    ]);
    fixture.componentRef.setInput('object', { type: 'LEASE', id: 3 });
    fixture.componentRef.setInput('suggestion', suggestion);
    await fixture.whenStable();
    fixture.detectChanges();
    return { fixture, api, letters, element: fixture.nativeElement as HTMLElement };
  }

  it('shows the steps with progress and runs their actions', async () => {
    const { api, letters, element, fixture } = await render(true);
    expect(api.invoke).toHaveBeenCalledWith(listProcesses, { leaseId: 3, size: 50 });
    expect(byTestId(element, 'process-progress')!.textContent).toContain('1 of 3 steps');
    expect(byTestId(element, 'process-step-0')!.textContent).toContain('Completed automatically');
    expect(byTestId(element, 'process-step-2')!.textContent).toContain(
      'waits for the previous step',
    );
    // A waiting step has no actions yet.
    expect(byTestId(element, 'process-step-done-2')).toBeNull();

    byTestId(element, 'process-step-action-1')!.click();
    await fixture.whenStable();
    expect(letters.write).toHaveBeenCalledWith({ leaseId: 3 }, 'APPOINTMENT');

    byTestId(element, 'process-step-done-1')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(completeProcessStep, { id: 7, stepId: 101 });
    expect(feedback.saved).toHaveBeenCalled();
  });

  it('skips an optional step with a reason', async () => {
    const { api, element, fixture } = await render(true);
    const section = fixture.debugElement.query((d) => d.name === 'ot-process-steps');
    await (section.componentInstance as { skip(s: ProcessStepResponse): Promise<void> }).skip(
      termination.steps[1],
    );
    expect(api.invoke).toHaveBeenCalledWith(skipProcessStep, {
      id: 7,
      stepId: 101,
      body: { reason: 'Not needed' },
    });
    expect(element).toBeTruthy();
  });

  it('is read-only without the permission and suggests only missing processes', async () => {
    const { element } = await render(false, 'NEW_LETTING');
    expect(byTestId(element, 'process-start')).toBeNull();
    expect(byTestId(element, 'process-step-done-1')).toBeNull();
    expect(byTestId(element, 'process-suggestion')).toBeNull();

    TestBed.resetTestingModule();
    const writer = await render(true, 'NEW_LETTING');
    expect(byTestId(writer.element, 'process-suggestion')!.textContent).toContain('New letting');
    TestBed.resetTestingModule();
    const running = await render(true, 'TERMINATION');
    expect(byTestId(running.element, 'process-suggestion')).toBeNull();
  });
});

describe('ProcessTemplatePage', () => {
  const shipped: ProcessTemplateResponse = {
    code: 'SHUT_OFF_VALVES',
    objectType: 'PROPERTY',
    reference: 'DATE',
    name: 'Shut-off valves',
    shipped: true,
    changed: false,
    newerShipped: false,
    steps: [
      {
        title: 'Announce',
        offsetDays: -7,
        fromStart: false,
        optional: true,
        waits: false,
        assignee: 'RESPONSIBLE',
      },
      {
        title: 'Operate the valves',
        offsetDays: 0,
        fromStart: false,
        optional: false,
        waits: false,
        assignee: 'RESPONSIBLE',
      },
    ],
  };

  async function render(canEdit: boolean) {
    const api = {
      invoke: vi.fn((fn: unknown) => {
        switch (fn) {
          case getProcessTemplate:
            return Promise.resolve(shipped);
          case saveProcessTemplate:
            return Promise.resolve({ ...shipped, changed: true, version: 0 });
          case listUsers:
            return Promise.resolve([]);
          default:
            return Promise.resolve([]);
        }
      }),
    };
    const fixture = await setup(ProcessTemplatePage, [
      { provide: Api, useValue: api },
      { provide: MatDialog, useValue: { open: vi.fn() } },
      { provide: CurrentUserService, useValue: { canEditProcessTemplates: () => canEdit } },
    ]);
    fixture.componentRef.setInput('code', 'SHUT_OFF_VALVES');
    await fixture.whenStable();
    fixture.detectChanges();
    return { fixture, api, element: fixture.nativeElement as HTMLElement };
  }

  it('edits the steps with a deadline preview and saves an own copy', async () => {
    const { api, element, fixture } = await render(true);
    const page = fixture.componentInstance as unknown as {
      example: { set(v: string): void };
      form: { controls: { steps: { length: number } } };
      addStep(): void;
      move(e: { previousIndex: number; currentIndex: number }): void;
      save(): Promise<void>;
    };
    expect(
      element.querySelector<HTMLInputElement>('[data-testid="process-template-name"]')!.disabled,
    ).toBe(false);
    expect(
      element
        .querySelector('[data-testid="process-template-object"]')!
        .getAttribute('aria-disabled'),
    ).toBe('true');
    page.example.set('2027-06-30');
    fixture.detectChanges();
    const dues = Array.from(element.querySelectorAll('[data-testid="process-template-due"]'), (e) =>
      e.textContent!.trim(),
    );
    expect(dues).toEqual([formatDate('2027-06-23', 'en'), formatDate('2027-06-30', 'en')]);

    page.move({ previousIndex: 1, currentIndex: 0 });
    page.addStep();
    fixture.detectChanges();
    const title = element.querySelector<HTMLInputElement>('[data-testid="process-step-title-2"]')!;
    title.value = 'Record the check';
    title.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    await page.save();

    const saved = (api.invoke.mock.calls as unknown as [unknown, unknown][]).find(
      (c) => c[0] === saveProcessTemplate,
    )![1] as {
      code: string;
      body: { steps: { title: string }[]; language: string; objectType: string };
    };
    expect(saved.code).toBe('SHUT_OFF_VALVES');
    expect(saved.body.objectType).toBe('PROPERTY');
    expect(saved.body.language).toBe('en');
    expect(saved.body.steps.map((s) => s.title)).toEqual([
      'Operate the valves',
      'Announce',
      'Record the check',
    ]);
  });

  it('is read-only without the permission', async () => {
    const { element } = await render(false);
    expect(byTestId(element, 'process-template-save')).toBeNull();
    expect(byTestId(element, 'process-template-step-add')).toBeNull();
    expect(
      element.querySelector<HTMLInputElement>('[data-testid="process-template-name"]')!.disabled,
    ).toBe(true);
  });
});
