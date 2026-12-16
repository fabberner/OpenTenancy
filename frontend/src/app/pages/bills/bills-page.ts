import {
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  inject,
  resource,
  signal,
  untracked,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { ActivatedRoute, Router } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { AccountingTabs } from '../accounting/accounting-tabs';
import { firstValueFrom } from 'rxjs';

import {
  Api,
  BillResponse,
  downloadDocument,
  getBill,
  listBills,
  listCostTypes,
  listProperties,
  unlinkBillPayment,
  voidBill,
  exportBills,
} from '../../api';
import { ExportButton, Exporter } from '../../core/export/export-button';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { saveFile } from '../../core/files/save-file';
import { formatDate, formatMoney, formatPeriod } from '../../core/format';
import { Money } from '../../core/money';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { optionalId, translatedOptions } from '../../core/list/filter-options';
import { FilterOption, LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { PAGE_SIZE_OPTIONS, PagedList, single } from '../../core/list/paged-list';
import { PaperlessStatus } from '../paperless/paperless-status';
import { PropertyOptions } from '../../core/list/property-options';
import { BillDialog, BillDialogData, BillDialogResult } from './bill-dialog';
import { eInvoicePrefill, readEInvoiceFile } from './e-invoice';
import { BillPaymentDialog } from './bill-payment-dialog';
import { HelpLink } from '../../help/help-link';
import { PaginatorVisibility } from '../../core/list/paginator-visibility';
import { Notify } from '../../core/notify';
import { dialogSize } from '../../core/dialog/dialog-size';
import { PageHeader } from '../../core/layout/page-header';
import { PhoneCards } from '../../core/layout/phone-cards';

type BillStatus = BillResponse['status'];
const DEFAULT_SORT = 'invoiceDate,desc';
const PROPERTY_CHOICES = 100;

/** Bills (operating cost receipts) of all properties (requirement 012). */
@Component({
  selector: 'ot-bills-page',
  imports: [
    PhoneCards,
    PageHeader,
    PaginatorVisibility,
    AccountingTabs,
    Money,
    ExportButton,
    LIST_TOOLBAR,
    HelpLink,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    MatPaginatorModule,
    MatSortModule,
    MatTableModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './bills-page.html',
  styleUrls: [
    '../properties/property-list-page.scss',
    '../accounting/payments-page.scss',
    './bills-page.scss',
  ],
})
export class BillsPage {
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly notify = inject(Notify);
  private readonly feedback = inject(SaveFeedback);
  private readonly router = inject(Router);
  protected readonly currentUser = inject(CurrentUserService);

  protected readonly properties = resource({
    loader: async () =>
      (await this.api.invoke(listProperties, { size: PROPERTY_CHOICES, sort: 'name' })).items.map(
        ({ id, name }) => ({ id, name }),
      ),
  });
  protected readonly costTypes = resource({ loader: () => this.api.invoke(listCostTypes) });

  protected readonly yearOptions: readonly FilterOption[] = Array.from({ length: 6 }, (_, i) => {
    const year = String(new Date().getFullYear() - i);
    return { value: year, label: year };
  });
  protected readonly statuses: readonly BillStatus[] = ['RECORDED', 'VOID'];
  protected readonly busy = signal(false);

  private readonly transloco = inject(TranslocoService);
  protected readonly propertyOptions = inject(PropertyOptions);
  private readonly paperless = inject(PaperlessStatus);

  /** The bill's document in Paperless-ngx, while a connection exists (requirement 218). */
  protected paperlessLink(bill: BillResponse): string | null {
    return bill.paperlessDocumentId ? this.paperless.documentLink(bill.paperlessDocumentId) : null;
  }
  protected readonly statusOptions = translatedOptions(
    this.transloco,
    this.statuses,
    'bills.statuses.',
  );
  protected readonly costTypeOptions = computed<readonly FilterOption[]>(() =>
    (this.costTypes.hasValue() ? this.costTypes.value() : []).map((c) => ({
      value: String(c.id),
      label: c.name,
    })),
  );
  /** Requirement 069: the list as Excel or CSV with its search, filters and sorting. */
  protected readonly exporter: Exporter = (format, language) => {
    const { sort, q } = this.bills.query();
    const filters = this.bills.filters();
    return this.api.invoke(exportBills, {
      sort: sort ?? DEFAULT_SORT,
      ...(q ? { q } : {}),
      propertyId: optionalId(single(filters['propertyId'])),
      costTypeId: optionalId(single(filters['costTypeId'])),
      year: optionalId(single(filters['year'])),
      status: single(filters['status']) as BillStatus | undefined,
      format,
      language,
    });
  };
  protected readonly bills = new PagedList<BillResponse>(
    ({ filters, ...query }) =>
      this.api.invoke(listBills, {
        ...query,
        sort: query.sort ?? DEFAULT_SORT,
        propertyId: optionalId(single(filters?.['propertyId'])),
        costTypeId: optionalId(single(filters?.['costTypeId'])),
        year: optionalId(single(filters?.['year'])),
        status: single(filters?.['status']) as BillStatus | undefined,
      }),
    undefined,
    {
      filters: ['propertyId', 'costTypeId', 'year', 'status'],
      url: true,
      allowed: { status: this.statuses },
      defaults: { status: ['RECORDED'] },
      sortable: ['invoiceDate', 'grossAmount', 'vendor'],
      defaultSort: DEFAULT_SORT,
    },
  );

  protected readonly columns = [
    'invoiceDate',
    'vendor',
    'property',
    'costType',
    'grossAmount',
    'apportionable',
    'paid',
    'actions',
  ];
  protected readonly pageSizeOptions = PAGE_SIZE_OPTIONS;
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly formatPeriod = formatPeriod;
  protected readonly trackById = (_: number, bill: BillResponse) => bill.id;

  constructor() {
    // "Belongs to bill …" of a document (requirement 170): "?bill=<id>" opens that bill once.
    const linked = Number(inject(ActivatedRoute).snapshot.queryParamMap.get('bill'));
    if (Number.isInteger(linked) && linked > 0) {
      const opening = effect(() => {
        if (
          this.currentUser.userId() === null ||
          this.properties.isLoading() ||
          this.costTypes.isLoading()
        ) {
          return;
        }
        opening.destroy();
        untracked(() => void this.openLinked(linked));
      });
    }
  }

  /** Opens the linked bill for users who may edit bills; the parameter is removed in any case. */
  private async openLinked(id: number): Promise<void> {
    if (this.currentUser.canEditAccounting()) {
      let bill: BillResponse | undefined;
      try {
        bill = await this.api.invoke(getBill, { id });
      } catch {
        this.notify.error(this.transloco.translate('common.errors.loadFailed'));
      }
      if (bill) {
        await this.edit(bill);
      }
    }
    void this.router.navigate([], {
      queryParams: { bill: null },
      queryParamsHandling: 'merge',
      replaceUrl: true,
    });
  }

  /** A read e-invoice is in progress (requirement 182). */
  protected readonly reading = signal(false);

  /**
   * Reads the chosen XRechnung or ZUGFeRD file and opens the bill dialog prefilled with it and the file attached
   * (requirement 182, decision 518).
   */
  protected async readEInvoice(input: HTMLInputElement): Promise<void> {
    const file = input.files?.[0];
    input.value = '';
    if (!file) {
      return;
    }
    this.reading.set(true);
    try {
      const proposal = await readEInvoiceFile(this.api, file);
      if (!proposal) {
        this.notify.error(this.transloco.translate('bills.eInvoice.notReadable'));
        return;
      }
      const result = await firstValueFrom(
        this.dialog
          .open<BillDialog, BillDialogData, BillDialogResult>(BillDialog, {
            ...dialogSize('l'),
            data: {
              properties: this.properties.hasValue() ? this.properties.value() : [],
              costTypes: this.costTypes.hasValue() ? this.costTypes.value() : [],
              ...(proposal.propertyId ? { propertyId: proposal.propertyId } : {}),
              file,
              prefill: eInvoicePrefill(proposal),
              eInvoice: proposal,
            },
          })
          .afterClosed(),
      );
      if (result) {
        this.bills.reload();
      }
    } catch (error) {
      this.feedback.failed(error, undefined, () => undefined);
    } finally {
      this.reading.set(false);
    }
  }

  protected async edit(bill?: BillResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog
        .open<BillDialog, BillDialogData, BillDialogResult>(BillDialog, {
          data: {
            properties: this.properties.hasValue() ? this.properties.value() : [],
            costTypes: this.costTypes.hasValue() ? this.costTypes.value() : [],
            bill,
          },
        })
        .afterClosed(),
    );
    if (result) {
      this.bills.reload();
    }
  }

  protected async linkPayment(bill: BillResponse): Promise<void> {
    const result = await firstValueFrom(
      this.dialog.open(BillPaymentDialog, { data: bill }).afterClosed(),
    );
    if (result) {
      this.bills.reload();
    }
  }

  protected async unlinkPayment(bill: BillResponse): Promise<void> {
    await this.run(() =>
      this.api.invoke(unlinkBillPayment, { id: bill.id, version: bill.version }),
    );
  }

  protected async voidBill(bill: BillResponse): Promise<void> {
    const confirmed = await confirm(this.dialog, {
      titleKey: 'bills.void.title',
      messageKey: 'bills.void.message',
      messageParams: { number: bill.invoiceNumber ?? '–' },
      confirmKey: 'bills.void.confirm',
    });
    if (confirmed) {
      await this.run(() =>
        this.api.invoke(voidBill, { id: bill.id, body: { version: bill.version } }),
      );
    }
  }

  protected async document(bill: BillResponse): Promise<void> {
    if (bill.documentId !== undefined) {
      const content = await this.api.invoke(downloadDocument, { id: bill.documentId });
      saveFile(new Blob([content]), `Rechnung-${bill.invoiceNumber ?? bill.id}.pdf`);
    }
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.feedback.saved();
      this.bills.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.bills.reload());
    } finally {
      this.busy.set(false);
    }
  }
}
