import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import {
  FormControl,
  FormGroup,
  ReactiveFormsModule,
  ValidatorFn,
  Validators,
} from '@angular/forms';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import type { Address } from '../../api/models/address';
import { SelectionLists } from '../contacts/selection-lists.service';
import { houseNumber, notBlank, validationMessage } from './validation-messages';
import { Flag } from '../../core/i18n/flag';
import { Truncated } from '../layout/truncated';

export const GERMANY = 'DE';

export type AddressForm = FormGroup<{
  street: FormControl<string>;
  houseNumber: FormControl<string>;
  addressSupplement: FormControl<string>;
  zipCode: FormControl<string>;
  city: FormControl<string>;
  countryCode: FormControl<string>;
}>;

/** German postal codes have five digits (domain model, decision 14); others are not checked. */
export const germanZipCode: ValidatorFn = (control) => {
  const country = control.parent?.get('countryCode')?.value as string | undefined;
  const value = (control.value as string | null)?.trim() ?? '';
  return (country ?? GERMANY) === GERMANY && value !== '' && !/^\d{5}$/.test(value)
    ? { zipCode: true }
    : null;
};

/** Form group for an address with the same limits as the backend (shared/address/Address). */
export function createAddressForm(address?: Address | null): AddressForm {
  const required = [Validators.required, notBlank];
  const form = new FormGroup({
    street: new FormControl(address?.street ?? '', {
      nonNullable: true,
      validators: [...required, Validators.maxLength(200)],
    }),
    houseNumber: new FormControl(address?.houseNumber ?? '', {
      nonNullable: true,
      validators: [...required, Validators.maxLength(20), houseNumber],
    }),
    addressSupplement: new FormControl(address?.addressSupplement ?? '', {
      nonNullable: true,
      validators: [Validators.maxLength(200)],
    }),
    zipCode: new FormControl(address?.zipCode ?? '', {
      nonNullable: true,
      validators: [...required, Validators.maxLength(20), germanZipCode],
    }),
    city: new FormControl(address?.city ?? '', {
      nonNullable: true,
      validators: [...required, Validators.maxLength(100)],
    }),
    countryCode: new FormControl(address?.countryCode ?? GERMANY, {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(/^[A-Za-z]{2}$/)],
    }),
  });
  // The postal code rule depends on the country. The subscription lives as long as the form.
  form.controls.countryCode.valueChanges.subscribe(() =>
    form.controls.zipCode.updateValueAndValidity(),
  );
  return form;
}

/** The address entered in the form, trimmed, with an upper-case country code. */
export function addressValue(form: AddressForm): Address {
  const value = form.getRawValue();
  const supplement = value.addressSupplement.trim();
  return {
    street: value.street.trim(),
    houseNumber: value.houseNumber.trim(),
    ...(supplement ? { addressSupplement: supplement } : {}),
    zipCode: value.zipCode.trim(),
    city: value.city.trim(),
    countryCode: value.countryCode.trim().toUpperCase(),
  };
}

/** One line for lists: "Lindenstraße 12, 10969 Berlin" (country only if not Germany). */
export function formatAddress(address: Address | null | undefined): string {
  if (!address) {
    return '';
  }
  const country = address.countryCode === GERMANY ? '' : `, ${address.countryCode}`;
  return `${address.street} ${address.houseNumber}, ${address.zipCode} ${address.city}${country}`;
}

/** Input fields for an `AddressForm`, with validation messages. */
@Component({
  selector: 'ot-address-fields',
  imports: [
    Truncated,
    Flag,
    ReactiveFormsModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t" [formGroup]="group()">
      <div class="row">
        <mat-form-field class="grow">
          <mat-label>{{ t('address.street') }}</mat-label>
          <input matInput formControlName="street" data-testid="address-street" />
          @if (message('street'); as m) {
            <mat-error>{{ t(m.key, m.params) }}</mat-error>
          }
        </mat-form-field>
        <mat-form-field class="short">
          <mat-label>{{ t('address.houseNumber') }}</mat-label>
          <input matInput formControlName="houseNumber" data-testid="address-house-number" />
          @if (message('houseNumber'); as m) {
            <mat-error>{{ t(m.key, m.params) }}</mat-error>
          }
        </mat-form-field>
      </div>
      <mat-form-field>
        <mat-label>{{ t('address.addressSupplement') }}</mat-label>
        <input matInput formControlName="addressSupplement" />
        @if (message('addressSupplement'); as m) {
          <mat-error>{{ t(m.key, m.params) }}</mat-error>
        }
      </mat-form-field>
      <div class="row">
        <mat-form-field class="short">
          <mat-label>{{ t('address.zipCode') }}</mat-label>
          <input matInput formControlName="zipCode" data-testid="address-zip-code" />
          @if (message('zipCode'); as m) {
            <mat-error data-testid="address-zip-code-error">{{ t(m.key, m.params) }}</mat-error>
          }
        </mat-form-field>
        <mat-form-field class="grow">
          <mat-label>{{ t('address.city') }}</mat-label>
          <input matInput formControlName="city" data-testid="address-city" />
          @if (message('city'); as m) {
            <mat-error>{{ t(m.key, m.params) }}</mat-error>
          }
        </mat-form-field>
        <mat-form-field class="country">
          <mat-label>{{ t('address.countryCode') }}</mat-label>
          <mat-select formControlName="countryCode" data-testid="address-country">
            <!-- Requirement 221 (L60): a long name ends in "…" and shows in full as tooltip. -->
            <mat-select-trigger>
              @if (group().controls.countryCode.value; as code) {
                <span class="ot-flag-value"
                  ><ot-flag [country]="code" /><span class="ot-flag-name" otTruncated>{{
                    countryName(code)
                  }}</span></span
                >
              }
            </mat-select-trigger>
            <mat-optgroup [label]="t('countries.frequent')">
              @for (c of countries().frequent; track c.code) {
                <mat-option [value]="c.code"
                  ><ot-flag [country]="c.code" /><span class="ot-flag-name" otTruncated>{{
                    c.name
                  }}</span></mat-option
                >
              }
            </mat-optgroup>
            <mat-optgroup [label]="t('countries.all')">
              @for (c of countries().others; track c.code) {
                <mat-option [value]="c.code"
                  ><ot-flag [country]="c.code" /><span class="ot-flag-name" otTruncated>{{
                    c.name
                  }}</span></mat-option
                >
              }
            </mat-optgroup>
          </mat-select>
          @if (message('countryCode'); as m) {
            <mat-error>{{ t(m.key, m.params) }}</mat-error>
          }
        </mat-form-field>
      </div>
    </ng-container>
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
    }
    .row {
      display: flex;
      gap: var(--ot-space-4);
      flex-wrap: wrap;
    }
    .grow {
      flex: 1 1 12rem;
    }
    .short {
      flex: 0 1 8rem;
    }
    .country {
      flex: 0 1 12rem;
    }
  `,
})
export class AddressFields {
  readonly group = input.required<AddressForm>();
  private readonly lists = inject(SelectionLists);

  /** Frequent countries of the settings first; a stored country outside the list stays selectable. */
  protected readonly countryName = (code: string) => this.lists.countryName(code);
  protected readonly countries = computed(() =>
    this.lists.countryOptions(this.group().controls.countryCode.value),
  );

  protected message(field: keyof AddressForm['controls']) {
    return validationMessage(this.group().controls[field].errors);
  }
}
