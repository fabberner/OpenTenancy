import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  linkedSignal,
  resource,
  signal,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatSelectModule } from '@angular/material/select';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { AccountingTabs } from '../accounting/accounting-tabs';

import {
  Api,
  TaxBuildingDepreciation,
  TaxLine,
  exportTaxOverview,
  getTaxOverview,
  listContacts,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { ExportButton, Exporter } from '../../core/export/export-button';
import { formatDate, formatMoney } from '../../core/format';
import { Money } from '../../core/money';
import { problemOf } from '../../core/forms/problem';
import { Jurisdiction, JurisdictionInfo } from '../../core/jurisdiction/jurisdiction';
import { PropertyOptions } from '../../core/list/property-options';
import { HelpLink } from '../../help/help-link';
import { DepreciationDialog } from './depreciation-dialog';
import { Notice } from '../../core/layout/notice';
import { PageHeader } from '../../core/layout/page-header';

export type TaxLineKind = NonNullable<TaxLine['kind']>;

/** The lines of income and of expenses in the order of the form "Anlage V". */
export const INCOME_KINDS: readonly TaxLineKind[] = [
  'RENT',
  'PREPAYMENTS',
  'STATEMENT_BALANCES',
  'OTHER_INCOME',
];
export const EXPENSE_KINDS: readonly TaxLineKind[] = [
  'DEPRECIATION',
  'LOAN_INTEREST',
  'FINANCING_COSTS',
  'PROPERTY_TAX',
  'OPERATING_COSTS',
  'MAINTENANCE',
  'MANAGEMENT',
  'INSURANCE',
  'OTHER',
];

/** The lines of a section in form order; missing kinds count as zero. */
export function linesOf(lines: readonly TaxLine[], kinds: readonly TaxLineKind[]): TaxLine[] {
  return kinds.map((kind) => lines.find((l) => l.kind === kind) ?? { kind, amount: 0, items: [] });
}

/** The years to choose: the last six, the previous year (the usual tax return) first by default. */
export function taxYears(today = new Date()): number[] {
  const year = today.getFullYear();
  return Array.from({ length: 6 }, (_, i) => year - i);
}

/**
 * Accounting › Tax overview (requirement 071, decisions 237–240): income and expenses of a property, owner and year
 * like the form "Anlage V", by payment date, each line opened to the amounts behind it.
 */
@Component({
  selector: 'ot-tax-overview-page',
  imports: [
    PageHeader,
    Notice,
    AccountingTabs,
    Money,
    MatTooltipModule,
    ExportButton,
    HelpLink,
    JurisdictionInfo,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatSelectModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'taxOverview'">
      <ot-accounting-tabs />
      <ot-page-header
        ><div class="ot-title">
          <h1>{{ t('title') }}</h1>
          <ot-help-link chapter="tax-overview" /></div
      ></ot-page-header>
      <ot-notice tone="info" data-testid="tax-notice"
        ><span>{{ t('notice') }}</span>
      </ot-notice>
      <div class="filters">
        <mat-form-field>
          <mat-label>{{ t('year') }}</mat-label>
          <mat-select
            [value]="year()"
            (selectionChange)="year.set($event.value)"
            data-testid="tax-year"
          >
            @for (y of years; track y) {
              <mat-option [value]="y">{{ y }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <mat-form-field>
          <mat-label>{{ t('property') }}</mat-label>
          <mat-select
            [value]="propertyId()"
            (selectionChange)="propertyId.set($event.value)"
            data-testid="tax-property"
          >
            @for (p of properties.options(); track p.value) {
              <mat-option [value]="+p.value">{{ p.label }}</mat-option>
            }
          </mat-select>
        </mat-form-field>
        <mat-form-field>
          <mat-label>{{ t('owner') }}</mat-label>
          <mat-select
            [value]="ownerId() ?? 0"
            (selectionChange)="ownerId.set($event.value || null)"
            data-testid="tax-owner"
          >
            <mat-option [value]="0">{{ t('organization') }}</mat-option>
            @if (owners.hasValue()) {
              @for (o of owners.value().items; track o.id) {
                <mat-option [value]="o.id">{{ o.displayName }}</mat-option>
              }
            }
          </mat-select>
        </mat-form-field>
        @if (overview.hasValue() && currentUser.canExportReports()) {
          <ot-export-button
            [exporter]="exporter"
            [fileName]="fileName()"
            testId="export-tax-overview"
          />
        }
      </div>

      @if (propertyId() === null) {
        <p class="hint">{{ t('chooseProperty') }}</p>
      } @else if (notCovered(); as jurisdiction) {
        <p class="hint" data-testid="tax-not-covered">{{ t('notCovered') }}</p>
        <ot-jurisdiction [jurisdiction]="jurisdiction" mode="hint" />
      } @else if (overview.hasValue()) {
        @let o = overview.value();
        <div class="tiles">
          <div class="tile" data-testid="tax-income">
            <span class="value"><ot-money [amount]="o.totalIncome" direction="in" /></span>
            <span class="label">{{ t('income') }}</span>
          </div>
          <div class="tile" data-testid="tax-expenses">
            <span class="value"><ot-money [amount]="o.totalExpenses" direction="out" /></span>
            <span class="label">{{ t('expenses') }}</span>
          </div>
          <div class="tile" data-testid="tax-result">
            <span class="value"><ot-money [amount]="o.result" direction="signed" /></span>
            <span class="label">{{ t('result') }}</span>
          </div>
        </div>
        @for (section of sections(); track section.key) {
          <h2>{{ t(section.key) }}</h2>
          <table class="ot-table lines" [attr.data-testid]="'tax-' + section.key">
            <tbody>
              @for (line of section.lines; track line.kind) {
                <tr class="line" [attr.data-testid]="'tax-line-' + line.kind">
                  <td>
                    @if (line.items?.length) {
                      <button
                        matIconButton
                        type="button"
                        (click)="toggle(line.kind!)"
                        [attr.aria-expanded]="open().has(line.kind!)"
                        [attr.aria-label]="t('details')"
                        [matTooltip]="t('details')"
                        [attr.data-testid]="'tax-open-' + line.kind"
                      >
                        <mat-icon>{{
                          open().has(line.kind!) ? 'expand_less' : 'expand_more'
                        }}</mat-icon>
                      </button>
                    }
                  </td>
                  <th scope="row">{{ t('lines.' + line.kind) }}</th>
                  <td class="number">
                    <ot-money [amount]="section.sign * (line.amount ?? 0)" direction="signed" />
                  </td>
                </tr>
                @if (open().has(line.kind!)) {
                  @for (item of line.items; track $index) {
                    <tr class="item">
                      <td></td>
                      <td>{{ date(item.date) }} · {{ itemText(item.text) }}</td>
                      <td class="number">
                        <ot-money [amount]="section.sign * (item.amount ?? 0)" direction="signed" />
                      </td>
                    </tr>
                  }
                }
              }
            </tbody>
          </table>
        }
        @if ((o.unpaidBills ?? 0) > 0) {
          <p class="hint" data-testid="tax-unpaid">
            {{ t('unpaidBills', { count: o.unpaidBills }) }}
            <a routerLink="/accounting/bills">{{ t('toBills') }}</a>
          </p>
        }

        <h2>{{ t('depreciation.heading') }}</h2>
        <div class="ot-scroll-x">
          <table class="ot-table lines" data-testid="tax-buildings">
            <thead>
              <tr>
                <th>{{ t('depreciation.building') }}</th>
                <th class="number">{{ t('depreciation.basis') }}</th>
                <th class="number">{{ t('depreciation.rateColumn') }}</th>
                <th class="number">{{ t('depreciation.amount') }}</th>
                <th></th>
              </tr>
            </thead>
            <tbody>
              @for (b of o.buildings; track b.buildingId) {
                <tr [attr.data-testid]="'tax-building-' + b.buildingId">
                  <td>
                    {{ b.buildingName }}
                    <!-- Requirement 213 (decision 602): a buyer's own purchase is not calculated. -->
                    @if (b.ownAcquisitionDate) {
                      <div class="hint" [attr.data-testid]="'tax-own-acquisition-' + b.buildingId">
                        {{ t('depreciation.ownAcquisition', { date: date(b.ownAcquisitionDate) }) }}
                      </div>
                    }
                  </td>
                  @if (b.missing) {
                    <td colspan="3" class="missing">{{ t('depreciation.missing') }}</td>
                  } @else {
                    <td class="number">{{ money(b.basis) }}</td>
                    <td class="number">{{ percent(b.rate) }}</td>
                    <td class="number">{{ money(b.amount) }}</td>
                  }
                  <td>
                    @if (currentUser.canEditAccounting()) {
                      <button
                        matButton
                        type="button"
                        (click)="editDepreciation(b)"
                        [attr.data-testid]="'tax-edit-depreciation-' + b.buildingId"
                      >
                        {{ t(b.missing ? 'depreciation.enter' : 'depreciation.edit') }}
                      </button>
                    }
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>
        <p class="hint">{{ t('ownerUse') }}</p>
      }
    </ng-container>
  `,
  styles: `
    .filters {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-3);
      align-items: baseline;
    }
    .filters mat-form-field {
      width: 220px;
    }
    .tiles {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-3);
      margin: var(--ot-space-2) 0 var(--ot-space-4);
    }
    .tile {
      display: flex;
      flex-direction: column;
      min-width: 160px;
      padding: var(--ot-space-3) var(--ot-space-4);
      border-radius: 12px;
      background: var(--mat-sys-surface-container);
    }
    .tile .value {
      font: var(--mat-sys-title-large);
    }
    .tile .label,
    .hint,
    .missing {
      color: var(--mat-sys-on-surface-variant);
    }
    .lines {
      max-width: 760px;
    }
    .lines td:first-child {
      width: 48px;
    }
    .lines th[scope='row'] {
      font-weight: normal;
    }
    .number {
      text-align: right !important;
      white-space: nowrap;
    }
    .item td {
      font: var(--mat-sys-body-small);
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class TaxOverviewPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);
  protected readonly properties = inject(PropertyOptions);

  protected readonly years = taxYears();
  protected readonly year = signal(this.years[1]);
  /** The chosen property; the first one until the user chooses. */
  protected readonly propertyId = linkedSignal<number | null>(() => {
    const first = this.properties.options()[0];
    return first ? +first.value : null;
  });
  protected readonly ownerId = signal<number | null>(null);
  protected readonly open = signal<ReadonlySet<string>>(new Set());

  protected readonly owners = resource({
    loader: () => this.api.invoke(listContacts, { types: ['OWNER'], size: 200, sort: 'name' }),
  });
  protected readonly overview = resource({
    params: () => {
      const propertyId = this.propertyId();
      return propertyId === null
        ? undefined
        : {
            year: this.year(),
            propertyId,
            ...(this.ownerId() ? { ownerId: this.ownerId()! } : {}),
          };
    },
    loader: ({ params }) => this.api.invoke(getTaxOverview, params),
  });
  /** The jurisdiction of a property outside Germany (409 LEGAL_AREA_NOT_COVERED). */
  protected readonly notCovered = computed<Jurisdiction | null>(() => {
    const problem = this.overview.error() ? problemOf(this.overview.error()) : undefined;
    if (problem?.code !== 'LEGAL_AREA_NOT_COVERED') {
      return null;
    }
    return ((problem as { jurisdiction?: Jurisdiction }).jurisdiction ?? 'OTHER') as Jurisdiction;
  });
  protected readonly sections = computed(() => {
    const lines = this.overview.hasValue() ? (this.overview.value().lines ?? []) : [];
    return [
      // Income adds, expenses take; a negative income line (e.g. a refund of a statement) shows as expense.
      { key: 'incomeSection', sign: 1, lines: linesOf(lines, INCOME_KINDS) },
      { key: 'expenseSection', sign: -1, lines: linesOf(lines, EXPENSE_KINDS) },
    ];
  });
  protected readonly fileName = computed(() => `tax-overview-${this.year()}`);

  protected readonly exporter: Exporter = (format, language) =>
    this.api.invoke(exportTaxOverview, {
      year: this.year(),
      propertyId: this.propertyId()!,
      ...(this.ownerId() ? { ownerId: this.ownerId()! } : {}),
      format,
      language,
    });

  protected toggle(kind: string): void {
    const open = new Set(this.open());
    if (open.has(kind)) {
      open.delete(kind);
    } else {
      open.add(kind);
    }
    this.open.set(open);
  }

  protected editDepreciation(building: TaxBuildingDepreciation): void {
    this.dialog
      .open(DepreciationDialog, { data: building })
      .afterClosed()
      .subscribe((saved) => {
        if (saved) {
          this.overview.reload();
        }
      });
  }

  protected itemText(text: string | undefined): string {
    return text === 'MODERNIZATION'
      ? this.transloco.translate('taxOverview.modernization')
      : (text ?? '');
  }

  protected money(value: number | null | undefined): string {
    return formatMoney(value ?? 0, this.transloco.getActiveLang());
  }

  protected date(value: string | null | undefined): string {
    return formatDate(value, this.transloco.getActiveLang());
  }

  protected percent(value: number | null | undefined): string {
    return `${(value ?? 0).toLocaleString(this.transloco.getActiveLang(), { minimumFractionDigits: 1 })} %`;
  }
}
