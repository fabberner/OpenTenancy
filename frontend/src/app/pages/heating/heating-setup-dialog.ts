import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  HeatingSetupRequest,
  HeatingSetupResponse,
  createHeatingSetup,
  updateHeatingSetup,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { Jurisdiction, germanLaw } from '../../core/jurisdiction/jurisdiction';

export type HeatingSystem = HeatingSetupResponse['system'];
export type Fuel = HeatingSetupResponse['fuel'];
export const HEATING_SYSTEMS: readonly HeatingSystem[] = ['COMBINED', 'HEATING', 'HOT_WATER'];
export const FUELS: readonly Fuel[] = ['GAS', 'OIL', 'PELLETS', 'ELECTRICITY', 'DISTRICT_HEATING'];
export const HEATING_METER_TYPES = ['HEAT_COST_ALLOCATOR', 'HEATING'] as const;

export interface HeatingSetupDialogData {
  readonly propertyId: number;
  /** Heat meters of the buildings, for the hot water preparation. */
  readonly heatMeters: readonly { id: number; label: string }[];
  readonly setup?: HeatingSetupResponse;
  /** Of the property: 50–70 % in Germany, 0–100 % elsewhere (requirement 064). */
  readonly jurisdiction?: Jurisdiction;
}

/** The central heating of a property per HeizkostenV from a date (requirement 028, decisions 96–98). */
@Component({
  selector: 'ot-heating-setup-dialog',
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
      <h2 mat-dialog-title>{{ t(data.setup ? 'heating.editTitle' : 'heating.createTitle') }}</h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('heating.validFrom') }}</mat-label>
              <input
                [matDatepicker]="pickerValidfrom"
                matInput
                formControlName="validFrom"
                data-testid="heating-valid-from"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerValidfrom" />
              <mat-datepicker #pickerValidfrom />
              @if (message('validFrom'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('heating.system') }}</mat-label>
              <mat-select formControlName="system" data-testid="heating-system">
                @for (s of systems; track s) {
                  <mat-option [value]="s">{{ t('heating.systems.' + s) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          </div>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('heating.fuel') }}</mat-label>
              <mat-select formControlName="fuel" data-testid="heating-fuel">
                @for (f of fuels; track f) {
                  <mat-option [value]="f">{{ t('heating.fuels.' + f) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('heating.meterType') }}</mat-label>
              <mat-select formControlName="heatingMeterType">
                @for (m of meterTypes; track m) {
                  <mat-option [value]="m">{{ t('heating.meterTypes.' + m) }}</mat-option>
                }
              </mat-select>
            </mat-form-field>
          </div>
          <div class="row">
            @if (system() !== 'HOT_WATER') {
              <mat-form-field>
                <mat-label>{{ t('heating.heatingPercent') }}</mat-label>
                <input
                  matInput
                  type="number"
                  [min]="minShare"
                  [max]="maxShare"
                  formControlName="heatingPercent"
                  data-testid="heating-percent"
                />
                <mat-hint>{{
                  t(german ? 'heating.percentHint' : 'heating.percentHintFramework')
                }}</mat-hint>
                @if (message('heatingPercent'); as m) {
                  <mat-error>{{ t(m.key, m.params) }}</mat-error>
                }
              </mat-form-field>
            }
            @if (system() !== 'HEATING') {
              <mat-form-field>
                <mat-label>{{ t('heating.hotWaterPercent') }}</mat-label>
                <input
                  matInput
                  type="number"
                  [min]="minShare"
                  [max]="maxShare"
                  formControlName="hotWaterPercent"
                />
                <mat-hint>{{
                  t(german ? 'heating.percentHint' : 'heating.percentHintFramework')
                }}</mat-hint>
                @if (message('hotWaterPercent'); as m) {
                  <mat-error>{{ t(m.key, m.params) }}</mat-error>
                }
              </mat-form-field>
            }
          </div>
          @if (system() === 'COMBINED') {
            <mat-form-field>
              <mat-label>{{ t('heating.heatMeter') }}</mat-label>
              <mat-select formControlName="hotWaterHeatMeterId" data-testid="heating-heat-meter">
                <mat-option [value]="null">{{ t('heating.noHeatMeter') }}</mat-option>
                @for (m of data.heatMeters; track m.id) {
                  <mat-option [value]="m.id">{{ m.label }}</mat-option>
                }
              </mat-select>
              <mat-hint>{{ t('heating.heatMeterHint') }}</mat-hint>
            </mat-form-field>
          }
          @if (fuel() === 'OIL' || fuel() === 'PELLETS') {
            <mat-form-field>
              <mat-label>{{ t('heating.energyPerUnit.' + fuel()) }}</mat-label>
              <input
                matInput
                type="number"
                min="0"
                step="0.001"
                formControlName="fuelEnergyKwhPerUnit"
              />
              <mat-hint>{{ t('heating.energyPerUnitHint') }}</mat-hint>
            </mat-form-field>
          }
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" data-testid="heating-save" [disabled]="saving()">
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class HeatingSetupDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<HeatingSetupDialog, HeatingSetupResponse | 'reload'>>(MatDialogRef);
  protected readonly data = inject<HeatingSetupDialogData>(MAT_DIALOG_DATA);

  protected readonly systems = HEATING_SYSTEMS;
  protected readonly fuels = FUELS;
  protected readonly meterTypes = HEATING_METER_TYPES;
  protected readonly saving = signal(false);
  /** HeizkostenV limits in Germany, any share elsewhere (decision 201). */
  protected readonly german = germanLaw(this.data.jurisdiction);
  protected readonly minShare = this.german ? 50 : 0;
  protected readonly maxShare = this.german ? 70 : 100;
  private readonly share = [Validators.min(this.minShare), Validators.max(this.maxShare)];
  protected readonly form = new FormGroup({
    validFrom: new FormControl(this.data.setup?.validFrom ?? `${new Date().getFullYear()}-01-01`, {
      nonNullable: true,
      validators: Validators.required,
    }),
    system: new FormControl<HeatingSystem>(this.data.setup?.system ?? 'COMBINED', {
      nonNullable: true,
    }),
    fuel: new FormControl<Fuel>(this.data.setup?.fuel ?? 'GAS', { nonNullable: true }),
    heatingMeterType: new FormControl<HeatingSetupRequest['heatingMeterType']>(
      (this.data.setup?.heatingMeterType as HeatingSetupRequest['heatingMeterType']) ??
        'HEAT_COST_ALLOCATOR',
      { nonNullable: true },
    ),
    heatingPercent: new FormControl<number | null>(
      this.data.setup?.heatingPercent ?? 70,
      this.share,
    ),
    hotWaterPercent: new FormControl<number | null>(
      this.data.setup?.hotWaterPercent ?? 70,
      this.share,
    ),
    hotWaterHeatMeterId: new FormControl<number | null>(
      this.data.setup?.hotWaterHeatMeterId ?? null,
    ),
    fuelEnergyKwhPerUnit: new FormControl<number | null>(
      this.data.setup?.fuelEnergyKwhPerUnit ?? null,
    ),
  });
  protected readonly system = toSignal(this.form.controls.system.valueChanges, {
    initialValue: this.form.controls.system.value,
  });
  protected readonly fuel = toSignal(this.form.controls.fuel.valueChanges, {
    initialValue: this.form.controls.fuel.value,
  });

  protected message(field: 'validFrom' | 'heatingPercent' | 'hotWaterPercent') {
    const control = this.form.controls[field];
    return control.touched ? validationMessage(control.errors) : null;
  }

  protected async save(): Promise<void> {
    const v = this.form.getRawValue();
    if (v.system !== 'HOT_WATER' && v.heatingPercent === null) {
      this.form.controls.heatingPercent.setErrors({ required: true });
    }
    if (v.system !== 'HEATING' && v.hotWaterPercent === null) {
      this.form.controls.hotWaterPercent.setErrors({ required: true });
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const body: HeatingSetupRequest = {
      validFrom: v.validFrom,
      system: v.system,
      fuel: v.fuel,
      heatingMeterType: v.heatingMeterType,
      ...(v.system !== 'HOT_WATER' ? { heatingPercent: v.heatingPercent! } : {}),
      ...(v.system !== 'HEATING' ? { hotWaterPercent: v.hotWaterPercent! } : {}),
      ...(v.system === 'COMBINED' && v.hotWaterHeatMeterId !== null
        ? { hotWaterHeatMeterId: v.hotWaterHeatMeterId }
        : {}),
      ...(v.fuelEnergyKwhPerUnit !== null ? { fuelEnergyKwhPerUnit: v.fuelEnergyKwhPerUnit } : {}),
    };
    this.saving.set(true);
    try {
      const setup = this.data.setup;
      const saved = setup
        ? await this.api.invoke(updateHeatingSetup, {
            id: setup.id,
            body: { ...body, version: setup.version },
          })
        : await this.api.invoke(createHeatingSetup, { propertyId: this.data.propertyId, body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}
