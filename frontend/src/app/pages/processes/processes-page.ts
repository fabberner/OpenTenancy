import { ChangeDetectionStrategy, Component, computed, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatTableModule } from '@angular/material/table';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import { Api, ProcessResponse, listProcessTemplates, listProcesses } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatDate } from '../../core/format';
import { optionalId, translatedOptions } from '../../core/list/filter-options';
import { LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { PAGE_SIZE_OPTIONS, PagedList, single } from '../../core/list/paged-list';
import { PropertyOptions } from '../../core/list/property-options';
import { UserOptions, assigneeFilter } from '../../core/list/user-options';
import { HelpLink } from '../../help/help-link';
import { today } from '../tasks/tasks';
import { ProcessObjectDialog } from './process-object-dialog';
import { ProcessStartDialog, ProcessStartDialogData } from './process-start-dialog';
import {
  PROCESS_STATUSES,
  ProcessObject,
  ProcessStatus,
  objectLink,
  overdue,
  progress,
} from './processes';
import { AreaTabs } from '../../core/layout/area-tabs';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { dialogSize } from '../../core/dialog/dialog-size';
import { Status } from '../../core/status/status';
import { PageHeader } from '../../core/layout/page-header';

/** The processes overview (requirement 062): running ones by default, with progress and the next deadline. */
@Component({
  selector: 'ot-processes-page',
  imports: [
    PageHeader,
    Status,
    PaginatorVisibility,
    AreaTabs,
    LIST_TOOLBAR,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatPaginatorModule,
    MatTableModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-list-page.scss', '../accounting/payments-page.scss'],
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <!-- Decision 541: the pages of the menu entry as tabs. -->
      <ot-area-tabs area="tasks" />
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('processes.title') }}</h1>
          <ot-help-link chapter="processes" anchor="overview" />
        </div>
        <ng-container ngProjectAs="[pageHeaderActions]">
          @if (currentUser.canRunProcesses()) {
            <button matButton="filled" type="button" data-testid="process-start" (click)="start()">
              <mat-icon>play_arrow</mat-icon>{{ t('processes.startHere') }}
            </button>
          }
        </ng-container>
      </ot-page-header>

      <ot-list-toolbar
        [list]="processes"
        [searchLabel]="t('processes.search')"
        searchTestId="process-search"
      >
        <ot-filter-chip
          [list]="processes"
          name="status"
          [label]="t('processes.fields.status')"
          [options]="statusOptions()"
          testId="process-status-filter"
        />
        <ot-filter-chip
          [list]="processes"
          name="templateCode"
          [label]="t('processes.fields.template')"
          [options]="templateOptions()"
          testId="process-template-filter"
        />
        <ot-filter-chip
          [list]="processes"
          name="propertyId"
          [label]="t('processes.fields.property')"
          [options]="propertyOptions.options()"
          testId="process-property-filter"
        />
        <ot-filter-chip
          [list]="processes"
          name="assignee"
          [label]="t('processes.filters.assignee')"
          [options]="assigneeOptions()"
          testId="process-assignee-filter"
        />
      </ot-list-toolbar>

      <table mat-table class="table" [dataSource]="processes.items()" data-testid="processes">
        <ng-container matColumnDef="name">
          <th mat-header-cell *matHeaderCellDef>{{ t('processes.fields.template') }}</th>
          <td mat-cell *matCellDef="let p">
            <a [routerLink]="['/processes', p.id]" [attr.data-testid]="'process-link-' + p.id">
              {{ p.name }}
            </a>
          </td>
        </ng-container>
        <ng-container matColumnDef="object">
          <th mat-header-cell *matHeaderCellDef>{{ t('processes.fields.object') }}</th>
          <td mat-cell *matCellDef="let p">
            <a [routerLink]="objectLink(p)">{{ p.propertyName }}</a>
            <div class="hint">
              @if (p.unitName) {
                {{ p.unitName }}
              }
              @if (p.leaseReference) {
                · {{ p.leaseReference }}
              }
              @if (p.ticketNumber) {
                · {{ t('processes.ticket', { number: p.ticketNumber }) }}
              }
            </div>
          </td>
        </ng-container>
        <ng-container matColumnDef="progress">
          <th mat-header-cell *matHeaderCellDef>{{ t('processes.fields.progress') }}</th>
          <td mat-cell *matCellDef="let p">
            <span class="hint">{{
              t('processes.progress', { done: p.done, total: p.total })
            }}</span>
            <div
              class="bar"
              role="progressbar"
              [attr.aria-label]="t('processes.progress', { done: p.done, total: p.total })"
              aria-valuemin="0"
              aria-valuemax="100"
              [attr.aria-valuenow]="progress(p)"
            >
              <span [style.width.%]="progress(p)"></span>
            </div>
          </td>
        </ng-container>
        <ng-container matColumnDef="nextDue">
          <th mat-header-cell *matHeaderCellDef>{{ t('processes.fields.nextDue') }}</th>
          <td mat-cell *matCellDef="let p">
            @if (p.nextDue) {
              <span [class.late]="overdueSteps(p) > 0">{{ formatDate(p.nextDue, lang) }}</span>
              @if (overdueSteps(p) > 0) {
                <div class="hint late">
                  {{ t('processes.overdue', { count: overdueSteps(p) }) }}
                </div>
              }
            }
          </td>
        </ng-container>
        <ng-container matColumnDef="status">
          <th mat-header-cell *matHeaderCellDef>{{ t('processes.fields.status') }}</th>
          <td mat-cell *matCellDef="let p">
            <ot-status [value]="p.status" [hint]="t('processes.statusHints.' + p.status)">
              {{ t('processes.statuses.' + p.status) }}
            </ot-status>
          </td>
        </ng-container>
        <tr mat-header-row *matHeaderRowDef="columns"></tr>
        <tr
          mat-row
          otRowLink
          *matRowDef="let p; columns: columns"
          [attr.data-testid]="'process-row-' + p.id"
        ></tr>
        <tr class="mat-row" *matNoDataRow>
          <td class="mat-cell empty" [attr.colspan]="columns.length">
            {{ t('processes.empty') }}
            <div class="hint" data-testid="process-empty-hint">{{ t('processes.emptyHint') }}</div>
          </td>
        </tr>
      </table>
      <mat-paginator
        [length]="processes.totalItems()"
        [pageIndex]="processes.pageIndex()"
        [pageSize]="processes.pageSize()"
        [pageSizeOptions]="pageSizeOptions"
        (page)="processes.onPage($event)"
      />
    </ng-container>
  `,
})
export class ProcessesPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  protected readonly currentUser = inject(CurrentUserService);
  private readonly transloco = inject(TranslocoService);

  protected readonly processes = new PagedList<ProcessResponse>(
    ({ filters, ...query }) =>
      this.api.invoke(listProcesses, {
        ...query,
        status: single(filters?.['status']) as ProcessStatus | undefined,
        templateCode: single(filters?.['templateCode']),
        propertyId: optionalId(single(filters?.['propertyId'])),
        assigneeId: assigneeFilter(single(filters?.['assignee']), () => this.currentUser.userId())
          .assigneeId,
      }),
    undefined,
    {
      filters: ['status', 'templateCode', 'propertyId', 'assignee'],
      url: true,
      allowed: { status: PROCESS_STATUSES },
      defaults: { status: ['RUNNING'] },
    },
  );
  private readonly templates = resource({
    params: () => ({ language: this.transloco.getActiveLang() }),
    loader: ({ params }) => this.api.invoke(listProcessTemplates, params),
  });
  protected readonly templateOptions = computed(() =>
    this.templates.hasValue()
      ? this.templates.value().map((tpl) => ({ value: tpl.code, label: tpl.name }))
      : [],
  );
  protected readonly propertyOptions = inject(PropertyOptions);
  protected readonly assigneeOptions = inject(UserOptions).assigneeOptions(false);
  protected readonly statusOptions = translatedOptions(
    this.transloco,
    PROCESS_STATUSES,
    'processes.statuses.',
  );
  protected readonly columns = ['name', 'object', 'progress', 'nextDue', 'status'];
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly formatDate = formatDate;
  protected readonly objectLink = objectLink;
  protected readonly progress = progress;
  private readonly today = today();

  /** "Start process" without an object: choose the object first, then the usual start dialog. */
  protected async start(): Promise<void> {
    const object = await firstValueFrom(
      this.dialog
        .open<ProcessObjectDialog, void, ProcessObject>(ProcessObjectDialog, {
          ...dialogSize('m'),
        })
        .afterClosed(),
    );
    if (!object) {
      return;
    }
    const started = await firstValueFrom(
      this.dialog
        .open<ProcessStartDialog, ProcessStartDialogData, ProcessResponse>(ProcessStartDialog, {
          data: { object },
          ...dialogSize('m'),
        })
        .afterClosed(),
    );
    if (started) {
      await this.router.navigate(['/processes', started.id]);
    }
  }

  protected overdueSteps(process: ProcessResponse): number {
    return process.steps.filter((s) => overdue(s, this.today)).length;
  }
}
