import { ChangeDetectionStrategy, Component, computed, inject, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import {
  Api,
  PortalConsumptionLine,
  PortalConsumptionMonth,
  downloadPortalDocument,
  listPortalConsumption,
} from '../../api';
import { openFile } from '../../core/files/save-file';
import { HelpLink } from '../../help/help-link';
import { ConsumptionBar, ConsumptionChart } from '../metering/consumption-chart';
import { EmptyState } from '../../core/layout/empty-state';
import { PageHeader } from '../../core/layout/page-header';

interface Series {
  readonly key: string;
  readonly unitName: string;
  readonly service: PortalConsumptionLine['service'];
  readonly unit: PortalConsumptionLine['unitOfMeasure'];
  readonly bars: readonly ConsumptionBar[];
}

/**
 * The monthly consumption information in the tenant portal (§ 6a HeizkostenV, requirement 183): a chart per service
 * and the months with the comparisons and the PDF.
 */
@Component({
  selector: 'ot-portal-consumption-page',
  imports: [
    PageHeader,
    EmptyState,
    ConsumptionChart,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    .charts {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(min(100%, 22rem), 1fr));
      gap: var(--ot-space-4);
      margin-bottom: var(--ot-space-4);
    }
    .month {
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: 12px;
      padding: var(--ot-space-3) var(--ot-space-4);
      margin-bottom: var(--ot-space-3);
    }
    .month-head {
      display: flex;
      align-items: center;
      gap: var(--ot-space-2);
      flex-wrap: wrap;
    }
    .month-head h2 {
      margin: 0;
      font: var(--mat-sys-title-medium);
      flex: 1;
    }
    table {
      border-collapse: collapse;
      width: 100%;
    }
    th,
    td {
      text-align: right;
      padding: var(--ot-space-1) var(--ot-space-2) var(--ot-space-1) 0;
      font: var(--mat-sys-body-medium);
      vertical-align: top;
    }
    th:first-child,
    td:first-child {
      text-align: left;
    }
    th {
      font: var(--mat-sys-label-medium);
      color: var(--mat-sys-on-surface-variant);
    }
    .change {
      display: block;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .note {
      display: block;
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .scroll {
      overflow-x: auto;
    }
    h3 {
      margin: 0;
      font: var(--mat-sys-title-small);
    }
  `,
  template: `
    <ng-container *transloco="let t">
      <ot-page-header>
        <div class="ot-title">
          <h1>{{ t('portal.consumption.title') }}</h1>
          <ot-help-link chapter="portal-tenant" anchor="consumption" />
        </div>
      </ot-page-header>
      <p>{{ t('portal.consumption.intro') }}</p>
      @if (months.hasValue()) {
        @if (months.value().length === 0) {
          <ot-empty-state
            [text]="t('portal.consumption.empty')"
            data-testid="portal-consumption-empty"
          />
        } @else {
          <div class="charts">
            @for (s of series(); track s.key) {
              <div>
                <h3>
                  {{ t('consumption.services.' + s.service) }}
                  @if (several()) {
                    · {{ s.unitName }}
                  }
                </h3>
                <ot-consumption-chart
                  [bars]="s.bars"
                  [unit]="t('consumption.units.' + s.unit)"
                  [locale]="lang()"
                />
              </div>
            }
          </div>
          @for (m of months.value(); track m.leaseId + m.unitName + m.period) {
            <section class="month" [attr.data-testid]="'portal-consumption-' + m.period">
              <div class="month-head">
                <h2>
                  {{ monthName(m.period) }}
                  @if (several()) {
                    · {{ m.unitName }}
                  }
                </h2>
                @if (m.documentId) {
                  <button
                    matButton
                    type="button"
                    [attr.data-testid]="'portal-consumption-pdf-' + m.period"
                    (click)="open(m)"
                  >
                    <mat-icon>picture_as_pdf</mat-icon>{{ t('portal.consumption.pdf') }}
                  </button>
                }
              </div>
              <div class="scroll">
                <table class="ot-table">
                  <tr>
                    <th>{{ t('portal.consumption.service') }}</th>
                    <th>{{ t('portal.consumption.amount') }}</th>
                    <th>{{ t('portal.consumption.previousMonth') }}</th>
                    <th>{{ t('portal.consumption.previousYear') }}</th>
                    <th>{{ t('portal.consumption.benchmark') }}</th>
                  </tr>
                  @for (line of m.lines; track line.service + line.unitOfMeasure) {
                    <tr>
                      <td>
                        {{ t('consumption.services.' + line.service) }}
                        @if (line.estimated) {
                          <span class="note">{{ t('consumption.notes.estimated') }}</span>
                        }
                        @if (line.errors) {
                          <span class="note">{{ t('consumption.notes.errors') }}</span>
                        }
                        @if (line.unitOfMeasure === 'HCU') {
                          <span class="note">{{ t('consumption.notes.notConverted') }}</span>
                        }
                      </td>
                      <td [attr.data-testid]="'portal-consumption-amount-' + line.service">
                        {{ amount(line.amount, line.unitOfMeasure) }}
                      </td>
                      <td>
                        {{ amount(line.previousMonth, line.unitOfMeasure) }}
                        <span class="change">{{ change(line.changeToPreviousMonth) }}</span>
                      </td>
                      <td>
                        {{ amount(line.previousYear, line.unitOfMeasure) }}
                        <span class="change">{{ change(line.changeToPreviousYear) }}</span>
                      </td>
                      <td>
                        {{ amount(line.benchmark, line.unitOfMeasure) }}
                        <span class="change">{{ change(line.changeToBenchmark) }}</span>
                      </td>
                    </tr>
                  }
                </table>
              </div>
            </section>
          }
          <p class="note">{{ t('portal.consumption.legal') }}</p>
        }
      }
    </ng-container>
  `,
})
export class PortalConsumptionPage {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);

  protected readonly months = resource({ loader: () => this.api.invoke(listPortalConsumption) });
  protected readonly lang = () => this.transloco.getActiveLang();
  protected readonly several = computed(
    () => this.months.hasValue() && new Set(this.months.value().map((m) => m.unitName)).size > 1,
  );

  /** One chart per unit and service, oldest month first. */
  protected readonly series = computed<Series[]>(() => {
    if (!this.months.hasValue()) {
      return [];
    }
    const groups = new Map<string, Series>();
    for (const m of [...this.months.value()].reverse()) {
      for (const line of m.lines) {
        const key = `${m.unitName}/${line.service}/${line.unitOfMeasure}`;
        const series = groups.get(key) ?? {
          key,
          unitName: m.unitName,
          service: line.service,
          unit: line.unitOfMeasure,
          bars: [],
        };
        groups.set(key, {
          ...series,
          bars: [
            ...series.bars,
            {
              period: m.period,
              amount: line.amount,
              benchmark: line.benchmark,
              estimated: line.estimated,
              errors: line.errors,
            },
          ],
        });
      }
    }
    return [...groups.values()];
  });

  protected monthName(period: string): string {
    return new Intl.DateTimeFormat(this.lang(), { month: 'long', year: 'numeric' }).format(
      new Date(`${period}-01T00:00:00`),
    );
  }

  protected amount(
    value: number | undefined,
    unit: PortalConsumptionLine['unitOfMeasure'],
  ): string {
    if (value === undefined || value === null) {
      return '–';
    }
    const formatted = new Intl.NumberFormat(this.lang(), { maximumFractionDigits: 1 }).format(
      value,
    );
    return `${formatted} ${this.transloco.translate('consumption.units.' + unit)}`;
  }

  protected change(value: number | undefined): string {
    if (value === undefined || value === null) {
      return '';
    }
    const sign = value > 0 ? '+' : value < 0 ? '−' : '±';
    return `${sign}${Math.abs(value)} %`;
  }

  protected async open(month: PortalConsumptionMonth): Promise<void> {
    const content = await this.api.invoke(downloadPortalDocument, { id: month.documentId! });
    openFile(content, `consumption-${month.period}.pdf`);
  }
}
