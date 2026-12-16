import { ChangeDetectionStrategy, Component, computed, inject, input, resource } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  RentRollRow,
  getArrearsReport,
  getReceivedReport,
  ReceivedMonth,
  getRentRoll, exportReport } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { ChartSeries, OtChart } from '../../core/charts/chart';
import { KpiTile, ReportCard } from './report-ui';
import { ExportButton, Exporter } from '../../core/export/export-button';
import { formatDate, formatDecimal, formatMoney } from '../../core/format';
import {
  ReportExportKind,
  ReportFilter,
  alignedValues,
  comparisonParams,
  loadComparisons,
  monthLabel,
  reportParams,
  sameParams,
  total,
} from './reports';

/** Sums of the rent roll of one property (decision 230). */
export interface RentRollGroup {
  readonly propertyName: string;
  readonly rows: readonly RentRollRow[];
  readonly baseRent: number;
  readonly prepayments: number;
  readonly other: number;
  readonly total: number;
}

/** Rows of the rent roll grouped by property with their sums. */
export function rentRollGroups(rows: readonly RentRollRow[]): RentRollGroup[] {
  const groups = new Map<string, RentRollRow[]>();
  for (const row of rows) {
    const name = row.propertyName ?? '';
    groups.set(name, [...(groups.get(name) ?? []), row]);
  }
  return [...groups.entries()].map(([propertyName, of]) => ({
    propertyName,
    rows: of,
    baseRent: total(of.map((r) => r.baseRent)),
    prepayments: total(of.map((r) => (r.utilityPrepayment ?? 0) + (r.heatingPrepayment ?? 0))),
    other: total(of.map((r) => r.otherRent)),
    total: total(of.map((r) => r.total)),
  }));
}

/** The rent received in a month: paid in time and paid late. */
export function receivedRent(month: ReceivedMonth): number {
  return total([month.inTime, month.late]);
}

/** Share of the due rent paid in time over months, with the sums paid late and missing. */
export function inTimeTotals(months: readonly ReceivedMonth[]): {
  inTimeRate: number | undefined;
  late: number;
  missing: number;
} {
  const inTime = total(months.map((x) => x.inTime));
  const late = total(months.map((x) => x.late));
  const missing = total(months.map((x) => x.missing));
  const due = inTime + late + missing;
  return { inTimeRate: due > 0 ? Math.round((inTime / due) * 1000) / 10 : undefined, late, missing };
}

/** Reports › Rents and arrears (requirement 068, decisions 230, 231). */
@Component({
  selector: 'ot-rents-report',
  imports: [ExportButton, OtChart, RouterLink, TranslocoDirective, KpiTile, ReportCard],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: './report-sections.scss',
  template: `
    <ng-container *transloco="let t; read: 'reports'">
      <div class="kpis" data-testid="rents-kpis">
        <ot-kpi-tile
          [label]="t('rents.kpi.monthly')"
          [value]="money(rollTotals().total)"
          [detail]="t('rents.kpi.monthlyDetail', { base: money(rollTotals().baseRent) })"
          [loading]="roll.isLoading()"
          testId="kpi-monthly-rent"
        />
        <ot-kpi-tile
          [label]="t('rents.kpi.perSqm')"
          [value]="money(rollTotals().perSqm)"
          [detail]="t('rents.kpi.perSqmDetail', { count: rollTotals().leases })"
          [loading]="roll.isLoading()"
          testId="kpi-rent-per-sqm"
        />
        <ot-kpi-tile
          [label]="t('rents.kpi.inTime')"
          [value]="percent(receivedTotals().inTimeRate)"
          [detail]="
            t('rents.kpi.inTimeDetail', {
              late: money(receivedTotals().late),
              missing: money(receivedTotals().missing),
            })
          "
          [comparison]="earlierInTime()"
          [loading]="received.isLoading()"
          testId="kpi-in-time"
        />
        <ot-kpi-tile
          [label]="t('rents.kpi.arrears')"
          [value]="money(arrears.hasValue() ? arrears.value().total : undefined)"
          [detail]="t('rents.kpi.arrearsDetail', { count: arrears.hasValue() ? (arrears.value().leases?.length ?? 0) : 0 })"
          [loading]="arrears.isLoading()"
          testId="kpi-arrears"
        />
      </div>
      <ot-report-card [title]="t('rents.roll')" [description]="t('rents.rollDescription')" testId="report-rent-roll">
          @if (currentUser.canExportReports()) {
            <ot-export-button actions
              [exporter]="exporter('RENT_ROLL')"
              fileName="rent-roll"
              testId="export-RENT_ROLL"
            />
          }
        <div class="table-box">
          <table class="report-table" data-testid="rent-roll">
            <thead>
              <tr>
                <th>{{ t('rents.unit') }}</th>
                <th>{{ t('rents.tenant') }}</th>
                <th class="number">{{ t('rents.area') }}</th>
                <th class="number">{{ t('rents.baseRent') }}</th>
                <th class="number">{{ t('rents.prepayments') }}</th>
                <th class="number">{{ t('rents.other') }}</th>
                <th class="number">{{ t('rents.total') }}</th>
                <th class="number">{{ t('rents.perSqm') }}</th>
                <th>{{ t('rents.lastChange') }}</th>
              </tr>
            </thead>
            <tbody>
              @for (g of rollGroups(); track g.propertyName) {
                <tr>
                  <th colspan="9">{{ g.propertyName }}</th>
                </tr>
                @for (r of g.rows; track $index) {
                  <tr [attr.data-testid]="r.vacant ? 'roll-vacant' : 'roll-lease-' + r.leaseId">
                    <td>{{ r.unitNames?.join(', ') }}</td>
                    <td>
                      @if (r.vacant) {
                        <span class="hint">{{ t('rents.vacant') }}</span>
                      } @else {
                        <a [routerLink]="['/leases', r.leaseId]">{{
                          r.tenantNames?.join('; ') || r.reference
                        }}</a>
                      }
                    </td>
                    <td class="number">{{ number(r.area) }}</td>
                    <td class="number">{{ money(r.baseRent) }}</td>
                    <td class="number">
                      {{ money((r.utilityPrepayment ?? 0) + (r.heatingPrepayment ?? 0)) }}
                    </td>
                    <td class="number">{{ money(r.otherRent) }}</td>
                    <td class="number">{{ money(r.total) }}</td>
                    <td class="number">{{ money(r.baseRentPerSqm) }}</td>
                    <td>{{ date(r.lastRentChange) }}</td>
                  </tr>
                }
                <tr class="sum">
                  <td colspan="3">{{ t('rents.sum', { property: g.propertyName }) }}</td>
                  <td class="number">{{ money(g.baseRent) }}</td>
                  <td class="number">{{ money(g.prepayments) }}</td>
                  <td class="number">{{ money(g.other) }}</td>
                  <td class="number">{{ money(g.total) }}</td>
                  <td colspan="2"></td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      </ot-report-card>
      <ot-report-card [title]="t('rents.received')" [description]="t('rents.receivedDescription')" testId="report-received">
          @if (currentUser.canExportReports()) {
            <ot-export-button actions
              [exporter]="exporter('RECEIVED')"
              fileName="expected-and-received-rent"
              testId="export-RECEIVED"
            />
          }
        <ot-chart
          [title]="t('rents.receivedChart')"
          [labels]="receivedLabels()"
          [series]="receivedSeries()"
          [stacked]="true"
          [legend]="comparisons().length > 0"
          [empty]="t('rents.noCharges')"
          [loading]="received.isLoading()"
          testId="chart-received"
          fileName="expected-and-received-rent"
        />
        @if (received.hasValue() && (received.value().leases?.length ?? 0) > 0) {
          <div class="legend">
            @for (s of statuses; track s) {
              <span><i class="status" [class]="s" aria-hidden="true"></i>{{ t('rents.status.' + s) }}</span>
            }
          </div>
          <div class="table-box">
            <table class="report-table" data-testid="received-matrix">
              <thead>
                <tr>
                  <th>{{ t('rents.lease') }}</th>
                  @for (l of receivedLabels(); track $index) {
                    <th class="number">{{ l }}</th>
                  }
                </tr>
              </thead>
              <tbody>
                @for (l of received.value().leases; track l.leaseId) {
                  <tr>
                    <td>
                      <a [routerLink]="['/leases', l.leaseId]" [queryParams]="{ tab: 'account' }">{{
                        l.tenantNames?.join('; ') || l.reference
                      }}</a>
                      <div class="hint">{{ l.propertyName }}</div>
                    </td>
                    @for (c of l.months; track $index) {
                      <td class="number">
                        <i
                          class="status"
                          role="img"
                          [class]="c.status"
                          [attr.title]="t('rents.status.' + c.status)"
                          [attr.aria-label]="t('rents.status.' + c.status)"
                        ></i>
                      </td>
                    }
                  </tr>
                }
              </tbody>
            </table>
          </div>
          <p class="hint">
            {{ t('rents.inTimeHint', { days: received.value().missingAfterDays ?? 3 }) }}
          </p>
        }
      </ot-report-card>
      <ot-report-card [title]="t('rents.arrears')" [description]="t('rents.arrearsDescription')" testId="report-arrears">
          @if (currentUser.canExportReports()) {
            <ot-export-button actions
              [exporter]="exporter('ARREARS')"
              fileName="arrears"
              testId="export-ARREARS"
            />
          }
        <div class="charts">
          <ot-chart
            type="doughnut"
            [title]="t('rents.arrearsByAge')"
            [labels]="bandLabels()"
            [series]="bandSeries()"
            [empty]="t('rents.noArrears')"
            [loading]="arrears.isLoading()"
          testId="chart-arrears"
            fileName="arrears-by-age"
          />
          @if (arrears.hasValue() && (arrears.value().leases?.length ?? 0) > 0) {
            <div class="table-box">
              <table class="report-table" data-testid="arrears-table">
                <thead>
                  <tr>
                    <th>{{ t('rents.lease') }}</th>
                    <th class="number">{{ t('rents.missing') }}</th>
                    <th>{{ t('rents.oldestDue') }}</th>
                    <th>{{ t('rents.age') }}</th>
                  </tr>
                </thead>
                <tbody>
                  @for (a of arrears.value().leases; track a.leaseId) {
                    <tr>
                      <td>
                        <a [routerLink]="['/leases', a.leaseId]" [queryParams]="{ tab: 'account' }">{{
                          a.tenantNames?.join('; ') || a.reference
                        }}</a>
                        <div class="hint">{{ a.propertyName }}</div>
                      </td>
                      <td class="number">{{ money(a.total) }}</td>
                      <td>{{ date(a.oldestDueDate) }}</td>
                      <td>{{ t('bands.' + a.ageBand) }}</td>
                    </tr>
                  }
                  <tr class="sum">
                    <td>{{ t('rents.total') }}</td>
                    <td class="number">{{ money(arrears.value().total) }}</td>
                    <td colspan="2"></td>
                  </tr>
                </tbody>
              </table>
            </div>
          }
        </div>
      </ot-report-card>
    </ng-container>
  `,
})
export class RentsReport {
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
  protected readonly statuses = ['PAID', 'PAID_LATE', 'PARTLY_PAID', 'MISSING', 'NOT_YET_DUE'];

  private readonly owner = computed(() => {
    const f = this.filter();
    return reportParams({ ...f, from: null, to: null });
  });
  protected readonly roll = resource({
    params: () => this.owner(),
    loader: ({ params }) => this.api.invoke(getRentRoll, params),
  });
  /** The parameters of the received rent; a change of the comparison alone does not reload it. */
  private readonly params = computed(() => reportParams(this.filter()), { equal: sameParams });
  protected readonly received = resource({
    params: () => this.params(),
    loader: ({ params }) => this.api.invoke(getReceivedReport, params),
  });
  /** The received rent of the same months 1–3 years earlier (decision 609). */
  protected readonly earlier = resource({
    params: () => comparisonParams(this.filter(), this.monthKeys()),
    loader: ({ params }) => loadComparisons(params, (p) => this.api.invoke(getReceivedReport, p)),
  });
  protected readonly arrears = resource({
    params: () => this.owner(),
    loader: ({ params }) => this.api.invoke(getArrearsReport, params),
  });

  protected readonly rollGroups = computed(() =>
    this.roll.hasValue() ? rentRollGroups(this.roll.value()) : [],
  );
  private readonly months = computed(() =>
    this.received.hasValue() ? (this.received.value().months ?? []) : [],
  );
  private readonly monthKeys = computed(() => this.months().map((m) => (m.month ?? '').slice(0, 7)));
  protected readonly comparisons = computed(() => (this.earlier.hasValue() ? this.earlier.value() : []));
  /** Monthly rent of the let units and the base rent per m² (key figures, requirement 088). */
  protected readonly rollTotals = computed(() => {
    const rows = (this.roll.hasValue() ? this.roll.value() : []).filter((r) => !r.vacant);
    const baseRent = total(rows.map((r) => r.baseRent));
    const area = total(rows.map((r) => r.area));
    return {
      total: total(rows.map((r) => r.total)),
      baseRent,
      perSqm: area > 0 ? Math.round((baseRent / area) * 100) / 100 : undefined,
      leases: new Set(rows.map((r) => r.leaseId)).size,
    };
  });
  /** Share of the due rent paid in time over the period. */
  protected readonly receivedTotals = computed(() => inTimeTotals(this.months()));
  /** The share paid in time of the first earlier year, e.g. "2025: 92.5 %" (decision 609). */
  protected readonly earlierInTime = computed(() => {
    const first = this.comparisons().at(0);
    return first
      ? this.transloco.translate('reports.filter.compare.value', {
          year: first.label,
          value: this.percent(inTimeTotals(first.report.months ?? []).inTimeRate),
        })
      : '';
  });

  protected percent(value: number | undefined): string {
    return value === undefined ? '–' : `${formatDecimal(value, this.transloco.getActiveLang(), 1)} %`;
  }
  protected readonly receivedLabels = computed(() =>
    this.months().map((m) => monthLabel(m.month ?? '', this.transloco.getActiveLang())),
  );
  protected readonly receivedSeries = computed<ChartSeries[]>(() => {
    const t = (key: string) => this.transloco.translate('reports.rents.status.' + key);
    const m = this.months();
    return [
      { label: t('PAID'), data: m.map((x) => x.inTime ?? 0), color: 'good', stack: 'rent' },
      { label: t('PAID_LATE'), data: m.map((x) => x.late ?? 0), color: 'warning', stack: 'rent' },
      { label: t('MISSING'), data: m.map((x) => x.missing ?? 0), color: 'critical', stack: 'rent' },
      { label: t('NOT_YET_DUE'), data: m.map((x) => x.notYetDue ?? 0), color: 'neutral', stack: 'rent' },
      // The received rent (in time + late) of each earlier year as a dashed line (decision 609).
      ...this.comparisons().map<ChartSeries>((c) => ({
        label: c.label,
        data: alignedValues(this.monthKeys(), c.report.months ?? [], c.years, receivedRent),
        color: 'ink',
        type: 'line',
        dashed: c.years,
      })),
    ];
  });
  private readonly bands = computed(() =>
    this.arrears.hasValue() ? (this.arrears.value().bands ?? []) : [],
  );
  protected readonly bandLabels = computed(() =>
    this.bands().map((b) => this.transloco.translate('reports.bands.' + b.band)),
  );
  protected readonly bandSeries = computed<ChartSeries[]>(() => [
    {
      label: this.transloco.translate('reports.rents.missing'),
      data: this.bands().map((b) => b.amount ?? 0),
      color: 1,
    },
  ]);

  protected money(value: number | null | undefined): string {
    return value === null || value === undefined
      ? '–'
      : formatMoney(value, this.transloco.getActiveLang());
  }

  protected number(value: number | null | undefined): string {
    return value === null || value === undefined
      ? '–'
      : formatDecimal(value, this.transloco.getActiveLang());
  }

  protected date(value: string | null | undefined): string {
    return value ? formatDate(value, this.transloco.getActiveLang()) : '–';
  }
}
