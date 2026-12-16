import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
} from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, ConsumptionValueResponse, getUnitConsumption } from '../../api';
import { HelpLink } from '../../help/help-link';
import { ConsumptionBar, ConsumptionChart } from './consumption-chart';

/** A service with its bars, for one chart each. */
interface ServiceSeries {
  readonly key: string;
  readonly service: ConsumptionValueResponse['service'];
  readonly unit: ConsumptionValueResponse['unitOfMeasure'];
  readonly bars: readonly ConsumptionBar[];
  readonly remarkCodes: readonly string[];
}

/**
 * The monthly consumption of a unit from the metering company (requirement 183): a chart per service, the remark
 * codes of the newest month and the information sent to the tenants. Nothing is shown without data.
 */
@Component({
  selector: 'ot-unit-consumption-section',
  imports: [ConsumptionChart, HelpLink, MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    .series {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(min(100%, 22rem), 1fr));
      gap: var(--ot-space-4);
    }
    h3 {
      margin: 0;
      font: var(--mat-sys-title-small);
    }
    .codes {
      color: var(--mat-sys-error);
      font: var(--mat-sys-body-small);
    }
    .sent {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .title {
      display: flex;
      align-items: center;
      gap: var(--ot-space-1);
    }
  `,
  template: `
    <ng-container *transloco="let t">
      @if (series().length > 0) {
        <section class="ot-section" data-testid="unit-consumption">
          <div class="title">
            <h2>{{ t('consumption.unit.title') }}</h2>
            <ot-help-link chapter="consumption-information" anchor="staff" />
          </div>
          <div class="series">
            @for (s of series(); track s.key) {
              <div [attr.data-testid]="'unit-consumption-' + s.service">
                <h3>{{ t('consumption.services.' + s.service) }}</h3>
                <ot-consumption-chart
                  [bars]="s.bars"
                  [unit]="t('consumption.units.' + s.unit)"
                  [locale]="lang()"
                />
                @if (s.remarkCodes.length) {
                  <p class="codes">
                    @for (code of s.remarkCodes; track code) {
                      {{ t('consumption.remarkCodes.' + code) }}
                    }
                  </p>
                }
              </div>
            }
          </div>
          @if (sent().length) {
            <p class="sent" data-testid="unit-consumption-sent">
              {{
                t('consumption.unit.sent', {
                  month: sent()[0].period,
                  channel: t('consumption.channels.' + sent()[0].channel),
                })
              }}
            </p>
          }
        </section>
      }
    </ng-container>
  `,
})
export class UnitConsumptionSection {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);
  readonly unitId = input.required<number>();

  protected readonly lang = () => this.transloco.getActiveLang();
  private readonly data = resource({
    params: () => ({ id: this.unitId() }),
    loader: ({ params }) => this.api.invoke(getUnitConsumption, { id: params.id }),
  });

  protected readonly sent = computed(() => (this.data.hasValue() ? this.data.value().sent : []));

  protected readonly series = computed<ServiceSeries[]>(() => {
    if (!this.data.hasValue()) {
      return [];
    }
    const groups = new Map<string, ConsumptionValueResponse[]>();
    for (const m of this.data.value().months) {
      const key = `${m.service}/${m.unitOfMeasure}`;
      groups.set(key, [...(groups.get(key) ?? []), m]);
    }
    return [...groups.entries()].map(([key, months]) => ({
      key,
      service: months[0].service,
      unit: months[0].unitOfMeasure,
      bars: months.map((m) => ({
        period: m.period,
        amount: m.amount,
        benchmark: m.benchmark,
        estimated: m.estimated,
        errors: m.errors,
      })),
      remarkCodes: months.at(-1)!.remarkCodes,
    }));
  });
}
