import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  ComponentRequest,
  ComponentResponse,
  createComponent,
  updateComponent,
} from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { notBlank, validationMessage, wholeNumber } from '../../core/forms/validation-messages';
import { MeterPlace } from '../meters/meters';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

type ComponentType = ComponentResponse['type'];

export interface ComponentDialogData {
  readonly propertyId: number;
  readonly places: readonly MeterPlace[];
  readonly component?: ComponentResponse;
}

const TYPES: readonly ComponentType[] = [
  'SMOKE_DETECTOR',
  'HEATING_SYSTEM',
  'ELEVATOR',
  'DOOR',
  'WINDOW',
  'INTERCOM',
  'KEY',
  'MAILBOX',
  'WASHING_MACHINE_SPACE',
  'OTHER',
];

/** Add or change a building component (requirement 017); its maintenance is planned as inspections (175). */
@Component({
  selector: 'ot-component-dialog',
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
        {{ t(data.component ? 'components.editTitle' : 'components.createTitle') }}
      </h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('components.fields.type') }}</mat-label>
              <mat-select formControlName="type" data-testid="component-type">
                @for (type of types; track type) {
                  <mat-option [value]="type" [attr.data-testid]="'component-type-' + type">
                    {{ t('components.types.' + type) }}
                  </mat-option>
                }
              </mat-select>
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('components.fields.name') }}</mat-label>
              <input matInput formControlName="name" data-testid="component-name" />
              @if (message('name'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('components.fields.place') }}</mat-label>
              <mat-select formControlName="place" data-testid="component-place">
                @for (p of data.places; track p.value) {
                  <mat-option [value]="p.value">{{ p.label }}</mat-option>
                }
              </mat-select>
              @if (message('place'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('components.fields.location') }}</mat-label>
              <input matInput formControlName="location" />
            </mat-form-field>
          </div>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('components.fields.yearOfInstallation') }}</mat-label>
              <input
                matInput
                type="number"
                min="1800"
                max="2200"
                formControlName="yearOfInstallation"
              />
              @if (message('yearOfInstallation'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('components.fields.warrantyUntil') }}</mat-label>
              <input
                [matDatepicker]="pickerWarrantyuntil"
                matInput
                formControlName="warrantyUntil"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerWarrantyuntil" />
              <mat-datepicker #pickerWarrantyuntil />
            </mat-form-field>
          </div>
          <mat-form-field>
            <mat-label>{{ t('components.fields.description') }}</mat-label>
            <textarea matInput rows="2" formControlName="description"></textarea>
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button
            matButton="filled"
            type="submit"
            data-testid="component-save"
            [disabled]="saving()"
          >
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class ComponentDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<ComponentDialog, ComponentResponse | 'reload'>>(MatDialogRef);
  protected readonly data = inject<ComponentDialogData>(MAT_DIALOG_DATA);

  protected readonly types = TYPES;
  protected readonly saving = signal(false);
  protected readonly form = new FormGroup({
    type: new FormControl<ComponentType>(this.data.component?.type ?? 'SMOKE_DETECTOR', {
      nonNullable: true,
    }),
    name: new FormControl(this.data.component?.name ?? '', {
      nonNullable: true,
      validators: [Validators.required, notBlank, Validators.maxLength(100)],
    }),
    place: new FormControl<string | null>(this.initialPlace(), Validators.required),
    location: new FormControl(this.data.component?.location ?? '', {
      nonNullable: true,
      validators: Validators.maxLength(200),
    }),
    yearOfInstallation: new FormControl<number | null>(
      this.data.component?.yearOfInstallation ?? null,
      [Validators.min(1800), Validators.max(2200), wholeNumber],
    ),
    warrantyUntil: new FormControl(this.data.component?.warrantyUntil ?? '', { nonNullable: true }),
    description: new FormControl(this.data.component?.description ?? '', {
      nonNullable: true,
      validators: Validators.maxLength(2000),
    }),
  });

  protected message(field: 'name' | 'place' | 'yearOfInstallation') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    const v = this.form.getRawValue();
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const id = Number(v.place!.slice(1));
    const body: ComponentRequest = {
      ...(v.place!.startsWith('b') ? { buildingId: id } : { unitId: id }),
      type: v.type,
      name: v.name.trim(),
      ...(v.location.trim() ? { location: v.location.trim() } : {}),
      ...(v.yearOfInstallation !== null ? { yearOfInstallation: v.yearOfInstallation } : {}),
      ...(v.warrantyUntil ? { warrantyUntil: v.warrantyUntil } : {}),
      ...(v.description.trim() ? { description: v.description.trim() } : {}),
    };
    this.saving.set(true);
    try {
      const { propertyId, component } = this.data;
      const saved = component
        ? await this.api.invoke(updateComponent, {
            propertyId,
            id: component.id,
            body: { ...body, version: component.version },
          })
        : await this.api.invoke(createComponent, { propertyId, body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }

  private initialPlace(): string | null {
    const c = this.data.component;
    if (c?.unitId) {
      return `u${c.unitId}`;
    }
    return c?.buildingId ? `b${c.buildingId}` : null;
  }
}
