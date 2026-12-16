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

import { Api, listBillPictureGroups, listTicketPictureGroups } from '../../api';
import { groupPeriod } from './picture-groups';

/** The picture groups linked to a ticket or a bill (requirement 095), with a link to the pictures. */
@Component({
  selector: 'ot-linked-picture-groups',
  imports: [MatIconModule, RouterLink, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @if (groups().length > 0) {
        <section class="linked" data-testid="linked-picture-groups">
          <h3>{{ t('pictureGroups.linked') }}</h3>
          <ul>
            @for (g of groups(); track g.id) {
              <li>
                <mat-icon inline>photo_library</mat-icon>
                <a
                  [routerLink]="g.unitId ? ['/units', g.unitId] : ['/properties', g.propertyId]"
                  [queryParams]="{ tab: 'pictures' }"
                  >{{ g.title }}</a
                >
                <span class="meta">
                  {{ period(g, lang) }} · {{ g.unitName ?? g.propertyName }} ·
                  {{ t('pictureGroups.pictureCount', { count: g.pictureCount }) }}
                </span>
              </li>
            }
          </ul>
        </section>
      }
    </ng-container>
  `,
  styles: `
    .linked {
      margin: var(--ot-space-4) 0;
    }
    h3 {
      margin: 0 0 var(--ot-space-1);
      font: var(--mat-sys-title-small);
    }
    ul {
      list-style: none;
      margin: 0;
      padding: 0;
    }
    li {
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: var(--ot-space-1) var(--ot-space-2);
      padding: 0.125rem 0;
    }
    .meta {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
  `,
})
export class LinkedPictureGroups {
  private readonly api = inject(Api);

  readonly ticketId = input<number | null>(null);
  readonly billId = input<number | null>(null);

  protected readonly period = groupPeriod;
  private readonly list = resource({
    params: () => ({ ticketId: this.ticketId(), billId: this.billId() }),
    loader: ({ params }) =>
      params.ticketId !== null
        ? this.api.invoke(listTicketPictureGroups, { ticketId: params.ticketId })
        : params.billId !== null
          ? this.api.invoke(listBillPictureGroups, { billId: params.billId })
          : Promise.resolve([]),
  });
  protected readonly groups = computed(() => (this.list.hasValue() ? this.list.value() : []));
}
