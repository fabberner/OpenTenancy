import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective, TranslocoPipe } from '@jsverse/transloco';

import { Api, TaxBuildingDepreciation, saveBuildingDepreciation } from '../../api';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { maxDecimals, validationMessage } from '../../core/forms/validation-messages';

/** The rate the backend suggests by the year of completion (decision 239). */
export function suggestedRate(completionYear: number | null | undefined): number {
  if (completionYear === null || completionYear === undefined) {
    return 2;
  }
  if (completionYear < 1925) {
    return 2.5;
  }
  return completionYear >= 2023 ? 3 : 2;
}

/** Enter or change the depreciation data of a building (requirement 071). */
@Component({
  selector: 'ot-depreciation-dialog',
  imports: [
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    TranslocoDirective,
    TranslocoPipe,
    DATE_PICKER,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t; read: 'taxOverview.depreciation'">
      <h2 mat-dialog-title>{{ t('title', { building: data.buildingName }) }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <mat-form-field>
            <mat-label>{{ t('acquisitionDate') }}</mat-label>
            <input
              matInput
              [matDatepicker]="acquired"
              formControlName="acquisitionDate"
              data-testid="depreciation-date"
            />
            <mat-datepicker-toggle matIconSuffix [for]="acquired" />
            <mat-datepicker #acquired />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('acquisitionCost') }}</mat-label>
            <input
              matInput
              type="number"
              formControlName="acquisitionCost"
              data-testid="depreciation-cost"
            />
            <span matTextSuffix>€</span>
            <mat-hint>{{ t('acquisitionCostHint') }}</mat-hint>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('landShare') }}</mat-label>
            <input
              matInput
              type="number"
              formControlName="landShareAmount"
              data-testid="depreciation-land"
            />
            <span matTextSuffix>€</span>
            @if (form.controls.landShareAmount.errors; as errors) {
              @if (validation(errors); as m) {
                <mat-error>{{ m.key | transloco: m.params }}</mat-error>
              }
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('completionYear') }}</mat-label>
            <input
              matInput
              type="number"
              formControlName="completionYear"
              data-testid="depreciation-year"
            />
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('rate') }}</mat-label>
            <input
              matInput
              type="number"
              formControlName="ratePercent"
              data-testid="depreciation-rate"
            />
            <span matTextSuffix>%</span>
            <mat-hint>{{ t('rateHint', { rate: suggestion() }) }}</mat-hint>
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('basisOverride') }}</mat-label>
            <input matInput type="number" formControlName="basisOverride" />
            <span matTextSuffix>€</span>
            <mat-hint>{{ t('basisOverrideHint') }}</mat-hint>
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            data-testid="depreciation-save"
            [disabled]="saving()"
          >
            {{ t('save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
      gap: var(--ot-space-2);
      min-width: min(420px, 80vw);
    }
  `,
})
export class DepreciationDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef = inject<MatDialogRef<DepreciationDialog, boolean>>(MatDialogRef);
  protected readonly data = inject<TaxBuildingDepreciation>(MAT_DIALOG_DATA);
  protected readonly saving = signal(false);

  private readonly existing = this.data.data;
  protected readonly form = new FormGroup({
    acquisitionDate: new FormControl(this.existing?.acquisitionDate ?? '', {
      nonNullable: true,
      validators: Validators.required,
    }),
    acquisitionCost: new FormControl<number | null>(this.existing?.acquisitionCost ?? null, [
      Validators.required,
      Validators.min(0.01),
      maxDecimals(2),
    ]),
    landShareAmount: new FormControl<number | null>(this.existing?.landShare ?? 0, [
      Validators.required,
      Validators.min(0),
      maxDecimals(2),
    ]),
    completionYear: new FormControl<number | null>(this.existing?.completionYear ?? null, [
      Validators.min(1000),
      Validators.max(2100),
    ]),
    ratePercent: new FormControl<number | null>(this.existing?.rate ?? null, [
      Validators.min(0.001),
      Validators.max(20),
      maxDecimals(3),
    ]),
    basisOverride: new FormControl<number | null>(this.existing?.basisOverride ?? null, [
      Validators.min(0),
      maxDecimals(2),
    ]),
  });
  private readonly completionYear = toSignal(this.form.controls.completionYear.valueChanges, {
    initialValue: this.form.controls.completionYear.value,
  });
  protected readonly suggestion = computed(() => suggestedRate(this.completionYear()));
  protected readonly validation = validationMessage;

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    this.saving.set(true);
    try {
      await this.api.invoke(saveBuildingDepreciation, {
        buildingId: this.data.buildingId!,
        body: {
          acquisitionDate: v.acquisitionDate,
          acquisitionCost: v.acquisitionCost!,
          landShareAmount: v.landShareAmount ?? 0,
          ...(v.completionYear !== null ? { completionYear: v.completionYear } : {}),
          ...(v.ratePercent !== null ? { ratePercent: v.ratePercent } : {}),
          ...(v.basisOverride !== null ? { basisOverride: v.basisOverride } : {}),
          ...(this.data.version !== undefined && this.data.version !== null
            ? { version: this.data.version }
            : {}),
        },
      });
      this.feedback.saved();
      this.dialogRef.close(true);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close(true));
    } finally {
      this.saving.set(false);
    }
  }
}
