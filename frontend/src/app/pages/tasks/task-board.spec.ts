import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { of } from 'rxjs';

import { Api, TaskResponse, changeTaskStatus, listTasks } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { translocoTesting } from '../../../testing/transloco-testing';
import { TaskBoard } from './task-board';
import { TaskCompleteDialog } from './task-complete-dialog';

describe('TaskBoard', () => {
  const dialog = { open: vi.fn() };
  let api: { invoke: ReturnType<typeof vi.fn> };
  const task = (overrides: Partial<TaskResponse>): TaskResponse =>
    ({
      id: 1,
      type: 'CALL',
      title: 'Rückruf',
      dueDate: '2020-01-01',
      status: 'OPEN',
      generated: false,
      autoClosed: false,
      version: 3,
      ...overrides,
    }) as TaskResponse;

  async function render() {
    await TestBed.configureTestingModule({
      imports: [TaskBoard, translocoTesting()],
      providers: [
        { provide: Api, useValue: api },
        { provide: MatDialog, useValue: dialog },
        { provide: CurrentUserService, useValue: { canEditTasks: () => true } },
      ],
    }).compileComponents();
    const fixture = TestBed.createComponent(TaskBoard);
    fixture.componentRef.setInput('filter', { scope: 'MINE' });
    await fixture.whenStable();
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    const byTestId = (id: string) => element.querySelector<HTMLElement>(`[data-testid="${id}"]`);
    return { fixture, byTestId };
  }

  beforeEach(() => {
    dialog.open.mockReset();
    api = {
      invoke: vi.fn((fn: unknown, params?: { status?: string }) => {
        if (fn === listTasks) {
          const items =
            params?.status === 'OPEN'
              ? [task({ id: 1, assigneeName: 'Mia Manager' })]
              : params?.status === 'IN_PROGRESS'
                ? [task({ id: 2, kind: 'MAINTENANCE', title: 'Wartung', status: 'IN_PROGRESS' })]
                : [];
          return Promise.resolve({ items, page: 0, size: 100, totalItems: items.length });
        }
        return Promise.resolve({});
      }),
    };
  });

  it('loads one column per status, the done column of 30 days', async () => {
    const { byTestId } = await render();

    expect(api.invoke).toHaveBeenCalledWith(listTasks, {
      scope: 'MINE',
      status: 'OPEN',
      size: 100,
    });
    expect(api.invoke).toHaveBeenCalledWith(listTasks, {
      scope: 'MINE',
      status: 'DONE',
      doneWithinDays: 30,
      sort: 'doneAt,desc',
      size: 100,
    });
    expect(byTestId('task-board-OPEN')!.textContent).toContain('Rückruf');
    expect(byTestId('task-board-OPEN')!.textContent).toContain('MM');
    expect(byTestId('task-board-due-1')!.classList).toContain('overdue');
  });

  it('moves a task to waiting and a maintenance task to done with its date', async () => {
    const { fixture, byTestId } = await render();

    byTestId('task-board-move-1')!.click();
    await fixture.whenStable();
    document.querySelector<HTMLElement>('[data-testid="task-board-move-1-WAITING"]')!.click();
    await fixture.whenStable();
    expect(api.invoke).toHaveBeenCalledWith(changeTaskStatus, {
      id: 1,
      body: { status: 'WAITING', version: 3 },
    });

    dialog.open.mockReturnValue({ afterClosed: () => of('2026-11-30') });
    byTestId('task-board-move-2')!.click();
    await fixture.whenStable();
    document.querySelector<HTMLElement>('[data-testid="task-board-move-2-DONE"]')!.click();
    await new Promise((resolve) => setTimeout(resolve));
    expect(dialog.open).toHaveBeenCalledWith(TaskCompleteDialog, expect.anything());
    expect(api.invoke).toHaveBeenCalledWith(changeTaskStatus, {
      id: 2,
      body: { status: 'DONE', version: 3, date: '2026-11-30' },
    });
  });
});
