import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
} from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, listPropertyConsumption } from '../../api';
import { HelpLink } from '../../help/help-link';

/**
 * The units of a property and their consumption data from the metering company (requirement 183): assigned or not,
 * the newest month and the remark codes, so units without data are seen. Shown once one unit is assigned.
 */
@Component({
  selector: 'ot-property-consumption-section',
  imports: [HelpLink, MatIconModule, RouterLink, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `
    table {
      border-collapse: collapse;
      width: 100%;
    }
    th,
    td {
      text-align: left;
      padding: 6px var(--ot-space-3) 6px 0;
      border-bottom: 1px solid var(--mat-sys-outline-variant);
      font: var(--mat-sys-body-medium);
    }
    th {
      font: var(--mat-sys-title-small);
    }
    .missing {
      color: var(--mat-sys-error);
    }
    .title {
      display: flex;
      align-items: center;
      gap: var(--ot-space-1);
    }
  `,
  template: `
    <ng-container *transloco="let t">
      @if (anyMapped()) {
        <section class="ot-section" data-testid="property-consumption">
          <div class="title">
            <h2>{{ t('consumption.property.title') }}</h2>
            <ot-help-link chapter="consumption-information" anchor="staff" />
          </div>
          <table>
            <tr>
              <th>{{ t('consumption.property.unit') }}</th>
              <th>{{ t('consumption.property.lastPeriod') }}</th>
              <th>{{ t('consumption.property.remarks') }}</th>
            </tr>
            @for (u of units(); track u.unitId) {
              <tr [attr.data-testid]="'property-consumption-' + u.unitId">
                <td>
                  <a [routerLink]="['/units', u.unitId]" [queryParams]="{ tab: 'meters' }">{{
                    u.unitName
                  }}</a>
                </td>
                <td [class.missing]="!u.lastPeriod">
                  {{
                    u.mapped
                      ? (u.lastPeriod ?? t('consumption.property.noData'))
                      : t('consumption.property.notMapped')
                  }}
                </td>
                <td>
                  @for (code of u.remarkCodes; track code) {
                    {{ t('consumption.remarkCodes.' + code) }}
                  }
                </td>
              </tr>
            }
          </table>
        </section>
      }
    </ng-container>
  `,
})
export class PropertyConsumptionSection {
  private readonly api = inject(Api);
  readonly propertyId = input.required<number>();

  private readonly data = resource({
    params: () => ({ id: this.propertyId() }),
    loader: ({ params }) => this.api.invoke(listPropertyConsumption, { id: params.id }),
  });
  protected readonly units = computed(() => (this.data.hasValue() ? this.data.value() : []));
  protected readonly anyMapped = computed(() => this.units().some((u) => u.mapped));
}
