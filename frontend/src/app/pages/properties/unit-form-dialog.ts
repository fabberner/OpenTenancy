import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, UnitRequest, UnitResponse, createUnit, updateUnit } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import {
  halfSteps,
  maxDecimals,
  notBlank,
  validationMessage,
} from '../../core/forms/validation-messages';
import {
  UNIT_TYPES,
  UnitType,
  canBeSubsidized,
  hasLivingDetails,
  requiresArea,
} from './unit-types';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { Jurisdiction, germanLaw } from '../../core/jurisdiction/jurisdiction';

export interface UnitFormData {
  readonly propertyId: number;
  /** Buildings of the property; the unit belongs to one of them. */
  readonly buildings: readonly { readonly id: number; readonly name: string }[];
  /** The unit to edit; absent for a new one. */
  readonly unit?: UnitResponse;
  /** Of the property: subsidized housing (WBS) is German law (requirement 064). */
  readonly jurisdiction?: Jurisdiction;
}

/** Result of the dialog: the saved unit, or 'reload' after a conflict. */
export type UnitFormResult = UnitResponse | 'reload' | undefined;

const MAX_AREA = 99_999_999.99;

/** Create or edit a unit (requirement 002); the fields depend on the type. */
@Component({
  selector: 'ot-unit-form-dialog',
  imports: [
    DATE_PICKER,
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    MatSelectModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './unit-form-dialog.html',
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
    .row > * {
      flex: 1 1 9rem;
    }
    .checks {
      display: flex;
      gap: var(--ot-space-4);
      flex-wrap: wrap;
      margin-bottom: var(--ot-space-2);
    }
  `,
})
export class UnitFormDialog {
  protected readonly germanLaw = germanLaw;
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef = inject<MatDialogRef<UnitFormDialog, UnitFormResult>>(MatDialogRef);
  protected readonly data = inject<UnitFormData>(MAT_DIALOG_DATA);

  protected readonly unitTypes = UNIT_TYPES;
  protected readonly saving = signal(false);
  private readonly unit = this.data.unit;

  protected readonly form = new FormGroup({
    type: new FormControl<UnitType>(this.unit?.type ?? 'APARTMENT', { nonNullable: true }),
    name: new FormControl(this.unit?.name ?? '', {
      nonNullable: true,
      validators: [Validators.required, notBlank, Validators.maxLength(100)],
    }),
    buildingId: new FormControl<number | null>(
      this.unit?.buildingId ??
        (this.data.buildings.length === 1 ? this.data.buildings[0].id : null),
      [Validators.required],
    ),
    floor: new FormControl(this.unit?.floor ?? '', {
      nonNullable: true,
      validators: [Validators.maxLength(50)],
    }),
    areaSqm: new FormControl<number | null>(this.unit?.areaSqm ?? null, [
      Validators.min(0.01),
      Validators.max(MAX_AREA),
      maxDecimals(2),
    ]),
    numberOfRooms: new FormControl<number | null>(this.unit?.numberOfRooms ?? null, [
      Validators.min(0.5),
      Validators.max(99.5),
      halfSteps,
    ]),
    numberOfBathrooms: new FormControl<number | null>(this.unit?.numberOfBathrooms ?? null, [
      Validators.min(0),
      Validators.max(20),
    ]),
    numberOfBalconies: new FormControl<number | null>(this.unit?.numberOfBalconies ?? null, [
      Validators.min(0),
      Validators.max(20),
    ]),
    numberOfFloors: new FormControl<number | null>(this.unit?.numberOfFloors ?? null, [
      Validators.min(1),
      Validators.max(10),
    ]),
    hasGarden: new FormControl(this.unit?.hasGarden ?? false, { nonNullable: true }),
    hasKitchenRoom: new FormControl(this.unit?.hasKitchenRoom ?? false, { nonNullable: true }),
    hasBuiltInKitchen: new FormControl(this.unit?.hasBuiltInKitchen ?? false, {
      nonNullable: true,
    }),
    yearOfLastRenovation: new FormControl<number | null>(this.unit?.yearOfLastRenovation ?? null, [
      Validators.min(1800),
      Validators.max(new Date().getFullYear()),
    ]),
    subsidizedHousing: new FormControl(this.unit?.subsidizedHousing ?? false, {
      nonNullable: true,
    }),
    subsidyBindingUntil: new FormControl(this.unit?.subsidyBindingUntil ?? '', {
      nonNullable: true,
    }),
    description: new FormControl(this.unit?.description ?? '', {
      nonNullable: true,
      validators: [Validators.maxLength(2000)],
    }),
    heatedAreaSqm: new FormControl<number | null>(this.unit?.heatedAreaSqm ?? null, [
      Validators.min(0.01),
      maxDecimals(2),
    ]),
  });

  private static readonly LIVING_DETAILS = [
    'numberOfRooms',
    'numberOfBathrooms',
    'numberOfBalconies',
    'numberOfFloors',
    'hasGarden',
    'hasKitchenRoom',
    'hasBuiltInKitchen',
    'yearOfLastRenovation',
  ] as const;

  protected readonly type = toSignal(this.form.controls.type.valueChanges, {
    initialValue: this.form.controls.type.value,
  });
  protected readonly subsidized = toSignal(this.form.controls.subsidizedHousing.valueChanges, {
    initialValue: this.form.controls.subsidizedHousing.value,
  });
  protected readonly hasLivingDetails = hasLivingDetails;
  protected readonly canBeSubsidized = canBeSubsidized;

  constructor() {
    this.applyType(this.form.controls.type.value);
    this.applySubsidy(this.form.controls.subsidizedHousing.value);
    this.form.controls.type.valueChanges.subscribe((type) => this.applyType(type));
    this.form.controls.subsidizedHousing.valueChanges.subscribe((on) => this.applySubsidy(on));
  }

  protected message(field: keyof UnitFormDialog['form']['controls']) {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.saving.set(true);
    try {
      const { propertyId, unit } = this.data;
      const body = this.requestBody();
      const saved = unit
        ? await this.api.invoke(updateUnit, {
            propertyId,
            unitId: unit.id,
            body: { ...body, version: unit.version },
          })
        : await this.api.invoke(createUnit, { propertyId, body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }

  /** Only enabled (applicable) and non-empty values are sent. */
  private requestBody(): UnitRequest {
    const value = this.form.value;
    const text = (input: string | undefined) => input?.trim() || undefined;
    const body: UnitRequest = {
      type: this.form.controls.type.value,
      name: this.form.controls.name.value.trim(),
      buildingId: this.form.controls.buildingId.value!,
    };
    const optional: Partial<UnitRequest> = {
      floor: text(value.floor),
      areaSqm: value.areaSqm ?? undefined,
      numberOfRooms: value.numberOfRooms ?? undefined,
      numberOfBathrooms: value.numberOfBathrooms ?? undefined,
      numberOfBalconies: value.numberOfBalconies ?? undefined,
      numberOfFloors: value.numberOfFloors ?? undefined,
      hasGarden: value.hasGarden,
      hasKitchenRoom: value.hasKitchenRoom,
      hasBuiltInKitchen: value.hasBuiltInKitchen,
      yearOfLastRenovation: value.yearOfLastRenovation ?? undefined,
      subsidizedHousing: value.subsidizedHousing,
      subsidyBindingUntil: text(value.subsidyBindingUntil),
      description: text(value.description),
      heatedAreaSqm: value.heatedAreaSqm ?? undefined,
    };
    for (const [key, entry] of Object.entries(optional)) {
      if (entry !== undefined) {
        (body as unknown as Record<string, unknown>)[key] = entry;
      }
    }
    return body;
  }

  private applyType(type: UnitType): void {
    const area = this.form.controls.areaSqm;
    if (requiresArea(type)) {
      area.addValidators(Validators.required);
    } else {
      area.removeValidators(Validators.required);
    }
    area.updateValueAndValidity();

    for (const field of UnitFormDialog.LIVING_DETAILS) {
      const control = this.form.controls[field];
      if (hasLivingDetails(type)) {
        control.enable();
      } else {
        control.disable();
      }
    }
    const subsidized = this.form.controls.subsidizedHousing;
    if (canBeSubsidized(type)) {
      subsidized.enable();
    } else {
      subsidized.disable();
    }
    this.applySubsidy(subsidized.enabled && subsidized.value);
  }

  private applySubsidy(on: boolean): void {
    const until = this.form.controls.subsidyBindingUntil;
    if (on && this.form.controls.subsidizedHousing.enabled) {
      until.enable();
      until.setValidators(Validators.required);
    } else {
      until.clearValidators();
      until.disable();
    }
    until.updateValueAndValidity();
  }
}
