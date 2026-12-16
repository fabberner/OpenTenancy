import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import {
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidatorFn,
  Validators,
} from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective, TranslocoService } from '@jsverse/transloco';
import { firstValueFrom } from 'rxjs';
import { LinkedPictureGroups } from '../documents/linked-picture-groups';

import {
  Api,
  BillRequest,
  attachBillDocument,
  BillResponse,
  CostTypeResponse,
  createBankAccount,
  createBill,
  createContactAddress,
  EInvoiceProposalResponse,
  getProperty,
  getPropertyCommunity,
  listTickets,
  listReserves,
  listUnits,
  updateBill,
} from '../../api';
import {
  ContactOption,
  contactName,
  contactSuggestions,
  selectedContact,
} from '../../core/contacts/contact-search';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { maxDecimals, validationMessage } from '../../core/forms/validation-messages';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

import { apportionableGroup, byExpenseGroup } from '../utility/expense-groups';
import { FieldInfo } from '../../core/forms/field-info';
import { CurrentUserService } from '../../core/auth/current-user.service';
import { splitStreet } from './e-invoice';
import { Notify } from '../../core/notify';
import { Notice } from '../../core/layout/notice';
import { HelpLink } from '../../help/help-link';
import { PaperlessStatus } from '../paperless/paperless-status';
/** Cost types whose bills can be fuel bills: heating, hot water, combined systems (BetrKV no. 4–6). */
const HEATING_CODES = new Set([
  'BETRKV_04_HEATING',
  'BETRKV_05_HOT_WATER',
  'BETRKV_06_HEATING_HOT_WATER',
]);

/** A property as choice. */
export interface BillPropertyOption {
  readonly id: number;
  readonly name: string;
}

export interface BillDialogData {
  readonly properties: readonly BillPropertyOption[];
  readonly costTypes: readonly CostTypeResponse[];
  readonly bill?: BillResponse;
  /** A new bill for this ticket (contractor invoice, requirement 018). */
  readonly ticket?: { readonly id: number; readonly vendor?: ContactOption };
  /** A dropped invoice (requirement 157): its property and file. */
  readonly propertyId?: number;
  readonly file?: File;
  /** An invoice from the Paperless-ngx inbox (requirement 165): the values Paperless knows. */
  readonly prefill?: BillPrefill;
  /** A stored document that becomes the bill's document, without a copy (requirement 170). */
  readonly document?: { readonly id: number; readonly fileName: string };
  /** A new bill of this service contract (requirement 174). */
  readonly serviceContractId?: number;
  /** A read XRechnung or ZUGFeRD invoice (requirement 182): shown with its warnings. */
  readonly eInvoice?: EInvoiceProposalResponse;
}

/** Where a prefilled value comes from: the Paperless document, or a suggestion (remembered, similar, last bill). */
export type PrefillSource = 'paperless' | 'eInvoice' | 'suggested';

/** Values for a new bill from a Paperless-ngx document (requirement 165, decisions 432–434). */
export interface BillPrefill {
  readonly invoiceNumber?: string;
  readonly invoiceDate?: string;
  readonly receivedDate?: string;
  readonly grossAmount?: number;
  readonly vendor?: ContactOption;
  readonly costTypeId?: number;
  readonly buildingId?: number;
  readonly unitId?: number;
  /** False: the vendor's last bill was not apportionable. */
  readonly apportionable?: boolean;
  /** The amount in Paperless when it could not be taken over, e.g. "USD120.00". */
  readonly amountNotTaken?: string;
  /**
   * The configured custom fields of Paperless-ngx that gave no value and were not filled otherwise, e.g.
   * "Rechnungsnummer" (requirement 218): the dialog explains how to set them up.
   */
  readonly missingFields?: readonly string[];
  readonly description?: string;
  /** From an e-invoice (requirement 182). */
  readonly servicePeriodFrom?: string;
  readonly servicePeriodTo?: string;
  readonly laborCost?: number;
  readonly ticketId?: number;
  readonly serviceContractId?: number;
  readonly sources: Partial<
    Record<
      'propertyId' | 'vendor' | 'costTypeId' | 'invoiceNumber' | 'invoiceDate' | 'grossAmount',
      PrefillSource
    >
  >;
}

export type BillDialogResult = BillResponse | 'reload' | undefined;

/** Scope within the property: `b<id>` for a building, `u<id>` for a unit, null for the whole property. */
type Scope = string | null;

/** Group validator: both ends of the service period or none, the end not before the start. */
const servicePeriod: ValidatorFn = (group) => {
  const from = group.get('servicePeriodFrom');
  const to = group.get('servicePeriodTo');
  if (!from || !to) {
    return null;
  }
  const others = Object.fromEntries(
    Object.entries(to.errors ?? {}).filter(([key]) => key !== 'period' && key !== 'required'),
  );
  if (!!from.value !== !!to.value) {
    to.setErrors({ ...others, required: true });
  } else if (from.value && to.value && (from.value as string) > (to.value as string)) {
    to.setErrors({ ...others, period: true });
  } else {
    to.setErrors(Object.keys(others).length ? others : null);
  }
  return null;
};

/** Group validator: labour cost ≤ apportionable amount ≤ gross amount (like the backend). */
const amountsInOrder: ValidatorFn = (group) => {
  const check = (name: string, limit: unknown, key: string) => {
    const control = group.get(name);
    if (!control) {
      return;
    }
    const others = Object.fromEntries(
      Object.entries(control.errors ?? {}).filter(([k]) => k !== key),
    );
    const value = control.value as number | null;
    const invalid = typeof value === 'number' && typeof limit === 'number' && value > limit;
    control.setErrors(
      invalid ? { ...others, [key]: true } : Object.keys(others).length ? others : null,
    );
  };
  check('apportionableAmount', group.get('grossAmount')?.value, 'atMostGross');
  check('laborCost', group.get('apportionableAmount')?.value, 'atMostApportionable');
  check('co2Costs', group.get('apportionableAmount')?.value, 'atMostApportionable');
  return null;
};

/** Latest tickets offered for linking. */
const TICKET_CHOICES = 100;

function money(value: number | null | undefined, required: boolean): FormControl<number | null> {
  return new FormControl<number | null>(value ?? null, [
    ...(required ? [Validators.required] : []),
    Validators.min(0),
    maxDecimals(2),
  ]);
}

/** Record or change a bill of a property (requirement 012). */
@Component({
  selector: 'ot-bill-dialog',
  imports: [
    HelpLink,
    Notice,
    FieldInfo,
    LinkedPictureGroups,
    DATE_PICKER,
    ReactiveFormsModule,
    MatAutocompleteModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../leases/lease-dialogs.scss', './bill-dialog.scss'],
  templateUrl: './bill-dialog.html',
})
export class BillDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef = inject<MatDialogRef<BillDialog, BillDialogResult>>(MatDialogRef);
  protected readonly data = inject<BillDialogData>(MAT_DIALOG_DATA);

  protected readonly saving = signal(false);
  private readonly dialog = inject(MatDialog);
  private readonly notify = inject(Notify);
  private readonly transloco = inject(TranslocoService);
  protected readonly currentUser = inject(CurrentUserService);
  /** "Open in Paperless" for a bill filed from Paperless-ngx, while a connection exists (requirement 218). */
  protected readonly paperless = inject(PaperlessStatus);
  /** The seller of the e-invoice was created as service provider in this dialog. */
  protected readonly vendorCreated = signal(false);
  protected readonly file = signal<File | null>(this.data.file ?? null);
  /** Active cost types, plus the one of the bill even if it was deactivated since. */
  protected readonly costTypes = this.data.costTypes.filter(
    (c) => c.active || c.id === this.data.bill?.costTypeId,
  );
  /** Requirement 067: the cost types grouped by expense group. */
  protected readonly costTypeGroups = byExpenseGroup(this.costTypes);

  protected readonly form = new FormGroup(
    {
      propertyId: new FormControl<number | null>(
        this.data.bill?.propertyId ??
          this.data.propertyId ??
          (this.data.properties.length === 1 ? this.data.properties[0].id : null),
        Validators.required,
      ),
      scope: new FormControl<Scope>(this.initialScope()),
      vendor: new FormControl<ContactOption | string | null>(this.initialVendor(), selectedContact),
      costTypeId: new FormControl<number | null>(
        this.data.bill?.costTypeId ?? this.data.prefill?.costTypeId ?? null,
        Validators.required,
      ),
      invoiceNumber: new FormControl(
        this.data.bill?.invoiceNumber ?? this.data.prefill?.invoiceNumber ?? '',
        {
          nonNullable: true,
          validators: Validators.maxLength(100),
        },
      ),
      invoiceDate: new FormControl(
        this.data.bill?.invoiceDate ?? this.data.prefill?.invoiceDate ?? '',
        {
          nonNullable: true,
          validators: Validators.required,
        },
      ),
      receivedDate: new FormControl(
        this.data.bill?.receivedDate ?? this.data.prefill?.receivedDate ?? '',
        { nonNullable: true },
      ),
      servicePeriodFrom: new FormControl(
        this.data.bill?.servicePeriodFrom ?? this.data.prefill?.servicePeriodFrom ?? '',
        { nonNullable: true },
      ),
      servicePeriodTo: new FormControl(
        this.data.bill?.servicePeriodTo ?? this.data.prefill?.servicePeriodTo ?? '',
        { nonNullable: true },
      ),
      grossAmount: new FormControl<number | null>(
        this.data.bill?.grossAmount ?? this.data.prefill?.grossAmount ?? null,
        [Validators.required, Validators.min(0.01), maxDecimals(2)],
      ),
      apportionableAmount: money(this.data.bill?.apportionableAmount, true),
      laborCost: money(this.data.bill?.laborCost, false),
      fuelQuantity: new FormControl<number | null>(this.data.bill?.fuelQuantity ?? null, [
        Validators.min(0),
        maxDecimals(3),
      ]),
      fuelEnergyKwh: new FormControl<number | null>(this.data.bill?.fuelEnergyKwh ?? null, [
        Validators.min(0),
        maxDecimals(3),
      ]),
      co2Kg: new FormControl<number | null>(this.data.bill?.co2Kg ?? null, [
        Validators.min(0),
        maxDecimals(3),
      ]),
      co2Costs: money(this.data.bill?.co2Costs, false),
      paidDate: new FormControl(this.data.bill?.paidDate ?? '', { nonNullable: true }),
      description: new FormControl(
        this.data.bill?.description ?? this.data.prefill?.description ?? '',
        {
          nonNullable: true,
          validators: Validators.maxLength(2000),
        },
      ),
      reserveId: new FormControl<number | null>(this.data.bill?.reserveId ?? null),
      spreadYears: new FormControl<number | null>(this.data.bill?.spreadYears ?? null),
      ticketId: new FormControl<number | null>(
        this.data.bill?.ticketId ?? this.data.ticket?.id ?? this.data.prefill?.ticketId ?? null,
      ),
    },
    { validators: [servicePeriod, amountsInOrder] },
  );

  private readonly propertyId = toSignal(this.form.controls.propertyId.valueChanges, {
    initialValue: this.form.controls.propertyId.value,
  });
  private readonly costTypeId = toSignal(this.form.controls.costTypeId.valueChanges, {
    initialValue: this.form.controls.costTypeId.value,
  });
  /** Heating cost types (BetrKV no. 4–6) carry fuel figures (requirement 028). */
  protected readonly fuelBill = computed(() => {
    const code = this.data.costTypes.find((c) => c.id === this.costTypeId())?.code ?? '';
    return (
      HEATING_CODES.has(code) ||
      this.data.bill?.fuelEnergyKwh != null ||
      this.data.bill?.fuelQuantity != null
    );
  });
  /** Requirement 071: maintenance can be deducted over 2–5 years (§ 82b EStDV). */
  protected readonly maintenanceBill = computed(
    () =>
      this.data.costTypes.find((c) => c.id === this.costTypeId())?.taxCategory === 'MAINTENANCE',
  );
  protected readonly spreadChoices = [2, 3, 4, 5];
  private readonly vendorInput = toSignal(this.form.controls.vendor.valueChanges, {
    initialValue: this.form.controls.vendor.value,
  });
  protected readonly suggestions = contactSuggestions(this.vendorInput);
  protected readonly contactName = contactName;

  /** Buildings and units of the chosen property as scope choices. */
  protected readonly scopes = resource({
    params: () => {
      const id = this.propertyId();
      return id ? { id } : undefined;
    },
    loader: async ({ params }) => {
      const [property, units] = await Promise.all([
        this.api.invoke(getProperty, { id: params.id }),
        this.api.invoke(listUnits, { propertyId: params.id }),
      ]);
      return [
        ...(property.buildings.length > 1
          ? property.buildings.map((b) => ({ value: `b${b.id}`, label: b.name }))
          : []),
        ...units.map((u) => ({ value: `u${u.id}`, label: u.name })),
      ];
    },
  });

  /** Tickets of the chosen property, to link a contractor invoice. */
  protected readonly tickets = resource({
    params: () => {
      const id = this.propertyId();
      return id ? { id } : undefined;
    },
    loader: async ({ params }) =>
      (
        await this.api.invoke(listTickets, {
          propertyId: params.id,
          size: TICKET_CHOICES,
          sort: 'number,desc',
        })
      ).items,
  });

  /** Reserves of the WEG community of the property (withdrawal by resolution, requirement 030). */
  protected readonly reserves = resource({
    params: () => {
      const id = this.propertyId();
      return id ? { id } : undefined;
    },
    loader: async ({ params }) => {
      try {
        const community = await this.api.invoke(getPropertyCommunity, { propertyId: params.id });
        return await this.api.invoke(listReserves, { id: community.id });
      } catch {
        // Not a WEG: no reserves.
        return [];
      }
    },
  });

  constructor() {
    this.form.controls.propertyId.valueChanges.subscribe(() => {
      this.form.controls.scope.setValue(null);
      this.form.controls.ticketId.setValue(null);
      this.form.controls.reserveId.setValue(null);
    });
    // The apportionable amount follows the gross amount and the cost type until it is entered.
    const followGross = () => {
      const apportionable = this.form.controls.apportionableAmount;
      if (this.data.bill || apportionable.dirty) {
        return;
      }
      const costType = this.data.costTypes.find(
        (c) => c.id === this.form.controls.costTypeId.value,
      );
      const gross = this.form.controls.grossAmount.value;
      apportionable.setValue(costType && !costType.apportionableByDefault ? 0 : gross);
    };
    this.form.controls.grossAmount.valueChanges.subscribe(followGross);
    this.form.controls.costTypeId.valueChanges.subscribe(followGross);
    // Requirement 067: landlord expenses (maintenance, management, …) are never passed on.
    const applyGroup = () => {
      const costType = this.data.costTypes.find(
        (c) => c.id === this.form.controls.costTypeId.value,
      );
      const apportionable = this.form.controls.apportionableAmount;
      if (costType && !apportionableGroup(costType.expenseGroup)) {
        apportionable.setValue(0, { emitEvent: false });
        apportionable.disable({ emitEvent: false });
      } else if (apportionable.disabled) {
        apportionable.enable({ emitEvent: false });
      }
    };
    applyGroup();
    this.form.controls.costTypeId.valueChanges.subscribe(applyGroup);
    // Requirement 165: a prefilled amount needs its apportionable share right away.
    if (this.data.prefill && !this.data.bill) {
      followGross();
      if (
        this.data.prefill.apportionable === false &&
        this.form.controls.apportionableAmount.enabled
      ) {
        this.form.controls.apportionableAmount.setValue(0);
      }
      // Requirement 182 (decision 520): labour stated in the e-invoice, if it fits the apportionable amount.
      const labour = this.data.prefill.laborCost;
      const apportionable = this.form.controls.apportionableAmount.value;
      if (labour && apportionable !== null && labour <= apportionable) {
        this.form.controls.laborCost.setValue(labour);
      }
    }
  }

  /** The service contract of a new bill: given by the contract page or proposed from an e-invoice. */
  private serviceContractId(): number | undefined {
    return this.data.serviceContractId ?? this.data.prefill?.serviceContractId;
  }

  /**
   * Requirement 182: creates the unknown seller of an e-invoice as service provider with its VAT ID, address and
   * IBAN, and takes it as vendor.
   */
  protected async createVendor(): Promise<void> {
    const seller = this.data.eInvoice?.seller;
    if (!seller?.name) {
      return;
    }
    const { ContactFormDialog } = await import('../contacts/contact-form-dialog');
    const created = await firstValueFrom(
      this.dialog
        .open(ContactFormDialog, {
          data: {
            prefill: {
              kind: 'COMPANY',
              companyName: seller.name.slice(0, 200),
              serviceProvider: true,
              ...(seller.email ? { email: seller.email } : {}),
              ...(seller.vatId ? { vatId: seller.vatId } : {}),
            },
          },
        })
        .afterClosed(),
    );
    if (!created || created === 'reload') {
      return;
    }
    try {
      // The address needs a house number; without one it is added on the contact's page.
      const { street, houseNumber } = splitStreet(seller.street ?? '');
      if (street && houseNumber && seller.zip && seller.city) {
        await this.api.invoke(createContactAddress, {
          id: created.id,
          body: {
            type: 'CURRENT',
            address: {
              street,
              houseNumber,
              zipCode: seller.zip,
              city: seller.city,
              countryCode: seller.country ?? 'DE',
            },
          },
        });
      }
      for (const iban of seller.ibans) {
        await this.api.invoke(createBankAccount, { id: created.id, body: { iban } });
      }
    } catch {
      // The contact exists; address or account can be added on its page.
      this.notify.error(this.transloco.translate('bills.eInvoice.vendorIncomplete'));
    }
    this.vendorCreated.set(true);
    this.form.controls.vendor.setValue({ id: created.id, displayName: created.displayName });
  }

  /** An amount of the e-invoice in the notation of the UI language. */
  protected money(value: number | undefined): string {
    return value === undefined
      ? '–'
      : new Intl.NumberFormat(this.transloco.getActiveLang(), {
          style: 'currency',
          currency: this.data.eInvoice?.currency ?? 'EUR',
        }).format(value);
  }

  /** The names of missing mandatory fields of an e-invoice (§ 14 (4) UStG). */
  protected fieldNames(fields: readonly string[]): string {
    return fields.map((f) => this.transloco.translate('bills.eInvoice.fields.' + f)).join(', ');
  }

  /** Where a prefilled field comes from (requirement 165). */
  /** The names of custom fields in quotes of the UI language: “Rechnungsnummer” and “Betrag”. */
  protected quotedFields(names: readonly string[]): string {
    const quoted = names.map((name) =>
      this.transloco.translate('bills.paperless.quoted', { name }),
    );
    return quoted.length > 1
      ? `${quoted.slice(0, -1).join(', ')} ${this.transloco.translate('bills.paperless.and')} ${quoted.at(-1)}`
      : (quoted[0] ?? '');
  }

  protected source(field: keyof BillPrefill['sources']): PrefillSource | null {
    return this.data.prefill?.sources[field] ?? null;
  }

  protected message(field: keyof typeof this.form.controls) {
    const errors = this.form.controls[field].errors;
    if (errors?.['atMostGross']) {
      return { key: 'bills.validation.atMostGross' };
    }
    if (errors?.['atMostApportionable']) {
      return { key: 'bills.validation.atMostApportionable' };
    }
    return validationMessage(errors);
  }

  protected chooseFile(input: HTMLInputElement): void {
    this.file.set(input.files?.[0] ?? null);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const propertyId = v.propertyId!;
    this.saving.set(true);
    try {
      // Keep the document of an existing bill; a new file is attached after saving.
      const documentId =
        this.file() === null && this.data.document
          ? this.data.document.id
          : this.data.bill?.propertyId === propertyId
            ? this.data.bill.documentId
            : undefined;
      const body: BillRequest = {
        propertyId,
        ...scopeIds(v.scope),
        ...(v.vendor && typeof v.vendor === 'object' ? { vendorContactId: v.vendor.id } : {}),
        costTypeId: v.costTypeId!,
        ...(v.invoiceNumber.trim() ? { invoiceNumber: v.invoiceNumber.trim() } : {}),
        invoiceDate: v.invoiceDate,
        ...(v.receivedDate ? { receivedDate: v.receivedDate } : {}),
        ...(v.servicePeriodFrom
          ? { servicePeriodFrom: v.servicePeriodFrom, servicePeriodTo: v.servicePeriodTo }
          : {}),
        grossAmount: v.grossAmount!,
        apportionableAmount: v.apportionableAmount!,
        ...(v.laborCost !== null ? { laborCost: v.laborCost } : {}),
        ...(this.fuelBill() && v.fuelQuantity ? { fuelQuantity: v.fuelQuantity } : {}),
        ...(this.fuelBill() && v.fuelEnergyKwh ? { fuelEnergyKwh: v.fuelEnergyKwh } : {}),
        ...(this.fuelBill() && v.co2Kg !== null ? { co2Kg: v.co2Kg } : {}),
        ...(this.fuelBill() && v.co2Costs !== null ? { co2Costs: v.co2Costs } : {}),
        ...(v.paidDate ? { paidDate: v.paidDate } : {}),
        ...(v.description.trim() ? { description: v.description.trim() } : {}),
        ...(documentId !== undefined ? { documentId } : {}),
        ...(v.ticketId !== null ? { ticketId: v.ticketId } : {}),
        ...(this.serviceContractId() ? { serviceContractId: this.serviceContractId() } : {}),
        ...(v.reserveId !== null ? { reserveId: v.reserveId } : {}),
        ...(this.maintenanceBill() && v.spreadYears !== null ? { spreadYears: v.spreadYears } : {}),
      };
      const bill = this.data.bill;
      const saved = bill
        ? await this.api.invoke(updateBill, {
            id: bill.id,
            body: { ...body, version: bill.version },
          })
        : await this.api.invoke(createBill, { body });
      const file = this.file();
      const result = file
        ? await this.api.invoke(attachBillDocument, { id: saved.id, body: { file } })
        : saved;
      this.feedback.saved();
      this.dialogRef.close(result);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }

  private initialScope(): Scope {
    const prefill = this.data.prefill;
    if (!this.data.bill && prefill?.unitId) {
      return `u${prefill.unitId}`;
    }
    if (!this.data.bill && prefill?.buildingId) {
      return `b${prefill.buildingId}`;
    }
    const bill = this.data.bill;
    if (bill?.unitId) {
      return `u${bill.unitId}`;
    }
    return bill?.buildingId ? `b${bill.buildingId}` : null;
  }

  private initialVendor(): ContactOption | null {
    const bill = this.data.bill;
    if (!bill) {
      return this.data.ticket?.vendor ?? this.data.prefill?.vendor ?? null;
    }
    return bill.vendorContactId
      ? { id: bill.vendorContactId, displayName: bill.vendorName ?? '' }
      : null;
  }
}

function scopeIds(scope: Scope): { buildingId?: number; unitId?: number } {
  if (!scope) {
    return {};
  }
  const id = Number(scope.slice(1));
  return scope.startsWith('b') ? { buildingId: id } : { unitId: id };
}
