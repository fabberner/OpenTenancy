import { ChangeDetectionStrategy, Component, computed, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  LeaseSummaryResponse,
  listLeases,
  listSubsidyWarnings,
  exportLeases,
} from '../../api';
import { ExportButton, Exporter } from '../../core/export/export-button';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatDate, formatMoney, formatPeriod } from '../../core/format';
import { optionalId, translatedOptions } from '../../core/list/filter-options';
import { LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { RowLink } from '../../core/list/row-link.directive';
import { PAGE_SIZE_OPTIONS, PagedList, single } from '../../core/list/paged-list';
import { PropertyOptions } from '../../core/list/property-options';
import { LeaseFormData, LeaseFormDialog, LeaseFormResult } from './lease-form-dialog';
import { HelpLink } from '../../help/help-link';
import { PhoneCards } from '../../core/layout/phone-cards';
import { AreaTabs } from '../../core/layout/area-tabs';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { Status } from '../../core/status/status';
import { Notice } from '../../core/layout/notice';
import { PageHeader } from '../../core/layout/page-header';

export type LeaseStatus = LeaseSummaryResponse['status'];
export const LEASE_STATUSES: readonly LeaseStatus[] = [
  'ACTIVE',
  'TERMINATED',
  'FUTURE',
  'DRAFT',
  'ENDED',
];

/** All leases, searchable and filterable by status (requirement 006). */
@Component({
  selector: 'ot-lease-list-page',
  imports: [
    PageHeader,
    Notice,
    Status,
    PaginatorVisibility,
    AreaTabs,
    PhoneCards,
    ExportButton,
    LIST_TOOLBAR,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatPaginatorModule,
    MatProgressBarModule,
    MatSortModule,
    MatTableModule,
    MatTooltipModule,
    RowLink,
    TranslocoDirective,
    RouterLink,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './lease-list-page.html',
  styleUrls: ['../properties/property-list-page.scss', './lease-list-page.scss'],
})
export class LeaseListPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  protected readonly currentUser = inject(CurrentUserService);

  /** Leases whose WBS check shows warnings (requirement 048). */
  private readonly wbsWarningIds = resource({
    loader: () => this.api.invoke(listSubsidyWarnings),
  });
  protected readonly wbsWarnings = computed(
    () => new Set(this.wbsWarningIds.hasValue() ? this.wbsWarningIds.value() : []),
  );
  protected readonly columns = ['tenant', 'property', 'units', 'period', 'status', 'rent'];
  protected readonly statuses = LEASE_STATUSES;
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  private readonly transloco = inject(TranslocoService);
  protected readonly properties = inject(PropertyOptions);
  protected readonly list = new PagedList<LeaseSummaryResponse>(
    ({ filters, ...query }) =>
      this.api.invoke(listLeases, {
        ...query,
        status: filters?.['status'] as LeaseStatus[] | undefined,
        propertyId: filters?.['propertyId']?.length ? filters['propertyId'].map(Number) : undefined,
      }),
    undefined,
    {
      filters: ['status', 'propertyId'],
      url: true,
      allowed: { status: LEASE_STATUSES },
      sortable: ['tenant', 'property', 'startDate', 'endDate', 'reference'],
      defaultSort: 'property',
    },
  );
  /** Requirement 069: the list as Excel or CSV with its search, filters and sorting. */
  protected readonly exporter: Exporter = (format, language) => {
    const { sort, q } = this.list.query();
    const filters = this.list.filters();
    return this.api.invoke(exportLeases, {
      ...(sort ? { sort } : {}),
      ...(q ? { q } : {}),
      status: filters['status'] as LeaseStatus[] | undefined,
      propertyId: optionalId(single(filters['propertyId'])),
      format,
      language,
    });
  };
  protected readonly statusOptions = translatedOptions(
    this.transloco,
    LEASE_STATUSES,
    'leases.statuses.',
  );
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly formatPeriod = formatPeriod;

  protected async create(): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<LeaseFormDialog, LeaseFormData, LeaseFormResult>(LeaseFormDialog, { data: {} })
        .afterClosed(),
    );
    if (result && result !== 'reload') {
      void this.router.navigate(['/leases', result.id]);
    }
  }
}
