import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  resource,
  signal,
} from '@angular/core';
import { MatMenuModule } from '@angular/material/menu';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { AccountingTabs } from './accounting-tabs';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  ManagedBankAccountResponse,
  PaymentResponse,
  deleteManagedBankAccount,
  ignorePayment,
  listManagedBankAccounts,
  listPayments,
  undoPaymentAllocation,
  undoPaymentSplit,
  unignorePayment,
  exportPayments,
} from '../../api';
import { ExportButton, Exporter } from '../../core/export/export-button';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { formatDate, formatMoney } from '../../core/format';
import { Money } from '../../core/money';
import { formatIban } from '../../core/forms/iban';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { optionalId, translatedOptions } from '../../core/list/filter-options';
import { FilterOption, LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { PropertyOptions } from '../../core/list/property-options';
import { TabState } from '../../core/tabs/tab-state';
import { PAGE_SIZE_OPTIONS, PagedList, single } from '../../core/list/paged-list';
import { BankStatementImportData, BankStatementImportDialog } from './bank-statement-import-dialog';
import { ManagedBankAccountDialog } from './managed-bank-account-dialog';
import { PaymentAllocationDialog } from './payment-allocation-dialog';
import { HelpLink } from '../../help/help-link';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { PageHeader } from '../../core/layout/page-header';
import { PhoneCards } from '../../core/layout/phone-cards';

type PaymentStatus = PaymentResponse['status'];
type PaymentDirection = PaymentResponse['direction'];
const DIRECTIONS: readonly PaymentDirection[] = ['IN', 'OUT'];
const DEFAULT_SORT = 'bookingDate,desc';

/** Bank statement import, payments to be checked, all payments and bank accounts (requirement 008). */
@Component({
  selector: 'ot-payments-page',
  imports: [
    PhoneCards,
    MatMenuModule,
    PageHeader,
    PaginatorVisibility,
    AccountingTabs,
    Money,
    ExportButton,
    LIST_TOOLBAR,
    HelpLink,
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatPaginatorModule,
    MatSortModule,
    MatTableModule,
    MatTabsModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './payments-page.html',
  styleUrls: ['../properties/property-list-page.scss', './payments-page.scss'],
})
export class PaymentsPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly feedback = inject(SaveFeedback);
  protected readonly currentUser = inject(CurrentUserService);

  protected readonly accounts = resource({
    loader: () => this.api.invoke(listManagedBankAccounts),
  });
  protected readonly busy = signal(false);
  /** The open tab in the address (?tab=accounts from the property's bank accounts). */
  protected readonly tabs = new TabState(signal(['open', 'all', 'accounts']));
  /** Requirement 115: the property chosen first; list, open payments and import refer to it. */
  protected readonly propertyOptions = inject(PropertyOptions);

  protected readonly statuses: readonly PaymentStatus[] = [
    'OPEN',
    'ALLOCATED',
    'PARTIALLY_ALLOCATED',
    'IGNORED',
    'SPLIT',
  ];
  /** Requirement 069: all payments as Excel or CSV with the search, filters and sorting of the list. */
  protected readonly exporter: Exporter = (format, language) => {
    const { sort, q } = this.all.query();
    const filters = this.all.filters();
    return this.api.invoke(exportPayments, {
      sort: sort ?? DEFAULT_SORT,
      ...(q ? { q } : {}),
      status: single(filters['status']) as PaymentStatus | undefined,
      direction: single(filters['direction']) as PaymentDirection | undefined,
      bankAccountId: optionalId(single(filters['bankAccountId'])),
      propertyId: optionalId(single(filters['propertyId'])),
      from: single(filters['from']),
      to: single(filters['to']),
      format,
      language,
    });
  };
  protected readonly all = new PagedList<PaymentResponse>(
    ({ filters, ...query }) =>
      this.api.invoke(listPayments, {
        ...query,
        sort: query.sort ?? DEFAULT_SORT,
        status: single(filters?.['status']) as PaymentStatus | undefined,
        direction: single(filters?.['direction']) as PaymentDirection | undefined,
        bankAccountId: optionalId(single(filters?.['bankAccountId'])),
        propertyId: optionalId(single(filters?.['propertyId'])),
        from: single(filters?.['from']),
        to: single(filters?.['to']),
      }),
    undefined,
    {
      filters: ['status', 'direction', 'bankAccountId', 'propertyId', 'from', 'to'],
      url: true,
      allowed: { status: this.statuses, direction: DIRECTIONS },
      sortable: ['bookingDate', 'amount', 'counterparty'],
      defaultSort: DEFAULT_SORT,
    },
  );
  /** The chosen property (a filter of the list of all payments, kept in the address). */
  protected readonly propertyId = computed(() =>
    optionalId(single(this.all.filters()['propertyId'])),
  );
  protected readonly open = new PagedList<PaymentResponse, { propertyId?: number }>(
    (query) =>
      this.api.invoke(listPayments, {
        ...query,
        sort: query.sort ?? DEFAULT_SORT,
        status: 'OPEN',
        direction: 'IN',
      }),
    () => ({ propertyId: this.propertyId() }),
  );
  private readonly transloco = inject(TranslocoService);
  protected readonly statusOptions = translatedOptions(
    this.transloco,
    this.statuses,
    'payments.statuses.',
  );
  protected readonly directionOptions = translatedOptions(
    this.transloco,
    DIRECTIONS,
    'payments.directions.',
  );
  protected readonly accountOptions = computed<readonly FilterOption[]>(() =>
    (this.accounts.hasValue() ? this.accounts.value() : []).map((a) => ({
      value: String(a.id),
      label: a.name,
    })),
  );

  protected readonly openColumns = ['bookingDate', 'sender', 'purpose', 'amount', 'actions'];
  protected readonly allColumns = [
    'bookingDate',
    'sender',
    'purpose',
    'lease',
    'status',
    'amount',
    'actions',
  ];
  protected readonly accountColumns = ['name', 'iban', 'csv', 'actions'];
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly formatDate = formatDate;
  protected readonly formatIban = formatIban;
  protected readonly formatMoney = formatMoney;

  /** The open payments start at their first page again when the property filter changes. */
  private readonly propertyChanged = effect(() => {
    this.propertyId();
    this.open.firstPage();
  });

  protected async openImport(): Promise<void> {
    const imported = await firstValueFrom(
      this.dialog
        .open<BankStatementImportDialog, BankStatementImportData, boolean>(
          BankStatementImportDialog,
          {
            data: {
              accounts: this.accounts.hasValue() ? this.accounts.value() : [],
              propertyId: this.propertyId(),
              properties: this.propertyOptions
                .options()
                .map((o) => ({ id: Number(o.value), name: o.label })),
            },
          },
        )
        .afterClosed(),
    );
    if (imported) {
      this.reload();
    }
  }

  protected async allocate(payment: PaymentResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<PaymentAllocationDialog, PaymentResponse, PaymentResponse | 'reload'>(
          PaymentAllocationDialog,
          { data: payment },
        )
        .afterClosed(),
    );
    if (result) {
      this.reload();
    }
  }

  protected async ignore(payment: PaymentResponse): Promise<void> {
    await this.run(() =>
      this.api.invoke(ignorePayment, { id: payment.id, body: { version: payment.version } }),
    );
  }

  protected async unignore(payment: PaymentResponse): Promise<void> {
    await this.run(() =>
      this.api.invoke(unignorePayment, { id: payment.id, version: payment.version }),
    );
  }

  protected async undo(payment: PaymentResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'payments.undo.title',
      messageKey: 'payments.undo.message',
      confirmKey: 'payments.undo.confirm',
    });
    if (confirmed) {
      await this.run(() =>
        this.api.invoke(undoPaymentAllocation, { id: payment.id, version: payment.version }),
      );
    }
  }

  /** Requirement 214 (L20): removes the parts with their allocations; the payment is open again. */
  protected async undoSplit(payment: PaymentResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'payments.split.undoTitle',
      messageKey: 'payments.split.undoMessage',
      confirmKey: 'payments.split.undo',
    });
    if (confirmed) {
      await this.run(() =>
        this.api.invoke(undoPaymentSplit, { id: payment.id, version: payment.version }),
      );
    }
  }

  protected async editAccount(account?: ManagedBankAccountResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<ManagedBankAccountDialog, ManagedBankAccountResponse | undefined, unknown>(
          ManagedBankAccountDialog,
          { data: account },
        )
        .afterClosed(),
    );
    if (result) {
      this.accounts.reload();
    }
  }

  protected async deleteAccount(account: ManagedBankAccountResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'payments.account.deleteTitle',
      messageKey: 'payments.account.deleteMessage',
      messageParams: { name: account.name },
      confirmKey: 'common.delete',
    });
    if (confirmed) {
      await this.run(async () => {
        await this.api.invoke(deleteManagedBankAccount, {
          id: account.id,
          version: account.version,
        });
        this.accounts.reload();
      });
    }
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.reload());
    } finally {
      this.busy.set(false);
    }
  }

  private reload(): void {
    this.open.reload();
    this.all.reload();
  }
}
