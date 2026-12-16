import { ChangeDetectionStrategy, Component, inject, input, resource } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api } from '../../api/api';
import { listContactKeys } from '../../api/fn/keys/list-contact-keys';
import { listLeaseKeys } from '../../api/fn/keys/list-lease-keys';
import { formatDate } from '../../core/format';

/** The keys a lease or contact holds (requirement 176), on the lease and contact pages. */
@Component({
  selector: 'ot-held-keys',
  imports: [MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @if (list().length) {
        <section class="held" data-testid="held-keys">
          <h3><mat-icon inline>key</mat-icon> {{ t('keys.held') }}</h3>
          <ul>
            @for (k of list(); track k.id) {
              <li>
                {{ k.keyTypeName }} {{ k.number }}
                <span class="hint">
                  · {{ k.propertyName }}
                  @if (k.issuedOn) {
                    · {{ t('keys.issuedOn', { date: formatDate(k.issuedOn, lang) }) }}
                  }
                </span>
              </li>
            }
          </ul>
        </section>
      }
    </ng-container>
  `,
  styles: `
    h3 {
      font: var(--mat-sys-title-small);
      margin: var(--ot-space-2) 0 var(--ot-space-1);
    }
    ul {
      margin: 0;
      padding-left: 18px;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class HeldKeys {
  private readonly api = inject(Api);
  readonly leaseId = input<number>();
  readonly contactId = input<number>();
  protected readonly formatDate = formatDate;
  protected readonly keys = resource({
    params: () => ({ leaseId: this.leaseId(), contactId: this.contactId() }),
    loader: ({ params }) =>
      params.leaseId
        ? this.api.invoke(listLeaseKeys, { leaseId: params.leaseId })
        : params.contactId
          ? this.api.invoke(listContactKeys, { contactId: params.contactId })
          : Promise.resolve([]),
  });
  protected readonly list = () => (this.keys.hasValue() ? (this.keys.value() ?? []) : []);
}
