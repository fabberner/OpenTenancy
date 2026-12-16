import { ChangeDetectionStrategy, Component, inject, resource, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  MeterResponse,
  ReadingResponse,
  attachMeterReadingPhoto,
  createMeterReading,
  deleteMeterReading,
  listMeterReadings,
} from '../../api';
import { formatDate, formatDecimal } from '../../core/format';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { maxDecimals, validationMessage } from '../../core/forms/validation-messages';
import { READING_REASONS, ReadingReason } from './meters';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

export interface MeterReadingsDialogData {
  readonly meter: MeterResponse;
  /** Users who may record readings (and the property is not archived). */
  readonly canRecord: boolean;
  /** The date to fill in, e.g. of a reading missing for a utility statement (requirement 213); default today. */
  readonly readingDate?: string;
}

function today(): string {
  const now = new Date();
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

/** Readings of a meter, newest first, and a form for a new one (requirement 013). */
@Component({
  selector: 'ot-meter-readings-dialog',
  imports: [
    DATE_PICKER,
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatTableModule,
    MatTooltipModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrls: ['../leases/lease-dialogs.scss', '../properties/property-detail-page.scss'],
  template: `
    <ng-container *transloco="let t; currentLang as lang">
      <h2 mat-dialog-title>
        {{ t('meters.readings.title', { id: data.meter.officialId, place: data.meter.place }) }}
      </h2>
      <mat-dialog-content class="content">
        @if (data.canRecord && !data.meter.removedDate) {
          <form [formGroup]="form" (ngSubmit)="save()" class="reading-form">
            <div class="row">
              <mat-form-field>
                <mat-label>{{ t('meters.readings.date') }}</mat-label>
                <input
                  [matDatepicker]="pickerReadingdate"
                  matInput
                  formControlName="readingDate"
                  data-testid="reading-date"
                />
                <mat-datepicker-toggle matIconSuffix [for]="pickerReadingdate" />
                <mat-datepicker #pickerReadingdate />
                @if (message('readingDate'); as m) {
                  <mat-error>{{ t(m.key, m.params) }}</mat-error>
                }
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('meters.readings.value') }}</mat-label>
                <input
                  matInput
                  type="number"
                  min="0"
                  step="0.001"
                  formControlName="value"
                  data-testid="reading-value"
                />
                <span matTextSuffix>{{ t('meters.units.' + data.meter.measurementUnit) }}</span>
                @if (message('value'); as m) {
                  <mat-error data-testid="reading-value-error">{{ t(m.key, m.params) }}</mat-error>
                }
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('meters.readings.reason') }}</mat-label>
                <mat-select formControlName="reason" data-testid="reading-reason">
                  @for (r of reasons; track r) {
                    <mat-option [value]="r">{{ t('meters.reasons.' + r) }}</mat-option>
                  }
                </mat-select>
              </mat-form-field>
            </div>
            <div class="row">
              <mat-form-field>
                <mat-label>{{ t('meters.readings.reader') }}</mat-label>
                <input matInput formControlName="reader" />
              </mat-form-field>
              <mat-form-field>
                <mat-label>{{ t('meters.readings.comment') }}</mat-label>
                <input matInput formControlName="comment" data-testid="reading-comment" />
                @if (message('comment'); as m) {
                  <mat-error>{{ t(m.key, m.params) }}</mat-error>
                }
              </mat-form-field>
            </div>
            <div class="row">
              <mat-checkbox formControlName="estimated" data-testid="reading-estimated">
                {{ t('meters.readings.estimated') }}
              </mat-checkbox>
              @if (estimated()) {
                <mat-form-field>
                  <mat-label>{{ t('meters.readings.estimateReason') }}</mat-label>
                  <input
                    matInput
                    formControlName="estimateReason"
                    data-testid="reading-estimate-reason"
                  />
                  <mat-hint>{{ t('meters.readings.estimateHint') }}</mat-hint>
                  @if (message('estimateReason'); as m) {
                    <mat-error>{{ t(m.key, m.params) }}</mat-error>
                  }
                </mat-form-field>
              }
            </div>
            <div class="row photo">
              <input
                #photo
                hidden
                type="file"
                accept=".jpg,.jpeg,.png,.pdf"
                (change)="file.set(photo.files?.[0] ?? null)"
              />
              <button matButton type="button" (click)="photo.click()">
                <mat-icon>photo_camera</mat-icon>
                {{ t('meters.readings.photo') }}
              </button>
              <span class="hint">{{ file()?.name }}</span>
              <span class="spacer"></span>
              <button
                matButton="filled"
                type="submit"
                data-testid="reading-save"
                [disabled]="saving()"
              >
                {{ t('meters.readings.add') }}
              </button>
            </div>
          </form>
        }
        <table
          mat-table
          class="table"
          [dataSource]="readings.hasValue() ? readings.value() : []"
          data-testid="reading-table"
        >
          <ng-container matColumnDef="date">
            <th mat-header-cell *matHeaderCellDef>{{ t('meters.readings.date') }}</th>
            <td mat-cell *matCellDef="let r">{{ formatDate(r.readingDate, lang) }}</td>
          </ng-container>
          <ng-container matColumnDef="value">
            <th mat-header-cell *matHeaderCellDef class="number">
              {{ t('meters.readings.value') }}
            </th>
            <td mat-cell *matCellDef="let r" class="number">
              {{ formatDecimal(r.value, lang, 3) }}
            </td>
          </ng-container>
          <ng-container matColumnDef="reason">
            <th mat-header-cell *matHeaderCellDef>{{ t('meters.readings.reason') }}</th>
            <td mat-cell *matCellDef="let r">
              {{ t('meters.reasons.' + r.reason) }}
              @if (r.readerType !== 'STAFF') {
                <div class="hint" [attr.data-testid]="'reading-reader-type-' + r.id">
                  {{ t('meters.readerTypes.' + r.readerType) }}
                </div>
              }
              @if (r.comment) {
                <div class="hint">{{ r.comment }}</div>
              }
              @if (r.estimated) {
                <div class="hint" data-testid="reading-estimated-hint">
                  {{ t('meters.readings.estimatedShort') }}: {{ r.estimateReason }}
                </div>
              }
            </td>
          </ng-container>
          <ng-container matColumnDef="actions">
            <th mat-header-cell *matHeaderCellDef></th>
            <td mat-cell *matCellDef="let r" class="row-actions">
              @if (r.documentId) {
                <mat-icon [matTooltip]="t('meters.readings.hasPhoto')">photo</mat-icon>
              }
              @if (data.canRecord && r.reason !== 'METER_REPLACEMENT') {
                <button
                  matIconButton
                  type="button"
                  [attr.data-testid]="'reading-delete-' + r.id"
                  [attr.aria-label]="t('common.delete')"
                  [matTooltip]="t('common.delete')"
                  [disabled]="saving()"
                  (click)="remove(r)"
                >
                  <mat-icon>delete</mat-icon>
                </button>
              }
            </td>
          </ng-container>
          <tr mat-header-row *matHeaderRowDef="columns"></tr>
          <tr mat-row *matRowDef="let r; columns: columns"></tr>
          <tr class="mat-row" *matNoDataRow>
            <td class="mat-cell empty" [attr.colspan]="columns.length">
              {{ t('meters.readings.empty') }}
            </td>
          </tr>
        </table>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button matButton type="button" data-testid="readings-close" (click)="close()">
          {{ t('meters.readings.close') }}
        </button>
      </mat-dialog-actions>
    </ng-container>
  `,
  styles: `
    .photo {
      align-items: center;
    }
    .reading-form {
      margin-bottom: var(--ot-space-4);
    }
  `,
})
export class MeterReadingsDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef = inject<MatDialogRef<MeterReadingsDialog, boolean>>(MatDialogRef);
  protected readonly data = inject<MeterReadingsDialogData>(MAT_DIALOG_DATA);

  protected readonly readings = resource({
    loader: () => this.api.invoke(listMeterReadings, { meterId: this.data.meter.id }),
  });
  protected readonly reasons = READING_REASONS;
  protected readonly columns = ['date', 'value', 'reason', 'actions'];
  protected readonly saving = signal(false);
  protected readonly file = signal<File | null>(null);
  /** Whether a reading was added or deleted, so the meter list is reloaded. */
  private changed = false;
  protected readonly formatDate = formatDate;
  protected readonly formatDecimal = formatDecimal;

  protected readonly form = new FormGroup({
    readingDate: new FormControl(this.data.readingDate ?? today(), {
      nonNullable: true,
      validators: Validators.required,
    }),
    value: new FormControl<number | null>(null, [
      Validators.required,
      Validators.min(0),
      maxDecimals(3),
    ]),
    reason: new FormControl<ReadingReason>('REGULAR', { nonNullable: true }),
    reader: new FormControl('', { nonNullable: true, validators: Validators.maxLength(200) }),
    comment: new FormControl('', { nonNullable: true, validators: Validators.maxLength(1000) }),
    estimated: new FormControl(false, { nonNullable: true }),
    estimateReason: new FormControl('', {
      nonNullable: true,
      validators: Validators.maxLength(500),
    }),
  });
  /** Estimated for a failed device (§ 9a HeizkostenV, requirement 028). */
  protected readonly estimated = toSignal(this.form.controls.estimated.valueChanges, {
    initialValue: false,
  });
  private readonly reason = toSignal(this.form.controls.reason.valueChanges, {
    initialValue: this.form.controls.reason.value,
  });

  protected message(field: 'readingDate' | 'value' | 'comment' | 'estimateReason') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    const v = this.form.getRawValue();
    if (this.reason() === 'SPECIAL' && !v.comment.trim()) {
      this.form.controls.comment.setErrors({ required: true });
    }
    if (v.estimated && !v.estimateReason.trim()) {
      this.form.controls.estimateReason.setErrors({ required: true });
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.saving.set(true);
    try {
      const meterId = this.data.meter.id;
      const reading = await this.api.invoke(createMeterReading, {
        meterId,
        body: {
          readingDate: v.readingDate,
          value: v.value!,
          reason: v.reason,
          ...(v.reader.trim() ? { reader: v.reader.trim() } : {}),
          ...(v.comment.trim() ? { comment: v.comment.trim() } : {}),
          ...(v.estimated ? { estimated: true, estimateReason: v.estimateReason.trim() } : {}),
        },
      });
      const photo = this.file();
      if (photo) {
        await this.api.invoke(attachMeterReadingPhoto, {
          meterId,
          readingId: reading.id,
          body: { file: photo },
        });
      }
      this.feedback.saved();
      this.changed = true;
      this.file.set(null);
      this.form.reset({
        readingDate: today(),
        value: null,
        reason: 'REGULAR',
        reader: '',
        comment: '',
        estimated: false,
        estimateReason: '',
      });
      this.readings.reload();
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.readings.reload());
    } finally {
      this.saving.set(false);
    }
  }

  protected async remove(reading: ReadingResponse): Promise<void> {
    this.saving.set(true);
    try {
      await this.api.invoke(deleteMeterReading, {
        meterId: this.data.meter.id,
        readingId: reading.id,
        version: reading.version,
      });
      this.changed = true;
      this.readings.reload();
    } catch (error) {
      this.feedback.failed(error, undefined, () => this.readings.reload());
    } finally {
      this.saving.set(false);
    }
  }

  protected close(): void {
    this.dialogRef.close(this.changed);
  }
}
