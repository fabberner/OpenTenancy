import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
} from '@angular/core';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { Api, ListTasks$Params, TaskResponse, changeTaskStatus, listTasks } from '../../api';
import { BoardColumn, BoardMove, KanbanBoard } from '../../core/board/kanban-board';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatDate } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { TaskActions } from './task-actions.service';
import { TaskBadgeService } from './task-badge.service';
import { TaskCompleteDialog } from './task-complete-dialog';
import { taskTitle, today } from './tasks';

type Status = NonNullable<ListTasks$Params['status']>;
/** The columns of the task board (decision 269); cancelled tasks are not on it. */
export const TASK_BOARD_STATUSES: readonly Status[] = ['OPEN', 'IN_PROGRESS', 'WAITING', 'DONE'];
/** Cards per column at most; more are shown in the list. */
const PER_COLUMN = 100;
/** The done column shows the tasks done in the last 30 days. */
const DONE_DAYS = 30;

/** The filters of the task page that apply to the board. */
export type TaskBoardFilter = Pick<ListTasks$Params, 'scope' | 'due' | 'type' | 'q'>;

/** Initials of a name, e.g. "MM" for "Mia Manager". */
export function initials(name: string | undefined): string {
  return (name ?? '')
    .split(/[\s,]+/)
    .filter((part) => part.length > 0)
    .slice(0, 2)
    .map((part) => part[0].toUpperCase())
    .join('');
}

/** Tasks as a board with the columns open, in progress, waiting and done (requirement 094). */
@Component({
  selector: 'ot-task-board',
  imports: [KanbanBoard, MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <ot-kanban-board
        testId="task-board"
        [columns]="columns()"
        [idOf]="idOf"
        [canMove]="currentUser.canEditTasks()"
        (moved)="move($event)"
      >
        <ng-template let-task>
          <button type="button" class="title" (click)="open(task)">
            @if (taskTitle(task); as generated) {
              {{ t(generated.key, generated.params) }}
            } @else {
              {{ task.title }}
            }
          </button>
          <div class="meta">
            <span
              [class.overdue]="task.status !== 'DONE' && task.dueDate < today"
              [attr.data-testid]="'task-board-due-' + task.id"
            >
              <mat-icon inline>event</mat-icon>
              {{ formatDate(task.dueDate, lang) }}
            </span>
            @if (task.assigneeName) {
              <span class="assignee" [attr.title]="task.assigneeName">{{
                initials(task.assigneeName)
              }}</span>
            }
            @if (task.generated) {
              <mat-icon inline [attr.aria-label]="t('tasks.board.generated')">autorenew</mat-icon>
            }
          </div>
          @if (task.propertyName || task.contactName || task.leaseReference) {
            <div class="object">
              {{ task.contactName ?? task.leaseReference ?? task.propertyName }}
              @if (task.unitName) {
                · {{ task.unitName }}
              }
            </div>
          }
        </ng-template>
      </ot-kanban-board>
    </ng-container>
  `,
  styles: `
    .title {
      padding: 0;
      border: none;
      background: none;
      color: var(--mat-sys-on-surface);
      font: var(--mat-sys-title-small);
      text-align: left;
      cursor: pointer;
      overflow-wrap: anywhere;
    }
    .title:hover,
    .title:focus-visible {
      text-decoration: underline;
    }
    .meta,
    .object {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-1) var(--ot-space-3);
      align-items: center;
      margin-top: var(--ot-space-1);
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .overdue {
      color: var(--mat-sys-error);
      font-weight: 500;
    }
    .assignee {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      min-width: 1.5rem;
      height: 1.5rem;
      border-radius: 50%;
      background: var(--mat-sys-secondary-container);
      color: var(--mat-sys-on-secondary-container);
      font: var(--mat-sys-label-small);
    }
  `,
})
export class TaskBoard {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly actions = inject(TaskActions);
  private readonly badge = inject(TaskBadgeService);
  private readonly feedback = inject(SaveFeedback);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);

  readonly filter = input<TaskBoardFilter>({});

  protected readonly today = today();
  protected readonly formatDate = formatDate;
  protected readonly taskTitle = taskTitle;
  protected readonly initials = initials;
  protected readonly idOf = (task: TaskResponse) => task.id;

  /** All four columns in one request each; reloaded when tasks change anywhere (badge tick). */
  private readonly data = resource({
    params: () => ({ filter: this.filter(), tick: this.badge.changes() }),
    loader: async ({ params }) => {
      const pages = await Promise.all(
        TASK_BOARD_STATUSES.map((status) =>
          this.api.invoke(listTasks, {
            ...params.filter,
            scope: params.filter.scope ?? 'ALL',
            status,
            ...(status === 'DONE' ? { doneWithinDays: DONE_DAYS, sort: 'doneAt,desc' } : {}),
            size: PER_COLUMN,
          }),
        ),
      );
      return pages;
    },
  });

  protected readonly columns = computed<readonly BoardColumn<TaskResponse>[]>(() => {
    const pages = this.data.hasValue() ? this.data.value() : undefined;
    return TASK_BOARD_STATUSES.map((status, index) => ({
      key: status,
      label: this.transloco.translate(
        status === 'DONE' ? 'tasks.board.doneColumn' : `tasks.statuses.${status}`,
      ),
      items: pages?.[index].items ?? [],
      total: pages?.[index].totalItems ?? 0,
      loading: this.data.isLoading(),
    }));
  });

  protected async open(task: TaskResponse): Promise<void> {
    if (await this.actions.edit(task)) {
      this.data.reload();
    }
  }

  /** Done is the completion: a maintenance task asks for the maintenance date first. */
  protected async move(event: BoardMove<TaskResponse>): Promise<void> {
    const status = event.to as Status;
    let date: string | undefined;
    if (
      status === 'DONE' &&
      (event.item.kind === 'MAINTENANCE' || event.item.kind === 'INSPECTION')
    ) {
      date = await firstValueFrom(
        this.dialog
          .open<TaskCompleteDialog, TaskResponse, string>(TaskCompleteDialog, { data: event.item })
          .afterClosed(),
      );
      if (!date) {
        return;
      }
    }
    try {
      await this.api.invoke(changeTaskStatus, {
        id: event.item.id,
        body: { status, version: event.item.version, ...(date ? { date } : {}) },
      });
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.data.reload());
    } finally {
      this.badge.refresh();
    }
  }
}
