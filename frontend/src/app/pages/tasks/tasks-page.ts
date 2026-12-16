import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatMenuModule } from '@angular/material/menu';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, TaskResponse, listTasks } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatDate } from '../../core/format';
import { translatedOptions } from '../../core/list/filter-options';
import { LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { PAGE_SIZE_OPTIONS, PagedList, single } from '../../core/list/paged-list';
import { viewPreference } from '../../core/board/view-preference';
import { TaskActions } from './task-actions.service';
import { TaskBoard, TaskBoardFilter } from './task-board';
import { TASK_TYPES, TaskType, taskLink, taskTitle, today } from './tasks';
import { HelpLink } from '../../help/help-link';
import { Avatar } from '../../core/avatar/avatar';
import { PhoneCards } from '../../core/layout/phone-cards';
import { AreaTabs } from '../../core/layout/area-tabs';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { PageHeader } from '../../core/layout/page-header';
import { ViewSwitch } from '../../core/list/view-switch';

type Scope = 'MINE' | 'UNASSIGNED' | 'ALL';
type Due = 'OVERDUE' | 'SOON';
const SCOPES: readonly Scope[] = ['MINE', 'UNASSIGNED'];
const DUES: readonly Due[] = ['OVERDUE', 'SOON'];

/** Open and closed tasks with filters (requirement 017). */
@Component({
  selector: 'ot-tasks-page',
  imports: [
    MatMenuModule,
    ViewSwitch,
    PageHeader,
    PaginatorVisibility,
    AreaTabs,
    PhoneCards,
    Avatar,
    LIST_TOOLBAR,
    MatSortModule,
    HelpLink,
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatIconModule,
    MatPaginatorModule,
    MatTableModule,
    MatTabsModule,
    MatTooltipModule,
    TaskBoard,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './tasks-page.html',
  styleUrls: ['../properties/property-list-page.scss', '../accounting/payments-page.scss'],
  styles: `
    .overdue {
      color: var(--mat-sys-error);
      font-weight: 500;
    }
    .spacer {
      flex: 1;
    }
  `,
})
export class TasksPage {
  private readonly api = inject(Api);
  private readonly actions = inject(TaskActions);
  protected readonly currentUser = inject(CurrentUserService);

  private readonly transloco = inject(TranslocoService);
  /** Filters also come from links, e.g. from the dashboard (?scope=MINE&due=OVERDUE); "closed" is the second tab. */
  protected readonly tasks = new PagedList<TaskResponse>(
    ({ filters, ...query }) =>
      this.api.invoke(listTasks, {
        ...query,
        open: single(filters?.['closed']) !== 'true',
        scope: (single(filters?.['scope']) as Scope | undefined) ?? 'ALL',
        due: single(filters?.['due']) as Due | undefined,
        type: single(filters?.['type']) as TaskType | undefined,
      }),
    undefined,
    {
      filters: ['closed', 'scope', 'due', 'type'],
      url: true,
      allowed: { closed: ['true'], scope: SCOPES, due: DUES, type: TASK_TYPES },
      sortable: ['dueDate', 'doneAt', 'title'],
    },
  );
  protected readonly closed = computed(() => single(this.tasks.filter('closed')) === 'true');
  /** List or board (requirement 094), remembered in this browser. */
  protected readonly view = viewPreference('ot.tasks.view');
  /** The filters of the toolbar for the board. */
  protected readonly boardFilter = computed<TaskBoardFilter>(() => {
    const q = this.tasks.query().q;
    return {
      scope: (single(this.tasks.filter('scope')) as Scope | undefined) ?? 'ALL',
      due: single(this.tasks.filter('due')) as Due | undefined,
      type: single(this.tasks.filter('type')) as TaskType | undefined,
      ...(q ? { q } : {}),
    };
  });
  protected readonly scopeOptions = translatedOptions(this.transloco, SCOPES, 'tasks.scopes.');
  protected readonly dueOptions = translatedOptions(this.transloco, DUES, 'tasks.dues.');
  protected readonly typeOptions = translatedOptions(this.transloco, TASK_TYPES, 'tasks.types.');
  protected readonly openColumns = ['dueDate', 'title', 'object', 'assignee', 'actions'];
  protected readonly closedColumns = ['doneAt', 'title', 'object', 'status', 'actions'];
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly today = today();
  protected readonly formatDate = formatDate;
  protected readonly taskTitle = taskTitle;
  protected readonly taskLink = taskLink;
  protected readonly trackById = (_: number, task: TaskResponse) => task.id;

  protected tab(index: number): void {
    this.tasks.setFilter('closed', index === 1 ? ['true'] : []);
  }

  protected async edit(task?: TaskResponse): Promise<void> {
    if (await this.actions.edit(task)) {
      this.tasks.reload();
    }
  }

  protected async complete(task: TaskResponse): Promise<void> {
    if (await this.actions.complete(task)) {
      this.tasks.reload();
    }
  }

  protected async cancel(task: TaskResponse): Promise<void> {
    if (await this.actions.cancel(task)) {
      this.tasks.reload();
    }
  }

  protected async reopen(task: TaskResponse): Promise<void> {
    if (await this.actions.reopen(task)) {
      this.tasks.reload();
    }
  }
}
