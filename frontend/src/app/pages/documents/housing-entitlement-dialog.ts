import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, HousingEntitlementResponse, saveHousingEntitlement } from '../../api';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { validationMessage } from '../../core/forms/validation-messages';

export interface HousingEntitlementData {
  readonly documentId: number;
  /** The details recorded so far; none for a new WBS. */
  readonly details: HousingEntitlementResponse | null;
}

/**
 * The details of a housing entitlement certificate (WBS) of a contact (requirement 047, decision 139): authority,
 * dates, household size, permitted size and type. Sensitive; only for users with access to personal data.
 */
@Component({
  selector: 'ot-housing-entitlement-dialog',
  imports: [
    DATE_PICKER,
    MatButtonModule,
    MatDialogModule,
    MatFormFieldModule,
    MatInputModule,
    ReactiveFormsModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <form [formGroup]="form" (ngSubmit)="save()">
        <h2 mat-dialog-title>{{ t('documents.wbs.title') }}</h2>
        <mat-dialog-content class="content">
          <p class="hint">{{ t('documents.wbs.hint') }}</p>
          <mat-form-field class="wide">
            <mat-label>{{ t('documents.wbs.issuingAuthority') }}</mat-label>
            <input matInput formControlName="issuingAuthority" data-testid="wbs-authority" />
          </mat-form-field>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('documents.wbs.issuedOn') }}</mat-label>
              <input
                matInput
                [matDatepicker]="pickerIssued"
                formControlName="issuedOn"
                data-testid="wbs-issued"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerIssued" />
              <mat-datepicker #pickerIssued />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('documents.wbs.validUntil') }}</mat-label>
              <input
                matInput
                [matDatepicker]="pickerValid"
                formControlName="validUntil"
                data-testid="wbs-valid"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerValid" />
              <mat-datepicker #pickerValid />
              @if (message('validUntil'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('documents.wbs.householdSize') }}</mat-label>
              <input
                matInput
                type="number"
                min="1"
                max="20"
                formControlName="householdSize"
                data-testid="wbs-household"
              />
              @if (message('householdSize'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('documents.wbs.maxRooms') }}</mat-label>
              <input
                matInput
                type="number"
                min="0.5"
                step="0.5"
                formControlName="maxRooms"
                data-testid="wbs-rooms"
              />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('documents.wbs.maxAreaSqm') }}</mat-label>
              <input
                matInput
                type="number"
                min="1"
                step="0.01"
                formControlName="maxAreaSqm"
                data-testid="wbs-area"
              />
            </mat-form-field>
          </div>
          <mat-form-field class="wide">
            <mat-label>{{ t('documents.wbs.type') }}</mat-label>
            <input matInput formControlName="type" data-testid="wbs-type" />
            <mat-hint>{{ t('documents.wbs.typeHint') }}</mat-hint>
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" data-testid="wbs-save" [disabled]="saving()">
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
  styles: `
    .content {
      display: flex;
      flex-direction: column;
    }
    .row {
      display: flex;
      flex-wrap: wrap;
      gap: 0 var(--ot-space-4);
    }
    .row > * {
      flex: 1 1 10rem;
    }
    .hint {
      color: var(--mat-sys-on-surface-variant);
    }
  `,
})
export class HousingEntitlementDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly ref = inject<MatDialogRef<HousingEntitlementDialog, boolean>>(MatDialogRef);
  protected readonly data = inject<HousingEntitlementData>(MAT_DIALOG_DATA);
  protected readonly saving = signal(false);

  private readonly details = this.data.details;
  protected readonly form = new FormGroup({
    issuingAuthority: new FormControl(this.details?.issuingAuthority ?? '', {
      nonNullable: true,
      validators: Validators.maxLength(200),
    }),
    issuedOn: new FormControl(this.details?.issuedOn ?? '', { nonNullable: true }),
    validUntil: new FormControl(this.details?.validUntil ?? '', {
      nonNullable: true,
      validators: Validators.required,
    }),
    householdSize: new FormControl<number | null>(this.details?.householdSize ?? null, [
      Validators.required,
      Validators.min(1),
      Validators.max(20),
    ]),
    maxRooms: new FormControl<number | null>(this.details?.maxRooms ?? null, Validators.min(0.5)),
    maxAreaSqm: new FormControl<number | null>(this.details?.maxAreaSqm ?? null, Validators.min(1)),
    type: new FormControl(this.details?.type ?? '', {
      nonNullable: true,
      validators: Validators.maxLength(100),
    }),
  });

  protected message(field: 'validUntil' | 'householdSize') {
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
      await this.api.invoke(saveHousingEntitlement, {
        id: this.data.documentId,
        body: {
          validUntil: v.validUntil,
          householdSize: v.householdSize!,
          ...(v.issuingAuthority.trim() ? { issuingAuthority: v.issuingAuthority.trim() } : {}),
          ...(v.issuedOn ? { issuedOn: v.issuedOn } : {}),
          ...(v.maxRooms ? { maxRooms: v.maxRooms } : {}),
          ...(v.maxAreaSqm ? { maxAreaSqm: v.maxAreaSqm } : {}),
          ...(v.type.trim() ? { type: v.type.trim() } : {}),
          ...(this.details ? { version: this.details.version } : {}),
        },
      });
      this.feedback.saved();
      this.ref.close(true);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.ref.close(true));
    } finally {
      this.saving.set(false);
    }
  }
}
