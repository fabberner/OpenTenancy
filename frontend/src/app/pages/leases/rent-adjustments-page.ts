import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { MatMenuModule } from '@angular/material/menu';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSortModule } from '@angular/material/sort';
import { MatTableModule } from '@angular/material/table';
import { MatTabsModule } from '@angular/material/tabs';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router, RouterLink } from '@angular/router';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { RowLink } from '../../core/list/row-link.directive';
import { firstValueFrom } from 'rxjs';

import {
  AdjustmentOptionResponse,
  Api,
  BulkRunResponse,
  PriceIndexValueDto,
  deletePriceIndexValue,
  listPriceIndexValues,
  listRentAdjustments,
  savePriceIndexValue,
} from '../../api';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { formatDate, formatMoney } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { maxDecimals, validationMessage } from '../../core/forms/validation-messages';
import { translatedOptions } from '../../core/list/filter-options';
import { LIST_TOOLBAR } from '../../core/list/list-toolbar';
import { LocalListSpec, localPage } from '../../core/list/local-page';
import { PagedList } from '../../core/list/paged-list';
import { PropertyOptions } from '../../core/list/property-options';
import { BulkKind } from '../bulk/bulk';
import { BulkDialog, BulkDialogData } from '../bulk/bulk-dialog';
import { HelpLink } from '../../help/help-link';
import { MonthField, MonthPicker } from '../../core/forms/month-picker';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { dialogSize } from '../../core/dialog/dialog-size';
import { PageHeader } from '../../core/layout/page-header';

/** Next possible rent adjustments of all running leases and the consumer price index (requirement 010). */
type Option = AdjustmentOptionResponse;
const RENT_TYPES = ['STANDARD', 'INDEX', 'STEPPED'];
/** Open rent increase of a lease: none or its status. */
const INCREASE_STATES = ['NONE', 'DRAFT', 'DECLARED'];
const OPTION_LIST: LocalListSpec<Option> = {
  search: (o) => [...o.tenantNames, o.propertyName, ...o.unitNames].join(' '),
  filters: {
    rentType: (o, values) => values.includes(o.rentType),
    increase: (o, values) => values.includes(o.openIncreaseStatus ?? 'NONE'),
    propertyId: (o, values) => values.includes(String(o.propertyId)),
  },
  sort: {
    tenants: (o) => o.tenantNames.join('; '),
    current: (o) => o.currentBaseRent,
    last: (o) => o.lastChange,
    next: (o) => (o.rentType === 'STEPPED' ? o.nextStepDate : o.earliestEffect),
    max: (o) => (o.rentType === 'STEPPED' ? o.nextStepBaseRent : o.maxBaseRent),
  },
};

@Component({
  selector: 'ot-rent-adjustments-page',
  imports: [
    MatMenuModule,
    PageHeader,
    RowLink,
    LIST_TOOLBAR,
    MatSortModule,
    DATE_PICKER,
    MonthField,
    MonthPicker,
    HelpLink,
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatTableModule,
    MatTabsModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './rent-adjustments-page.html',
  styleUrls: [
    '../properties/property-list-page.scss',
    '../accounting/payments-page.scss',
    '../bulk/bulk-bar.scss',
  ],
})
export class RentAdjustmentsPage {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  protected readonly currentUser = inject(CurrentUserService);

  protected readonly options = resource({ loader: () => this.api.invoke(listRentAdjustments) });
  protected readonly indexValues = resource({
    loader: () => this.api.invoke(listPriceIndexValues),
  });
  protected readonly busy = signal(false);
  protected readonly columns = ['tenants', 'type', 'current', 'last', 'next', 'max'];
  /** Bulk runs of rent increases (requirement 026): for users who approve leases. */
  protected readonly canBulk = computed(
    () => this.currentUser.canRunBulk() && this.currentUser.canApproveLeases(),
  );
  protected readonly visibleColumns = computed(() =>
    this.canBulk() ? ['select', ...this.columns] : this.columns,
  );
  protected readonly selected = signal<ReadonlySet<number>>(new Set());
  private readonly transloco = inject(TranslocoService);
  protected readonly properties = inject(PropertyOptions);
  /** Searched, filtered and sorted in the browser; selection and bulk defaults work on the rows shown. */
  protected readonly list = new PagedList<Option, { rows: readonly Option[] }>(
    ({ rows, ...query }) => Promise.resolve(localPage(rows, query, OPTION_LIST, false)),
    () => ({ rows: this.options.hasValue() ? this.options.value() : [] }),
    {
      filters: ['rentType', 'increase', 'propertyId'],
      url: true,
      allowed: { rentType: RENT_TYPES, increase: INCREASE_STATES },
      sortable: Object.keys(OPTION_LIST.sort ?? {}),
    },
  );
  protected readonly rentTypeOptions = translatedOptions(
    this.transloco,
    RENT_TYPES,
    'leases.rentTypes.',
  );
  protected readonly increaseOptions = translatedOptions(
    this.transloco,
    INCREASE_STATES,
    'rentAdjustments.increaseStates.',
  );
  private readonly rows = computed(() => this.list.items());
  protected readonly allSelected = computed(
    () => this.rows().length > 0 && this.rows().every((o) => this.selected().has(o.leaseId)),
  );
  protected readonly indexColumns = ['month', 'value', 'actions'];
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;

  protected readonly indexForm = new FormGroup({
    month: new FormControl('', { nonNullable: true, validators: Validators.required }),
    value: new FormControl<number | null>(null, [
      Validators.required,
      Validators.min(0.1),
      maxDecimals(1),
    ]),
  });

  protected toggle(leaseId: number): void {
    const next = new Set(this.selected());
    if (!next.delete(leaseId)) {
      next.add(leaseId);
    }
    this.selected.set(next);
  }

  protected toggleAll(): void {
    this.selected.set(this.allSelected() ? new Set() : new Set(this.rows().map((o) => o.leaseId)));
  }

  /** Open increases of the selected rows (all rows without selection) in one of the statuses. */
  protected increases(statuses: readonly string[]): number[] {
    return this.chosen()
      .filter((o) => o.openIncreaseId && statuses.includes(o.openIncreaseStatus ?? ''))
      .map((o) => o.openIncreaseId!);
  }

  /**
   * Opens the preview of a bulk run for the selected leases; without selection the default applies (all index
   * leases, all standard leases of the property, all drafts).
   */
  protected async bulk(kind: BulkKind): Promise<void> {
    const leases = (rentType: string) =>
      this.chosen(false)
        .filter((o) => o.rentType === rentType)
        .map((o) => o.leaseId);
    const standard = this.rows().filter((o) => o.rentType === 'STANDARD');
    const data: BulkDialogData =
      kind === 'INDEX_INCREASES'
        ? { kind, selection: leases('INDEX') }
        : kind === 'COMPARATIVE_INCREASES'
          ? {
              kind,
              selection: leases('STANDARD'),
              properties: [
                ...new Map(standard.map((o) => [o.propertyId, o.propertyName])).entries(),
              ].map(([id, name]) => ({ id, name })),
            }
          : kind === 'INCREASE_LETTERS'
            ? { kind, selection: this.increases(['DRAFT', 'DECLARED']) }
            : { kind, selection: this.increases(['DRAFT']) };
    const run = await firstValueFrom(
      this.dialog
        .open<BulkDialog, BulkDialogData, BulkRunResponse | undefined>(BulkDialog, {
          data,
          ...dialogSize('m'),
        })
        .afterClosed(),
    );
    if (run) {
      await this.router.navigate(['/bulk-runs', run.id]);
    }
  }

  /** The selected rows; without selection all rows (or none, for the default selection of the kind). */
  private chosen(allWithoutSelection = true): readonly AdjustmentOptionResponse[] {
    const selected = this.rows().filter((o) => this.selected().has(o.leaseId));
    return selected.length || !allWithoutSelection ? selected : this.rows();
  }

  protected message(control: FormControl<unknown>) {
    return validationMessage(control.errors);
  }

  protected edit(value: PriceIndexValueDto): void {
    this.indexForm.setValue({ month: value.month.slice(0, 7), value: value.value });
  }

  protected async saveIndex(): Promise<void> {
    if (this.indexForm.invalid) {
      this.indexForm.markAllAsTouched();
      return;
    }
    const v = this.indexForm.getRawValue();
    await this.run(async () => {
      await this.api.invoke(savePriceIndexValue, {
        body: { month: `${v.month}-01`, value: v.value! },
      });
      this.indexForm.reset();
    });
  }

  protected deleteIndex(value: PriceIndexValueDto): Promise<void> {
    return this.run(() => this.api.invoke(deletePriceIndexValue, { month: value.month }));
  }

  private async run(action: () => Promise<unknown>): Promise<void> {
    this.busy.set(true);
    try {
      await action();
      this.feedback.saved();
    } catch (error) {
      this.feedback.failed(error, this.indexForm, () => undefined);
    } finally {
      this.busy.set(false);
      this.indexValues.reload();
      this.options.reload();
    }
  }
}
