import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, MeterResponse, replaceMeter } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { maxDecimals, notBlank, validationMessage } from '../../core/forms/validation-messages';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

/** Replace a meter: final reading of the old one, number and start reading of the new one. */
@Component({
  selector: 'ot-meter-replace-dialog',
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
  styleUrl: '../leases/lease-dialogs.scss',
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>{{ t('meters.replace.title', { id: meter.officialId }) }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <p class="hint">{{ t('meters.replace.hint') }}</p>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('meters.replace.date') }}</mat-label>
              <input
                [matDatepicker]="pickerDate"
                matInput
                formControlName="date"
                data-testid="replace-date"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerDate" />
              <mat-datepicker #pickerDate />
              @if (message('date'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('meters.replace.finalValue') }}</mat-label>
              <input
                matInput
                type="number"
                min="0"
                step="0.001"
                formControlName="finalValue"
                data-testid="replace-final"
              />
              @if (message('finalValue'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('meters.replace.officialId') }}</mat-label>
              <input matInput formControlName="officialId" data-testid="replace-official-id" />
              @if (message('officialId'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('meters.replace.startValue') }}</mat-label>
              <input
                matInput
                type="number"
                min="0"
                step="0.001"
                formControlName="startValue"
                data-testid="replace-start"
              />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('meters.fields.calibratedUntil') }}</mat-label>
              <input
                [matDatepicker]="pickerCalibrateduntil"
                matInput
                formControlName="calibratedUntil"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerCalibrateduntil" />
              <mat-datepicker #pickerCalibrateduntil />
            </mat-form-field>
          </div>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" data-testid="replace-save" [disabled]="saving()">
            {{ t('meters.replace.action') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class MeterReplaceDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<MeterReplaceDialog, MeterResponse | 'reload'>>(MatDialogRef);
  protected readonly meter = inject<MeterResponse>(MAT_DIALOG_DATA);

  protected readonly saving = signal(false);
  protected readonly form = new FormGroup({
    date: new FormControl('', { nonNullable: true, validators: Validators.required }),
    finalValue: new FormControl<number | null>(null, [
      Validators.required,
      Validators.min(0),
      maxDecimals(3),
    ]),
    officialId: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, notBlank, Validators.maxLength(50)],
    }),
    startValue: new FormControl<number | null>(0, [
      Validators.required,
      Validators.min(0),
      maxDecimals(3),
    ]),
    calibratedUntil: new FormControl('', { nonNullable: true }),
  });

  protected message(field: 'date' | 'finalValue' | 'officialId') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    this.saving.set(true);
    try {
      const saved = await this.api.invoke(replaceMeter, {
        propertyId: this.meter.propertyId,
        meterId: this.meter.id,
        body: {
          date: v.date,
          finalValue: v.finalValue!,
          officialId: v.officialId.trim(),
          startValue: v.startValue!,
          ...(v.calibratedUntil ? { calibratedUntil: v.calibratedUntil } : {}),
          version: this.meter.version,
        },
      });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}
