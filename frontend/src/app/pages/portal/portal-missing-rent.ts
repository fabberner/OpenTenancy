import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  input,
  resource,
} from '@angular/core';
import { RouterLink } from '@angular/router';
import { MatIconModule } from '@angular/material/icon';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, PortalMissingChargeResponse, getPortalMissingRent } from '../../api';
import { dateLocale, formatDate, formatMoney } from '../../core/format';

/** One line of the notice: the rent of a month in one sum, other charges one by one. */
export interface MissingLine {
  readonly kind: PortalMissingChargeResponse['chargeType'];
  readonly month: string;
  readonly dueDate: string;
  readonly amount: number;
}

/** Groups the rent components of a month into one line, oldest first (requirement 066). */
export function missingLines(charges: readonly PortalMissingChargeResponse[]): MissingLine[] {
  const lines: MissingLine[] = [];
  for (const c of charges) {
    const month = c.periodFrom.slice(0, 7);
    const same =
      c.chargeType === 'RENT'
        ? lines.find((l) => l.kind === 'RENT' && l.month === month)
        : undefined;
    if (same) {
      lines[lines.indexOf(same)] = { ...same, amount: same.amount + c.amount };
    } else {
      lines.push({ kind: c.chargeType, month, dueDate: c.dueDate, amount: c.amount });
    }
  }
  return lines;
}

/**
 * Notice about missing rent of a lease in the tenant portal (requirement 066, decision 222): what is unpaid after its
 * due date and the days of the management. Nothing is shown when nothing is missing.
 */
@Component({
  selector: 'ot-portal-missing-rent',
  imports: [RouterLink, MatIconModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'portal'">
      @if (lines().length > 0) {
        <div class="missing" role="status" [attr.data-testid]="'portal-missing-rent-' + leaseId()">
          <mat-icon>error</mat-icon>
          <div>
            @if (lines().length === 1) {
              <strong>{{ lineText(lines()[0], t) }}</strong>
            } @else {
              <strong>{{
                t('missing.total', { amount: money(total()), count: lines().length })
              }}</strong>
              <ul>
                @for (line of lines(); track $index) {
                  <li>{{ lineText(line, t) }}</li>
                }
              </ul>
            }
            <p>{{ t('missing.hint') }}</p>
            @if (showLink()) {
              <a [routerLink]="['/portal/leases', leaseId(), 'account']">{{ t('home.account') }}</a>
            }
          </div>
        </div>
      }
    </ng-container>
  `,
  styles: `
    .missing {
      display: flex;
      gap: var(--ot-space-3);
      align-items: flex-start;
      padding: var(--ot-space-3) var(--ot-space-4);
      margin-bottom: var(--ot-space-4);
      border-radius: 8px;
      background: var(--mat-sys-error-container);
      color: var(--mat-sys-on-error-container);
    }
    ul {
      margin: var(--ot-space-1) 0;
      padding-left: 20px;
    }
    p {
      margin: var(--ot-space-1) 0 0;
    }
    a {
      color: inherit;
    }
  `,
})
export class PortalMissingRent {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);

  readonly leaseId = input.required<number>();
  /** Links to the rent account (on the home page). */
  readonly showLink = input(false);

  private readonly missing = resource({
    params: () => ({ id: this.leaseId() }),
    loader: ({ params }) => this.api.invoke(getPortalMissingRent, { id: params.id }),
  });
  protected readonly lines = computed(() =>
    this.missing.hasValue() ? missingLines(this.missing.value().charges) : [],
  );
  protected readonly total = computed(() =>
    this.missing.hasValue() ? this.missing.value().total : 0,
  );

  protected money(value: number): string {
    return formatMoney(value, this.transloco.getActiveLang());
  }

  protected lineText(line: MissingLine, t: (key: string, params?: object) => string): string {
    const language = this.transloco.getActiveLang();
    const month = new Intl.DateTimeFormat(dateLocale(language), {
      month: 'long',
      year: 'numeric',
      timeZone: 'UTC',
    }).format(new Date(`${line.month}-01T00:00:00Z`));
    return t(line.kind === 'RENT' ? 'missing.rent' : 'missing.other', {
      kind: t('chargeTypes.' + line.kind),
      month,
      amount: this.money(line.amount),
      due: formatDate(line.dueDate, language),
    });
  }
}
