import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  AllocationValueRequest,
  AllocationValueResponse,
  Api,
  createAllocationValue,
  updateAllocationValue,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { maxDecimals, validPeriod, validationMessage } from '../../core/forms/validation-messages';
import { AllocationUnitOption } from './allocation-rule-dialog';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

export interface AllocationValueDialogData {
  readonly propertyId: number;
  readonly units: readonly AllocationUnitOption[];
  readonly value?: AllocationValueResponse;
}

/** Co-ownership share of a unit, e.g. 125/1000 (requirement 011). */
@Component({
  selector: 'ot-allocation-value-dialog',
  imports: [
    DATE_PICKER,
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../leases/lease-dialogs.scss',
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{ t(data.value ? 'allocation.values.editTitle' : 'allocation.values.createTitle') }}
      </h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('allocation.values.unit') }}</mat-label>
              <mat-select formControlName="unitId" data-testid="value-unit">
                @for (u of data.units; track u.id) {
                  <mat-option [value]="u.id">{{ u.label }}</mat-option>
                }
              </mat-select>
              @if (message('unitId'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('allocation.values.value') }}</mat-label>
              <input
                matInput
                type="number"
                min="0"
                step="0.0001"
                formControlName="value"
                data-testid="value-value"
              />
              @if (message('value'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('allocation.values.validFrom') }}</mat-label>
              <input [matDatepicker]="pickerValidfrom" matInput formControlName="validFrom" />
              <mat-datepicker-toggle matIconSuffix [for]="pickerValidfrom" />
              <mat-datepicker #pickerValidfrom />
              @if (message('validFrom'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('allocation.values.validTo') }}</mat-label>
              <input [matDatepicker]="pickerValidto" matInput formControlName="validTo" />
              <mat-datepicker-toggle matIconSuffix [for]="pickerValidto" />
              <mat-datepicker #pickerValidto />
              @if (message('validTo'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" data-testid="value-save" [disabled]="saving()">
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class AllocationValueDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<AllocationValueDialog, AllocationValueResponse | 'reload'>>(MatDialogRef);
  protected readonly data = inject<AllocationValueDialogData>(MAT_DIALOG_DATA);

  protected readonly saving = signal(false);
  protected readonly form = new FormGroup(
    {
      unitId: new FormControl<number | null>(this.data.value?.unitId ?? null, Validators.required),
      value: new FormControl<number | null>(this.data.value?.value ?? null, [
        Validators.required,
        Validators.min(0),
        maxDecimals(4),
      ]),
      validFrom: new FormControl(this.data.value?.validFrom ?? '', { nonNullable: true }),
      validTo: new FormControl(this.data.value?.validTo ?? '', { nonNullable: true }),
    },
    { validators: validPeriod },
  );

  protected message(field: 'unitId' | 'value' | 'validFrom' | 'validTo') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const body: AllocationValueRequest = {
      unitId: v.unitId!,
      value: v.value!,
      ...(v.validFrom ? { validFrom: v.validFrom } : {}),
      ...(v.validTo ? { validTo: v.validTo } : {}),
    };
    this.saving.set(true);
    try {
      const { propertyId, value } = this.data;
      const saved = value
        ? await this.api.invoke(updateAllocationValue, {
            propertyId,
            id: value.id,
            body: { ...body, version: value.version },
          })
        : await this.api.invoke(createAllocationValue, { propertyId, body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}
