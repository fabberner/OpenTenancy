import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { MatTooltipModule } from '@angular/material/tooltip';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { RowLink } from '../../core/list/row-link.directive';
import { AccountingTabs } from '../accounting/accounting-tabs';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  BulkRunResponse,
  StatementRunResponse,
  listProperties,
  listStatementRuns,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatDate, formatPeriod } from '../../core/format';
import { optionalId, translatedOptions } from '../../core/list/filter-options';
import { FilterOption, LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { PAGE_SIZE_OPTIONS, PagedList, single } from '../../core/list/paged-list';
import { PropertyOptions } from '../../core/list/property-options';
import { BulkKind } from '../bulk/bulk';
import { BulkDialog, BulkDialogData } from '../bulk/bulk-dialog';
import { StatementRunDialog, StatementRunDialogData } from './statement-run-dialog';
import { HelpLink } from '../../help/help-link';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { dialogSize } from '../../core/dialog/dialog-size';
import { PageHeader } from '../../core/layout/page-header';

const PROPERTY_CHOICES = 100;

/** Utility statement runs per property and period with status and deadline (requirement 015). */
type RunStatus = StatementRunResponse['status'];
const RUN_STATUSES: readonly RunStatus[] = ['DRAFT', 'FINAL'];

@Component({
  selector: 'ot-statement-runs-page',
  imports: [
    MatTooltipModule,
    PageHeader,
    PaginatorVisibility,
    AccountingTabs,
    LIST_TOOLBAR,
    MatSortModule,
    HelpLink,
    MatButtonModule,
    MatCheckboxModule,
    MatIconModule,
    MatPaginatorModule,
    MatTableModule,
    RouterLink,
    RowLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: [
    '../properties/property-list-page.scss',
    '../accounting/payments-page.scss',
    '../bulk/bulk-bar.scss',
  ],
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <ot-accounting-tabs />
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('statements.title') }}</h1>
          <ot-help-link chapter="utility-statements" anchor="run" />
        </div>
        <ng-container ngProjectAs="[pageHeaderActions]">
          <a matButton routerLink="/accounting/statements/deadlines" data-testid="to-deadlines">
            <mat-icon>event</mat-icon>
            {{ t('statements.deadlines.title') }}
          </a>
          <a matButton routerLink="/accounting/owner-statements" data-testid="to-owner-statements">
            <mat-icon>account_balance_wallet</mat-icon>
            {{ t('ownerStatements.title') }}
          </a>
          @if (currentUser.canExportDatev()) {
            <a matButton routerLink="/accounting/datev" data-testid="to-datev">
              <mat-icon>file_export</mat-icon>
              {{ t('datev.title') }}
            </a>
          }
          <a matButton routerLink="/bulk-runs" data-testid="to-bulk-runs">
            <mat-icon>playlist_play</mat-icon>
            {{ t('bulk.title') }}
          </a>
          <a matButton routerLink="/accounting/bills">
            <mat-icon>receipt_long</mat-icon>
            {{ t('bills.title') }}
          </a>
          @if (currentUser.canPrepareStatements()) {
            <button
              matButton="filled"
              type="button"
              data-testid="run-add"
              [disabled]="!properties.hasValue()"
              (click)="create()"
            >
              <mat-icon>add</mat-icon>
              {{ t('statements.add') }}
            </button>
          }
        </ng-container>
      </ot-page-header>
      @if (canBulk()) {
        <div class="bulk-bar" data-testid="bulk-bar">
          <span class="hint">{{ t('bulk.selected', { count: selected().size }) }}</span>
          @if (currentUser.canPrepareStatements()) {
            <button
              matButton
              type="button"
              data-testid="bulk-STATEMENT_RUNS"
              (click)="bulk('STATEMENT_RUNS')"
            >
              {{ t('bulk.kinds.STATEMENT_RUNS') }}
            </button>
          }
          @if (currentUser.canApproveAccounting()) {
            @for (kind of runKinds; track kind) {
              <button
                matButton
                type="button"
                [attr.data-testid]="'bulk-' + kind"
                [disabled]="!selected().size"
                disabledInteractive
                [matTooltip]="!selected().size ? t('statements.selectRunsFirst') : ''"
                (click)="bulk(kind)"
              >
                {{ t('bulk.kinds.' + kind) }}
              </button>
            }
          }
        </div>
      }
      <ot-list-toolbar
        [list]="runs"
        [searchLabel]="t('statements.search')"
        searchTestId="run-search"
      >
        <ot-filter-chip
          [list]="runs"
          name="propertyId"
          [label]="t('statements.fields.property')"
          [options]="propertyOptions.options()"
          testId="run-property-filter"
        />
        <ot-filter-chip
          [list]="runs"
          name="year"
          [label]="t('statements.year')"
          [options]="yearOptions"
          testId="run-year-filter"
        />
        <ot-filter-chip
          [list]="runs"
          name="status"
          [label]="t('statements.fields.status')"
          [options]="statusOptions()"
          testId="run-status-filter"
        />
      </ot-list-toolbar>
      <table
        mat-table
        matSort
        [matSortActive]="runs.sortActive()"
        [matSortDirection]="runs.sortDirection()"
        class="table"
        [dataSource]="runs.items()"
        (matSortChange)="runs.onSort($event)"
        data-testid="runs"
      >
        <ng-container matColumnDef="select">
          <th mat-header-cell *matHeaderCellDef></th>
          <td mat-cell *matCellDef="let r">
            <mat-checkbox
              [attr.data-testid]="'select-' + r.id"
              [checked]="selected().has(r.id)"
              [aria-label]="t('bulk.select')"
              (click)="$event.stopPropagation()"
              (change)="toggle(r.id)"
            />
          </td>
        </ng-container>
        <ng-container matColumnDef="property">
          <th mat-header-cell *matHeaderCellDef mat-sort-header>
            {{ t('statements.fields.property') }}
          </th>
          <td mat-cell *matCellDef="let r">
            <a
              [routerLink]="['/accounting/statements', r.id]"
              [attr.data-testid]="'run-link-' + r.id"
              >{{ r.propertyName }}</a
            >
          </td>
        </ng-container>
        <ng-container matColumnDef="period">
          <th mat-header-cell *matHeaderCellDef mat-sort-header="periodFrom">
            {{ t('statements.fields.period') }}
          </th>
          <td mat-cell *matCellDef="let r">{{ formatPeriod(r.periodFrom, r.periodTo, lang) }}</td>
        </ng-container>
        <ng-container matColumnDef="status">
          <th mat-header-cell *matHeaderCellDef>{{ t('statements.fields.status') }}</th>
          <td mat-cell *matCellDef="let r">
            {{ t('statements.runStatuses.' + r.status) }}
            <!-- Requirement 147: where the draft stands in the flow. -->
            @if (r.status === 'DRAFT') {
              <div class="hint" [attr.data-testid]="'run-step-' + r.id">
                {{ t('statements.flow.ofSix', { step: r.currentStep }) }}
              </div>
            }
            @if (r.statementCount) {
              <div class="hint">{{ t('statements.count', { count: r.statementCount }) }}</div>
            }
          </td>
        </ng-container>
        <ng-container matColumnDef="deadline">
          <th mat-header-cell *matHeaderCellDef mat-sort-header>
            {{ t('statements.fields.deadline') }}
          </th>
          <td mat-cell *matCellDef="let r">{{ formatDate(r.deadline, lang) }}</td>
        </ng-container>
        <tr mat-header-row *matHeaderRowDef="visibleColumns()"></tr>
        <tr
          mat-row
          otRowLink
          *matRowDef="let r; columns: visibleColumns()"
          [attr.data-testid]="'run-' + r.id"
        ></tr>
        <tr class="mat-row" *matNoDataRow>
          <td class="mat-cell empty" [attr.colspan]="visibleColumns().length">
            {{ t('statements.empty') }}
          </td>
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
export class StatementRunsPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  protected readonly currentUser = inject(CurrentUserService);

  protected readonly properties = resource({
    loader: async () =>
      (await this.api.invoke(listProperties, { size: PROPERTY_CHOICES, sort: 'name' })).items.map(
        ({ id, name }) => ({ id, name }),
      ),
  });
  private readonly transloco = inject(TranslocoService);
  protected readonly propertyOptions = inject(PropertyOptions);
  protected readonly statusOptions = translatedOptions(
    this.transloco,
    RUN_STATUSES,
    'statements.runStatuses.',
  );
  protected readonly yearOptions: readonly FilterOption[] = Array.from({ length: 6 }, (_, i) => {
    const year = String(new Date().getFullYear() - i);
    return { value: year, label: year };
  });
  protected readonly runs = new PagedList<StatementRunResponse>(
    ({ filters, ...query }) =>
      this.api.invoke(listStatementRuns, {
        ...query,
        propertyId: optionalId(single(filters?.['propertyId'])),
        year: optionalId(single(filters?.['year'])),
        status: single(filters?.['status']) as RunStatus | undefined,
      }),
    undefined,
    {
      filters: ['propertyId', 'year', 'status'],
      url: true,
      allowed: { status: RUN_STATUSES },
      sortable: ['periodFrom', 'property', 'deadline'],
      defaultSort: 'periodFrom,desc',
    },
  );
  protected readonly columns = ['property', 'period', 'status', 'deadline'];
  /** Bulk runs of utility statements (requirement 026). */
  protected readonly canBulk = computed(
    () =>
      this.currentUser.canRunBulk() &&
      (this.currentUser.canPrepareStatements() || this.currentUser.canApproveAccounting()),
  );
  protected readonly visibleColumns = computed(() =>
    this.canBulk() ? ['select', ...this.columns] : this.columns,
  );
  protected readonly runKinds: readonly BulkKind[] = [
    'STATEMENT_FINALIZE',
    'PREPAYMENT_ACCEPTANCE',
    'STATEMENT_LETTERS',
    'STATEMENT_SENDING',
  ];
  protected readonly selected = signal<ReadonlySet<number>>(new Set());
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly formatDate = formatDate;
  protected readonly formatPeriod = formatPeriod;

  protected async create(): Promise<void> {
    const run = await firstValueFrom(
      this.dialog
        .open<StatementRunDialog, StatementRunDialogData, StatementRunResponse | undefined>(
          StatementRunDialog,
          { data: { properties: this.properties.hasValue() ? this.properties.value() : [] } },
        )
        .afterClosed(),
    );
    if (run) {
      await this.router.navigate(['/accounting/statements', run.id]);
    }
  }

  protected toggle(runId: number): void {
    const next = new Set(this.selected());
    if (!next.delete(runId)) {
      next.add(runId);
    }
    this.selected.set(next);
  }

  /** Runs of a period for many properties (default: all without a run), or actions on the selected runs. */
  protected async bulk(kind: BulkKind): Promise<void> {
    const run = await firstValueFrom(
      this.dialog
        .open<BulkDialog, BulkDialogData, BulkRunResponse | undefined>(BulkDialog, {
          data: { kind, selection: kind === 'STATEMENT_RUNS' ? [] : [...this.selected()] },
          ...dialogSize('m'),
        })
        .afterClosed(),
    );
    if (run) {
      await this.router.navigate(['/bulk-runs', run.id]);
    }
  }
}
