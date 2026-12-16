import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, DevelopmentPeriod, DevelopmentUnitYear, getPortalDevelopment } from '../../api';
import { ChartSeries, OtChart } from '../../core/charts/chart';
import { formatMoney } from '../../core/format';
import { HelpLink } from '../../help/help-link';
import { ReportCard } from '../reports/report-ui';
import { foldSeries, monthLabel } from '../reports/reports';
import { EXPENSE_GROUPS } from '../utility/expense-groups';
import { PageHeader } from '../../core/layout/page-header';

/** The expense keys of the owner's periods: the expense groups, then house money of let WEG units. */
const EXPENSE_KEYS: readonly string[] = [...EXPENSE_GROUPS, 'HOUSE_MONEY'];

/**
 * The series of the income and expenses chart: income up, the expense groups and the management fee down, the result
 * as a line (requirement 073, like the staff report of requirement 068).
 */
export function developmentSeries(
  periods: readonly DevelopmentPeriod[],
  label: (key: string) => string,
): ChartSeries[] {
  const groups = EXPENSE_KEYS.filter((g) => periods.some((p) => (p.expenses[g] ?? 0) !== 0));
  // Fixed palette order (requirement 088): income 1, management fee 2, the four largest expense groups 3–6, the rest
  // as "other expenses" in the neutral colour, the result in the text colour.
  const expenses = foldSeries(
    groups.map((g) => ({ label: label(g), data: periods.map((p) => -(p.expenses[g] ?? 0)) })),
    label('otherExpenses'),
    'out',
    4,
  ).map((s) => ({ ...s, color: typeof s.color === 'number' ? s.color + 2 : s.color }));
  return [
    { label: label('income'), data: periods.map((p) => p.income), color: 1, stack: 'in' },
    {
      label: label('managementFee'),
      data: periods.map((p) => -p.managementFee),
      color: 2,
      stack: 'out',
    },
    ...expenses,
    {
      label: label('result'),
      data: periods.map((p) => p.result),
      color: 'ink',
      type: 'line' as const,
    },
  ];
}

/** One series per unit of a value of the unit years (vacant days or costs per m²). */
export function unitSeries(
  rows: readonly DevelopmentUnitYear[],
  years: readonly number[],
  value: (row: DevelopmentUnitYear) => number | undefined,
  other = '',
): ChartSeries[] {
  const units = [
    ...new Map(rows.map((r) => [r.unitId, `${r.propertyName} · ${r.unitName}`])).entries(),
  ];
  return foldSeries(
    units.map(([unitId, name]) => ({
      label: name,
      data: years.map((y) => value(rows.find((r) => r.unitId === unitId && r.year === y)!) ?? 0),
    })),
    other,
    'units',
  ).map((series) => ({ label: series.label, data: series.data, color: series.color }));
}

/**
 * Owner portal › Development (requirement 073, decision 233): income and expenses of the owner's rented units by
 * year and month with their share, vacancy and costs per m². Units are named by number and location only.
 */
@Component({
  selector: 'ot-portal-development-page',
  imports: [
    PageHeader,
    ReportCard,
    HelpLink,
    MatButtonToggleModule,
    MatFormFieldModule,
    MatSelectModule,
    OtChart,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'portal.development'">
      <ot-page-header [crumbs]="[{ label: t('back'), link: '/portal/ownership' }]">
        <div class="ot-title">
          <h1>{{ t('title') }}</h1>
          <ot-help-link chapter="portal-owner" anchor="development" />
        </div>
      </ot-page-header>
      <p class="hint">{{ t('intro') }}</p>
      @if (development.error()) {
        <p class="hint" data-testid="development-unavailable">{{ t('unavailable') }}</p>
      }
      @if (development.hasValue()) {
        @let d = development.value();
        <div class="filters">
          @if (d.units.length > 1 || unitId()) {
            <mat-form-field>
              <mat-label>{{ t('unit') }}</mat-label>
              <mat-select
                [value]="unitId() ?? 0"
                (selectionChange)="unitId.set($event.value || null)"
                data-testid="development-unit"
              >
                <mat-option [value]="0">{{ t('allUnits') }}</mat-option>
                @for (u of d.units; track u.unitId) {
                  <mat-option [value]="u.unitId">{{ u.propertyName }} · {{ u.name }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          }
          <mat-button-toggle-group
            [value]="monthly()"
            (change)="monthly.set($event.value)"
            [attr.aria-label]="t('view')"
          >
            <mat-button-toggle [value]="false">{{ t('years') }}</mat-button-toggle>
            <mat-button-toggle [value]="true" data-testid="development-monthly">{{
              t('months')
            }}</mat-button-toggle>
          </mat-button-toggle-group>
        </div>
        <ot-report-card class="section" [title]="t('finances')">
          <ot-chart
            [title]="t('finances')"
            [labels]="labels()"
            [series]="series()"
            [stacked]="true"
            [height]="300"
            [empty]="t('empty')"
            [loading]="development.isLoading()"
            testId="chart-development"
            fileName="development"
          />
          @if (before()) {
            <p class="hint" data-testid="development-before">
              {{ t('beforeOwnership', { periods: before() }) }}
            </p>
          }
          <p class="hint">{{ t('financesHint') }}</p>
        </ot-report-card>
        <ot-report-card class="section" [title]="t('vacancy')">
          <ot-chart
            [title]="t('vacantDays')"
            [labels]="yearLabels()"
            [series]="vacancySeries()"
            format="number"
            [height]="240"
            [empty]="t('empty')"
            [loading]="development.isLoading()"
            testId="chart-development-vacancy"
            fileName="vacancy"
          />
          <p class="hint">{{ t('lostBaseRent', { amount: money(lostBaseRent()) }) }}</p>
        </ot-report-card>
        <ot-report-card class="section" [title]="t('costs')">
          <ot-chart
            [title]="t('costsPerSqm')"
            [labels]="yearLabels()"
            [series]="costSeries()"
            [height]="240"
            [empty]="t('noStatements')"
            [loading]="development.isLoading()"
            testId="chart-development-costs"
            fileName="costs-per-sqm"
          />
        </ot-report-card>
      }
    </ng-container>
  `,
  styles: `
    .filters {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-3);
      align-items: center;
      margin-bottom: var(--ot-space-2);
    }
    .filters mat-form-field {
      width: min(320px, 100%);
    }
    .section {
      display: block;
      margin: var(--ot-space-4) 0 var(--ot-space-5);
      min-width: 0;
    }
    /* Charts follow the width of the phone (requirement 073). */
    ot-chart {
      display: block;
      width: 100%;
      min-width: 0;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class PortalDevelopmentPage {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);

  protected readonly unitId = signal<number | null>(null);
  protected readonly monthly = signal(false);

  protected readonly development = resource({
    params: () => (this.unitId() ? { unitId: this.unitId()! } : {}),
    loader: ({ params }) => this.api.invoke(getPortalDevelopment, params),
  });

  private readonly periods = computed<readonly DevelopmentPeriod[]>(() => {
    if (!this.development.hasValue()) {
      return [];
    }
    const d = this.development.value();
    return this.monthly() ? d.months : d.years;
  });
  protected readonly labels = computed(() =>
    this.periods().map((p) =>
      this.monthly() ? monthLabel(p.period, this.transloco.getActiveLang()) : p.period,
    ),
  );
  protected readonly series = computed(() =>
    developmentSeries(this.periods(), (key) =>
      EXPENSE_KEYS.includes(key) && key !== 'HOUSE_MONEY'
        ? this.transloco.translate('costTypes.groups.' + key)
        : this.transloco.translate('portal.development.series.' + key),
    ),
  );
  protected readonly before = computed(() =>
    this.periods()
      .filter((p) => p.beforeOwnership)
      .map((p) =>
        this.monthly() ? monthLabel(p.period, this.transloco.getActiveLang()) : p.period,
      )
      .join(', '),
  );
  private readonly years = computed(() =>
    this.development.hasValue() ? this.development.value().years.map((y) => Number(y.period)) : [],
  );
  protected readonly yearLabels = computed(() => this.years().map(String));
  private readonly unitYears = computed(() =>
    this.development.hasValue() ? this.development.value().unitYears : [],
  );
  protected readonly vacancySeries = computed(() =>
    unitSeries(
      this.unitYears(),
      this.years(),
      (r) => r?.vacantDays,
      this.transloco.translate('portal.development.otherUnits'),
    ),
  );
  protected readonly costSeries = computed(() =>
    unitSeries(
      this.unitYears(),
      this.years(),
      (r) => r?.costsPerSqmMonth,
      this.transloco.translate('portal.development.otherUnits'),
    ),
  );
  protected readonly lostBaseRent = computed(() =>
    this.unitYears().reduce((sum, r) => sum + r.lostBaseRent, 0),
  );

  protected money(value: number): string {
    return formatMoney(value, this.transloco.getActiveLang());
  }
}
