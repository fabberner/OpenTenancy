import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
  signal,
} from '@angular/core';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, FinanceMonth, getFinanceReport, exportReport } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { ChartSeries, OtChart } from '../../core/charts/chart';
import { KpiTile, ReportCard } from './report-ui';
import { ExportButton, Exporter } from '../../core/export/export-button';
import { formatDate, formatMoney } from '../../core/format';
import { EXPENSE_GROUPS } from '../utility/expense-groups';
import {
  ReportExportKind,
  ReportFilter,
  alignedValues,
  comparisonParams,
  foldSeries,
  loadComparisons,
  monthLabel,
  reportParams,
  sameParams,
  total,
} from './reports';

/** One column of the finance chart: a month or a year with its income and expenses. */
export interface FinancePeriod {
  readonly label: string;
  readonly baseRent: number;
  readonly prepayments: number;
  readonly statementBalances: number;
  readonly otherIncome: number;
  readonly expenses: Readonly<Record<string, number>>;
  readonly result: number;
}

/** Months as they are, or summed per year (decision 225). */
export function financePeriods(
  months: readonly FinanceMonth[],
  yearly: boolean,
  label: (month: string) => string,
): FinancePeriod[] {
  const periods = new Map<string, FinancePeriod>();
  for (const m of months) {
    const key = yearly ? (m.month ?? '').slice(0, 4) : (m.month ?? '');
    const before = periods.get(key);
    const expenses: Record<string, number> = { ...before?.expenses };
    for (const [group, amount] of Object.entries(m.expenses ?? {})) {
      expenses[group] = total([expenses[group], amount]);
    }
    periods.set(key, {
      label: yearly ? key : label(key),
      baseRent: total([before?.baseRent, m.baseRent]),
      prepayments: total([before?.prepayments, m.prepayments]),
      statementBalances: total([before?.statementBalances, m.statementBalances]),
      otherIncome: total([before?.otherIncome, m.otherIncome]),
      expenses,
      result: total([before?.result, m.result]),
    });
  }
  return [...periods.values()];
}

/** Reports › Finances (requirement 068, decisions 225, 236): income and expenses by payment date. */
@Component({
  selector: 'ot-finances-report',
  imports: [ExportButton, MatButtonToggleModule, OtChart, TranslocoDirective, KpiTile, ReportCard],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: './report-sections.scss',
  template: `
    <ng-container *transloco="let t; read: 'reports'">
      <div class="kpis" data-testid="finances-kpis">
        <ot-kpi-tile
          [label]="t('finances.income')"
          [value]="money(sum('income'))"
          [detail]="t('finances.kpi.incomeDetail', { base: money(sum('baseRent')), prepayments: money(sum('prepayments')) })"
          [comparison]="earlierSum('income')"
          [loading]="report.isLoading()"
          testId="finances-income"
        />
        <ot-kpi-tile
          [label]="t('finances.expenses')"
          [value]="money(sum('expenseTotal'))"
          [comparison]="earlierSum('expenseTotal')"
          [loading]="report.isLoading()"
          testId="finances-expenses"
        />
        <ot-kpi-tile
          [label]="t('finances.result')"
          [value]="money(sum('result'))"
          [comparison]="earlierSum('result')"
          [loading]="report.isLoading()"
          testId="finances-result"
        />
        <ot-kpi-tile
          [label]="t('finances.kpi.openBills')"
          [value]="money(openBillsTotal())"
          [detail]="t('finances.kpi.openBillsDetail', { count: report.hasValue() ? (report.value().openBills?.length ?? 0) : 0 })"
          [loading]="report.isLoading()"
          testId="finances-open-bills"
        />
      </div>
      <ot-report-card [title]="t('finances.title')" [description]="t('finances.titleDescription')" testId="report-finances">
          @if (currentUser.canExportReports()) {
            <ot-export-button actions
              [exporter]="exporter('FINANCES')"
              fileName="income-and-expenses"
              testId="export-FINANCES"
            />
          }
        <mat-button-toggle-group
          [value]="yearly()"
          (change)="yearly.set($event.value)"
          [attr.aria-label]="t('finances.view')"
        >
          <mat-button-toggle [value]="false">{{ t('finances.monthly') }}</mat-button-toggle>
          <mat-button-toggle [value]="true" data-testid="finances-yearly">{{
            t('finances.yearly')
          }}</mat-button-toggle>
        </mat-button-toggle-group>
        <ot-chart
          [title]="t('finances.chart')"
          [labels]="labels()"
          [series]="series()"
          [stacked]="true"
          [height]="340"
          [empty]="t('finances.empty')"
          [loading]="report.isLoading()"
          testId="chart-finances"
          fileName="income-and-expenses"
        />
        <p class="hint">{{ t('finances.hint') }}</p>
        @if (report.hasValue() && (report.value().openBills?.length ?? 0) > 0) {
          <div class="table-box">
            <table class="report-table" data-testid="open-bills">
              <caption class="hint">{{ t('finances.openBills') }}</caption>
              <thead>
                <tr>
                  <th>{{ t('costs.date') }}</th>
                  <th>{{ t('property') }}</th>
                  <th>{{ t('finances.costType') }}</th>
                  <th>{{ t('costs.vendor') }}</th>
                  <th class="number">{{ t('costs.amount') }}</th>
                </tr>
              </thead>
              <tbody>
                @for (b of report.value().openBills; track b.billId) {
                  <tr>
                    <td>{{ date(b.invoiceDate) }}</td>
                    <td>{{ b.propertyName }}</td>
                    <td>{{ b.costTypeName }}</td>
                    <td>{{ b.vendorName ?? '–' }}</td>
                    <td class="number">{{ money(b.amount) }}</td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        }
      </ot-report-card>
    </ng-container>
  `,
})
export class FinancesReport {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);

  readonly filter = input.required<ReportFilter>();
  protected readonly currentUser = inject(CurrentUserService);
  private readonly exporters = new Map<ReportExportKind, Exporter>();

  /** The export of a section with the filter of the page (requirement 069). */
  protected exporter(kind: ReportExportKind): Exporter {
    let exporter = this.exporters.get(kind);
    if (!exporter) {
      exporter = (format, language) =>
        this.api.invoke(exportReport, { kind, format, language, ...reportParams(this.filter()) });
      this.exporters.set(kind, exporter);
    }
    return exporter;
  }
  protected readonly yearly = signal(false);

  /** The parameters of the report; a change of the comparison alone does not reload it. */
  private readonly params = computed(() => reportParams(this.filter()), { equal: sameParams });
  protected readonly report = resource({
    params: () => this.params(),
    loader: ({ params }) => this.api.invoke(getFinanceReport, params),
  });
  private readonly months = computed(() =>
    this.report.hasValue() ? (this.report.value().months ?? []) : [],
  );
  private readonly monthKeys = computed(() => this.months().map((m) => (m.month ?? '').slice(0, 7)));
  /** The finances of the same months 1–3 years earlier (decision 609). */
  protected readonly earlier = resource({
    params: () => comparisonParams(this.filter(), this.monthKeys()),
    loader: ({ params }) => loadComparisons(params, (p) => this.api.invoke(getFinanceReport, p)),
  });
  private readonly comparisons = computed(() => (this.earlier.hasValue() ? this.earlier.value() : []));
  private readonly periods = computed(() =>
    financePeriods(this.months(), this.yearly(), (m) =>
      monthLabel(m, this.transloco.getActiveLang()),
    ),
  );
  protected readonly labels = computed(() => this.periods().map((p) => p.label));
  protected readonly series = computed<ChartSeries[]>(() => {
    const t = (key: string) => this.transloco.translate(key);
    const p = this.periods();
    const income: ChartSeries[] = [
      { label: t('reports.finances.coldRent'), data: p.map((x) => x.baseRent), color: 1, stack: 'in' },
      { label: t('reports.finances.prepayments'), data: p.map((x) => x.prepayments), color: 2, stack: 'in' },
      {
        label: t('reports.finances.statementBalances'),
        data: p.map((x) => x.statementBalances),
        color: 3,
        stack: 'in',
      },
      { label: t('reports.finances.otherIncome'), data: p.map((x) => x.otherIncome), color: 4, stack: 'in' },
    ];
    // Expense groups of the bills, then interest and repayment of loans (requirement 070).
    const keys: readonly string[] = [...EXPENSE_GROUPS, 'LOAN_INTEREST', 'LOAN_REPAYMENT'];
    const groups = keys.filter((g) => p.some((x) => (x.expenses[g] ?? 0) !== 0));
    // The three largest groups in slots 5–7, the rest as "Other expenses" (requirement 088: no repeated colours).
    const expenses: ChartSeries[] = foldSeries(
      groups.map((g) => ({
        label: g.startsWith('LOAN_') ? t('reports.finances.' + g) : t('costTypes.groups.' + g),
        data: p.map((x) => -(x.expenses[g] ?? 0)),
      })),
      t('reports.finances.otherExpenses'),
      'out',
      3,
    ).map((s) => ({ ...s, color: typeof s.color === 'number' ? s.color + 4 : s.color }));
    return [
      ...income,
      ...expenses,
      { label: t('reports.finances.result'), data: p.map((x) => x.result), color: 'ink', type: 'line' },
      // The monthly view compares the result with each earlier year as a dashed line (decision 609).
      ...(this.yearly()
        ? []
        : this.comparisons().map<ChartSeries>((c) => ({
            label: c.label,
            data: alignedValues(this.monthKeys(), c.report.months ?? [], c.years, (m) => m.result),
            color: 'ink',
            type: 'line',
            dashed: c.years,
          }))),
    ];
  });

  /** The sum of the first earlier year for a key figure, e.g. "2025: 12,345.00 €" (decision 609). */
  protected earlierSum(field: 'income' | 'expenseTotal' | 'result'): string {
    const first = this.comparisons().at(0);
    return first
      ? this.transloco.translate('reports.filter.compare.value', {
          year: first.label,
          value: this.money(total((first.report.months ?? []).map((m) => m[field]))),
        })
      : '';
  }

  protected sum(field: 'income' | 'expenseTotal' | 'result' | 'baseRent' | 'prepayments'): number {
    return total(this.months().map((m) => m[field]));
  }

  protected readonly openBillsTotal = computed(() =>
    total((this.report.hasValue() ? (this.report.value().openBills ?? []) : []).map((b) => b.amount)),
  );

  protected money(value: number | null | undefined): string {
    return value === null || value === undefined
      ? '–'
      : formatMoney(value, this.transloco.getActiveLang());
  }

  protected date(value: string | null | undefined): string {
    return value ? formatDate(value, this.transloco.getActiveLang()) : '–';
  }
}
