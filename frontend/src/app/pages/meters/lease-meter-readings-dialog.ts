import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormArray, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  LeaseResponse,
  MeterResponse,
  ReadingResponse,
  recordLeaseMeterReadings,
} from '../../api';
import { formatDecimal } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { maxDecimals, validationMessage } from '../../core/forms/validation-messages';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { Notice } from '../../core/layout/notice';

export interface LeaseMeterReadingsData {
  readonly lease: LeaseResponse;
  readonly meters: readonly MeterResponse[];
}

type MoveReason = 'MOVE_IN' | 'MOVE_OUT';

/**
 * Readings of all meters of the leased units on move-in or move-out (requirement 013). Meters left empty are not
 * read.
 */
@Component({
  selector: 'ot-lease-meter-readings-dialog',
  imports: [
    Notice,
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
    <ng-container *transloco="let t; currentLang as lang">
      <h2 mat-dialog-title>{{ t('meters.lease.title') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('meters.readings.reason') }}</mat-label>
              <mat-select formControlName="reason" data-testid="lease-readings-reason">
                <mat-option value="MOVE_IN">{{ t('meters.reasons.MOVE_IN') }}</mat-option>
                <mat-option value="MOVE_OUT" data-testid="lease-readings-reason-MOVE_OUT">
                  {{ t('meters.reasons.MOVE_OUT') }}
                </mat-option>
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('meters.readings.date') }}</mat-label>
              <input
                [matDatepicker]="pickerReadingdate"
                matInput
                formControlName="readingDate"
                data-testid="lease-readings-date"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerReadingdate" />
              <mat-datepicker #pickerReadingdate />
              @if (message(form.controls.readingDate); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('meters.readings.reader') }}</mat-label>
              <input matInput formControlName="reader" />
            </mat-form-field>
          </div>
          <h3>{{ t('meters.lease.values') }}</h3>
          @for (meter of data.meters; track meter.id; let i = $index) {
            <mat-form-field>
              <mat-label>
                {{ t('meters.types.' + meter.type) }} · {{ meter.place }} · {{ meter.officialId }}
              </mat-label>
              <input
                matInput
                type="number"
                min="0"
                step="0.001"
                [formControl]="values.at(i)"
                [attr.data-testid]="'lease-reading-' + meter.officialId"
              />
              <span matTextSuffix>{{ t('meters.units.' + meter.measurementUnit) }}</span>
              @if (meter.lastReadingDate) {
                <mat-hint>
                  {{
                    t('meters.lease.last', {
                      value: formatDecimal(meter.lastReadingValue, lang, 3),
                    })
                  }}
                </mat-hint>
              }
              @if (message(values.at(i)); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          }
          @if (noValues()) {
            <ot-notice tone="error" role="alert">{{ t('meters.lease.noValues') }}</ot-notice>
          }
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            data-testid="lease-readings-save"
            [disabled]="saving()"
          >
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class LeaseMeterReadingsDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<LeaseMeterReadingsDialog, ReadingResponse[] | 'reload'>>(MatDialogRef);
  protected readonly data = inject<LeaseMeterReadingsData>(MAT_DIALOG_DATA);

  protected readonly saving = signal(false);
  protected readonly noValues = signal(false);
  protected readonly formatDecimal = formatDecimal;
  protected readonly values = new FormArray(
    this.data.meters.map(
      () => new FormControl<number | null>(null, [Validators.min(0), maxDecimals(3)]),
    ),
  );
  protected readonly form = new FormGroup({
    reason: new FormControl<MoveReason>(this.initialReason(), { nonNullable: true }),
    readingDate: new FormControl(this.dateFor(this.initialReason()), {
      nonNullable: true,
      validators: Validators.required,
    }),
    reader: new FormControl('', { nonNullable: true, validators: Validators.maxLength(200) }),
    values: this.values,
  });

  constructor() {
    this.form.controls.reason.valueChanges.subscribe((reason) => {
      if (!this.form.controls.readingDate.dirty) {
        this.form.controls.readingDate.setValue(this.dateFor(reason));
      }
    });
  }

  protected message(control: FormControl) {
    return validationMessage(control.errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const readings = this.data.meters
      .map((meter, i) => ({ meterId: meter.id, value: v.values[i] }))
      .filter((r): r is { meterId: number; value: number } => r.value !== null);
    this.noValues.set(readings.length === 0);
    if (!readings.length) {
      return;
    }
    this.saving.set(true);
    try {
      const saved = await this.api.invoke(recordLeaseMeterReadings, {
        leaseId: this.data.lease.id,
        body: {
          readingDate: v.readingDate,
          reason: v.reason,
          ...(v.reader.trim() ? { reader: v.reader.trim() } : {}),
          readings,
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

  /** Move-out once the lease has an end date, otherwise move-in. */
  private initialReason(): MoveReason {
    return this.data.lease.endDate ? 'MOVE_OUT' : 'MOVE_IN';
  }

  private dateFor(reason: MoveReason): string {
    return (reason === 'MOVE_OUT' ? this.data.lease.endDate : this.data.lease.startDate) ?? '';
  }
}
