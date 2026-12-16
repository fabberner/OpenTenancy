import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, BuildingRequest, BuildingResponse, createBuilding, updateBuilding } from '../../api';
import { AddressFields, addressValue, createAddressForm } from '../../core/forms/address-form';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { maxDecimals, notBlank, validationMessage } from '../../core/forms/validation-messages';

export interface BuildingFormData {
  readonly propertyId: number;
  /** The building to edit; absent for a new one. */
  readonly building?: BuildingResponse;
}

/** Result of the dialog: the saved building, or 'reload' after a conflict. */
export type BuildingFormResult = BuildingResponse | 'reload' | undefined;

const YEARS_AHEAD = 5;
const MAX_AREA = 99_999_999.99;

/** Create or edit a building of a property (requirement 001). */
@Component({
  selector: 'ot-building-form-dialog',
  imports: [
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    TranslocoDirective,
    AddressFields,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{ t(data.building ? 'buildings.form.editTitle' : 'buildings.form.createTitle') }}
      </h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <mat-form-field>
            <mat-label>{{ t('buildings.fields.name') }}</mat-label>
            <input matInput formControlName="name" data-testid="building-name" />
            @if (message('name'); as m) {
              <mat-error data-testid="building-name-error">{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>

          <mat-checkbox [formControl]="ownAddress" data-testid="building-own-address">
            {{ t('buildings.fields.ownAddress') }}
          </mat-checkbox>
          @if (hasOwnAddress()) {
            <ot-address-fields [group]="form.controls.address" />
          }

          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('buildings.fields.yearOfConstruction') }}</mat-label>
              <input
                matInput
                type="number"
                formControlName="yearOfConstruction"
                data-testid="building-year"
              />
              @if (message('yearOfConstruction'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('buildings.fields.numberOfFloors') }}</mat-label>
              <input matInput type="number" formControlName="numberOfFloors" />
              @if (message('numberOfFloors'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('buildings.fields.residentialAreaSqm') }}</mat-label>
              <input
                matInput
                type="number"
                step="0.01"
                formControlName="residentialAreaSqm"
                data-testid="building-residential-area"
              />
              <span matTextSuffix>m²</span>
              @if (message('residentialAreaSqm'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('buildings.fields.commercialAreaSqm') }}</mat-label>
              <input matInput type="number" step="0.01" formControlName="commercialAreaSqm" />
              <span matTextSuffix>m²</span>
              @if (message('commercialAreaSqm'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
          <mat-checkbox formControlName="historicPreservation">
            {{ t('buildings.fields.historicPreservation') }}
          </mat-checkbox>
          <mat-form-field>
            <mat-label>{{ t('buildings.fields.description') }}</mat-label>
            <textarea matInput formControlName="description" rows="2"></textarea>
            @if (message('description'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            data-testid="building-save"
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
      gap: var(--ot-space-1);
      min-width: min(36rem, 80vw);
    }
    .row {
      display: flex;
      gap: var(--ot-space-4);
      flex-wrap: wrap;
    }
    .row mat-form-field {
      flex: 1 1 10rem;
    }
  `,
})
export class BuildingFormDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<BuildingFormDialog, BuildingFormResult>>(MatDialogRef);
  protected readonly data = inject<BuildingFormData>(MAT_DIALOG_DATA);

  protected readonly saving = signal(false);

  private readonly building = this.data.building;
  protected readonly ownAddress = new FormControl(this.building?.address != null, {
    nonNullable: true,
  });
  protected readonly hasOwnAddress = toSignal(this.ownAddress.valueChanges, {
    initialValue: this.ownAddress.value,
  });

  protected readonly form = new FormGroup({
    name: new FormControl(this.building?.name ?? '', {
      nonNullable: true,
      validators: [Validators.required, notBlank, Validators.maxLength(200)],
    }),
    address: createAddressForm(this.building?.address),
    yearOfConstruction: new FormControl<number | null>(this.building?.yearOfConstruction ?? null, [
      Validators.min(1000),
      Validators.max(new Date().getFullYear() + YEARS_AHEAD),
    ]),
    numberOfFloors: new FormControl<number | null>(this.building?.numberOfFloors ?? null, [
      Validators.min(1),
      Validators.max(200),
    ]),
    residentialAreaSqm: new FormControl<number | null>(this.building?.residentialAreaSqm ?? null, [
      Validators.min(0),
      Validators.max(MAX_AREA),
      maxDecimals(2),
    ]),
    commercialAreaSqm: new FormControl<number | null>(this.building?.commercialAreaSqm ?? null, [
      Validators.min(0),
      Validators.max(MAX_AREA),
      maxDecimals(2),
    ]),
    historicPreservation: new FormControl(this.building?.historicPreservation ?? false, {
      nonNullable: true,
    }),
    description: new FormControl(this.building?.description ?? '', {
      nonNullable: true,
      validators: [Validators.maxLength(2000)],
    }),
  });

  constructor() {
    this.toggleAddress(this.ownAddress.value);
    this.ownAddress.valueChanges.subscribe((own) => this.toggleAddress(own));
  }

  protected message(field: Exclude<keyof BuildingFormDialog['form']['controls'], 'address'>) {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const value = this.form.getRawValue();
    const body: BuildingRequest = {
      name: value.name.trim(),
      ...(this.ownAddress.value ? { address: addressValue(this.form.controls.address) } : {}),
      ...optional('yearOfConstruction', value.yearOfConstruction),
      ...optional('numberOfFloors', value.numberOfFloors),
      ...optional('residentialAreaSqm', value.residentialAreaSqm),
      ...optional('commercialAreaSqm', value.commercialAreaSqm),
      historicPreservation: value.historicPreservation,
      ...(value.description.trim() ? { description: value.description.trim() } : {}),
    };
    this.saving.set(true);
    try {
      const { propertyId, building } = this.data;
      const saved = building
        ? await this.api.invoke(updateBuilding, {
            id: propertyId,
            buildingId: building.id,
            body: { ...body, version: building.version },
          })
        : await this.api.invoke(createBuilding, { id: propertyId, body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }

  private toggleAddress(own: boolean): void {
    if (own) {
      this.form.controls.address.enable();
    } else {
      this.form.controls.address.disable();
    }
  }
}

function optional<K extends string>(key: K, value: number | null): Partial<Record<K, number>> {
  return value === null ? {} : ({ [key]: value } as Record<K, number>);
}
