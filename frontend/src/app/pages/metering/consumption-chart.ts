import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';

/** One month of one service. */
export interface ConsumptionBar {
  readonly period: string;
  readonly amount?: number;
  readonly benchmark?: number;
  readonly estimated: boolean;
  readonly errors: boolean;
}

const HEIGHT = 120;
const BAR_GAP = 2;
const LABEL_HEIGHT = 18;

/**
 * Monthly consumption of one service as bars (requirement 183): one hue for the amount, a tick for the average user
 * of the metering company, estimated months lighter, faulty months marked; every bar has a tooltip and the values are
 * also given as a table.
 */
@Component({
  selector: 'ot-consumption-chart',
  imports: [TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    :host {
      display: block;
    }
    svg {
      width: 100%;
      height: auto;
      display: block;
      overflow: visible;
    }
    .bar {
      fill: var(--mat-sys-primary);
    }
    .bar.estimated {
      fill-opacity: 0.45;
    }
    .bar:hover {
      fill: var(--mat-sys-on-primary-container);
    }
    .benchmark {
      stroke: var(--mat-sys-on-surface);
      stroke-width: 2;
    }
    .error {
      fill: var(--mat-sys-error);
    }
    .axis {
      stroke: var(--mat-sys-outline-variant);
      stroke-width: 1;
    }
    .label {
      fill: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-label-small);
    }
    .legend {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-1) var(--ot-space-4);
      margin: var(--ot-space-1) 0;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .swatch {
      display: inline-block;
      width: 10px;
      height: 10px;
      border-radius: 2px;
      margin-right: var(--ot-space-1);
      background: var(--mat-sys-primary);
      vertical-align: middle;
    }
    .swatch.tick {
      height: 2px;
      background: var(--mat-sys-on-surface);
    }
    .swatch.light {
      opacity: 0.45;
    }
    button.table-toggle {
      border: none;
      background: none;
      padding: 0;
      color: var(--mat-sys-primary);
      font: var(--mat-sys-body-small);
      cursor: pointer;
    }
    table {
      border-collapse: collapse;
      font: var(--mat-sys-body-small);
    }
    td,
    th {
      text-align: right;
      padding: 2px var(--ot-space-3) 2px 0;
    }
    th:first-child,
    td:first-child {
      text-align: left;
    }
  `,
  template: `
    <ng-container *transloco="let t; read: 'consumption.chart'">
      <div class="legend">
        <span><span class="swatch"></span>{{ t('amount', { unit: unit() }) }}</span>
        @if (hasBenchmark()) {
          <span><span class="swatch tick"></span>{{ t('benchmark') }}</span>
        }
        @if (hasEstimated()) {
          <span><span class="swatch light"></span>{{ t('estimated') }}</span>
        }
      </div>
      <svg
        [attr.viewBox]="'0 0 ' + width() + ' ' + (height + labelHeight)"
        role="img"
        [attr.aria-label]="t('label', { unit: unit() })"
      >
        <line class="axis" x1="0" [attr.x2]="width()" [attr.y1]="height" [attr.y2]="height" />
        @for (bar of geometry(); track bar.period) {
          @if (bar.errors) {
            <circle class="error" [attr.cx]="bar.x + bar.w / 2" [attr.cy]="height - 4" r="3">
              <title>{{ bar.monthLabel }}: {{ t('noValue') }}</title>
            </circle>
          } @else {
            <path class="bar" [class.estimated]="bar.estimated" [attr.d]="bar.path">
              <title>{{ bar.monthLabel }}: {{ bar.amountLabel }} {{ unit() }}</title>
            </path>
          }
          @if (bar.benchmarkY !== null) {
            <line
              class="benchmark"
              [attr.x1]="bar.x"
              [attr.x2]="bar.x + bar.w"
              [attr.y1]="bar.benchmarkY"
              [attr.y2]="bar.benchmarkY"
            >
              <title>{{ bar.monthLabel }}: {{ t('benchmark') }} {{ bar.benchmarkLabel }}</title>
            </line>
          }
          @if (bar.showLabel) {
            <text
              class="label"
              [attr.x]="bar.x + bar.w / 2"
              [attr.y]="height + 13"
              text-anchor="middle"
            >
              {{ bar.shortLabel }}
            </text>
          }
        }
      </svg>
      <button type="button" class="table-toggle" (click)="showTable.set(!showTable())">
        {{ t(showTable() ? 'hideTable' : 'showTable') }}
      </button>
      @if (showTable()) {
        <table>
          <tr>
            <th>{{ t('month') }}</th>
            <th>{{ t('amount', { unit: unit() }) }}</th>
            @if (hasBenchmark()) {
              <th>{{ t('benchmark') }}</th>
            }
          </tr>
          @for (bar of geometry(); track bar.period) {
            <tr>
              <td>{{ bar.monthLabel }}</td>
              <td>
                {{ bar.errors ? t('noValue') : bar.amountLabel }}{{ bar.estimated ? ' *' : '' }}
              </td>
              @if (hasBenchmark()) {
                <td>{{ bar.benchmarkLabel }}</td>
              }
            </tr>
          }
        </table>
      }
    </ng-container>
  `,
})
export class ConsumptionChart {
  readonly bars = input.required<readonly ConsumptionBar[]>();
  /** The unit of measure as shown, e.g. "kWh". */
  readonly unit = input.required<string>();
  readonly locale = input('en');

  protected readonly height = HEIGHT;
  protected readonly labelHeight = LABEL_HEIGHT;
  protected readonly showTable = signal(false);
  protected readonly width = computed(() => Math.max(240, this.bars().length * 28));
  protected readonly hasBenchmark = computed(() =>
    this.bars().some((b) => b.benchmark !== undefined && b.benchmark !== null),
  );
  protected readonly hasEstimated = computed(() => this.bars().some((b) => b.estimated));

  protected readonly geometry = computed(() => {
    const bars = this.bars();
    const max = Math.max(1, ...bars.flatMap((b) => [b.amount ?? 0, b.benchmark ?? 0]));
    const step = this.width() / Math.max(1, bars.length);
    const number = new Intl.NumberFormat(this.locale(), { maximumFractionDigits: 1 });
    const month = new Intl.DateTimeFormat(this.locale(), { month: 'long', year: 'numeric' });
    const short = new Intl.DateTimeFormat(this.locale(), { month: 'narrow' });
    return bars.map((b, i) => {
      const date = new Date(`${b.period}-01T00:00:00`);
      const x = i * step + BAR_GAP / 2;
      const w = Math.max(2, step - BAR_GAP);
      const h = ((b.amount ?? 0) / max) * (HEIGHT - 4);
      const r = Math.min(4, w / 2, h);
      const top = HEIGHT - h;
      // Rounded at the data end only, square at the baseline.
      const path =
        h <= 0
          ? ''
          : `M${x},${HEIGHT} V${top + r} Q${x},${top} ${x + r},${top} H${x + w - r} ` +
            `Q${x + w},${top} ${x + w},${top + r} V${HEIGHT} Z`;
      return {
        period: b.period,
        x,
        w,
        path,
        estimated: b.estimated,
        errors: b.errors || b.amount === undefined || b.amount === null,
        benchmarkY:
          b.benchmark === undefined || b.benchmark === null
            ? null
            : HEIGHT - (b.benchmark / max) * (HEIGHT - 4),
        amountLabel: b.amount === undefined || b.amount === null ? '' : number.format(b.amount),
        benchmarkLabel:
          b.benchmark === undefined || b.benchmark === null ? '–' : number.format(b.benchmark),
        monthLabel: month.format(date),
        shortLabel: short.format(date),
        showLabel: bars.length <= 14 || i % 2 === bars.length % 2,
      };
    });
  });
}
