import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';

import { formatDate, formatMoney } from '../../core/format';
import { RequestType } from './requests';

type Payload = Record<string, unknown>;

/**
 * The data of a request of the kinds of requirement 061, for staff and the portal: contact data, co-resident, sublease
 * and landlord confirmation. For a sublease, staff may add conditions and a surcharge note to the permission
 * ({@link decisionData}).
 */
@Component({
  selector: 'ot-request-details',
  imports: [FormsModule, MatFormFieldModule, MatInputModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <dl class="facts" data-testid="request-details">
        @switch (type()) {
          @case ('CONTACT_CHANGE') {
            @if (obj('name'); as n) {
              <dt>{{ t('portal.requestForm.changeName') }}</dt>
              <dd>
                {{ n['firstName'] ?? '' }} {{ n['lastName'] ?? '' }} {{ n['companyName'] ?? '' }}
              </dd>
            }
            @if (obj('address'); as a) {
              <dt>{{ t('requests.details.address.' + a['type']) }}</dt>
              <dd>
                {{ a['street'] }} {{ a['houseNumber'] }}, {{ a['zipCode'] }} {{ a['city'] }}
                @if (a['validFrom']) {
                  · {{ t('requests.details.from', { date: date(a['validFrom'], lang) }) }}
                }
              </dd>
            }
            @if (obj('bankAccount'); as b) {
              <dt>{{ t('portal.requestForm.changeBank') }}</dt>
              <dd>
                {{ b['iban'] }} {{ b['accountHolder'] ? '· ' + b['accountHolder'] : '' }}
                @if (!portal()) {
                  <div class="hint" data-testid="request-bank-hint">
                    {{ t('requests.review.bankHint') }}
                  </div>
                }
              </dd>
            }
          }
          @case ('CO_RESIDENT') {
            <dt>{{ t('requests.details.event') }}</dt>
            <dd>
              {{ t('portal.requestForm.' + (str('event') === 'MOVE_IN' ? 'moveIn' : 'moveOut')) }}
              · {{ date(str('date'), lang) }}
            </dd>
            <dt>{{ t('portal.requestForm.person') }}</dt>
            <dd>
              {{ str('firstName') }} {{ str('lastName') }}
              @if (str('relationship')) {
                ({{ t('portal.requestForm.relationships.' + str('relationship')) }})
              }
            </dd>
            @if (payload()['needsPermission']) {
              <dt></dt>
              <dd class="hint" data-testid="request-permission-hint">
                {{ t('requests.details.permissionRequired') }}
              </dd>
            }
          }
          @case ('SUBLEASE') {
            <dt>{{ t('requests.details.scope') }}</dt>
            <dd>
              {{
                t('portal.requestForm.' + (str('scope') === 'WHOLE' ? 'scopeWhole' : 'scopePart'))
              }}
              @if (payload()['furnished']) {
                · {{ t('portal.requestForm.furnished') }}
              }
            </dd>
            <dt>{{ t('portal.requestForm.subtenants') }}</dt>
            <dd>{{ str('persons') }}</dd>
            <dt>{{ t('requests.details.period') }}</dt>
            <dd>{{ date(str('from'), lang) }} – {{ str('to') ? date(str('to'), lang) : '…' }}</dd>
            <dt>{{ t('portal.requestForm.reason') }}</dt>
            <dd class="text">{{ str('reason') }}</dd>
            @if (str('rent')) {
              <dt>{{ t('requests.details.subleaseRent') }}</dt>
              <dd data-testid="request-sublease-rent">{{ money(str('rent'), lang) }}</dd>
            }
          }
          @case ('LANDLORD_CONFIRMATION') {
            <dt>{{ t('requests.details.event') }}</dt>
            <dd>
              {{ t('portal.requestForm.' + (str('event') === 'MOVE_IN' ? 'moveIn' : 'moveOut')) }}
              · {{ date(str('date'), lang) }}
            </dd>
            <dt>{{ t('portal.requestForm.persons') }}</dt>
            <dd>{{ list('persons').join(', ') }}</dd>
          }
        }
      </dl>
      @if (type() === 'SUBLEASE') {
        @if (!portal()) {
          <p class="hint" data-testid="request-sublease-legal">
            {{ t('requests.details.subleaseLegal') }}
          </p>
        }
        @if (editable()) {
          <mat-form-field class="full">
            <mat-label>{{ t('requests.details.conditions') }}</mat-label>
            <textarea
              matInput
              rows="2"
              [ngModel]="conditions()"
              (ngModelChange)="conditions.set($event)"
              data-testid="request-conditions"
            ></textarea>
          </mat-form-field>
          <mat-form-field class="full">
            <mat-label>{{ t('requests.details.surchargeNote') }}</mat-label>
            <textarea
              matInput
              rows="2"
              maxlength="500"
              [ngModel]="surchargeNote()"
              (ngModelChange)="surchargeNote.set($event)"
              data-testid="request-surcharge-note"
            ></textarea>
            <mat-hint>{{ t('requests.details.surchargeHint') }}</mat-hint>
          </mat-form-field>
        }
      }
    </ng-container>
  `,
  styles: `
    .facts {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: var(--ot-space-1) var(--ot-space-4);
      margin: 0 0 var(--ot-space-2);
    }
    .facts dd {
      margin: 0;
    }
    .facts dt {
      font-weight: 500;
    }
    .text {
      white-space: pre-wrap;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    .full {
      width: 100%;
    }
  `,
})
export class RequestDetails {
  readonly type = input.required<RequestType>();
  readonly payload = input.required<Payload>();
  /** Staff deciding a sublease may add conditions. */
  readonly editable = input(false);
  /** In the portal the legal hint for staff is not shown. */
  readonly portal = input(false);

  protected readonly conditions = signal('');
  protected readonly surchargeNote = signal('');
  protected readonly obj = (key: string) => this.payload()[key] as Payload | undefined;
  protected readonly str = (key: string) => (this.payload()[key] as string | undefined) ?? '';
  protected readonly list = (key: string) => (this.payload()[key] as string[] | undefined) ?? [];
  protected readonly hasData = computed(() => Object.keys(this.payload()).length > 0);

  protected date(value: unknown, language: string): string {
    return formatDate(typeof value === 'string' ? value : null, language);
  }

  /** The sublease rent the tenant gave, as amount if it is one (requirement 220). */
  protected money(value: string, language: string): string {
    const amount = Number(value.trim().replace(',', '.'));
    return Number.isFinite(amount) && value.trim() !== '' ? formatMoney(amount, language) : value;
  }

  /**
   * Decision data: the conditions of a sublease permission and the surcharge note printed in the letter (requirement
   * 220, decision 630).
   */
  decisionData(): Record<string, unknown> | undefined {
    const conditions = this.conditions().trim();
    const surchargeNote = this.surchargeNote().trim();
    if (this.type() !== 'SUBLEASE' || (!conditions && !surchargeNote)) {
      return undefined;
    }
    return { ...(conditions ? { conditions } : {}), ...(surchargeNote ? { surchargeNote } : {}) };
  }
}
