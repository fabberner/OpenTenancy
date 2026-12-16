import { ChangeDetectionStrategy, Component, inject, input, resource } from '@angular/core';
import { MatChipsModule } from '@angular/material/chips';
import { RouterLink } from '@angular/router';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, listPortalPropertyUnits } from '../../api';

/** Links to the units of a property the portal user owns as a whole (requirement 058). */
@Component({
  selector: 'ot-portal-property-units',
  imports: [MatChipsModule, RouterLink, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (units.hasValue() && units.value().length > 0) {
      <mat-chip-set
        class="units"
        *transloco="let t"
        [attr.aria-label]="t('portal.unit.units')"
        [attr.data-testid]="'portal-property-units-' + propertyId()"
      >
        @for (u of units.value(); track u.unitId) {
          <a mat-chip [routerLink]="['/portal/units', u.unitId]">{{ u.name }}</a>
        }
      </mat-chip-set>
    }
  `,
  styles: `
    .units {
      display: block;
      padding: 0 var(--ot-space-4) var(--ot-space-2) 72px;
    }
  `,
})
export class PortalPropertyUnits {
  private readonly api = inject(Api);

  readonly propertyId = input.required<number>();

  protected readonly units = resource({
    params: () => ({ propertyId: this.propertyId() }),
    loader: ({ params }) => this.api.invoke(listPortalPropertyUnits, params),
  });
}
