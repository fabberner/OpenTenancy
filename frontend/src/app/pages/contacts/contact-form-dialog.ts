import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import {
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidatorFn,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, ContactRequest, ContactResponse, createContact, updateContact } from '../../api';
import { SelectionLists } from '../../core/contacts/selection-lists.service';
import { formatPhoneNumber, phoneNumber } from '../../core/forms/phone-number';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import {
  birthDate,
  emailAddress,
  idCardNumber,
  notBlank,
  pastDate,
  personName,
  validationMessage,
  vatId,
} from '../../core/forms/validation-messages';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { Flag } from '../../core/i18n/flag';
import { Truncated } from '../../core/layout/truncated';

export interface ContactFormData {
  /** The contact to edit; absent for a new one. */
  readonly contact?: ContactResponse;
  /**
   * Values for a new contact, e.g. the seller of an e-invoice (requirement 182) or the sender of an email
   * (requirement 218).
   */
  readonly prefill?: Partial<
    Pick<
      ContactRequest,
      'kind' | 'companyName' | 'email' | 'serviceProvider' | 'vatId' | 'firstName' | 'lastName'
    >
  >;
}

/** Result of the dialog: the saved contact, or 'reload' after a conflict. */
export type ContactFormResult = ContactResponse | 'reload' | undefined;

type Kind = ContactRequest['kind'];

type Salutation = NonNullable<ContactRequest['salutation']>;

/** Create or edit a person or company (requirement 003). Only ADMIN and MANAGER open it. */
@Component({
  selector: 'ot-contact-form-dialog',
  imports: [
    Truncated,
    Flag,
    DATE_PICKER,
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatButtonToggleModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './contact-form-dialog.html',
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-1);
      min-width: min(36rem, 80vw);
    }
    .row {
      display: flex;
      gap: var(--ot-space-4);
      flex-wrap: wrap;
    }
    .row > * {
      flex: 1 1 9rem;
    }
    .kind {
      margin-bottom: var(--ot-space-4);
    }
    h3 {
      margin: var(--ot-space-2) 0;
      font: var(--mat-sys-title-small);
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
      font: var(--mat-sys-body-small);
      margin: 0 0 var(--ot-space-2);
    }
  `,
})
export class ContactFormDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<ContactFormDialog, ContactFormResult>>(MatDialogRef);
  protected readonly data = inject<ContactFormData>(MAT_DIALOG_DATA);

  private readonly lists = inject(SelectionLists);
  /** Requirement 114: the name of a country next to its flag. */
  protected readonly countryName = (code: string) => this.lists.countryName(code);
  protected readonly saving = signal(false);
  private readonly contact = this.data.contact;
  private readonly personal = this.contact?.personalDetails;
  private readonly prefill = this.contact ? undefined : this.data.prefill;

  protected readonly form = new FormGroup({
    kind: new FormControl<Kind>(this.contact?.kind ?? this.prefill?.kind ?? 'PERSON', {
      nonNullable: true,
    }),
    salutation: new FormControl<Salutation>(this.contact?.salutation ?? this.defaultSalutation(), {
      nonNullable: true,
    }),
    academicTitle: text(this.contact?.academicTitle, 50),
    firstName: text(this.contact?.firstName ?? this.prefill?.firstName, 100, false, personName),
    lastName: text(this.contact?.lastName ?? this.prefill?.lastName, 100, true, personName),
    companyName: text(this.contact?.companyName ?? this.prefill?.companyName, 200, true),
    email: new FormControl(this.contact?.email ?? this.prefill?.email ?? '', {
      nonNullable: true,
      validators: [emailAddress, Validators.maxLength(200)],
    }),
    phoneLandline: text(this.contact?.phoneLandline, 30, false, phoneNumber),
    phoneMobile: text(this.contact?.phoneMobile, 30, false, phoneNumber),
    personalDetails: new FormGroup({
      dateOfBirth: new FormControl(this.personal?.dateOfBirth ?? '', {
        nonNullable: true,
        validators: [pastDate, birthDate],
      }),
      placeOfBirth: text(this.personal?.placeOfBirth, 100),
      nationality: new FormControl(this.personal?.nationality ?? '', { nonNullable: true }),
      idCardNumber: text(this.personal?.idCardNumber, 30, false, idCardNumber),
    }),
    description: text(this.contact?.description, 2000),
    serviceProvider: new FormControl(
      this.contact?.serviceProvider ?? this.prefill?.serviceProvider ?? false,
      { nonNullable: true },
    ),
    /** Recognizes the vendor of e-invoices (requirement 182). */
    vatId: new FormControl(this.contact?.vatId ?? this.prefill?.vatId ?? '', {
      nonNullable: true,
      validators: [Validators.maxLength(20), vatId],
    }),
    /** Several trades and an emergency number (requirement 174, decision 473). */
    trades: new FormControl<string[]>([...(this.contact?.trades ?? [])], { nonNullable: true }),
    emergencyPhone: text(this.contact?.emergencyPhone, 30, false, phoneNumber),
    /** Language of letters and emails; empty: the organization's (requirement 057). */
    correspondenceLanguage: new FormControl(this.contact?.correspondenceLanguage ?? '', {
      nonNullable: true,
    }),
  });

  /** Service providers with their trade (requirement 045, decision 133). */
  protected readonly serviceProvider = toSignal(this.form.controls.serviceProvider.valueChanges, {
    initialValue: this.form.controls.serviceProvider.value,
  });
  protected readonly trades = computed(() =>
    (this.contact?.trades ?? []).reduce<readonly string[]>(
      (options, trade) => (options.includes(trade) ? options : [...options, trade]),
      this.lists.entries('TRADE'),
    ),
  );

  /** The lists of the settings (decision 130); a stored value outside a list stays selectable. */
  protected readonly salutations = computed(
    () => this.lists.optionsWith('SALUTATION', this.contact?.salutation) as readonly Salutation[],
  );
  protected readonly titles = computed(() =>
    this.lists.optionsWith('ACADEMIC_TITLE', this.contact?.academicTitle),
  );
  protected readonly countries = computed(() =>
    this.lists.countryOptions(this.personal?.nationality),
  );

  protected readonly kind = toSignal(this.form.controls.kind.valueChanges, {
    initialValue: this.form.controls.kind.value,
  });

  constructor() {
    this.applyKind(this.form.controls.kind.value);
    this.form.controls.kind.valueChanges.subscribe((kind) => this.applyKind(kind));
  }

  /** Shows a valid phone number in the format it is saved in. */
  protected formatPhone(name: 'phoneLandline' | 'phoneMobile'): void {
    const control = this.form.controls[name];
    const formatted = formatPhoneNumber(control.value);
    if (formatted !== control.value) {
      control.setValue(formatted);
    }
  }

  protected message(path: string) {
    return validationMessage(this.form.get(path)?.errors ?? null);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.saving.set(true);
    try {
      const body = this.requestBody();
      const saved = this.contact
        ? await this.api.invoke(updateContact, {
            id: this.contact.id,
            body: { ...body, version: this.contact.version },
          })
        : await this.api.invoke(createContact, { body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }

  /** Only fields of the chosen kind and only non-empty values are sent. */
  private requestBody(): ContactRequest {
    const v = this.form.getRawValue();
    const person = v.kind === 'PERSON';
    const personal = v.personalDetails;
    const personalDetails = compact({
      dateOfBirth: personal.dateOfBirth,
      placeOfBirth: personal.placeOfBirth.trim(),
      nationality: personal.nationality,
      idCardNumber: personal.idCardNumber.replace(/\s/g, '').toUpperCase(),
    });
    return {
      kind: v.kind,
      ...(person
        ? compact({
            salutation: v.salutation,
            academicTitle: v.academicTitle,
            firstName: v.firstName.trim(),
            lastName: v.lastName.trim(),
          })
        : { companyName: v.companyName.trim() }),
      ...compact({
        email: v.email.trim(),
        phoneLandline: v.phoneLandline.trim(),
        phoneMobile: v.phoneMobile.trim(),
        description: v.description.trim(),
      }),
      // Omitted means "no service provider" (the API treats a missing flag as false).
      ...(v.serviceProvider
        ? {
            serviceProvider: true,
            trades: v.trades,
            ...(v.emergencyPhone.trim() ? { emergencyPhone: v.emergencyPhone.trim() } : {}),
            ...(v.vatId.trim() ? { vatId: v.vatId.trim() } : {}),
          }
        : {}),
      ...(person && Object.keys(personalDetails).length ? { personalDetails } : {}),
      ...(v.correspondenceLanguage ? { correspondenceLanguage: v.correspondenceLanguage } : {}),
    } as ContactRequest;
  }

  /** "No salutation" if offered, otherwise the first offered one. */
  private defaultSalutation(): Salutation {
    const offered = this.lists.entries('SALUTATION') as readonly Salutation[];
    return offered.includes('NONE') ? 'NONE' : (offered[0] ?? 'NONE');
  }

  private applyKind(kind: Kind): void {
    const person = kind === 'PERSON';
    const { lastName, companyName, salutation, academicTitle, firstName, personalDetails } =
      this.form.controls;
    for (const control of [lastName, salutation, academicTitle, firstName, personalDetails]) {
      if (person) {
        control.enable({ emitEvent: false });
      } else {
        control.disable({ emitEvent: false });
      }
    }
    if (person) {
      companyName.disable({ emitEvent: false });
    } else {
      companyName.enable({ emitEvent: false });
    }
  }
}

function text(
  value: string | undefined,
  max: number,
  required = false,
  format?: ValidatorFn,
): FormControl<string> {
  return new FormControl(value ?? '', {
    nonNullable: true,
    validators: [
      Validators.maxLength(max),
      ...(required ? [Validators.required, notBlank] : []),
      ...(format ? [format] : []),
    ],
  });
}

/** Drops empty strings, so that the request contains only entered values. */
function compact<T extends Record<string, string>>(values: T): Partial<T> {
  return Object.fromEntries(
    Object.entries(values).filter(([, value]) => value !== ''),
  ) as Partial<T>;
}
