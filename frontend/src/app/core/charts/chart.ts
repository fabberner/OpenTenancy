import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  computed,
  effect,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import type { Chart, ChartConfiguration, Plugin } from 'chart.js';

import { saveFile } from '../files/save-file';
import { ThemeService } from '../theme/theme';
import { formatDecimal, formatMoney } from '../format';

/** A reserved status colour (requirement 088): never a series colour, always shown with its label. */
export type StatusColor = 'good' | 'warning' | 'serious' | 'critical' | 'neutral' | 'ink';

/**
 * One series of a chart; {@code color} is the index of the palette (1–8, see styles.scss) in fixed order, or a status
 * colour for series that mean a state (paid, missing, …).
 */
export interface ChartSeries {
  readonly label: string;
  readonly data: readonly (number | null)[];
  readonly color: number | StatusColor;
  /** Bars of the same stack are stacked; lines are drawn over bars. */
  readonly stack?: string;
  readonly type?: 'line' | 'bar';
  /**
   * A dashed line for an earlier period of the comparison (decision 609): 1–3 years earlier, each with its own dash
   * pattern so that the years stay apart without colour.
   */
  readonly dashed?: number;
}

/** The dash patterns of the comparison lines, 1–3 years earlier. */
export const DASH_PATTERNS: readonly (readonly number[])[] = [
  [6, 4],
  [2, 3],
  [10, 4, 2, 4],
];

export type ChartType = 'line' | 'bar' | 'doughnut';
export type ChartFormat = 'money' | 'percent' | 'number';

/** Formats a value of a chart for its tooltip, axis and table. */
export function formatChartValue(
  value: number | null | undefined,
  format: ChartFormat,
  language: string,
): string {
  if (value === null || value === undefined) {
    return '–';
  }
  switch (format) {
    case 'money':
      return formatMoney(value, language);
    case 'percent':
      return `${formatDecimal(value, language, 1)} %`;
    default:
      return formatDecimal(value, language, 0);
  }
}

/** Whether a chart has anything to draw. */
export function hasData(series: readonly ChartSeries[]): boolean {
  return series.some((s) => s.data.some((v) => v !== null && v !== 0));
}

/**
 * A chart (requirement 068, ADR-035): Chart.js behind one component, loaded only where charts are shown. Colours
 * come from the theme tokens and follow light and dark mode; every chart can be shown as a table and downloaded as
 * PNG on a white background.
 */
@Component({
  selector: 'ot-chart',
  imports: [MatButtonModule, MatIconModule, MatTooltipModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <figure class="chart" [attr.data-testid]="testId()">
        <figcaption>
          <span class="title">{{ title() }}</span>
          @if (filled() && !loading()) {
            <button
              matIconButton
              type="button"
              [matTooltip]="t(asTable() ? 'charts.showChart' : 'charts.showTable')"
              [attr.aria-label]="t(asTable() ? 'charts.showChart' : 'charts.showTable')"
              [attr.data-testid]="testId() + '-table-toggle'"
              (click)="asTable.set(!asTable())"
            >
              <mat-icon>{{ asTable() ? 'bar_chart' : 'table_chart' }}</mat-icon>
            </button>
            @if (!asTable()) {
              <button
                matIconButton
                type="button"
                [matTooltip]="t('charts.download')"
                [attr.aria-label]="t('charts.download')"
                (click)="download()"
              >
                <mat-icon>download</mat-icon>
              </button>
            }
          }
        </figcaption>
        @if (loading()) {
          <div class="skeleton" [style.height.px]="height()" aria-hidden="true"></div>
        } @else if (!filled()) {
          <p class="empty" [attr.data-testid]="testId() + '-empty'">{{ empty() }}</p>
        } @else if (asTable()) {
          <div class="table-box">
            <table [attr.data-testid]="testId() + '-table'">
              <thead>
                <tr>
                  <th></th>
                  @for (s of series(); track s.label) {
                    <th class="number">{{ s.label }}</th>
                  }
                </tr>
              </thead>
              <tbody>
                @for (label of labels(); track $index; let i = $index) {
                  <tr>
                    <th scope="row">{{ label }}</th>
                    @for (s of series(); track s.label) {
                      <td class="number">{{ value(s.data[i]) }}</td>
                    }
                  </tr>
                }
              </tbody>
            </table>
          </div>
        } @else {
          <div class="canvas-box" [style.height.px]="height()">
            <canvas #canvas role="img" [attr.aria-label]="title()"></canvas>
          </div>
        }
      </figure>
    </ng-container>
  `,
  styles: `
    .chart {
      margin: 0;
      min-width: 0;
    }
    figcaption {
      display: flex;
      align-items: center;
      gap: var(--ot-space-1);
      min-height: 40px;
    }
    .title {
      flex: 1;
      font: var(--mat-sys-title-small);
      color: var(--mat-sys-on-surface);
    }
    figcaption button {
      color: var(--mat-sys-on-surface-variant);
    }
    .canvas-box {
      position: relative;
      width: 100%;
    }
    .empty {
      display: grid;
      place-items: center;
      min-height: 120px;
      margin: 0;
      padding: var(--ot-space-5);
      border-radius: var(--mat-sys-corner-medium);
      background: var(--mat-sys-surface-container-low);
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-medium);
      text-align: center;
    }
    .skeleton {
      border-radius: var(--mat-sys-corner-medium);
      background: linear-gradient(
          90deg,
          transparent 0%,
          color-mix(in srgb, var(--mat-sys-on-surface) 6%, transparent) 50%,
          transparent 100%
        )
        var(--mat-sys-surface-container-low);
      background-size: 200% 100%;
      animation: shimmer 1.4s ease-in-out infinite;
    }
    @keyframes shimmer {
      from {
        background-position: 100% 0;
      }
      to {
        background-position: -100% 0;
      }
    }
    @media (prefers-reduced-motion: reduce) {
      .skeleton {
        animation: none;
      }
    }
    .table-box {
      overflow-x: auto;
    }
    table {
      border-collapse: collapse;
      width: 100%;
      font: var(--mat-sys-body-small);
    }
    th,
    td {
      padding: var(--ot-space-1) var(--ot-space-2);
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      text-align: left;
    }
    .number {
      text-align: right;
      white-space: nowrap;
      font-variant-numeric: tabular-nums;
    }
  `,
})
export class OtChart {
  private readonly transloco = inject(TranslocoService);
  private readonly theme = inject(ThemeService);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  readonly type = input<ChartType>('bar');
  readonly title = input.required<string>();
  readonly labels = input.required<readonly string[]>();
  readonly series = input.required<readonly ChartSeries[]>();
  readonly format = input<ChartFormat>('money');
  readonly stacked = input(false);
  readonly height = input(280);
  /** Shown instead of the chart when there is nothing to draw. */
  readonly empty = input('');
  /** False when the page shows the legend itself, e.g. the status legend of the rent matrix. */
  readonly legend = input(true);
  /** While the data load, a placeholder of the chart's size is shown (requirement 088). */
  readonly loading = input(false);
  readonly testId = input('chart');
  /** File name of the PNG without extension. */
  readonly fileName = input('chart');

  protected readonly asTable = signal(false);
  protected readonly filled = computed(() => hasData(this.series()));
  private readonly canvas = viewChild<ElementRef<HTMLCanvasElement>>('canvas');
  private readonly darkScheme = signal(prefersDark());
  private chart: Chart | undefined;

  constructor() {
    const media = globalThis.matchMedia?.('(prefers-color-scheme: dark)');
    const listener = () => this.darkScheme.set(prefersDark());
    media?.addEventListener?.('change', listener);
    inject(DestroyRef).onDestroy(() => {
      media?.removeEventListener?.('change', listener);
      this.chart?.destroy();
    });
    effect(() => {
      const canvas = this.canvas()?.nativeElement;
      // Redrawn when data, labels, the theme or the system colour scheme change.
      this.theme.choice();
      this.darkScheme();
      const config = canvas ? this.config() : undefined;
      void this.draw(canvas, config);
    });
  }

  protected value(value: number | null | undefined): string {
    return formatChartValue(value, this.format(), this.transloco.getActiveLang());
  }

  private async draw(
    canvas: HTMLCanvasElement | undefined,
    config: ChartConfiguration | undefined,
  ): Promise<void> {
    this.chart?.destroy();
    this.chart = undefined;
    if (!canvas || !config) {
      return;
    }
    const { Chart: ChartJs, registerables } = await import('chart.js');
    ChartJs.register(...registerables);
    // Another draw may have started meanwhile; only the latest canvas gets a chart.
    if (this.canvas()?.nativeElement === canvas) {
      (this.chart as Chart | undefined)?.destroy();
      this.chart = new ChartJs(canvas, config);
    }
  }

  /**
   * The chart theme of the application (requirement 088): thin marks (2px lines, bars with 4px rounded ends on the
   * baseline side), a 2px surface gap between stacked fills, only horizontal grid lines, the legend from two series
   * on, a tooltip in the colours of the application and, on line charts, a crosshair over all series of a month.
   */
  private config(): ChartConfiguration {
    const host = this.host.nativeElement;
    const colors = palette(host);
    const text = resolve(host, 'var(--mat-sys-on-surface-variant)');
    const strong = resolve(host, 'var(--mat-sys-on-surface)');
    const grid = resolve(host, 'var(--mat-sys-outline-variant)');
    const surface = resolve(host, 'var(--mat-sys-surface)');
    const tooltipBackground = resolve(host, 'var(--mat-sys-surface-container-highest)');
    const language = this.transloco.getActiveLang();
    const format = this.format();
    const doughnut = this.type() === 'doughnut';
    const stacked = this.stacked();
    const font = { family: 'Roboto, sans-serif', size: 12 };
    const datasets = this.series().map((s) => {
      const color =
        typeof s.color === 'number'
          ? colors[(s.color - 1) % colors.length]
          : s.color === 'ink'
            ? strong
            : resolve(host, `var(--ot-status-${s.color})`);
      const line = s.type === 'line' || (s.type === undefined && this.type() === 'line');
      if (doughnut) {
        return {
          label: s.label,
          data: [...s.data],
          backgroundColor: s.data.map((_, i) => colors[i % colors.length]),
          borderColor: surface,
          borderWidth: 2,
          hoverOffset: 4,
        };
      }
      return line
        ? {
            label: s.label,
            data: [...s.data],
            type: 'line',
            backgroundColor: color,
            borderColor: color,
            borderWidth: 2,
            ...(s.dashed
              ? { borderDash: [...DASH_PATTERNS[(s.dashed - 1) % DASH_PATTERNS.length]] }
              : {}),
            pointRadius: 0,
            pointHoverRadius: 5,
            pointHitRadius: 12,
            pointHoverBorderColor: surface,
            pointHoverBorderWidth: 2,
            // Straight segments: a smoothed line would overshoot the values between the months.
            tension: 0,
            order: 0,
          }
        : {
            label: s.label,
            data: [...s.data],
            type: 'bar',
            stack: s.stack,
            backgroundColor: color,
            borderColor: surface,
            // The gap between stacked fills is the surface colour.
            borderWidth: stacked ? { top: 2 } : 0,
            borderRadius: stacked ? 2 : { topLeft: 4, topRight: 4 },
            borderSkipped: 'start',
            maxBarThickness: 28,
            categoryPercentage: 0.75,
            barPercentage: 0.9,
            order: 1,
          };
    });
    const multiple = (this.series().length > 1 || doughnut) && this.legend();
    return {
      type: this.type(),
      data: { labels: [...this.labels()], datasets },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        animation: false,
        font,
        interaction: doughnut
          ? { mode: 'nearest', intersect: true }
          : { mode: 'index', intersect: false },
        layout: { padding: { top: 4 } },
        cutout: doughnut ? '62%' : undefined,
        plugins: {
          // One series: the title names it, no legend box (requirement 088).
          legend: {
            display: multiple,
            position: 'bottom',
            align: 'start',
            labels: {
              color: text,
              font,
              usePointStyle: true,
              pointStyle: 'circle',
              boxWidth: 8,
              boxHeight: 8,
            },
          },
          tooltip: {
            backgroundColor: tooltipBackground,
            titleColor: strong,
            bodyColor: strong,
            borderColor: grid,
            borderWidth: 1,
            padding: 10,
            cornerRadius: 8,
            usePointStyle: true,
            boxPadding: 4,
            titleFont: { ...font, weight: 500 },
            bodyFont: font,
            callbacks: {
              label: (item) =>
                `${item.dataset.label}: ${formatChartValue(item.raw as number, format, language)}`,
            },
          },
        },
        scales: doughnut
          ? {}
          : {
              x: {
                stacked,
                grid: { display: false },
                border: { color: grid },
                ticks: { color: text, font, maxRotation: 0, autoSkip: true, autoSkipPadding: 16 },
              },
              y: {
                stacked,
                beginAtZero: true,
                border: { display: false },
                grid: { color: grid, drawTicks: false },
                ticks: {
                  color: text,
                  font,
                  padding: 8,
                  maxTicksLimit: 6,
                  // Counts have whole steps only.
                  precision: format === 'number' ? 0 : undefined,
                  callback: (v) => formatChartValue(Number(v), format, language),
                },
              },
            },
      },
      plugins: this.type() === 'line' ? [crosshair(grid)] : [],
    } as ChartConfiguration;
  }

  /** The chart as PNG on a white background (help and documents stay light, decision 151). */
  protected download(): void {
    const canvas = this.canvas()?.nativeElement;
    if (!canvas) {
      return;
    }
    const copy = document.createElement('canvas');
    copy.width = canvas.width;
    copy.height = canvas.height;
    const context = copy.getContext('2d');
    if (!context) {
      return;
    }
    context.fillStyle = '#ffffff';
    context.fillRect(0, 0, copy.width, copy.height);
    context.drawImage(canvas, 0, 0);
    copy.toBlob((blob) => {
      if (blob) {
        saveFile(blob, `${this.fileName()}.png`);
      }
    }, 'image/png');
  }
}

function prefersDark(): boolean {
  return globalThis.matchMedia?.('(prefers-color-scheme: dark)').matches ?? false;
}

/** A vertical line at the month under the pointer, over all series of a line chart. */
function crosshair(color: string): Plugin {
  return {
    id: 'otCrosshair',
    afterDatasetsDraw(chart) {
      const active = chart.tooltip?.getActiveElements() ?? [];
      if (active.length === 0) {
        return;
      }
      const x = active[0].element.x;
      const { top, bottom } = chart.chartArea;
      const context = chart.ctx;
      context.save();
      context.strokeStyle = color;
      context.lineWidth = 1;
      context.beginPath();
      context.moveTo(x, top);
      context.lineTo(x, bottom);
      context.stroke();
      context.restore();
    },
  };
}

/** The palette of styles.scss, resolved for the current colour scheme. */
function palette(host: HTMLElement): string[] {
  return [1, 2, 3, 4, 5, 6, 7, 8].map((i) => resolve(host, `var(--ot-chart-${i})`));
}

/** The computed colour of a CSS value (light-dark() and variables resolved). */
function resolve(host: HTMLElement, value: string): string {
  const probe = document.createElement('span');
  probe.style.color = value;
  probe.style.display = 'none';
  host.appendChild(probe);
  const color = getComputedStyle(probe).color;
  probe.remove();
  return color || '#666666';
}
