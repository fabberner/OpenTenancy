import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  AddressRequest,
  AddressResponse,
  Api,
  createContactAddress,
  updateContactAddress,
} from '../../api';
import { AddressFields, addressValue, createAddressForm } from '../../core/forms/address-form';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validPeriod, validationMessage } from '../../core/forms/validation-messages';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

export interface ContactAddressFormData {
  readonly contactId: number;
  readonly address?: AddressResponse;
}

export type ContactAddressFormResult = AddressResponse | 'reload' | undefined;

type AddressType = AddressRequest['type'];

/** Create or edit an address of a contact (requirement 003). */
@Component({
  selector: 'ot-contact-address-dialog',
  imports: [
    DATE_PICKER,
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
    AddressFields,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{ t(data.address ? 'contacts.addresses.editTitle' : 'contacts.addresses.createTitle') }}
      </h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <mat-form-field>
            <mat-label>{{ t('contacts.addresses.type') }}</mat-label>
            <mat-select formControlName="type" data-testid="address-type">
              @for (type of types; track type) {
                <mat-option [value]="type" [attr.data-testid]="'address-type-' + type">
                  {{ t('contacts.addressTypes.' + type) }}
                </mat-option>
              }
            </mat-select>
            @if (message('type'); as m) {
              <mat-error data-testid="address-type-error">{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <ot-address-fields [group]="form.controls.address" />
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('contacts.addresses.validFrom') }}</mat-label>
              <input [matDatepicker]="pickerValidfrom" matInput formControlName="validFrom" />
              <mat-datepicker-toggle matIconSuffix [for]="pickerValidfrom" />
              <mat-datepicker #pickerValidfrom />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('contacts.addresses.validTo') }}</mat-label>
              <input
                [matDatepicker]="pickerValidto"
                matInput
                formControlName="validTo"
                data-testid="address-valid-to"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerValidto" />
              <mat-datepicker #pickerValidto />
              @if (message('validTo'); as m) {
                <mat-error data-testid="address-valid-to-error">{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" data-testid="address-save" [disabled]="saving()">
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      min-width: min(36rem, 80vw);
    }
    .row {
      display: flex;
      gap: var(--ot-space-4);
      flex-wrap: wrap;
    }
    .row > * {
      flex: 1 1 10rem;
    }
  `,
})
export class ContactAddressDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<ContactAddressDialog, ContactAddressFormResult>>(MatDialogRef);
  protected readonly data = inject<ContactAddressFormData>(MAT_DIALOG_DATA);

  protected readonly types: readonly AddressType[] = ['CURRENT', 'PREVIOUS', 'FORWARDING'];
  protected readonly saving = signal(false);

  protected readonly form = new FormGroup(
    {
      type: new FormControl<AddressType>(this.data.address?.type ?? 'CURRENT', {
        nonNullable: true,
      }),
      address: createAddressForm(this.data.address?.address),
      validFrom: new FormControl(this.data.address?.validFrom ?? '', { nonNullable: true }),
      validTo: new FormControl(this.data.address?.validTo ?? '', { nonNullable: true }),
    },
    { validators: validPeriod },
  );

  protected message(field: 'type' | 'validTo') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const body: AddressRequest = {
      type: v.type,
      address: addressValue(this.form.controls.address),
      ...(v.validFrom ? { validFrom: v.validFrom } : {}),
      ...(v.validTo ? { validTo: v.validTo } : {}),
    };
    this.saving.set(true);
    try {
      const { contactId, address } = this.data;
      const saved = address
        ? await this.api.invoke(updateContactAddress, {
            id: contactId,
            addressId: address.id,
            body: { ...body, version: address.version },
          })
        : await this.api.invoke(createContactAddress, { id: contactId, body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}
