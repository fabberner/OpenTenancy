import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, MeterRequest, MeterResponse, createMeter, updateMeter } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { notBlank, validationMessage } from '../../core/forms/validation-messages';
import { MEASUREMENT_UNITS, METER_TYPES, MeasurementUnit, MeterPlace, MeterType } from './meters';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

export interface MeterDialogData {
  readonly propertyId: number;
  readonly places: readonly MeterPlace[];
  readonly meter?: MeterResponse;
}

/** Usual unit of measure per meter type. */
const DEFAULT_UNIT: Record<MeterType, MeasurementUnit> = {
  WATER: 'M3',
  COLD_WATER: 'M3',
  HOT_WATER: 'M3',
  ELECTRICITY: 'KWH',
  GAS: 'KWH',
  HEATING: 'KWH',
  HEAT_COST_ALLOCATOR: 'UNITS',
};

/** Add or change a meter of a building or unit (requirement 013). */
@Component({
  selector: 'ot-meter-dialog',
  imports: [
    DATE_PICKER,
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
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
      <h2 mat-dialog-title>{{ t(data.meter ? 'meters.editTitle' : 'meters.createTitle') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('meters.fields.place') }}</mat-label>
              <mat-select formControlName="place" data-testid="meter-place">
                @for (p of data.places; track p.value) {
                  <mat-option [value]="p.value">{{ p.label }}</mat-option>
                }
              </mat-select>
              @if (message('place'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('meters.fields.officialId') }}</mat-label>
              <input matInput formControlName="officialId" data-testid="meter-official-id" />
              @if (message('officialId'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('meters.fields.type') }}</mat-label>
              <mat-select formControlName="type" data-testid="meter-type">
                @for (type of types; track type) {
                  <mat-option [value]="type" [attr.data-testid]="'meter-type-' + type">
                    {{ t('meters.types.' + type) }}
                  </mat-option>
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('meters.fields.measurementUnit') }}</mat-label>
              <mat-select formControlName="measurementUnit">
                @for (u of units; track u) {
                  <mat-option [value]="u">{{ t('meters.units.' + u) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          </div>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('meters.fields.installationDate') }}</mat-label>
              <input
                [matDatepicker]="pickerInstallationdate"
                matInput
                formControlName="installationDate"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerInstallationdate" />
              <mat-datepicker #pickerInstallationdate />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('meters.fields.calibratedUntil') }}</mat-label>
              <input
                [matDatepicker]="pickerCalibrateduntil"
                matInput
                formControlName="calibratedUntil"
                data-testid="meter-calibrated-until"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerCalibrateduntil" />
              <mat-datepicker #pickerCalibrateduntil />
            </mat-form-field>
          </div>
          <mat-checkbox formControlName="readByService" data-testid="meter-read-by-service">
            {{ t('meters.fields.readByService') }}
          </mat-checkbox>
          <p class="hint">{{ t('meters.readByServiceHint') }}</p>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" data-testid="meter-save" [disabled]="saving()">
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class MeterDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<MeterDialog, MeterResponse | 'reload'>>(MatDialogRef);
  protected readonly data = inject<MeterDialogData>(MAT_DIALOG_DATA);

  protected readonly types = METER_TYPES;
  protected readonly units = MEASUREMENT_UNITS;
  protected readonly saving = signal(false);
  protected readonly form = new FormGroup({
    place: new FormControl<string | null>(this.initialPlace(), Validators.required),
    officialId: new FormControl(this.data.meter?.officialId ?? '', {
      nonNullable: true,
      validators: [Validators.required, notBlank, Validators.maxLength(50)],
    }),
    type: new FormControl<MeterType>(this.data.meter?.type ?? 'COLD_WATER', { nonNullable: true }),
    measurementUnit: new FormControl<MeasurementUnit>(this.data.meter?.measurementUnit ?? 'M3', {
      nonNullable: true,
    }),
    installationDate: new FormControl(this.data.meter?.installationDate ?? '', {
      nonNullable: true,
    }),
    calibratedUntil: new FormControl(this.data.meter?.calibratedUntil ?? '', { nonNullable: true }),
    readByService: new FormControl(this.data.meter?.readByService ?? false, { nonNullable: true }),
  });

  constructor() {
    this.form.controls.type.valueChanges.subscribe((type) => {
      if (!this.form.controls.measurementUnit.dirty) {
        this.form.controls.measurementUnit.setValue(DEFAULT_UNIT[type]);
      }
    });
  }

  protected message(field: 'place' | 'officialId') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const id = Number(v.place!.slice(1));
    const body: MeterRequest = {
      ...(v.place!.startsWith('b') ? { buildingId: id } : { unitId: id }),
      officialId: v.officialId.trim(),
      type: v.type,
      measurementUnit: v.measurementUnit,
      ...(v.installationDate ? { installationDate: v.installationDate } : {}),
      ...(v.calibratedUntil ? { calibratedUntil: v.calibratedUntil } : {}),
      readByService: v.readByService,
    };
    this.saving.set(true);
    try {
      const { propertyId, meter } = this.data;
      const saved = meter
        ? await this.api.invoke(updateMeter, {
            propertyId,
            meterId: meter.id,
            body: { ...body, version: meter.version },
          })
        : await this.api.invoke(createMeter, { propertyId, body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }

  private initialPlace(): string | null {
    const meter = this.data.meter;
    if (meter?.unitId) {
      return `u${meter.unitId}`;
    }
    return meter?.buildingId ? `b${meter.buildingId}` : null;
  }
}
