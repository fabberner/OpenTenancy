import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { formatDate, formatMoney } from '../../core/format';
import { toSignal } from '@angular/core/rxjs-interop';
import {
  FormArray,
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidatorFn,
  Validators,
} from '@angular/forms';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatChipsModule } from '@angular/material/chips';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  LeaseCreateRequest,
  LeaseResponse,
  RentStepRequest,
  createLease,
  listProperties,
  listUnits,
  updateLease,
} from '../../api';
import {
  RENT_DUE_CHOICES,
  RentDueChoice,
  maxRentDueDay,
  rentDueDayValid,
  rentDueRequest,
} from './rent-due';
import {
  ContactOption,
  contactName,
  contactSuggestions,
  selectedContact,
} from '../../core/contacts/contact-search';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { maxDecimals, validationMessage, wholeNumber } from '../../core/forms/validation-messages';
import {
  RentComponentForm,
  RentComponentsEditor,
  rentComponentRequests,
  rentComponentsForm,
} from './rent-components-editor';
import { MonthField, MonthPicker } from '../../core/forms/month-picker';
import {
  RentStepForm,
  RentStepsEditor,
  pastRentSteps,
  rentStepRequests,
  rentStepsForm,
} from './rent-steps-editor';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { Notice } from '../../core/layout/notice';

export interface LeaseFormData {
  /** Editing an existing lease: only the lease itself and its units. */
  readonly lease?: LeaseResponse;
  /** Preselected property of a new lease. */
  readonly propertyId?: number;
}

export type LeaseFormResult = LeaseResponse | 'reload' | undefined;

type Usage = LeaseCreateRequest['usage'];
type RentType = LeaseCreateRequest['rentType'];
type DepositType = NonNullable<LeaseCreateRequest['deposit']>['type'];

export const DEPOSIT_TYPES: readonly DepositType[] = [
  'CASH',
  'SAVINGS_ACCOUNT',
  'BANK_GUARANTEE',
  'SURETY',
];
const RENT_TYPES: readonly RentType[] = ['STANDARD', 'INDEX', 'STEPPED'];

/** End of the lease not before its start; the error is set at `endDate`. */
const leasePeriod: ValidatorFn = (group) => {
  const start = group.get('startDate')?.value as string;
  const end = group.get('endDate');
  if (!end) {
    return null;
  }
  const others = Object.fromEntries(
    Object.entries(end.errors ?? {}).filter(([key]) => key !== 'period'),
  );
  if (start && end.value && end.value < start) {
    end.setErrors({ ...others, period: true });
  } else {
    end.setErrors(Object.keys(others).length ? others : null);
  }
  return null;
};

/** Create a lease with tenants, rent and deposit, or change an existing one (requirement 006). */
@Component({
  selector: 'ot-lease-form-dialog',
  imports: [
    Notice,
    DATE_PICKER,
    MonthField,
    MonthPicker,
    ReactiveFormsModule,
    MatAutocompleteModule,
    MatButtonModule,
    MatCheckboxModule,
    MatChipsModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    RentComponentsEditor,
    RentStepsEditor,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './lease-form-dialog.html',
  styleUrl: './lease-dialogs.scss',
})
export class LeaseFormDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef = inject<MatDialogRef<LeaseFormDialog, LeaseFormResult>>(MatDialogRef);
  protected readonly data = inject<LeaseFormData>(MAT_DIALOG_DATA);

  protected readonly editing = !!this.data.lease;
  protected readonly usages: readonly Usage[] = ['RESIDENTIAL', 'COMMERCIAL'];
  protected readonly rentTypes = RENT_TYPES;
  protected readonly depositTypes = DEPOSIT_TYPES;
  protected readonly rentDueChoices = RENT_DUE_CHOICES;
  protected readonly maxRentDueDay = maxRentDueDay;
  protected readonly formatDate = formatDate;
  protected readonly formatMoney = formatMoney;
  protected readonly saving = signal(false);
  protected readonly submitted = signal(false);
  protected readonly tenants = signal<readonly ContactOption[]>([]);

  protected readonly form = new FormGroup(
    {
      propertyId: new FormControl<number | null>(
        this.data.lease?.propertyId ?? this.data.propertyId ?? null,
        Validators.required,
      ),
      unitIds: new FormControl<number[]>(this.data.lease?.units.map((u) => u.id) ?? [], {
        nonNullable: true,
        validators: Validators.required,
      }),
      usage: new FormControl<Usage>(this.data.lease?.usage ?? 'RESIDENTIAL', { nonNullable: true }),
      contractDate: new FormControl(this.data.lease?.contractDate ?? '', { nonNullable: true }),
      startDate: new FormControl(this.data.lease?.startDate ?? '', {
        nonNullable: true,
        validators: Validators.required,
      }),
      endDate: new FormControl(this.data.lease?.endDate ?? '', { nonNullable: true }),
      noticePeriodMonths: new FormControl<number | null>(
        this.data.lease ? (this.data.lease.noticePeriodMonths ?? null) : 3,
        [Validators.min(0), Validators.max(24), wholeNumber],
      ),
      // Requirement 066: the lease's own due date of the rent; DEFAULT = the jurisdiction's default.
      rentDue: new FormControl<RentDueChoice>(this.data.lease?.rentDueRule ?? 'DEFAULT', {
        nonNullable: true,
      }),
      rentDueDay: new FormControl<number | null>(this.data.lease?.rentDueDay ?? null),
      handoverOfKeysDate: new FormControl(this.data.lease?.handoverOfKeysDate ?? '', {
        nonNullable: true,
      }),
      moveInDate: new FormControl(this.data.lease?.moveInDate ?? '', { nonNullable: true }),
      moveOutDate: new FormControl(this.data.lease?.moveOutDate ?? '', { nonNullable: true }),
      keyReturnDate: new FormControl(this.data.lease?.keyReturnDate ?? '', { nonNullable: true }),
      rentType: new FormControl<RentType>(this.data.lease?.rentType ?? 'STANDARD', {
        nonNullable: true,
      }),
      description: new FormControl(this.data.lease?.description ?? '', {
        nonNullable: true,
        validators: Validators.maxLength(2000),
      }),
      // Index leases (requirement 010): month (YYYY-MM) and value of the base index.
      indexBaseMonth: new FormControl(this.data.lease?.indexBaseMonth?.slice(0, 7) ?? '', {
        nonNullable: true,
      }),
      indexBaseValue: new FormControl<number | null>(this.data.lease?.indexBaseValue ?? null, [
        Validators.min(0.1),
        maxDecimals(1),
      ]),
      tenantSearch: new FormControl<ContactOption | string | null>(null, selectedContact),
      rentComponents: rentComponentsForm() as FormArray<RentComponentForm>,
      // Requirement 222: the steps of a stepped rent; the future ones when editing (decision 642).
      steps: rentStepsForm(this.data.lease?.rentTerms) as FormArray<RentStepForm>,
      depositType: new FormControl<DepositType | null>(null),
      depositAmount: new FormControl<number | null>(null, [Validators.min(0.01), maxDecimals(2)]),
      numberOfPersons: new FormControl<number | null>(null, [
        Validators.min(0),
        Validators.max(20),
        wholeNumber,
      ]),
      activate: new FormControl(true, { nonNullable: true }),
    },
    { validators: [leasePeriod, rentDueDayValid] },
  );

  private readonly propertyId = toSignal(this.form.controls.propertyId.valueChanges, {
    initialValue: this.form.controls.propertyId.value,
  });
  protected readonly properties = resource({
    params: () => (this.editing ? undefined : {}),
    loader: () => this.api.invoke(listProperties, { size: 100, sort: 'name' }),
  });
  protected readonly units = resource({
    params: () => {
      const propertyId = this.propertyId();
      return propertyId ? { propertyId } : undefined;
    },
    loader: ({ params }) => this.api.invoke(listUnits, params),
  });
  protected readonly unitOptions = computed(() =>
    this.units.hasValue() ? this.units.value() : [],
  );
  private readonly tenantInput = toSignal(this.form.controls.tenantSearch.valueChanges, {
    initialValue: null,
  });
  protected readonly suggestions = contactSuggestions(this.tenantInput);
  protected readonly contactName = contactName;
  /** Steps that already took effect: shown read-only (decision 642). */
  protected readonly pastSteps = pastRentSteps(this.data.lease?.rentTerms);
  protected readonly rentType = toSignal(this.form.controls.rentType.valueChanges, {
    initialValue: this.form.controls.rentType.value,
  });
  /** Editing a stepped lease into another rent type removes its future steps. */
  protected readonly stepsRemoved = computed(
    () => this.data.lease?.rentType === 'STEPPED' && this.rentType() !== 'STEPPED',
  );

  constructor() {
    // The steps count only for a stepped rent.
    const steps = this.form.controls.steps;
    const enableSteps = (type: RentType) =>
      type === 'STEPPED' ? steps.enable({ emitEvent: false }) : steps.disable({ emitEvent: false });
    enableSteps(this.form.controls.rentType.value);
    this.form.controls.rentType.valueChanges.subscribe(enableSteps);
    // A new lease of an apartment is residential, otherwise commercial (can be changed).
    this.form.controls.unitIds.valueChanges.subscribe((ids) => {
      if (!this.editing) {
        const apartment = this.unitOptions().some(
          (u) => ids.includes(u.id) && u.type === 'APARTMENT',
        );
        this.form.controls.usage.setValue(apartment ? 'RESIDENTIAL' : 'COMMERCIAL');
      }
    });
    this.form.controls.propertyId.valueChanges.subscribe(() =>
      this.form.controls.unitIds.setValue([]),
    );
  }

  protected message(field: keyof typeof this.form.controls) {
    return validationMessage(this.form.controls[field].errors);
  }

  protected addTenant(contact: ContactOption): void {
    if (!this.tenants().some((t) => t.id === contact.id)) {
      this.tenants.update((tenants) => [...tenants, contact]);
    }
    this.form.controls.tenantSearch.setValue(null);
  }

  protected removeTenant(contact: ContactOption): void {
    this.tenants.update((tenants) => tenants.filter((t) => t.id !== contact.id));
  }

  /**
   * A new lease in four steps (requirement 138, decision 371): property and units, period and terms, tenants with rent
   * and deposit, check. Editing keeps one form. "Next" checks only the fields of the step.
   */
  protected readonly steps = ['property', 'terms', 'tenants', 'check'] as const;
  protected readonly step = signal(0);
  protected readonly stepSubmitted = signal(false);

  protected show(index: number): boolean {
    return this.editing || this.step() === index;
  }

  protected next(): void {
    this.stepSubmitted.set(true);
    const keys = STEP_FIELDS[this.step()];
    const invalid = keys.some(
      (key) => this.form.controls[key as keyof typeof this.form.controls].invalid,
    );
    const stepError =
      (this.step() === 1 && this.form.hasError('rentDueDay')) ||
      (this.step() === 2 && (this.tenantMissing() || this.depositIncomplete()));
    if (invalid || stepError) {
      // markAllAsTouched also marks the rows of the rent lines and steps.
      keys.forEach((key) =>
        this.form.controls[key as keyof typeof this.form.controls].markAllAsTouched(),
      );
      this.submitted.set(this.step() === 2);
      return;
    }
    this.stepSubmitted.set(false);
    this.step.update((step) => Math.min(step + 1, this.steps.length - 1));
  }

  /** After the server refused the lease: the step with the first field it named (e.g. a unit already let). */
  private showFirstError(): void {
    if (this.editing) {
      return;
    }
    const index = STEP_FIELDS.findIndex((keys) =>
      keys.some((key) => this.form.controls[key as keyof typeof this.form.controls].invalid),
    );
    if (index >= 0) {
      this.step.set(index);
    }
  }

  protected back(): void {
    this.step.update((step) => Math.max(step - 1, 0));
  }

  protected depositIncomplete(): boolean {
    const v = this.form.getRawValue();
    return (v.depositType === null) !== (v.depositAmount === null);
  }

  /** The summary of the last step. */
  protected readonly summary = computed(() => {
    this.step();
    const v = this.form.getRawValue();
    const property = this.properties.hasValue()
      ? this.properties.value().items.find((p) => p.id === v.propertyId)
      : undefined;
    const units = this.unitOptions()
      .filter((u) => v.unitIds.includes(u.id))
      .map((u) => u.name);
    const rent = rentComponentRequests(this.form.controls.rentComponents).reduce(
      (sum, c) => sum + Number(c.amount ?? 0),
      0,
    );
    const steps =
      v.rentType === 'STEPPED'
        ? [
            ...this.pastSteps,
            ...v.steps.map((s) => ({ validFrom: s.validFrom, baseRent: s.baseRent ?? 0 })),
          ].sort((a, b) => a.validFrom.localeCompare(b.validFrom))
        : [];
    return {
      steps,
      property: property?.name ?? '',
      units: units.join(', '),
      startDate: v.startDate,
      endDate: v.endDate,
      tenants: this.tenants()
        .map((t) => t.displayName)
        .join('; '),
      rent,
      deposit: v.depositAmount,
    };
  });

  /** An activated lease needs a tenant. */
  protected tenantMissing(): boolean {
    return !this.editing && this.form.controls.activate.value && this.tenants().length === 0;
  }

  protected async save(): Promise<void> {
    this.submitted.set(true);
    const v = this.form.getRawValue();
    const depositInvalid = (v.depositType === null) !== (v.depositAmount === null);
    const relevant = this.editing
      ? [
          'unitIds',
          'startDate',
          'endDate',
          'noticePeriodMonths',
          'description',
          'indexBaseValue',
          'steps',
        ]
      : Object.keys(this.form.controls).filter((key) => key !== 'tenantSearch');
    const invalid = relevant.some(
      (key) => this.form.controls[key as keyof typeof this.form.controls].invalid,
    );
    if (
      invalid ||
      this.form.hasError('rentDueDay') ||
      this.tenantMissing() ||
      (!this.editing && depositInvalid)
    ) {
      this.form.markAllAsTouched();
      return;
    }
    const fields = {
      unitIds: v.unitIds,
      usage: v.usage,
      ...optional('contractDate', v.contractDate),
      startDate: v.startDate,
      ...optional('endDate', v.endDate),
      ...(v.noticePeriodMonths === null ? {} : { noticePeriodMonths: v.noticePeriodMonths }),
      ...rentDueRequest(v.rentDue, v.rentDueDay),
      ...optional('handoverOfKeysDate', v.handoverOfKeysDate),
      ...optional('moveInDate', v.moveInDate),
      ...optional('moveOutDate', v.moveOutDate),
      ...optional('keyReturnDate', v.keyReturnDate),
      rentType: v.rentType,
      ...optional('description', v.description.trim()),
      ...(v.rentType === 'INDEX' && v.indexBaseMonth
        ? { indexBaseMonth: `${v.indexBaseMonth}-01` }
        : {}),
      ...(v.rentType === 'INDEX' && v.indexBaseValue !== null
        ? { indexBaseValue: v.indexBaseValue }
        : {}),
    };
    const steps: RentStepRequest[] =
      v.rentType === 'STEPPED' ? rentStepRequests(this.form.controls.steps) : [];
    this.saving.set(true);
    try {
      const lease = this.data.lease;
      const saved = lease
        ? await this.api.invoke(updateLease, {
            id: lease.id,
            body: {
              ...fields,
              // Requirement 222: the future steps; another rent type removes them.
              ...(v.rentType === 'STEPPED' || lease.rentType === 'STEPPED' ? { steps } : {}),
              version: lease.version,
            },
          })
        : await this.api.invoke(createLease, {
            body: {
              ...fields,
              propertyId: v.propertyId!,
              parties: this.tenants().map((t) => ({ contactId: t.id, role: 'TENANT' as const })),
              rentComponents: rentComponentRequests(this.form.controls.rentComponents),
              ...(v.depositType && v.depositAmount
                ? { deposit: { type: v.depositType, amount: v.depositAmount } }
                : {}),
              ...(v.numberOfPersons === null ? {} : { numberOfPersons: v.numberOfPersons }),
              ...(steps.length > 0 ? { steps } : {}),
              activate: v.activate,
            },
          });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
      this.showFirstError();
    } finally {
      this.saving.set(false);
    }
  }
}

/** The fields "Next" checks in each step of a new lease (requirement 138). */
const STEP_FIELDS: readonly (readonly string[])[] = [
  ['propertyId', 'unitIds'],
  ['startDate', 'endDate', 'noticePeriodMonths', 'rentDueDay', 'indexBaseMonth', 'indexBaseValue'],
  ['rentComponents', 'steps', 'depositType', 'depositAmount', 'numberOfPersons'],
  ['description'],
];

function optional<K extends string>(key: K, value: string): Partial<Record<K, string>> {
  return value ? ({ [key]: value } as Record<K, string>) : {};
}
