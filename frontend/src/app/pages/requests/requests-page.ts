import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, RequestSummaryResponse, approvePlausibleRequests, listRequests } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { TaskBadgeService } from '../tasks/task-badge.service';
import { formatInstantDate } from '../../core/format';
import { optionalId, translatedOptions } from '../../core/list/filter-options';
import { LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { PAGE_SIZE_OPTIONS, PagedList, single } from '../../core/list/paged-list';
import { PropertyOptions } from '../../core/list/property-options';
import { HelpLink } from '../../help/help-link';
import {
  REQUEST_STATUSES,
  REQUEST_TYPES,
  RequestStatus,
  RequestType,
  displayStatus,
  isOpen,
} from './requests';
import { PhoneCards } from '../../core/layout/phone-cards';
import { AreaTabs } from '../../core/layout/area-tabs';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { Notify } from '../../core/notify';
import { Status } from '../../core/status/status';
import { PageHeader } from '../../core/layout/page-header';
import { Truncated } from '../../core/layout/truncated';

/** OPEN and CLOSED group statuses; ALL shows every request. */
type StatusFilter = RequestStatus | 'OPEN' | 'CLOSED' | 'ALL';
const STATUS_FILTERS: readonly StatusFilter[] = ['OPEN', ...REQUEST_STATUSES, 'CLOSED'];

/** Requests from the portal (requirement 059): open first by default, newest first. */
@Component({
  selector: 'ot-requests-page',
  imports: [
    Truncated,
    PageHeader,
    Status,
    PaginatorVisibility,
    AreaTabs,
    PhoneCards,
    LIST_TOOLBAR,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatPaginatorModule,
    MatSortModule,
    MatTableModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-list-page.scss', '../accounting/payments-page.scss'],
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <!-- Decision 541: the pages of the menu entry as tabs. -->
      <ot-area-tabs area="concerns" />
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('requests.title') }}</h1>
          <ot-help-link chapter="requests" anchor="list" />
        </div>
        <ng-container ngProjectAs="[pageHeaderActions]">
          @if (bulkAvailable()) {
            <button
              matButton="tonal"
              type="button"
              [disabled]="busy()"
              data-testid="request-bulk-approve"
              (click)="approvePlausible()"
            >
              <mat-icon>done_all</mat-icon>
              {{ t('requests.readings.approvePlausible') }}
            </button>
          }
        </ng-container>
      </ot-page-header>

      <ot-list-toolbar
        [list]="requests"
        [searchLabel]="t('requests.search')"
        searchTestId="request-search"
      >
        <ot-filter-chip
          [list]="requests"
          name="status"
          [label]="t('requests.fields.status')"
          [options]="statusOptions()"
          testId="request-status-filter"
        />
        <ot-filter-chip
          [list]="requests"
          name="type"
          [label]="t('requests.fields.type')"
          [options]="typeOptions()"
          testId="request-type-filter"
        />
        <ot-filter-chip
          [list]="requests"
          name="propertyId"
          [label]="t('requests.fields.property')"
          [options]="propertyOptions.options()"
          testId="request-property-filter"
        />
      </ot-list-toolbar>

      <table
        mat-table
        otPhoneCards="requester"
        matSort
        [matSortActive]="requests.sortActive()"
        [matSortDirection]="requests.sortDirection()"
        (matSortChange)="requests.onSort($event)"
        class="table"
        [dataSource]="requests.items()"
        data-testid="requests"
      >
        <ng-container matColumnDef="type">
          <th mat-header-cell *matHeaderCellDef mat-sort-header>{{ t('requests.fields.type') }}</th>
          <td mat-cell *matCellDef="let r">
            <a [routerLink]="['/requests', r.id]" [attr.data-testid]="'request-link-' + r.id">
              {{ t('requests.types.' + r.type) }}
            </a>
            <!-- Requirement 151: the message of an other request, not only its kind. -->
            @if (r.preview) {
              <div class="preview" otTruncated [attr.data-testid]="'request-preview-' + r.id">
                {{ r.preview }}
              </div>
            }
          </td>
        </ng-container>
        <ng-container matColumnDef="requester">
          <th mat-header-cell *matHeaderCellDef>{{ t('requests.fields.requester') }}</th>
          <td mat-cell *matCellDef="let r">
            {{ r.contactName }}
            <div class="hint">
              {{ r.propertyName }}
              @if (r.unitName) {
                · {{ r.unitName }}
              }
              @if (r.leaseReference) {
                · {{ r.leaseReference }}
              }
            </div>
          </td>
        </ng-container>
        <ng-container matColumnDef="status">
          <th mat-header-cell *matHeaderCellDef mat-sort-header>
            {{ t('requests.fields.status') }}
          </th>
          <td mat-cell *matCellDef="let r">
            @let shown = displayStatus(r.status, r.openTasks);
            <ot-status [value]="shown" [hint]="t('requests.statusHints.' + shown)">
              {{ t('requests.statuses.' + shown) }}
            </ot-status>
          </td>
        </ng-container>
        <ng-container matColumnDef="submittedAt">
          <th mat-header-cell *matHeaderCellDef mat-sort-header>
            {{ t('requests.fields.submittedAt') }}
          </th>
          <td mat-cell *matCellDef="let r">{{ formatInstantDate(r.submittedAt, lang) }}</td>
        </ng-container>
        <tr mat-header-row *matHeaderRowDef="columns"></tr>
        <tr
          mat-row
          otRowLink
          *matRowDef="let r; columns: columns"
          [attr.data-testid]="'request-' + r.id"
        ></tr>
        <tr class="mat-row" *matNoDataRow>
          <td class="mat-cell empty" [attr.colspan]="columns.length">{{ t('requests.empty') }}</td>
        </tr>
      </table>
      <mat-paginator
        [length]="requests.totalItems()"
        [pageIndex]="requests.pageIndex()"
        [pageSize]="requests.pageSize()"
        [pageSizeOptions]="pageSizeOptions"
        (page)="requests.onPage($event)"
      />
    </ng-container>
  `,
  styles: `
    .spacer {
      flex: 1;
    }
    .preview {
      margin-top: 2px;
      max-width: 32rem;
      color: var(--mat-sys-on-surface);
      font: var(--mat-sys-body-medium);
      display: -webkit-box;
      -webkit-line-clamp: 2;
      -webkit-box-orient: vertical;
      overflow: hidden;
    }
  `,
})
export class RequestsPage {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);
  private readonly feedback = inject(SaveFeedback);
  private readonly notify = inject(Notify);
  private readonly badge = inject(TaskBadgeService);
  private readonly currentUser = inject(CurrentUserService);
  protected readonly busy = signal(false);
  protected readonly displayStatus = displayStatus;

  protected readonly requests = new PagedList<RequestSummaryResponse>(
    ({ filters, ...query }) =>
      this.api.invoke(listRequests, {
        ...query,
        ...statusParams((single(filters?.['status']) as StatusFilter | undefined) ?? 'ALL'),
        type: single(filters?.['type']) as RequestType | undefined,
        propertyId: optionalId(single(filters?.['propertyId'])),
      }),
    undefined,
    {
      filters: ['status', 'type', 'propertyId'],
      url: true,
      allowed: { status: STATUS_FILTERS, type: REQUEST_TYPES },
      defaults: { status: ['OPEN'] },
      sortable: ['submittedAt', 'status', 'type'],
    },
  );
  protected readonly propertyOptions = inject(PropertyOptions);
  protected readonly statusOptions = translatedOptions(
    this.transloco,
    STATUS_FILTERS,
    'requests.statusFilters.',
  );
  protected readonly typeOptions = translatedOptions(
    this.transloco,
    REQUEST_TYPES,
    'requests.types.',
  );
  protected readonly columns = ['type', 'requester', 'status', 'submittedAt'];
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly formatInstantDate = formatInstantDate;

  /** "Approve all plausible" for the listed meter readings (requirement 060, decision 182). */
  protected readonly bulkAvailable = computed(
    () =>
      this.currentUser.canDecideRequests() &&
      this.requests.items().some((r) => r.type === 'METER_READING' && isOpen(r.status)),
  );

  protected async approvePlausible(): Promise<void> {
    const ids = this.requests
      .items()
      .filter((r) => r.type === 'METER_READING' && isOpen(r.status))
      .map((r) => r.id);
    this.busy.set(true);
    try {
      const result = await this.api.invoke(approvePlausibleRequests, { body: { ids } });
      this.notify.confirm(
        this.transloco.translate('requests.readings.bulkResult', {
          approved: result.approved,
          skipped: result.skipped,
        }),
      );
      this.requests.reload();
      this.badge.refresh();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.requests.reload());
    } finally {
      this.busy.set(false);
    }
  }
}

function statusParams(status: StatusFilter): { open?: boolean; status?: RequestStatus } {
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
