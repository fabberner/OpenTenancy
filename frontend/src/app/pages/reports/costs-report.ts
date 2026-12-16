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
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  CostSeries,
  UnitCosts,
  getCostsPerUnitReport,
  getHeatingReport,
  getOperatingCostReport,
  getRepairReport, exportReport } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { ChartSeries, OtChart } from '../../core/charts/chart';
import { KpiTile, ReportCard } from './report-ui';
import { ExportButton, Exporter } from '../../core/export/export-button';
import { formatDate, formatDecimal, formatMoney } from '../../core/format';
import { ReportFilter, byYear, reportParams, ReportExportKind, completeYears, foldSeries, yearChange } from './reports';
import { EmptyState } from '../../core/layout/empty-state';

/** Most cost types shown on their own in the chart; the rest is summed as "Other". */
const MAX_SERIES = 7;

/** The statement positions (requirement 074) with the highest totals as their own series, the rest as one series (chart colours 1–8). */
export function costSeries(
  costTypes: readonly CostSeries[],
  years: readonly number[],
  other: string,
  lang = 'de',
): ChartSeries[] {
  return foldSeries(
    costTypes.map((c) => ({
      label: (lang === 'de' ? c.name : (c.nameEn ?? c.name)) ?? '',
      data: byYear(c.years, years),
    })),
    other,
    'costs',
    MAX_SERIES,
  );
}

/** Costs per let unit as rows per unit with one value per year (decision 227). */
export function perUnitRows(
  units: readonly UnitCosts[],
): { key: string; unitName: string; propertyName: string; years: Map<number, UnitCosts> }[] {
  const rows = new Map<string, { key: string; unitName: string; propertyName: string; years: Map<number, UnitCosts> }>();
  for (const u of units) {
    const key = String(u.unitId);
    const row = rows.get(key) ?? {
      key,
      unitName: u.unitName ?? '',
      propertyName: u.propertyName ?? '',
      years: new Map<number, UnitCosts>(),
    };
    row.years.set(u.year ?? 0, u);
    rows.set(key, row);
  }
  return [...rows.values()];
}

/** Reports › Costs (requirement 068, decisions 225–227). */
@Component({
  selector: 'ot-costs-report',
  imports: [
    EmptyState,ExportButton, MatButtonToggleModule, OtChart, RouterLink, TranslocoDirective, KpiTile, ReportCard],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: './report-sections.scss',
  template: `
    <ng-container *transloco="let t; read: 'reports'">
      <div class="kpis" data-testid="costs-kpis">
        <ot-kpi-tile
          [label]="t('costs.kpi.operating', { year: latestYear() ?? '' })"
          [value]="money(operatingTotal(latestYear()))"
          [detail]="operatingChange().detail"
          [trend]="operatingChange().trend"
          [loading]="operating.isLoading()"
          testId="kpi-operating"
        />
        <ot-kpi-tile
          [label]="t('costs.kpi.perSqm', { year: latestYear() ?? '' })"
          [value]="money(perSqmMonth())"
          [detail]="t('costs.kpi.perSqmDetail')"
          [loading]="operating.isLoading()"
          testId="kpi-per-sqm"
        />
        <ot-kpi-tile
          [label]="t('costs.kpi.heating', { year: heatingKpiYears().at(-1)?.year ?? '' })"
          [value]="money(heatingKpiYears().at(-1)?.costs)"
          [detail]="heatingChange().detail"
          [trend]="heatingChange().trend"
          [loading]="heating.isLoading()"
          testId="kpi-heating"
        />
        <ot-kpi-tile
          [label]="t('costs.kpi.repairs', { year: repairYear() ?? '' })"
          [value]="money(repairTotal(repairYear()))"
          [detail]="repairChange().detail"
          [trend]="repairChange().trend"
          [loading]="repairs.isLoading()"
          testId="kpi-repairs"
        />
      </div>
      <ot-report-card [title]="t('costs.operating')" [description]="t('costs.operatingDescription')" testId="report-operating">
          @if (currentUser.canExportReports()) {
            <ot-export-button actions
              [exporter]="exporter('OPERATING_COSTS')"
              fileName="operating-costs"
              testId="export-OPERATING_COSTS"
            />
          }
        <mat-button-toggle-group
          [value]="perSqm()"
          (change)="perSqm.set($event.value)"
          [attr.aria-label]="t('costs.view')"
          data-testid="operating-view"
        >
          <mat-button-toggle [value]="false">{{ t('costs.totals') }}</mat-button-toggle>
          <mat-button-toggle [value]="true" data-testid="operating-per-sqm">{{
            t('costs.perSqmMonth')
          }}</mat-button-toggle>
        </mat-button-toggle-group>
        <ot-chart
          [title]="t(perSqm() ? 'costs.perSqmMonth' : 'costs.byCostType')"
          [labels]="yearLabels()"
          [series]="operatingSeries()"
          [stacked]="!perSqm()"
          [empty]="t('costs.noBills')"
          [loading]="operating.isLoading()"
          testId="chart-operating"
          fileName="operating-costs"
        />
      </ot-report-card>
      <ot-report-card [title]="t('costs.perUnit')" [description]="t('costs.perUnitDescription')" testId="report-per-unit">
          @if (currentUser.canExportReports()) {
            <ot-export-button actions
              [exporter]="exporter('COSTS_PER_UNIT')"
              fileName="costs-per-unit"
              testId="export-COSTS_PER_UNIT"
            />
          }
        @if (perUnit.hasValue() && (perUnit.value().units?.length ?? 0) > 0) {
          <div class="table-box">
            <table class="report-table" data-testid="per-unit-table">
              <thead>
                <tr>
                  <th>{{ t('rents.unit') }}</th>
                  @for (y of perUnitYears(); track y) {
                    <th class="number">{{ y }}</th>
                  }
                </tr>
              </thead>
              <tbody>
                @for (r of perUnitTable(); track r.key) {
                  <tr>
                    <td>
                      {{ r.unitName }}
                      <div class="hint">{{ r.propertyName }}</div>
                    </td>
                    @for (y of perUnitYears(); track y) {
                      @let c = r.years.get(y);
                      <td class="number" [class.highlight]="c?.aboveAverage">
                        @if (c) {
                          {{ money(c.perSqmMonth) }}
                          <div class="hint">{{ money(c.costs) }}</div>
                        } @else {
                          –
                        }
                      </td>
                    }
                  </tr>
                }
              </tbody>
            </table>
          </div>
          <p class="hint">{{ t('costs.perUnitHint') }}</p>
        } @else {
          <ot-empty-state [text]="t('costs.noStatements')" data-testid="per-unit-empty" />
        }
      </ot-report-card>
      <ot-report-card [title]="t('costs.heating')" [description]="t('costs.heatingDescription')" testId="report-heating">
          @if (currentUser.canExportReports()) {
            <ot-export-button actions
              [exporter]="exporter('HEATING')"
              fileName="heating-costs"
              testId="export-HEATING"
            />
          }
        <div class="charts">
          <ot-chart
            [title]="t('costs.heatingCosts')"
            [labels]="heatingLabels()"
            [series]="heatingSeries()"
            [empty]="t('costs.noHeating')"
            [loading]="heating.isLoading()"
          testId="chart-heating"
            fileName="heating-costs"
          />
          @if (heating.hasValue()) {
            <div class="table-box">
              <table class="report-table" data-testid="heating-table">
                <thead>
                  <tr>
                    <th>{{ t('year') }}</th>
                    <th class="number">{{ t('costs.costs') }}</th>
                    <th class="number">{{ t('costs.energy') }}</th>
                    <th class="number">{{ t('costs.perSqmYear') }}</th>
                  </tr>
                </thead>
                <tbody>
                  @for (h of heating.value().years; track h.year) {
                    <tr>
                      <td>{{ h.year }}</td>
                      <td class="number">{{ money(h.costs) }}</td>
                      <td class="number">{{ kwh(h.energyKwh) }}</td>
                      <td class="number">{{ money(h.perSqm) }}</td>
                    </tr>
                  }
                </tbody>
              </table>
            </div>
          }
        </div>
      </ot-report-card>
      <ot-report-card [title]="t('costs.repairs')" [description]="t('costs.repairsDescription')" testId="report-repairs">
          @if (currentUser.canExportReports()) {
            <ot-export-button actions
              [exporter]="exporter('REPAIRS')"
              fileName="repair-costs"
              testId="export-REPAIRS"
            />
          }
        <ot-chart
          [title]="t('costs.repairsByProperty')"
          [labels]="yearLabels()"
          [series]="repairSeries()"
          [stacked]="true"
          [empty]="t('costs.noRepairs')"
          [loading]="repairs.isLoading()"
          testId="chart-repairs"
          fileName="repair-costs"
        />
        @if (repairs.hasValue() && (repairs.value().largest?.length ?? 0) > 0) {
          <div class="table-box">
            <table class="report-table" data-testid="largest-repairs">
              <caption class="hint">{{ t('costs.largest') }}</caption>
              <thead>
                <tr>
                  <th>{{ t('costs.date') }}</th>
                  <th>{{ t('property') }}</th>
                  <th>{{ t('costs.vendor') }}</th>
                  <th class="number">{{ t('costs.amount') }}</th>
                  <th>{{ t('costs.ticket') }}</th>
                </tr>
              </thead>
              <tbody>
                @for (b of repairs.value().largest; track b.billId) {
                  <tr>
                    <td>{{ date(b.invoiceDate) }}</td>
                    <td>{{ b.propertyName }}</td>
                    <td>
                      {{ b.vendorName ?? '–' }}
                      @if (b.description) {
                        <div class="hint">{{ b.description }}</div>
                      }
                    </td>
                    <td class="number">{{ money(b.amount) }}</td>
                    <td>
                      @if (b.ticketId) {
                        <a [routerLink]="['/tickets', b.ticketId]">{{ t('costs.openTicket') }}</a>
                      }
                    </td>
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
export class CostsReport {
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
  protected readonly perSqm = signal(false);

  protected readonly operating = resource({
    params: () => reportParams(this.filter()),
    loader: ({ params }) => this.api.invoke(getOperatingCostReport, params),
  });
  protected readonly perUnit = resource({
    params: () => reportParams(this.filter()),
    loader: ({ params }) => this.api.invoke(getCostsPerUnitReport, params),
  });
  protected readonly heating = resource({
    params: () => reportParams(this.filter()),
    loader: ({ params }) => this.api.invoke(getHeatingReport, params),
  });
  protected readonly repairs = resource({
    params: () => reportParams(this.filter()),
    loader: ({ params }) => this.api.invoke(getRepairReport, params),
  });

  private readonly years = computed(() =>
    this.operating.hasValue() ? (this.operating.value().years ?? []) : [],
  );
  protected readonly yearLabels = computed(() => this.years().map(String));
  private readonly kpiYears = computed(() => completeYears(this.years()));
  protected readonly latestYear = computed(() => this.kpiYears().at(-1));
  protected operatingTotal(year: number | undefined): number | undefined {
    return year === undefined || !this.operating.hasValue()
      ? undefined
      : this.operating.value().totals?.[String(year)];
  }
  protected readonly operatingChange = computed(() =>
    this.change(
      this.operatingTotal(this.latestYear()),
      this.operatingTotal(this.kpiYears().at(-2)),
      this.kpiYears().at(-2),
    ),
  );
  protected readonly perSqmMonth = computed(() => {
    const year = this.latestYear();
    return year === undefined || !this.operating.hasValue()
      ? undefined
      : this.operating.value().perSqmMonth?.[String(year)];
  });
  protected readonly heatingKpiYears = computed(() => {
    const complete = completeYears(this.heatingYears().map((h) => h.year ?? 0));
    return this.heatingYears().filter((h) => complete.includes(h.year ?? 0));
  });
  protected readonly heatingChange = computed(() => {
    const years = this.heatingKpiYears();
    return this.change(years.at(-1)?.costs, years.at(-2)?.costs, years.at(-2)?.year);
  });
  private readonly repairKpiYears = computed(() =>
    completeYears(this.repairs.hasValue() ? (this.repairs.value().years ?? []) : []),
  );
  protected readonly repairYear = computed(() => this.repairKpiYears().at(-1));
  protected repairTotal(year: number | undefined): number | undefined {
    return year === undefined || !this.repairs.hasValue()
      ? undefined
      : (this.repairs.value().totals?.[String(year)] ?? 0);
  }
  protected readonly repairChange = computed(() => {
    const years = this.repairKpiYears();
    return this.change(this.repairTotal(years.at(-1)), this.repairTotal(years.at(-2)), years.at(-2));
  });

  private change(current: number | undefined, previous: number | undefined, previousYear: number | undefined) {
    return yearChange(current, previous, previousYear, this.transloco.getActiveLang(), (key, params) =>
      this.transloco.translate(key, params),
    );
  }
  protected readonly operatingSeries = computed<ChartSeries[]>(() => {
    if (!this.operating.hasValue()) {
      return [];
    }
    const report = this.operating.value();
    if (this.perSqm()) {
      return [
        {
          label: this.transloco.translate('reports.costs.perSqmMonth'),
          data: byYear(report.perSqmMonth, this.years()),
          color: 1,
          type: 'line',
        },
      ];
    }
    return costSeries(
      report.costTypes ?? [],
      this.years(),
      this.transloco.translate('reports.costs.otherCostTypes'),
      this.transloco.getActiveLang(),
    );
  });
  protected readonly perUnitTable = computed(() =>
    this.perUnit.hasValue() ? perUnitRows(this.perUnit.value().units ?? []) : [],
  );
  protected readonly perUnitYears = computed(() =>
    [...new Set((this.perUnit.hasValue() ? (this.perUnit.value().units ?? []) : []).map((u) => u.year ?? 0))].sort(
      (a, b) => a - b,
    ),
  );
  protected readonly heatingYears = computed(() =>
    this.heating.hasValue() ? (this.heating.value().years ?? []) : [],
  );
  protected readonly heatingLabels = computed(() => this.heatingYears().map((h) => String(h.year)));
  protected readonly heatingSeries = computed<ChartSeries[]>(() => [
    {
      label: this.transloco.translate('reports.costs.costs'),
      data: this.heatingYears().map((h) => h.costs ?? 0),
      color: 1,
    },
  ]);
  protected readonly repairSeries = computed<ChartSeries[]>(() => {
    if (!this.repairs.hasValue()) {
      return [];
    }
    const years = this.repairs.value().years ?? [];
    return foldSeries(
      (this.repairs.value().properties ?? []).map((p) => ({
        label: p.propertyName ?? '',
        data: byYear(p.years, years),
      })),
      this.transloco.translate('reports.costs.otherProperties'),
      'repairs',
    );
  });

  protected money(value: number | null | undefined): string {
    return value === null || value === undefined
      ? '–'
      : formatMoney(value, this.transloco.getActiveLang());
  }

  protected kwh(value: number | null | undefined): string {
    return value ? `${formatDecimal(value, this.transloco.getActiveLang(), 0)} kWh` : '–';
  }

  protected date(value: string | null | undefined): string {
    return value ? formatDate(value, this.transloco.getActiveLang()) : '–';
  }
}
