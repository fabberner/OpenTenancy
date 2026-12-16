import { ChangeDetectionStrategy, Component, inject, input, resource } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api } from '../../api/api';
import { listPortalLeaseKeys } from '../../api/fn/portal/list-portal-lease-keys';
import { formatDate } from '../../core/format';

/** "My keys" on the portal start page (requirement 176, decision 481): the keys issued to the lease, read only. */
@Component({
  selector: 'ot-portal-keys',
  imports: [MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'portal'; currentLang as lang">
      @if (list().length) {
        <div class="keys" data-testid="portal-keys">
          <strong><mat-icon inline>key</mat-icon> {{ t('keys.title') }}</strong>
          <ul>
            @for (k of list(); track $index) {
              <li>
                {{ k.keyTypeName }} {{ k.number }}
                @if (k.issuedOn) {
                  <span class="hint"
                    >· {{ t('keys.issuedOn', { date: formatDate(k.issuedOn, lang) }) }}</span
                  >
                }
              </li>
            }
          </ul>
        </div>
      }
    </ng-container>
  `,
  styles: `
    .keys {
      margin-top: var(--ot-space-2);
    }
    ul {
      margin: var(--ot-space-1) 0 0;
      padding-left: 18px;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class PortalKeys {
  private readonly api = inject(Api);
  readonly leaseId = input.required<number>();
  protected readonly formatDate = formatDate;
  protected readonly keys = resource({
    params: () => ({ leaseId: this.leaseId() }),
    loader: ({ params }) => this.api.invoke(listPortalLeaseKeys, params),
  });
  protected readonly list = () => (this.keys.hasValue() ? (this.keys.value() ?? []) : []);
}
