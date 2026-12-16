import { ChangeDetectionStrategy, Component, inject, input, resource } from '@angular/core';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';

import { Api, getPortalUnitAccount } from '../../api';
import { formatDate, formatMoney } from '../../core/format';
import { Money } from '../../core/money';
import { HelpLink } from '../../help/help-link';
import { Notice } from '../../core/layout/notice';
import { PageHeader } from '../../core/layout/page-header';

/** A unit account in the owner portal (requirement 032): house money, levies, settlements and payments. */
@Component({
  selector: 'ot-portal-unit-account-page',
  imports: [PageHeader, Notice, Money, HelpLink, MatProgressBarModule, TranslocoDirective],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'portal'">
      <ot-page-header [crumbs]="[{ label: t('owner.title'), link: '/portal/ownership' }]">
        <div class="ot-title">
          <h1>{{ t('owner.account') }}</h1>
          <ot-help-link chapter="portal-owner" anchor="house-money" />
        </div>
      </ot-page-header>
      @if (account.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (account.error()) {
        <ot-notice tone="error" role="alert">{{ t('loadFailed') }}</ot-notice>
      }
      @if (account.hasValue()) {
        @let a = account.value();
        <p data-testid="portal-unit-account-balance">
          {{
            a.balance > 0
              ? t('owner.due', { amount: money(a.balance) })
              : t('owner.settled', { amount: money(-a.balance) })
          }}
        </p>
        <div class="ot-scroll-x">
          <table class="table ot-table" data-testid="portal-unit-account-entries">
            <tbody>
              @for (e of a.entries; track $index) {
                <tr>
                  <td>{{ date(e.date) }}</td>
                  <td>{{ e.payment ? t('owner.payment') : t('owner.chargeTypes.' + e.type) }}</td>
                  <td class="number">
                    <ot-money [amount]="e.amount" [direction]="e.payment ? 'in' : 'out'" />
                  </td>
                  <td class="number"><ot-money [amount]="-e.balance" direction="signed" /></td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      }
    </ng-container>
  `,
  styles: `
    .table {
      border-collapse: collapse;
    }
    .table td {
      padding: var(--ot-space-1) var(--ot-space-3) var(--ot-space-1) 0;
    }
    .number {
      text-align: right;
    }
  `,
})
export class PortalUnitAccountPage {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);

  readonly id = input.required<string>();

  protected readonly account = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getPortalUnitAccount, params),
  });

  protected date(value: string): string {
    return formatDate(value, this.transloco.getActiveLang());
  }

  protected money(value: number): string {
    return formatMoney(value, this.transloco.getActiveLang());
  }
}
