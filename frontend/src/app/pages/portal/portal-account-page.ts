import { ChangeDetectionStrategy, Component, inject, input, resource } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatTableModule } from '@angular/material/table';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { PageHeader } from '../../core/layout/page-header';

import { Api, PortalAccountEntryResponse, getPortalLeaseAccount } from '../../api';
import { formatDate, formatMoney, formatPeriod } from '../../core/format';
import { Money } from '../../core/money';
import { HelpLink } from '../../help/help-link';
import { PortalMissingRent } from './portal-missing-rent';
import { Notice } from '../../core/layout/notice';

/** The rent account of a lease (requirement 027): charges and payments with running balance, newest first. */
@Component({
  selector: 'ot-portal-account-page',
  imports: [
    Notice,
    PageHeader,
    Money,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatProgressBarModule,
    MatTableModule,
    TranslocoDirective,
    PortalMissingRent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'portal'">
      <ot-page-header [crumbs]="[{ label: t('nav.home'), link: '/portal' }]" />
      <div class="ot-title">
        <h1>{{ t('account.title') }}</h1>
        <ot-help-link chapter="portal-tenant" anchor="account" />
      </div>
      @if (account.isLoading()) {
        <mat-progress-bar mode="indeterminate" />
      }
      @if (account.error()) {
        <ot-notice tone="error" role="alert">{{ t('loadFailed') }}</ot-notice>
      }
      @if (account.hasValue()) {
        <dl class="summary">
          <dt>{{ t('account.charged') }}</dt>
          <dd><ot-money [amount]="account.value().charged" direction="out" /></dd>
          <dt>{{ t('account.paid') }}</dt>
          <dd><ot-money [amount]="account.value().paid" direction="in" /></dd>
          <dt>{{ t('account.balance') }}</dt>
          <!-- Open amounts are "−", a credit "+" (requirement 122). -->
          <dd data-testid="portal-account-balance">
            <ot-money [amount]="-account.value().balance" direction="signed" />
          </dd>
        </dl>
        <ot-portal-missing-rent [leaseId]="+id()" />
        <p class="hint">{{ t('account.hint') }}</p>
        <div class="table">
          <table mat-table [dataSource]="account.value().entries">
            <ng-container matColumnDef="date">
              <th mat-header-cell *matHeaderCellDef>{{ t('account.date') }}</th>
              <td mat-cell *matCellDef="let e">{{ date(e.date) }}</td>
            </ng-container>
            <ng-container matColumnDef="text">
              <th mat-header-cell *matHeaderCellDef>{{ t('account.text') }}</th>
              <td mat-cell *matCellDef="let e">{{ text(e, t) }}</td>
            </ng-container>
            <ng-container matColumnDef="amount">
              <th mat-header-cell *matHeaderCellDef class="number">{{ t('account.amount') }}</th>
              <td mat-cell *matCellDef="let e" class="number">
                <ot-money [amount]="e.amount" [direction]="e.kind === 'PAYMENT' ? 'in' : 'out'" />
              </td>
            </ng-container>
            <ng-container matColumnDef="balance">
              <th mat-header-cell *matHeaderCellDef class="number">{{ t('account.balance') }}</th>
              <td mat-cell *matCellDef="let e" class="number">
                <ot-money [amount]="-e.balance" direction="signed" />
              </td>
            </ng-container>
            <tr mat-header-row *matHeaderRowDef="columns"></tr>
            <tr
              mat-row
              *matRowDef="let row; columns: columns"
              data-testid="portal-account-row"
            ></tr>
          </table>
        </div>
      }
    </ng-container>
  `,
  styles: `
    .summary {
      display: grid;
      grid-template-columns: auto auto;
      justify-content: start;
      column-gap: var(--ot-space-5);
    }
    dd {
      margin: 0;
      text-align: right;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
    .table {
      overflow-x: auto;
    }
    .number {
      text-align: right;
      white-space: nowrap;
    }
  `,
})
export class PortalAccountPage {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);

  /** The lease (route parameter). */
  readonly id = input.required<string>();

  protected readonly columns = ['date', 'text', 'amount', 'balance'];
  protected readonly account = resource({
    params: () => ({ id: Number(this.id()) }),
    loader: ({ params }) => this.api.invoke(getPortalLeaseAccount, { id: params.id }),
  });

  protected text(entry: PortalAccountEntryResponse, t: (key: string) => string): string {
    if (entry.kind === 'PAYMENT') {
      return t('account.payment');
    }
    const kind = entry.rentComponentType
      ? t('components.' + entry.rentComponentType)
      : t('chargeTypes.' + entry.chargeType);
    const period =
      entry.periodFrom && entry.periodTo
        ? ' ' + formatPeriod(entry.periodFrom, entry.periodTo, this.transloco.getActiveLang())
        : '';
    return entry.description && entry.chargeType === 'OTHER' ? entry.description : kind + period;
  }

  protected date(value: string): string {
    return formatDate(value, this.transloco.getActiveLang());
  }

  protected money(value: number): string {
    return formatMoney(value, this.transloco.getActiveLang());
  }
}
