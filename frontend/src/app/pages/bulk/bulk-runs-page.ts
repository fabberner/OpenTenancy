import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatTableModule } from '@angular/material/table';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, BulkRunResponse, listBulkRuns } from '../../api';
import { formatDateTime } from '../../core/format';
import { translatedOptions } from '../../core/list/filter-options';
import { LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { RowLink } from '../../core/list/row-link.directive';
import { PAGE_SIZE_OPTIONS, PagedList, single } from '../../core/list/paged-list';
import { BulkKind } from './bulk';
import { HelpLink } from '../../help/help-link';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { PageHeader } from '../../core/layout/page-header';

const KINDS: readonly BulkKind[] = [
  'INDEX_INCREASES',
  'COMPARATIVE_INCREASES',
  'INCREASE_LETTERS',
  'RECORD_INCREASE_RECEIPT',
  'STATEMENT_RUNS',
  'STATEMENT_FINALIZE',
  'STATEMENT_LETTERS',
  'STATEMENT_SENDING',
  'PREPAYMENT_ACCEPTANCE',
];

/** All bulk runs of the organization with their progress (requirement 026). */
@Component({
  selector: 'ot-bulk-runs-page',
  imports: [
    PageHeader,
    PaginatorVisibility,
    HelpLink,
    LIST_TOOLBAR,
    MatPaginatorModule,
    MatTableModule,
    RouterLink,
    RowLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-list-page.scss', '../accounting/payments-page.scss'],
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('bulk.title') }}</h1>
          <ot-help-link chapter="bulk-runs" anchor="run" />
        </div>
      </ot-page-header>
      <p class="hint">{{ t('bulk.listHint') }}</p>
      <ot-list-toolbar [list]="runs">
        <ot-filter-chip
          [list]="runs"
          name="kind"
          [label]="t('bulk.fields.kind')"
          [options]="kindOptions()"
          testId="bulk-kind-filter"
        />
      </ot-list-toolbar>
      <table mat-table class="table" [dataSource]="runs.items()" data-testid="bulk-runs">
        <ng-container matColumnDef="kind">
          <th mat-header-cell *matHeaderCellDef>{{ t('bulk.fields.kind') }}</th>
          <td mat-cell *matCellDef="let r">
            <a [routerLink]="['/bulk-runs', r.id]" [attr.data-testid]="'bulk-run-link-' + r.id">{{
              t('bulk.kinds.' + r.kind)
            }}</a>
          </td>
        </ng-container>
        <ng-container matColumnDef="started">
          <th mat-header-cell *matHeaderCellDef>{{ t('bulk.fields.started') }}</th>
          <td mat-cell *matCellDef="let r">
            {{ formatDateTime(r.startedAt, lang) }}
            <div class="hint">{{ r.startedByName }}</div>
          </td>
        </ng-container>
        <ng-container matColumnDef="status">
          <th mat-header-cell *matHeaderCellDef>{{ t('bulk.fields.status') }}</th>
          <td mat-cell *matCellDef="let r">{{ t('bulk.runStatuses.' + r.status) }}</td>
        </ng-container>
        <ng-container matColumnDef="result">
          <th mat-header-cell *matHeaderCellDef>{{ t('bulk.fields.result') }}</th>
          <td mat-cell *matCellDef="let r">{{ t('bulk.counts', r.counts) }}</td>
        </ng-container>
        <tr mat-header-row *matHeaderRowDef="columns"></tr>
        <tr
          mat-row
          otRowLink
          *matRowDef="let r; columns: columns"
          [attr.data-testid]="'bulk-run-' + r.id"
        ></tr>
        <tr class="mat-row" *matNoDataRow>
          <td class="mat-cell empty" [attr.colspan]="columns.length">{{ t('bulk.empty') }}</td>
        </tr>
      </table>
      <mat-paginator
        [length]="runs.totalItems()"
        [pageIndex]="runs.pageIndex()"
        [pageSize]="runs.pageSize()"
        [pageSizeOptions]="pageSizeOptions"
        (page)="runs.onPage($event)"
      />
    </ng-container>
  `,
})
export class BulkRunsPage {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);
  protected readonly runs = new PagedList<BulkRunResponse>(
    ({ filters, ...query }) =>
      this.api.invoke(listBulkRuns, {
        ...query,
        kind: single(filters?.['kind']) as BulkKind | undefined,
      }),
    undefined,
    { filters: ['kind'], url: true, allowed: { kind: KINDS } },
  );
  protected readonly kindOptions = translatedOptions(this.transloco, KINDS, 'bulk.kinds.');
  protected readonly columns = ['kind', 'started', 'status', 'result'];
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly formatDateTime = formatDateTime;
}
