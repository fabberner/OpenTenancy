import { ChangeDetectionStrategy, Component, computed, inject, input, resource } from '@angular/core';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, VacancyMonth, getTurnoverReport, getVacancyReport, exportReport } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { ChartSeries, OtChart } from '../../core/charts/chart';
import { ExportButton, Exporter } from '../../core/export/export-button';
import { formatDecimal, formatMoney } from '../../core/format';
import { KpiTile, ReportCard, Trend } from './report-ui';
import {
  ReportExportKind,
  ReportFilter,
  alignedValues,
  comparisonParams,
  loadComparisons,
  monthLabel,
  reportParams,
  sameParams,
  shiftMonth,
  total,
} from './reports';

/** Reports › Letting (requirement 068, decisions 228, 229): vacancy over time, turnover and tenure. */
@Component({
  selector: 'ot-letting-report',
  imports: [ExportButton, KpiTile, OtChart, ReportCard, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: './report-sections.scss',
  template: `
    <ng-container *transloco="let t; read: 'reports'">
      <div class="kpis" data-testid="letting-kpis">
        <ot-kpi-tile
          [label]="t('letting.kpi.vacancyNow')"
          [value]="percent(lastMonth()?.rate)"
          [detail]="vacancyChange()"
          [trend]="vacancyTrend()"
          [comparison]="earlierKpis().rate"
          [loading]="vacancy.isLoading()"
          testId="kpi-vacancy"
        />
        <ot-kpi-tile
          [label]="t('letting.kpi.vacantUnits')"
          [value]="count(lastMonth()?.vacantUnits)"
          [detail]="lastMonth()?.vacantArea ? t('letting.kpi.vacantArea', { area: area(lastMonth()?.vacantArea) }) : ''"
          [comparison]="earlierKpis().units"
          [loading]="vacancy.isLoading()"
          testId="kpi-vacant-units"
        />
        <ot-kpi-tile
          [label]="t('letting.kpi.lostRent')"
          [value]="money(lostInPeriod())"
          [detail]="t('letting.kpi.inPeriod', { months: months().length })"
          [comparison]="earlierKpis().lost"
          [loading]="vacancy.isLoading()"
          testId="kpi-lost-rent"
        />
        <ot-kpi-tile
          [label]="t('letting.kpi.tenure')"
          [value]="years(turnover.hasValue() ? turnover.value().tenure?.runningYears : undefined)"
          [detail]="
            turnover.hasValue()
              ? t('letting.kpi.tenureDetail', {
                  count: turnover.value().tenure?.running ?? 0,
                  ended: years(turnover.value().tenure?.endedYears),
                })
              : ''
          "
          [loading]="turnover.isLoading()"
          testId="kpi-tenure"
        />
      </div>

      <ot-report-card
        [title]="t('letting.vacancy')"
        [description]="t('letting.vacancyDescription')"
        testId="report-vacancy"
      >
        @if (currentUser.canExportReports()) {
          <ot-export-button actions [exporter]="exporter('VACANCY')" fileName="vacancy" testId="export-VACANCY" />
        }
        <div class="charts">
          <ot-chart
            type="line"
            format="percent"
            [title]="t('letting.vacancyRate')"
            [labels]="vacancyLabels()"
            [series]="vacancyRate()"
            [empty]="t('letting.noUnits')"
            [loading]="vacancy.isLoading()"
            testId="chart-vacancy-rate"
            fileName="vacancy-rate"
          />
          <ot-chart
            [title]="t('letting.lostBaseRent')"
            [labels]="vacancyLabels()"
            [series]="lostRent()"
            [empty]="t('letting.noLostRent')"
            [loading]="vacancy.isLoading()"
            testId="chart-lost-rent"
            fileName="lost-base-rent"
          />
        </div>
        @if (vacancy.hasValue() && (vacancy.value().properties?.length ?? 0) > 1) {
          <h3>{{ t('letting.byProperty') }}</h3>
          <div class="table-box">
            <table class="report-table" data-testid="vacancy-properties">
              <thead>
                <tr>
                  <th>{{ t('property') }}</th>
                  <th class="number">{{ t('letting.rateNow') }}</th>
                  <th class="number">{{ t('letting.vacantUnitsNow') }}</th>
                  <th class="number">{{ t('letting.lostInPeriod') }}</th>
                </tr>
              </thead>
              <tbody>
                @for (p of vacancy.value().properties; track p.propertyId) {
                  <tr>
                    <td>{{ p.propertyName }}</td>
                    <td class="number">{{ percent(p.months?.at(-1)?.rate) }}</td>
                    <td class="number">{{ p.months?.at(-1)?.vacantUnits ?? 0 }}</td>
                    <td class="number">{{ money(sumLost(p.months)) }}</td>
                  </tr>
                }
              </tbody>
              <tfoot>
                <tr class="sum">
                  <td>{{ t('letting.allProperties') }}</td>
                  <td class="number">{{ percent(lastMonth()?.rate) }}</td>
                  <td class="number">{{ count(lastMonth()?.vacantUnits) }}</td>
                  <td class="number">{{ money(lostInPeriod()) }}</td>
                </tr>
              </tfoot>
            </table>
          </div>
        }
      </ot-report-card>

      <ot-report-card
        [title]="t('letting.turnover')"
        [description]="t('letting.turnoverDescription')"
        testId="report-turnover"
      >
        @if (currentUser.canExportReports()) {
          <ot-export-button actions [exporter]="exporter('TURNOVER')" fileName="turnover" testId="export-TURNOVER" />
        }
        <ot-chart
          [title]="t('letting.moveOuts')"
          format="number"
          [labels]="turnoverLabels()"
          [series]="moveOuts()"
          [empty]="t('letting.noMoveOuts')"
          [loading]="turnover.isLoading()"
          testId="chart-move-outs"
          fileName="move-outs"
        />
        <h3>{{ t('letting.byYear') }}</h3>
        @if (turnover.hasValue()) {
          <div class="table-box">
            <table class="report-table" data-testid="turnover-table">
              <thead>
                <tr>
                  <th>{{ t('year') }}</th>
                  <th class="number">{{ t('letting.units') }}</th>
                  <th class="number">{{ t('letting.moveOutsShort') }}</th>
                  <th class="number">{{ t('letting.turnoverRate') }}</th>
                  <th class="number">{{ t('letting.vacancyDays') }}</th>
                </tr>
              </thead>
              <tbody>
                @for (y of turnover.value().years; track y.year) {
                  <tr>
                    <td>
                      {{ y.year }}
                      @if (y.partial) {
                        <span class="hint">({{ t('soFar') }})</span>
                      }
                    </td>
                    <td class="number">{{ y.units }}</td>
                    <td class="number">{{ y.moveOuts }}</td>
                    <td class="number">{{ percent(y.rate) }}</td>
                    <td class="number">{{ y.averageVacancyDays ?? '–' }}</td>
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
export class LettingReport {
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

  /** The parameters of the reports; a change of the comparison alone does not reload them. */
  private readonly params = computed(() => reportParams(this.filter()), { equal: sameParams });
  protected readonly vacancy = resource({
    params: () => this.params(),
    loader: ({ params }) => this.api.invoke(getVacancyReport, params),
  });
  /** The vacancy of the same months 1–3 years earlier (decision 609). */
  protected readonly earlier = resource({
    params: () => comparisonParams(this.filter(), this.monthKeys()),
    loader: ({ params }) => loadComparisons(params, (p) => this.api.invoke(getVacancyReport, p)),
  });
  protected readonly turnover = resource({
    params: () => this.params(),
    loader: ({ params }) => this.api.invoke(getTurnoverReport, params),
  });

  protected readonly months = computed(() =>
    this.vacancy.hasValue() ? (this.vacancy.value().months ?? []) : [],
  );
  private readonly monthKeys = computed(() => this.months().map((m) => (m.month ?? '').slice(0, 7)));
  private readonly comparisons = computed(() => (this.earlier.hasValue() ? this.earlier.value() : []));
  protected readonly lastMonth = computed(() => this.months().at(-1));
  protected readonly lostInPeriod = computed(() => total(this.months().map((m) => m.lostBaseRent)));
  /** Change of the vacancy rate since the first month of the period, in percentage points. */
  private readonly vacancyDelta = computed(() => {
    const first = this.months().at(0)?.rate;
    const last = this.lastMonth()?.rate;
    return first === undefined || last === undefined ? null : Math.round((last - first) * 10) / 10;
  });
  protected readonly vacancyTrend = computed<Trend | null>(() => {
    const delta = this.vacancyDelta();
    return delta === null ? null : delta > 0 ? 'up' : delta < 0 ? 'down' : 'flat';
  });
  protected readonly vacancyChange = computed(() => {
    const delta = this.vacancyDelta();
    const first = this.months().at(0)?.month;
    if (delta === null || !first) {
      return '';
    }
    const language = this.transloco.getActiveLang();
    const sign = delta > 0 ? '+' : delta < 0 ? '−' : '±';
    return this.transloco.translate('reports.letting.kpi.vacancyChange', {
      points: `${sign}${formatDecimal(Math.abs(delta), language, 1)}`,
      month: monthLabel(first, language),
    });
  });
  protected readonly vacancyLabels = computed(() =>
    this.months().map((m) => monthLabel(m.month ?? '', this.transloco.getActiveLang())),
  );
  protected readonly vacancyRate = computed<ChartSeries[]>(() => [
    {
      label: this.transloco.translate('reports.letting.vacancyRate'),
      data: this.months().map((m) => m.rate ?? 0),
      color: 1,
    },
    ...this.comparisonSeries((m) => m.rate),
  ]);
  protected readonly lostRent = computed<ChartSeries[]>(() => [
    {
      label: this.transloco.translate('reports.letting.lostBaseRent'),
      data: this.months().map((m) => m.lostBaseRent ?? 0),
      color: 1,
    },
    ...this.comparisonSeries((m) => m.lostBaseRent),
  ]);

  /** One dashed line per earlier year of the comparison, labelled with the year (decision 609). */
  private comparisonSeries(value: (month: VacancyMonth) => number | undefined): ChartSeries[] {
    return this.comparisons().map((c) => ({
      label: c.label,
      data: alignedValues(this.monthKeys(), c.report.months ?? [], c.years, value),
      color: 'ink',
      type: 'line',
      dashed: c.years,
    }));
  }

  /**
   * The key figures of the first earlier year, e.g. "2025: 4.2 %" (decision 609): figures of the last month with the
   * year of that month, the lost rent with the years of the period.
   */
  protected readonly earlierKpis = computed(() => {
    const first = this.comparisons().at(0);
    const last = this.monthKeys().at(-1);
    if (!first || !last) {
      return { rate: '', units: '', lost: '' };
    }
    const months = first.report.months ?? [];
    const year = shiftMonth(last, -first.years).slice(0, 4);
    const line = (y: string, value: string) =>
      this.transloco.translate('reports.filter.compare.value', { year: y, value });
    return {
      rate: line(year, this.percent(months.at(-1)?.rate)),
      units: line(year, this.count(months.at(-1)?.vacantUnits)),
      lost: line(first.label, this.money(this.sumLost(months))),
    };
  });
  private readonly turnoverYears = computed(() =>
    this.turnover.hasValue() ? (this.turnover.value().years ?? []) : [],
  );
  protected readonly turnoverLabels = computed(() =>
    this.turnoverYears().map((y) => String(y.year)),
  );
  protected readonly moveOuts = computed<ChartSeries[]>(() => [
    {
      label: this.transloco.translate('reports.letting.moveOutsShort'),
      data: this.turnoverYears().map((y) => y.moveOuts ?? 0),
      color: 1,
    },
  ]);

  protected percent(value: number | undefined): string {
    return value === undefined ? '–' : `${formatDecimal(value, this.transloco.getActiveLang(), 1)} %`;
  }

  protected count(value: number | undefined): string {
    return value === undefined ? '–' : formatDecimal(value, this.transloco.getActiveLang(), 0);
  }

  protected area(value: number | undefined): string {
    return value === undefined ? '–' : `${formatDecimal(value, this.transloco.getActiveLang(), 0)} m²`;
  }

  protected money(value: number): string {
    return formatMoney(value, this.transloco.getActiveLang());
  }

  protected years(value: number | undefined): string {
    return value === undefined || value === null
      ? '–'
      : this.transloco.translate('reports.letting.years', {
          years: formatDecimal(value, this.transloco.getActiveLang(), 1),
        });
  }

  protected sumLost(months: readonly { lostBaseRent?: number }[] | undefined): number {
    return total((months ?? []).map((m) => m.lostBaseRent));
  }
}
