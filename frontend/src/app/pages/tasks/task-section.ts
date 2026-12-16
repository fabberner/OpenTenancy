import { ChangeDetectionStrategy, Component, inject, input, resource } from '@angular/core';
import { MatMenuModule } from '@angular/material/menu';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, TaskResponse, listTasks } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatDate } from '../../core/format';
import { TaskActions } from './task-actions.service';
import { TaskBadgeService } from './task-badge.service';
import { TaskContext } from './task-dialog';
import { taskTitle, today } from './tasks';
import { SectionHeader } from '../../core/layout/section-header';

const SECTION_SIZE = 50;

/** Open tasks of a property, lease or contact with quick actions (requirement 017). */
@Component({
  selector: 'ot-task-section',
  imports: [
    MatMenuModule,
    SectionHeader,
    MatButtonModule,
    MatIconModule,
    MatTableModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../properties/property-detail-page.scss',
  template: `
    <section class="card" data-testid="task-section" *transloco="let t; currentLang as lang">
      <ot-section-header>
        <h2>{{ t('tasks.title') }}</h2>
        @if (currentUser.canEditTasks()) {
          <button matButton type="button" data-testid="section-task-add" (click)="add()">
            <mat-icon>add_task</mat-icon>
            {{ t('tasks.add') }}
          </button>
        }
      </ot-section-header>
      <table
        mat-table
        class="table"
        [dataSource]="tasks.hasValue() ? tasks.value().items : []"
        data-testid="section-tasks"
      >
        <ng-container matColumnDef="dueDate">
          <th mat-header-cell *matHeaderCellDef>{{ t('tasks.fields.dueDate') }}</th>
          <td mat-cell *matCellDef="let task" [class.overdue]="task.dueDate < todayDate">
            {{ formatDate(task.dueDate, lang) }}
          </td>
        </ng-container>
        <ng-container matColumnDef="title">
          <th mat-header-cell *matHeaderCellDef>{{ t('tasks.fields.title') }}</th>
          <td mat-cell *matCellDef="let task">
            @if (taskTitle(task); as g) {
              {{ t(g.key, g.params) }}
            } @else {
              {{ task.title }}
            }
            @if (task.componentName || task.unitName) {
              <div class="hint">{{ task.componentName ?? task.unitName }}</div>
            }
          </td>
        </ng-container>
        <ng-container matColumnDef="assignee">
          <th mat-header-cell *matHeaderCellDef>{{ t('tasks.fields.assignee') }}</th>
          <td mat-cell *matCellDef="let task">{{ task.assigneeName ?? t('tasks.unassigned') }}</td>
        </ng-container>
        <ng-container matColumnDef="actions">
          <th mat-header-cell *matHeaderCellDef></th>
          <td mat-cell *matCellDef="let task" class="row-actions">
            @if (currentUser.canEditTasks()) {
              <button
                matIconButton
                type="button"
                [attr.data-testid]="'section-task-complete-' + task.id"
                [attr.aria-label]="t('tasks.complete')"
                [matTooltip]="t('tasks.complete')"
                (click)="complete(task)"
              >
                <mat-icon>check_circle</mat-icon>
              </button>
              <button
                matIconButton
                type="button"
                [matMenuTriggerFor]="rowMenu0"
                [attr.aria-label]="t('common.more')"
                [matTooltip]="t('common.more')"
              >
                <mat-icon>more_vert</mat-icon>
              </button>
              <mat-menu #rowMenu0="matMenu">
                <button mat-menu-item type="button" (click)="edit(task)">
                  <mat-icon>edit</mat-icon>{{ t('common.edit') }}
                </button>
              </mat-menu>
            }
          </td>
        </ng-container>
        <tr mat-header-row *matHeaderRowDef="columns"></tr>
        <tr
          mat-row
          *matRowDef="let task; columns: columns"
          [attr.data-testid]="'section-task-' + task.id"
        ></tr>
        <tr class="mat-row" *matNoDataRow>
          <td class="mat-cell empty" [attr.colspan]="columns.length">{{ t('tasks.noOpen') }}</td>
        </tr>
      </table>
    </section>
  `,
  styles: `
    .overdue {
      color: var(--mat-sys-error);
      font-weight: 500;
    }
  `,
})
export class TaskSection {
  private readonly api = inject(Api);
  private readonly actions = inject(TaskActions);
  private readonly badge = inject(TaskBadgeService);
  protected readonly currentUser = inject(CurrentUserService);

  /** The object whose tasks are shown; new tasks refer to it. */
  readonly context = input.required<TaskContext>();

  protected readonly tasks = resource({
    params: () => ({ context: this.context(), changes: this.badge.changes() }),
    loader: ({ params }) =>
      this.api.invoke(listTasks, {
        ...params.context,
        open: true,
        size: SECTION_SIZE,
        sort: 'dueDate',
      }),
  });
  protected readonly columns = ['dueDate', 'title', 'assignee', 'actions'];
  protected readonly todayDate = today();
  protected readonly formatDate = formatDate;
  protected readonly taskTitle = taskTitle;

  protected async add(): Promise<void> {
    if (await this.actions.edit(undefined, this.context())) {
      this.tasks.reload();
    }
  }

  protected async edit(task: TaskResponse): Promise<void> {
    if (await this.actions.edit(task)) {
      this.tasks.reload();
    }
  }

  protected async complete(task: TaskResponse): Promise<void> {
    if (await this.actions.complete(task)) {
      this.tasks.reload();
    }
  }
}
