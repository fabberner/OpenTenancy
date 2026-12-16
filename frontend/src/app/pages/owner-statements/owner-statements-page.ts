import { ChangeDetectionStrategy, Component, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { AccountingTabs } from '../accounting/accounting-tabs';
import { firstValueFrom } from 'rxjs';

import { Api, OwnerStatementResponse, listOwnerStatements, listProperties } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatPeriod } from '../../core/format';
import { translatedOptions } from '../../core/list/filter-options';
import { FilterOption, LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { RowLink } from '../../core/list/row-link.directive';
import { LocalListSpec, localPage } from '../../core/list/local-page';
import { PagedList } from '../../core/list/paged-list';
import { PropertyOptions } from '../../core/list/property-options';
import { OwnerStatementDialog, OwnerStatementDialogData } from './owner-statement-dialog';
import { HelpLink } from '../../help/help-link';
import { PageHeader } from '../../core/layout/page-header';

const PROPERTY_CHOICES = 100;

/** Owner statements per property and period (requirement 023). */
const STATUSES = ['DRAFT', 'FINAL'];
const STATEMENT_LIST: LocalListSpec<OwnerStatementResponse> = {
  search: (s) => s.propertyName,
  filters: {
    propertyId: (s, values) => values.includes(String(s.propertyId)),
    year: (s, values) => values.includes(s.periodFrom.slice(0, 4)),
    status: (s, values) => values.includes(s.status),
  },
  sort: {
    property: (s) => s.propertyName,
    period: (s) => s.periodFrom,
    status: (s) => s.status,
  },
};

@Component({
  selector: 'ot-owner-statements-page',
  imports: [
    PageHeader,
    AccountingTabs,
    LIST_TOOLBAR,
    MatSortModule,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatTableModule,
    RouterLink,
    RowLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../properties/property-list-page.scss', '../accounting/payments-page.scss'],
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <ot-accounting-tabs />
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('ownerStatements.title') }}</h1>
          <ot-help-link chapter="owner-statements" anchor="create" />
        </div>
        <ng-container ngProjectAs="[pageHeaderActions]">
          <a matButton routerLink="/accounting/statements">
            <mat-icon>request_quote</mat-icon>
            {{ t('statements.title') }}
          </a>
          @if (currentUser.canPrepareStatements()) {
            <button
              matButton="filled"
              type="button"
              data-testid="owner-statement-add"
              [disabled]="!properties.hasValue()"
              (click)="create()"
            >
              <mat-icon>add</mat-icon>
              {{ t('ownerStatements.add') }}
            </button>
          }
        </ng-container>
      </ot-page-header>
      <p class="hint">{{ t('ownerStatements.hint') }}</p>
      <ot-list-toolbar
        [list]="list"
        [searchLabel]="t('ownerStatements.search')"
        searchTestId="owner-statement-search"
      >
        <ot-filter-chip
          [list]="list"
          name="propertyId"
          [label]="t('ownerStatements.fields.property')"
          [options]="propertyOptions.options()"
          testId="owner-statement-property-filter"
        />
        <ot-filter-chip
          [list]="list"
          name="year"
          [label]="t('statements.year')"
          [options]="yearOptions"
          testId="owner-statement-year-filter"
        />
        <ot-filter-chip
          [list]="list"
          name="status"
          [label]="t('ownerStatements.fields.status')"
          [options]="statusOptions()"
          testId="owner-statement-status-filter"
        />
      </ot-list-toolbar>
      <table
        mat-table
        matSort
        [matSortActive]="list.sortActive()"
        [matSortDirection]="list.sortDirection()"
        (matSortChange)="list.onSort($event)"
        class="table"
        [dataSource]="list.items()"
        data-testid="owner-statements"
      >
        <ng-container matColumnDef="property">
          <th mat-header-cell *matHeaderCellDef mat-sort-header>
            {{ t('ownerStatements.fields.property') }}
          </th>
          <td mat-cell *matCellDef="let s">
            <a
              [routerLink]="['/accounting/owner-statements', s.id]"
              [attr.data-testid]="'owner-statement-link-' + s.id"
              >{{ s.propertyName }}</a
            >
          </td>
        </ng-container>
        <ng-container matColumnDef="period">
          <th mat-header-cell *matHeaderCellDef mat-sort-header>
            {{ t('ownerStatements.fields.period') }}
          </th>
          <td mat-cell *matCellDef="let s">{{ formatPeriod(s.periodFrom, s.periodTo, lang) }}</td>
        </ng-container>
        <ng-container matColumnDef="status">
          <th mat-header-cell *matHeaderCellDef mat-sort-header>
            {{ t('ownerStatements.fields.status') }}
          </th>
          <td mat-cell *matCellDef="let s">
            {{ t('ownerStatements.statuses.' + s.status) }}
            @if (s.warnings.length) {
              <div class="hint">
                {{ t('ownerStatements.warningCount', { count: s.warnings.length }) }}
              </div>
            }
          </td>
        </ng-container>
        <tr mat-header-row *matHeaderRowDef="columns"></tr>
        <tr
          mat-row
          otRowLink
          *matRowDef="let s; columns: columns"
          [attr.data-testid]="'owner-statement-' + s.id"
        ></tr>
        <tr class="mat-row" *matNoDataRow>
          <td class="mat-cell empty" [attr.colspan]="columns.length">
            {{ t('ownerStatements.empty') }}
          </td>
        </tr>
      </table>
    </ng-container>
  `,
})
export class OwnerStatementsPage {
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
  protected readonly statements = resource({
    loader: () => this.api.invoke(listOwnerStatements, {}),
  });
  private readonly transloco = inject(TranslocoService);
  protected readonly propertyOptions = inject(PropertyOptions);
  protected readonly statusOptions = translatedOptions(
    this.transloco,
    STATUSES,
    'ownerStatements.statuses.',
  );
  protected readonly yearOptions: readonly FilterOption[] = Array.from({ length: 6 }, (_, i) => {
    const year = String(new Date().getFullYear() - i);
    return { value: year, label: year };
  });
  /** Searched, filtered and sorted in the browser (one statement per property and period). */
  protected readonly list = new PagedList<
    OwnerStatementResponse,
    { rows: readonly OwnerStatementResponse[] }
  >(
    ({ rows, ...query }) => Promise.resolve(localPage(rows, query, STATEMENT_LIST, false)),
    () => ({ rows: this.statements.hasValue() ? this.statements.value() : [] }),
    {
      filters: ['propertyId', 'year', 'status'],
      url: true,
      allowed: { status: STATUSES },
      sortable: Object.keys(STATEMENT_LIST.sort ?? {}),
      defaultSort: 'period,desc',
    },
  );
  protected readonly columns = ['property', 'period', 'status'];
  protected readonly formatPeriod = formatPeriod;

  protected async create(): Promise<void> {
    const created = await firstValueFrom(
      this.dialog
        .open<OwnerStatementDialog, OwnerStatementDialogData, OwnerStatementResponse | undefined>(
          OwnerStatementDialog,
          { data: { properties: this.properties.hasValue() ? this.properties.value() : [] } },
        )
        .afterClosed(),
    );
    if (created) {
      await this.router.navigate(['/accounting/owner-statements', created.id]);
    }
  }
}
