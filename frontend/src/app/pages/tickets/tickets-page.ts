import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, TicketResponse, listTickets } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatDate } from '../../core/format';
import { optionalId, translatedOptions } from '../../core/list/filter-options';
import { LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { RowLink } from '../../core/list/row-link.directive';
import { PAGE_SIZE_OPTIONS, PagedList, single } from '../../core/list/paged-list';
import { PropertyOptions } from '../../core/list/property-options';
import { UserOptions, assigneeFilter } from '../../core/list/user-options';
import { Avatar } from '../../core/avatar/avatar';
import { viewPreference } from '../../core/board/view-preference';
import { TicketActions } from './ticket-actions.service';
import { TicketBoard, TicketBoardFilter } from './ticket-board';
import {
  TICKET_PRIORITIES,
  TICKET_STATUSES,
  TicketPriority,
  TicketStatus,
  priorityIcon,
  ticketPlace,
} from './tickets';
import { HelpLink } from '../../help/help-link';
import { PhoneCards } from '../../core/layout/phone-cards';
import { AreaTabs } from '../../core/layout/area-tabs';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { Status } from '../../core/status/status';
import { PageHeader } from '../../core/layout/page-header';
import { ViewSwitch } from '../../core/list/view-switch';

/** OPEN and CLOSED group statuses; ALL shows every ticket. */
type StatusFilter = TicketStatus | 'OPEN' | 'CLOSED' | 'ALL';

/** Damage reports with filters; open tickets first, by priority and age (requirement 018). */
@Component({
  selector: 'ot-tickets-page',
  imports: [
    Avatar,
    ViewSwitch,
    PageHeader,
    Status,
    PaginatorVisibility,
    AreaTabs,
    PhoneCards,
    LIST_TOOLBAR,
    MatSortModule,
    HelpLink,
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatIconModule,
    MatPaginatorModule,
    MatTableModule,
    TicketBoard,
    RowLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: [
    '../properties/property-list-page.scss',
    '../accounting/payments-page.scss',
    './ticket-status.scss',
  ],
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <!-- Decision 541: the pages of the menu entry as tabs. -->
      <ot-area-tabs area="concerns" />
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('tickets.title') }}</h1>
          <ot-help-link chapter="tickets" anchor="list" />
        </div>
        <ng-container ngProjectAs="[pageHeaderActions]">
          @if (currentUser.canEditMasterData()) {
            <button matButton="filled" type="button" data-testid="ticket-add" (click)="add()">
              <mat-icon>add</mat-icon>
              {{ t('tickets.add') }}
            </button>
          }
        </ng-container>
      </ot-page-header>

      <ot-list-toolbar
        [list]="tickets"
        [searchLabel]="t('tickets.search')"
        searchTestId="ticket-search"
      >
        @if (view() === 'list') {
          <ot-filter-chip
            [list]="tickets"
            name="status"
            [label]="t('tickets.fields.status')"
            [options]="statusOptions()"
            testId="ticket-status-filter"
          />
        }
        <ot-filter-chip
          [list]="tickets"
          name="priority"
          [label]="t('tickets.fields.priority')"
          [options]="priorityOptions()"
          testId="ticket-priority-filter"
        />
        <ot-filter-chip
          [list]="tickets"
          name="propertyId"
          [label]="t('tickets.fields.property')"
          [options]="propertyOptions.options()"
          testId="ticket-property-filter"
        />
        <ot-filter-chip
          [list]="tickets"
          name="assignee"
          [label]="t('tickets.filters.assignee')"
          [options]="assigneeOptions()"
          testId="ticket-assignee-filter"
        />
        <ot-view-switch
          [options]="[
            { value: 'list', icon: 'list', label: t('board.list'), testId: 'ticket-view-list' },
            {
              value: 'board',
              icon: 'view_kanban',
              label: t('board.board'),
              testId: 'ticket-view-board',
            },
          ]"
          [value]="view()"
          (valueChange)="view.set($any($event))"
          [label]="t('board.view')"
          testId="ticket-view"
        />
      </ot-list-toolbar>

      @if (view() === 'board') {
        <ot-ticket-board [filter]="boardFilter()" />
      } @else {
        <table
          mat-table
          otPhoneCards="title"
          [phoneHidden]="['vendor', 'reportedAt']"
          matSort
          [matSortActive]="tickets.sortActive()"
          [matSortDirection]="tickets.sortDirection()"
          (matSortChange)="tickets.onSort($event)"
          class="table"
          [dataSource]="tickets.items()"
          [trackBy]="trackById"
          data-testid="tickets"
        >
          <ng-container matColumnDef="reference">
            <th mat-header-cell *matHeaderCellDef mat-sort-header="number">
              {{ t('tickets.fields.reference') }}
            </th>
            <td mat-cell *matCellDef="let ticket">
              <a
                [routerLink]="['/tickets', ticket.id]"
                [attr.data-testid]="'ticket-link-' + ticket.id"
              >
                {{ ticket.reference }}
              </a>
            </td>
          </ng-container>
          <ng-container matColumnDef="title">
            <th mat-header-cell *matHeaderCellDef>{{ t('tickets.fields.title') }}</th>
            <td mat-cell *matCellDef="let ticket">
              {{ ticket.title }}
              @if (ticket.source === 'PORTAL') {
                <mat-icon
                  inline
                  class="portal-source"
                  [attr.aria-label]="t('tickets.fromPortal')"
                  [attr.data-testid]="'ticket-portal-' + ticket.id"
                  >smartphone</mat-icon
                >
              }
              <div class="hint">
                {{ ticket.propertyName }}
                @if (ticketPlace(ticket); as place) {
                  · {{ place }}
                }
              </div>
            </td>
          </ng-container>
          <ng-container matColumnDef="priority">
            <th mat-header-cell *matHeaderCellDef mat-sort-header>
              {{ t('tickets.fields.priority') }}
            </th>
            <td mat-cell *matCellDef="let ticket" [class]="'priority priority-' + ticket.priority">
              <mat-icon inline>{{ priorityIcon(ticket.priority) }}</mat-icon>
              {{ t('tickets.priorities.' + ticket.priority) }}
            </td>
          </ng-container>
          <ng-container matColumnDef="status">
            <th mat-header-cell *matHeaderCellDef>{{ t('tickets.fields.status') }}</th>
            <td mat-cell *matCellDef="let ticket">
              <ot-status [value]="ticket.status" [hint]="t('tickets.statusHints.' + ticket.status)">
                {{ t('tickets.statuses.' + ticket.status) }}
              </ot-status>
            </td>
          </ng-container>
          <ng-container matColumnDef="vendor">
            <th mat-header-cell *matHeaderCellDef>{{ t('tickets.fields.vendor') }}</th>
            <td mat-cell *matCellDef="let ticket">
              {{ ticket.vendorName ?? '–' }}
              @if (ticket.assigneeId) {
                <div class="hint person" [attr.data-testid]="'ticket-assignee-' + ticket.id">
                  <ot-avatar
                    [userId]="ticket.assigneeId"
                    [name]="ticket.assigneeName"
                    [size]="24"
                  />
                  {{ ticket.assigneeName }}
                </div>
              }
            </td>
          </ng-container>
          <ng-container matColumnDef="reportedAt">
            <th mat-header-cell *matHeaderCellDef mat-sort-header>
              {{ t('tickets.fields.reportedAt') }}
            </th>
            <td mat-cell *matCellDef="let ticket">{{ formatDate(ticket.reportedAt, lang) }}</td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <!-- The whole row opens the ticket (requirement 121); the number stays the link for the keyboard. -->
          <tr
            mat-row
            otRowLink
            *matRowDef="let ticket; columns: columns"
            [attr.data-testid]="'ticket-' + ticket.id"
          ></tr>
          <tr class="mat-row" *matNoDataRow>
            <td class="mat-cell empty" [attr.colspan]="columns.length">{{ t('tickets.empty') }}</td>
          </tr>
        </table>
        <mat-paginator
          [length]="tickets.totalItems()"
          [pageIndex]="tickets.pageIndex()"
          [pageSize]="tickets.pageSize()"
          [pageSizeOptions]="pageSizeOptions"
          (page)="tickets.onPage($event)"
        />
      }
    </ng-container>
  `,
  styles: `
    .spacer {
      flex: 1;
    }
    .portal-source {
      color: var(--mat-sys-primary);
      margin-left: var(--ot-space-1);
    }
  `,
})
export class TicketsPage {
  private readonly api = inject(Api);
  private readonly actions = inject(TicketActions);
  private readonly router = inject(Router);
  protected readonly currentUser = inject(CurrentUserService);

  private readonly transloco = inject(TranslocoService);
  protected readonly statusFilters: readonly StatusFilter[] = [
    'OPEN',
    ...TICKET_STATUSES,
    'CLOSED',
  ];
  /** Open tickets unless a link (e.g. from the dashboard: ?priority=URGENT&propertyId=1) or the user filters. */
  protected readonly tickets = new PagedList<TicketResponse>(
    ({ filters, ...query }) =>
      this.api.invoke(listTickets, {
        ...query,
        ...statusParams((single(filters?.['status']) as StatusFilter | undefined) ?? 'ALL'),
        priority: single(filters?.['priority']) as TicketPriority | undefined,
        propertyId: optionalId(single(filters?.['propertyId'])),
        ...assigneeFilter(single(filters?.['assignee']), () => this.currentUser.userId()),
      }),
    undefined,
    {
      filters: ['status', 'priority', 'propertyId', 'assignee'],
      url: true,
      allowed: { status: this.statusFilters, priority: TICKET_PRIORITIES },
      defaults: { status: ['OPEN'] },
      sortable: ['number', 'priority', 'reportedAt'],
    },
  );
  protected readonly propertyOptions = inject(PropertyOptions);
  protected readonly assigneeOptions = inject(UserOptions).assigneeOptions(true);
  /** List or board (requirement 094), remembered in this browser. */
  protected readonly view = viewPreference('ot.tickets.view');
  protected readonly boardFilter = computed<TicketBoardFilter>(() => {
    const q = this.tickets.query().q;
    const propertyId = optionalId(single(this.tickets.filter('propertyId')));
    return {
      priority: single(this.tickets.filter('priority')) as TicketPriority | undefined,
      ...(propertyId ? { propertyId } : {}),
      ...assigneeFilter(single(this.tickets.filter('assignee')), () => this.currentUser.userId()),
      ...(q ? { q } : {}),
    };
  });
  protected readonly statusOptions = translatedOptions(
    this.transloco,
    this.statusFilters,
    'tickets.statusFilters.',
  );
  protected readonly priorityOptions = translatedOptions(
    this.transloco,
    TICKET_PRIORITIES,
    'tickets.priorities.',
  );
  protected readonly columns = ['reference', 'title', 'priority', 'status', 'vendor', 'reportedAt'];
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly formatDate = formatDate;
  protected readonly priorityIcon = priorityIcon;
  protected readonly ticketPlace = ticketPlace;
  protected readonly trackById = (_: number, ticket: TicketResponse) => ticket.id;

  protected async add(): Promise<void> {
    const propertyId = optionalId(single(this.tickets.filter('propertyId')));
    const result = await this.actions.edit(propertyId ? { propertyId } : {});
    if (result && result !== 'reload') {
      void this.router.navigate(['/tickets', result.id]);
    }
  }
}

function statusParams(status: StatusFilter): { open?: boolean; status?: TicketStatus } {
  switch (status) {
    case 'ALL':
      return {};
    case 'OPEN':
      return { open: true };
    case 'CLOSED':
      return { open: false };
    default:
      return { status };
  }
}
