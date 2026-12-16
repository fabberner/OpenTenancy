import {
  ChangeDetectionStrategy,
  Component,
  computed,
  inject,
  resource,
  signal,
} from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import {
  MAT_DIALOG_DATA,
  MatDialog,
  MatDialogModule,
  MatDialogRef,
} from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';
import { toSignal } from '@angular/core/rxjs-interop';

import { Api, PropertyResponse, createProperty, listUsers, updateProperty } from '../../api';
import { AddressFields, addressValue, createAddressForm } from '../../core/forms/address-form';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { confirm } from '../../core/dialog/confirm-dialog';
import { germanLaw, jurisdictionOf } from '../../core/jurisdiction/jurisdiction';
import { SelectionLists } from '../../core/contacts/selection-lists.service';
import { notBlank, validationMessage } from '../../core/forms/validation-messages';

export interface PropertyFormData {
  /** The property to edit; absent for a new one. */
  readonly property?: PropertyResponse;
}

/** Result of the dialog: the saved property, or 'reload' after a conflict. */
export type PropertyFormResult = PropertyResponse | 'reload' | undefined;

/** Create or edit the master data of a property (requirement 001). */
@Component({
  selector: 'ot-property-form-dialog',
  imports: [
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
        {{ t(data.property ? 'properties.form.editTitle' : 'properties.form.createTitle') }}
      </h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <mat-form-field>
            <mat-label>{{ t('properties.fields.name') }}</mat-label>
            <input matInput formControlName="name" data-testid="property-name" />
            @if (validationMessage(form.controls.name.errors); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <ot-address-fields [group]="form.controls.address" />
          <mat-form-field>
            <mat-label>{{ t('properties.fields.description') }}</mat-label>
            <textarea matInput formControlName="description" rows="3"></textarea>
            @if (validationMessage(form.controls.description.errors); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          @if (german()) {
            <mat-form-field>
              <mat-label>{{ t('properties.fields.cappingLimit') }}</mat-label>
              <mat-select
                formControlName="cappingLimitPercent"
                data-testid="property-capping-limit"
              >
                <mat-option [value]="20">20 %</mat-option>
                <mat-option [value]="15">{{ t('properties.cappingLimit15') }}</mat-option>
              </mat-select>
              <mat-hint>{{ t('properties.cappingLimitHint') }}</mat-hint>
            </mat-form-field>
          }
          <mat-form-field>
            <mat-label>{{ t('properties.fields.responsibleUser') }}</mat-label>
            <mat-select formControlName="responsibleUserId" data-testid="property-responsible">
              <mat-option [value]="null">{{ t('properties.noResponsibleUser') }}</mat-option>
              @for (user of users(); track user.id) {
                <mat-option [value]="user.id">{{ user.displayName ?? '#' + user.id }}</mat-option>
              }
            </mat-select>
            <mat-hint>{{ t('properties.responsibleUserHint') }}</mat-hint>
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            data-testid="property-save"
            [disabled]="saving()"
          >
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
  `,
})
export class PropertyFormDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialog = inject(MatDialog);
  private readonly selectionLists = inject(SelectionLists);
  private readonly dialogRef =
    inject<MatDialogRef<PropertyFormDialog, PropertyFormResult>>(MatDialogRef);
  protected readonly data = inject<PropertyFormData>(MAT_DIALOG_DATA);

  protected readonly saving = signal(false);
  protected readonly validationMessage = validationMessage;
  protected readonly form = new FormGroup({
    name: new FormControl(this.data.property?.name ?? '', {
      nonNullable: true,
      validators: [Validators.required, notBlank, Validators.maxLength(200)],
    }),
    address: createAddressForm(this.data.property?.address),
    description: new FormControl(this.data.property?.description ?? '', {
      nonNullable: true,
      validators: [Validators.maxLength(2000)],
    }),
    cappingLimitPercent: new FormControl(this.data.property?.cappingLimitPercent ?? 20, {
      nonNullable: true,
    }),
    responsibleUserId: new FormControl<number | null>(
      this.data.property?.responsibleUserId ?? null,
    ),
  });
  private readonly country = toSignal(
    this.form.controls.address.controls.countryCode.valueChanges,
    {
      initialValue: this.form.controls.address.controls.countryCode.value,
    },
  );
  /** The capping limit (§ 558 (3) BGB) exists for properties in Germany only (decision 199). */
  protected readonly german = computed(() => germanLaw(jurisdictionOf(this.country())));
  private readonly allUsers = resource({ loader: () => this.api.invoke(listUsers) });
  /** Active users, plus the current responsible user if deactivated meanwhile (requirement 022). */
  protected readonly users = computed(() =>
    (this.allUsers.hasValue() ? this.allUsers.value() : []).filter(
      (user) => user.active || user.id === this.data.property?.responsibleUserId,
    ),
  );

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const value = this.form.getRawValue();
    const body = {
      name: value.name.trim(),
      address: addressValue(this.form.controls.address),
      description: value.description.trim() || undefined,
      cappingLimitPercent: value.cappingLimitPercent,
      responsibleUserId: value.responsibleUserId ?? undefined,
    };
    if (!(await this.confirmCountryChange(body.address.countryCode))) {
      return;
    }
    this.saving.set(true);
    try {
      const property = this.data.property;
      const saved = property
        ? await this.api.invoke(updateProperty, {
            id: property.id,
            body: { ...body, version: property.version },
          })
        : await this.api.invoke(createProperty, { body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }

  /** Moving a property into or out of Germany switches the legal automatics: confirm it (decision 197). */
  private async confirmCountryChange(country: string): Promise<boolean> {
    const before = this.data.property?.jurisdiction;
    const after = jurisdictionOf(country);
    if (!before || germanLaw(before) === germanLaw(after)) {
      return true;
    }
    return confirm(this.dialog, {
      titleKey: 'jurisdictions.countryChange.title',
      messageKey: germanLaw(after)
        ? 'jurisdictions.countryChange.toGermany'
        : 'jurisdictions.countryChange.toFramework',
      messageParams: { country: this.selectionLists.countryName(country) },
      confirmKey: 'jurisdictions.countryChange.confirm',
    });
  }
}
