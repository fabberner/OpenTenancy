import { ChangeDetectionStrategy, Component, inject, input, resource, signal } from '@angular/core';
import { MatMenuModule } from '@angular/material/menu';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  ChargeResponse,
  LeaseResponse,
  PaymentResponse,
  deleteCharge,
  deletePayment,
  getLeaseAccount,
  listCharges,
  listLeasePayments,
} from '../../api';
import { confirm } from '../../core/dialog/confirm-dialog';
import { formatDate, formatMoney, formatPeriod } from '../../core/format';
import { Money } from '../../core/money';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { PAGE_SIZE_OPTIONS, PagedList } from '../../core/list/paged-list';
import { ManualChargeData, ManualChargeDialog } from './manual-charge-dialog';
import { ManualPaymentData, ManualPaymentDialog } from './manual-payment-dialog';
import { HelpLink } from '../../help/help-link';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { SectionHeader } from '../../core/layout/section-header';
import { Notice } from '../../core/layout/notice';

const DEFAULT_SORT = 'dueDate,desc';

/** Account of a lease: balance, charges and payments, newest first (requirements 007, 008). */
@Component({
  selector: 'ot-lease-account-section',
  imports: [
    MatMenuModule,
    Notice,
    SectionHeader,
    PaginatorVisibility,
    Money,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatPaginatorModule,
    MatSortModule,
    MatTableModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './lease-account-section.html',
  styleUrls: ['../properties/property-detail-page.scss', './lease-account-section.scss'],
})
export class LeaseAccountSection {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);

  /** Every reload of the lease reloads the account: changes of the lease can create corrections. */
  readonly lease = input.required<LeaseResponse>();
  /** Administrators, managers and accountants record manual charges. */
  readonly canEdit = input.required<boolean>();

  protected readonly busy = signal(false);
  protected readonly account = resource({
    params: () => ({ lease: this.lease() }),
    loader: ({ params }) => this.api.invoke(getLeaseAccount, { leaseId: params.lease.id }),
  });
  protected readonly list = new PagedList<ChargeResponse, { lease: LeaseResponse }>(
    ({ lease, sort, ...query }) =>
      this.api.invoke(listCharges, { ...query, leaseId: lease.id, sort: sort ?? DEFAULT_SORT }),
    () => ({ lease: this.lease() }),
  );
  protected readonly payments = new PagedList<PaymentResponse, { lease: LeaseResponse }>(
    ({ lease, sort, ...query }) =>
      this.api.invoke(listLeasePayments, {
        ...query,
        leaseId: lease.id,
        sort: sort ?? 'bookingDate,desc',
      }),
    () => ({ lease: this.lease() }),
  );
  protected readonly columns = ['dueDate', 'item', 'period', 'amount', 'open', 'actions'];
  protected readonly paymentColumns = ['bookingDate', 'payment', 'amount', 'credit', 'actions'];
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly formatPeriod = formatPeriod;

  protected async edit(charge?: ChargeResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<ManualChargeDialog, ManualChargeData, ChargeResponse | 'reload'>(ManualChargeDialog, {
          data: { leaseId: this.lease().id, charge },
        })
        .afterClosed(),
    );
    if (result) {
      this.reload();
    }
  }

  protected async recordPayment(): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<ManualPaymentDialog, ManualPaymentData, PaymentResponse | 'reload'>(
          ManualPaymentDialog,
          { data: { leaseId: this.lease().id, propertyId: this.lease().propertyId } },
        )
        .afterClosed(),
    );
    if (result) {
      this.reload();
    }
  }

  protected async deletePayment(payment: PaymentResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'payments.manual.deleteTitle',
      messageKey: 'payments.manual.deleteMessage',
      confirmKey: 'common.delete',
    });
    if (!confirmed) {
      return;
    }
    this.busy.set(true);
    try {
      await this.api.invoke(deletePayment, { id: payment.id, version: payment.version });
      this.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.reload());
    } finally {
      this.busy.set(false);
    }
  }

  protected async delete(charge: ChargeResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'charges.manual.deleteTitle',
      messageKey: 'charges.manual.deleteMessage',
      messageParams: { name: charge.description },
      confirmKey: 'common.delete',
    });
    if (!confirmed) {
      return;
    }
    this.busy.set(true);
    try {
      await this.api.invoke(deleteCharge, {
        leaseId: this.lease().id,
        chargeId: charge.id,
        version: charge.version,
      });
      this.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.reload());
    } finally {
      this.busy.set(false);
    }
  }

  private reload(): void {
    this.list.reload();
    this.payments.reload();
    this.account.reload();
  }
}
