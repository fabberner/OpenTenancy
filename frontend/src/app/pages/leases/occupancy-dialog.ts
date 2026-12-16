import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, LeaseResponse, OccupancyResponse, addOccupancy, updateOccupancy } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage, wholeNumber } from '../../core/forms/validation-messages';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

export interface OccupancyData {
  readonly leaseId: number;
  readonly period?: OccupancyResponse;
}

/** Number of persons from a date on (requirement 006, basis of the persons key in Phase 3). */
@Component({
  selector: 'ot-occupancy-dialog',
  imports: [
    DATE_PICKER,
    ReactiveFormsModule,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: './lease-dialogs.scss',
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('leases.occupancy') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('leases.fields.occupancyFrom') }}</mat-label>
              <input
                [matDatepicker]="pickerValidfrom"
                matInput
                formControlName="validFrom"
                data-testid="occupancy-from"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerValidfrom" />
              <mat-datepicker #pickerValidfrom />
              @if (message('validFrom'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('leases.fields.numberOfPersons') }}</mat-label>
              <input
                matInput
                type="number"
                min="0"
                max="20"
                formControlName="numberOfPersons"
                data-testid="occupancy-persons"
              />
              @if (message('numberOfPersons'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            data-testid="occupancy-save"
            [disabled]="saving()"
          >
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class OccupancyDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<OccupancyDialog, LeaseResponse | 'reload'>>(MatDialogRef);
  protected readonly data = inject<OccupancyData>(MAT_DIALOG_DATA);

  protected readonly saving = signal(false);
  protected readonly form = new FormGroup({
    validFrom: new FormControl(this.data.period?.validFrom ?? '', {
      nonNullable: true,
      validators: Validators.required,
    }),
    numberOfPersons: new FormControl<number | null>(this.data.period?.numberOfPersons ?? null, [
      Validators.required,
      Validators.min(0),
      Validators.max(20),
      wholeNumber,
    ]),
  });

  protected message(field: 'validFrom' | 'numberOfPersons') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const body = { validFrom: v.validFrom, numberOfPersons: v.numberOfPersons! };
    this.saving.set(true);
    try {
      const { leaseId, period } = this.data;
      const saved = period
        ? await this.api.invoke(updateOccupancy, {
            id: leaseId,
            periodId: period.id,
            body: { ...body, version: period.version },
          })
        : await this.api.invoke(addOccupancy, { id: leaseId, body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}
