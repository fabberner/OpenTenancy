import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
} from '@angular/core';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  OccupancyResponse,
  OccupantResponse,
  PermissionResponse,
  RequestResponse,
  getContact,
  getLease,
  listLeaseOccupants,
} from '../../api';
import { berlinDay, formatDate, formatDecimal, formatMoney } from '../../core/format';
import { Notice } from '../../core/layout/notice';
import {
  currentPeriod,
  daysLeft,
  overlappingPermissions,
  registrationDeadline,
  resultingPersons,
  sameIban,
  subleasePermissions,
} from './request-review';

type Payload = Record<string, unknown>;

/** Today in Europe/Berlin as ISO date. */
function todayInBerlin(): string {
  return berlinDay(new Date().toISOString());
}

/**
 * What staff need to decide an open request, next to its data (requirement 220): for a co-resident the co-residents,
 * the persons now and afterwards; for a sublease the rent, area and persons of the lease, earlier sublease permissions
 * and overlaps; for a landlord confirmation of a move-in the registration deadline; for a new bank account whether
 * the contact has it already. Read only; the facts come from the lease, its occupants and the contact.
 */
@Component({
  selector: 'ot-request-review-facts',
  imports: [Notice, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      @switch (request().type) {
        @case ('CO_RESIDENT') {
          <dl class="facts" data-testid="request-review-facts">
            <dt>{{ t('requests.review.coResidents') }}</dt>
            <dd data-testid="review-co-residents">
              @for (o of coResidents(); track o.id; let last = $last) {
                {{ o.firstName }} {{ o.lastName }} ({{
                  t('portal.requestForm.relationships.' + o.relationship)
                }}, {{ t('occupants.since', { date: formatDate(o.movedInOn, lang) }) }}){{
                  last ? '' : ', '
                }}
              } @empty {
                {{ t('requests.review.noCoResidents') }}
              }
            </dd>
            <dt>{{ t('requests.review.personsNow') }}</dt>
            <dd data-testid="review-persons-now">
              @if (now(); as p) {
                {{
                  t('requests.review.personsSince', {
                    persons: t('requests.review.personCount.' + plural(p.numberOfPersons), {
                      count: p.numberOfPersons,
                    }),
                    date: formatDate(p.validFrom, lang),
                  })
                }}
              } @else {
                {{ t('requests.review.noPersons') }}
              }
            </dd>
            <dt>{{ t('requests.review.afterwards') }}</dt>
            <dd data-testid="review-persons-after">
              @if (lease.hasValue()) {
                @if (afterwards(); as a) {
                  {{
                    t('requests.review.personsFrom', {
                      date: formatDate(a.from, lang),
                      persons: t('requests.review.personCount.' + plural(a.persons), {
                        count: a.persons,
                      }),
                    })
                  }}
                } @else {
                  {{ t('requests.review.noChange') }}
                }
              }
            </dd>
          </dl>
        }
        @case ('SUBLEASE') {
          <dl class="facts" data-testid="request-review-facts">
            <dt>{{ t('requests.review.rent') }}</dt>
            <dd data-testid="review-rent">
              @if (rent(); as r) {
                {{ t('requests.review.rentPerMonth', { amount: formatMoney(r, lang) }) }}
              } @else {
                –
              }
            </dd>
            <dt>{{ t('requests.review.area') }}</dt>
            <dd data-testid="review-area">
              {{ area() === null ? '–' : formatDecimal(area(), lang, 2) + ' m²' }}
            </dd>
            <dt>{{ t('requests.review.persons') }}</dt>
            <dd data-testid="review-persons-now">
              @if (now(); as p) {
                {{
                  t('requests.review.personsSince', {
                    persons: t('requests.review.personCount.' + plural(p.numberOfPersons), {
                      count: p.numberOfPersons,
                    }),
                    date: formatDate(p.validFrom, lang),
                  })
                }}
              } @else {
                {{ t('requests.review.noPersons') }}
              }
            </dd>
            <dt>{{ t('requests.review.permissions') }}</dt>
            <dd data-testid="review-permissions">
              @for (p of earlierPermissions(); track p.id) {
                <div>
                  {{ t('requests.review.decisions.' + p.decision) }}
                  {{ formatDate(p.validFrom, lang) }} –
                  {{ p.validTo ? formatDate(p.validTo, lang) : '…' }}:
                  {{ p.persons }}
                  @if (p.scope) {
                    ({{ t('requests.review.scopes.' + p.scope) }})
                  }
                </div>
              } @empty {
                {{ t('requests.review.noPermissions') }}
              }
            </dd>
          </dl>
          @for (p of overlaps(); track p.id) {
            <ot-notice tone="warning" [attr.data-testid]="'review-overlap-' + p.id">
              {{
                t('requests.review.overlap', {
                  persons: p.persons,
                  from: formatDate(p.validFrom, lang),
                  to: p.validTo ? formatDate(p.validTo, lang) : '…',
                })
              }}
            </ot-notice>
          }
        }
        @case ('LANDLORD_CONFIRMATION') {
          @if (deadline(); as d) {
            <ot-notice [tone]="d.left < 0 ? 'warning' : 'info'" data-testid="review-deadline">
              {{ t('requests.review.deadline', { date: formatDate(d.date, lang) }) }}
              –
              @if (d.left > 0) {
                {{ t('requests.review.daysLeft', { days: d.left }) }}
              } @else if (d.left === 0) {
                {{ t('requests.review.dueToday') }}
              } @else {
                {{ t('requests.review.overdue', { days: -d.left }) }}
              }
            </ot-notice>
          }
        }
        @case ('CONTACT_CHANGE') {
          @if (ibanKnown()) {
            <ot-notice tone="info" data-testid="review-iban-known">
              {{ t('requests.review.ibanKnown') }}
            </ot-notice>
          }
        }
      }
    </ng-container>
  `,
  styles: `
    .facts {
      display: grid;
      grid-template-columns: max-content 1fr;
      gap: var(--ot-space-1) var(--ot-space-4);
      margin: var(--ot-space-2) 0;
    }
    .facts dd {
      margin: 0;
    }
    .facts dt {
      font-weight: 500;
    }
    ot-notice {
      margin-block: var(--ot-space-2);
    }
  `,
})
export class RequestReviewFacts {
  private readonly api = inject(Api);

  readonly request = input.required<RequestResponse>();

  protected readonly formatDate = formatDate;
  protected readonly formatDecimal = formatDecimal;
  protected readonly formatMoney = formatMoney;
  private readonly today = todayInBerlin();

  private readonly payload = computed<Payload>(() => this.request().payload);
  private readonly str = (key: string) => {
    const value = this.payload()[key];
    return typeof value === 'string' ? value : '';
  };
  /** Co-residents and subleases need the lease and its occupants. */
  private readonly leaseId = computed(() => {
    const r = this.request();
    return (r.type === 'CO_RESIDENT' || r.type === 'SUBLEASE') && r.leaseId ? r.leaseId : undefined;
  });

  protected readonly lease = resource({
    params: () => (this.leaseId() ? { id: this.leaseId()! } : undefined),
    loader: ({ params }) => this.api.invoke(getLease, params),
  });
  private readonly occupants = resource({
    params: () => (this.leaseId() ? { leaseId: this.leaseId()! } : undefined),
    loader: ({ params }) => this.api.invoke(listLeaseOccupants, params),
  });
  private readonly contact = resource({
    params: () => {
      const r = this.request();
      return r.type === 'CONTACT_CHANGE' && this.payload()['bankAccount']
        ? { id: r.contactId }
        : undefined;
    },
    loader: ({ params }) => this.api.invoke(getContact, params),
  });

  private readonly periods = computed<OccupancyResponse[]>(() =>
    this.lease.hasValue() ? (this.lease.value()?.occupancy ?? []) : [],
  );
  private readonly permissions = computed<PermissionResponse[]>(() =>
    this.occupants.hasValue() ? (this.occupants.value()?.permissions ?? []) : [],
  );

  /** Co-residents living there now or moving out after today. */
  protected readonly coResidents = computed<OccupantResponse[]>(() =>
    (this.occupants.hasValue() ? (this.occupants.value()?.occupants ?? []) : []).filter(
      (o) => !o.movedOutOn || o.movedOutOn > this.today,
    ),
  );
  /** The occupancy period valid today. */
  protected readonly now = computed(() => currentPeriod(this.periods(), this.today));
  protected readonly afterwards = computed(() => {
    const event = this.str('event');
    const date = this.str('date');
    if ((event !== 'MOVE_IN' && event !== 'MOVE_OUT') || !date) {
      return undefined;
    }
    return resultingPersons(
      this.periods(),
      event,
      date,
      this.lease.hasValue() ? this.lease.value()?.endDate : undefined,
    );
  });

  /** The total of the current rent term a month. */
  protected readonly rent = computed(() =>
    this.lease.hasValue() ? this.lease.value()?.rentTerms.find((t) => t.current)?.total : undefined,
  );
  /** The living area of the lease's units; missing areas left out, null if none is known. */
  protected readonly area = computed(() => {
    const areas = (this.lease.hasValue() ? (this.lease.value()?.units ?? []) : [])
      .map((u) => u.areaSqm)
      .filter((a): a is number => a !== undefined && a !== null);
    return areas.length === 0 ? null : areas.reduce((sum, a) => sum + a, 0);
  });
  protected readonly earlierPermissions = computed(() => subleasePermissions(this.permissions()));
  protected readonly overlaps = computed(() =>
    this.str('from')
      ? overlappingPermissions(this.permissions(), this.str('from'), this.str('to') || undefined)
      : [],
  );

  /** The registration deadline of a move-in (decision 632: none for a move-out). */
  protected readonly deadline = computed(() => {
    if (this.str('event') !== 'MOVE_IN' || !this.str('date')) {
      return undefined;
    }
    const date = registrationDeadline(this.str('date'));
    return { date, left: daysLeft(date, this.today) };
  });

  protected readonly ibanKnown = computed(() => {
    const requested = (this.payload()['bankAccount'] as Payload | undefined)?.['iban'];
    const accounts = this.contact.hasValue() ? (this.contact.value()?.bankAccounts ?? []) : [];
    return (
      typeof requested === 'string' && accounts.some((account) => sameIban(account.iban, requested))
    );
  });

  /** The key of "1 person" or "n persons". */
  protected plural(count: number): 'one' | 'other' {
    return count === 1 ? 'one' : 'other';
  }
}
