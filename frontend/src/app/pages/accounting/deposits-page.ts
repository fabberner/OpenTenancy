import { ChangeDetectionStrategy, Component, inject, resource, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatSelectModule } from '@angular/material/select';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { AccountingTabs } from './accounting-tabs';

import { Api, exportDeposits, listDeposits } from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { ExportButton, Exporter } from '../../core/export/export-button';
import { formatMoney } from '../../core/format';
import { PropertyOptions } from '../../core/list/property-options';
import { HelpLink } from '../../help/help-link';
import { DEPOSIT_STATUSES, DepositStatus } from '../leases/deposits';
import { Status } from '../../core/status/status';
import { PageHeader } from '../../core/layout/page-header';
import { FilterChip, FilterOption, signalFilter } from '../../core/list/list-toolbar';
import { PhoneCards } from '../../core/layout/phone-cards';

/** Accounting › Deposits (requirement 072): all deposits with status, sums per property and export. */
@Component({
  selector: 'ot-deposits-page',
  imports: [
    PhoneCards,
    FilterChip,
    PageHeader,
    Status,
    AccountingTabs,
    ExportButton,
    HelpLink,
    MatButtonModule,
    MatFormFieldModule,
    MatIconModule,
    MatSelectModule,
    RouterLink,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <ot-accounting-tabs />
      <ot-page-header
        ><div class="ot-title">
          <h1>{{ t('deposits.title') }}</h1>
          <ot-help-link chapter="leases" anchor="deposit-settlement" /></div
      ></ot-page-header>
      <!-- Requirement 193: the filters as chips like in the other lists. -->
      <div class="filters">
        <ot-filter-chip
          [list]="filters"
          name="propertyId"
          [label]="t('deposits.property')"
          [options]="properties.options()"
          testId="deposits-property"
        />
        <ot-filter-chip
          [list]="filters"
          name="status"
          [label]="t('deposits.status')"
          [options]="statusOptions(t)"
          testId="deposits-status"
        />
        @if (currentUser.canExportReports()) {
          <ot-export-button [exporter]="exporter" fileName="deposits" testId="export-deposits" />
        }
      </div>
      @if (overview.hasValue()) {
        @let o = overview.value();
        <div class="table-box">
          <table
            otPhoneCards="lease"
            [phoneHidden]="['type', 'interest']"
            class="ot-table"
            data-testid="deposits"
          >
            <thead>
              <tr>
                <th data-column="lease">{{ t('deposits.lease') }}</th>
                <th data-column="tenants">{{ t('deposits.tenants') }}</th>
                <th data-column="type">{{ t('deposits.type') }}</th>
                <th data-column="agreed" class="number">{{ t('deposits.agreed') }}</th>
                <th data-column="received" class="number">{{ t('deposits.received') }}</th>
                <th data-column="interest" class="number">{{ t('deposits.interest') }}</th>
                <th data-column="balance" class="number">{{ t('deposits.balance') }}</th>
                <th data-column="status">{{ t('deposits.status') }}</th>
              </tr>
            </thead>
            <tbody>
              @for (d of o.deposits; track d.leaseId) {
                <tr [attr.data-testid]="'deposit-row-' + d.leaseId">
                  <td>
                    <a [routerLink]="['/leases', d.leaseId]">{{ d.leaseReference ?? '–' }}</a>
                    <div class="sub">{{ d.propertyName }} · {{ d.unitNames.join(', ') }}</div>
                  </td>
                  <td>{{ d.tenantNames.join(', ') }}</td>
                  <td>{{ t('leases.depositTypes.' + d.type) }}</td>
                  <td class="number">{{ money(d.amount) }}</td>
                  <td class="number">{{ money(d.received) }}</td>
                  <td class="number">{{ money(d.interest) }}</td>
                  <td class="number">{{ money(d.balance) }}</td>
                  <td>
                    <ot-status [value]="d.status" [hint]="t('deposits.statusHints.' + d.status)">{{
                      t('deposits.statuses.' + d.status)
                    }}</ot-status>
                  </td>
                </tr>
              } @empty {
                <tr>
                  <td colspan="8" class="sub">{{ t('deposits.empty') }}</td>
                </tr>
              }
            </tbody>
            @if (o.properties.length > 0) {
              <tfoot>
                @for (p of o.properties; track p.propertyId) {
                  <tr class="sum" [attr.data-testid]="'deposit-sum-' + p.propertyId">
                    <td data-column="lease" colspan="3">
                      {{ t('deposits.sum', { property: p.propertyName }) }}
                    </td>
                    <td data-column="agreed" class="number">{{ money(p.amount) }}</td>
                    <td data-column="received" class="number">{{ money(p.received) }}</td>
                    <td data-column="interest" class="number">{{ money(p.interest) }}</td>
                    <td data-column="balance" class="number">{{ money(p.balance) }}</td>
                    <td></td>
                  </tr>
                }
              </tfoot>
            }
          </table>
        </div>
      }
    </ng-container>
  `,
  styles: `
    .filters {
      display: flex;
      flex-wrap: wrap;
      gap: var(--ot-space-3);
      align-items: center;
    }
    .table-box {
      overflow-x: auto;
    }
    td.number,
    th.number {
      text-align: right;
      white-space: nowrap;
    }
    .sub {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
    }
    .sum td {
      font-weight: 500;
    }
  `,
})
export class DepositsPage {
  private readonly api = inject(Api);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);
  protected readonly properties = inject(PropertyOptions);

  protected readonly statuses = DEPOSIT_STATUSES;
  protected readonly propertyId = signal<number | null>(null);
  protected readonly status = signal<DepositStatus | null>(null);
  /** The filters of the chips (requirement 193). */
  protected readonly filters = signalFilter({
    propertyId: Object.assign(
      () => {
        const id = this.propertyId();
        return id === null ? null : String(id);
      },
      { set: (value: string | null) => this.propertyId.set(value === null ? null : Number(value)) },
    ),
    status: Object.assign(() => this.status(), {
      set: (value: string | null) => this.status.set(value as DepositStatus | null),
    }),
  });

  protected statusOptions(t: (key: string) => string): FilterOption[] {
    return this.statuses.map((value) => ({ value, label: t('deposits.statuses.' + value) }));
  }

  private params() {
    return {
      ...(this.propertyId() ? { propertyId: this.propertyId()! } : {}),
      ...(this.status() ? { status: this.status()! } : {}),
    };
  }

  protected readonly overview = resource({
    params: () => this.params(),
    loader: ({ params }) => this.api.invoke(listDeposits, params),
  });

  protected readonly exporter: Exporter = (format, language) =>
    this.api.invoke(exportDeposits, { ...this.params(), format, language });

  protected money(value: number | null | undefined): string {
    return formatMoney(value ?? 0, this.transloco.getActiveLang());
  }
}
