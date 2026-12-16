import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, ChargeResponse, createCharge, updateCharge } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import {
  maxDecimals,
  notBlank,
  validPeriod,
  validationMessage,
} from '../../core/forms/validation-messages';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

export interface ManualChargeData {
  readonly leaseId: number;
  readonly charge?: ChargeResponse;
}

/** Record or change a manual charge of a lease, e.g. a key replacement (requirement 007). */
@Component({
  selector: 'ot-manual-charge-dialog',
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
      <h2 mat-dialog-title>
        {{ t(data.charge ? 'charges.manual.editTitle' : 'charges.manual.createTitle') }}
      </h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <mat-form-field>
            <mat-label>{{ t('charges.fields.description') }}</mat-label>
            <input matInput formControlName="description" data-testid="charge-description" />
            @if (message('description'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('charges.fields.amount') }}</mat-label>
              <input
                matInput
                type="number"
                step="0.01"
                formControlName="amount"
                data-testid="charge-amount"
              />
              <span matTextSuffix>€</span>
              @if (message('amount'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('charges.fields.dueDate') }}</mat-label>
              <input
                [matDatepicker]="pickerDuedate"
                matInput
                formControlName="dueDate"
                data-testid="charge-due"
              />
              <mat-datepicker-toggle matIconSuffix [for]="pickerDuedate" />
              <mat-datepicker #pickerDuedate />
              @if (message('dueDate'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('charges.fields.periodFrom') }}</mat-label>
              <input [matDatepicker]="pickerValidfrom" matInput formControlName="validFrom" />
              <mat-datepicker-toggle matIconSuffix [for]="pickerValidfrom" />
              <mat-datepicker #pickerValidfrom />
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('charges.fields.periodTo') }}</mat-label>
              <input [matDatepicker]="pickerValidto" matInput formControlName="validTo" />
              <mat-datepicker-toggle matIconSuffix [for]="pickerValidto" />
              <mat-datepicker #pickerValidto />
              @if (message('validTo'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
          </div>
          <p class="hint">{{ t('charges.manual.periodHint') }}</p>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" data-testid="charge-save" [disabled]="saving()">
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class ManualChargeDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<ManualChargeDialog, ChargeResponse | 'reload'>>(MatDialogRef);
  protected readonly data = inject<ManualChargeData>(MAT_DIALOG_DATA);

  protected readonly saving = signal(false);
  protected readonly form = new FormGroup(
    {
      description: new FormControl(this.data.charge?.description ?? '', {
        nonNullable: true,
        validators: [Validators.required, notBlank, Validators.maxLength(500)],
      }),
      amount: new FormControl<number | null>(this.data.charge?.amount ?? null, [
        Validators.required,
        Validators.min(0.01),
        maxDecimals(2),
      ]),
      dueDate: new FormControl(this.data.charge?.dueDate ?? '', {
        nonNullable: true,
        validators: Validators.required,
      }),
      // Named like other periods, so the shared period validator applies.
      validFrom: new FormControl(this.data.charge?.periodFrom ?? '', { nonNullable: true }),
      validTo: new FormControl(this.data.charge?.periodTo ?? '', { nonNullable: true }),
    },
    { validators: validPeriod },
  );

  protected message(field: 'description' | 'amount' | 'dueDate' | 'validTo') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const body = {
      description: v.description.trim(),
      amount: v.amount!,
      dueDate: v.dueDate,
      ...(v.validFrom ? { periodFrom: v.validFrom } : {}),
      ...(v.validTo ? { periodTo: v.validTo } : {}),
    };
    this.saving.set(true);
    try {
      const { leaseId, charge } = this.data;
      const saved = charge
        ? await this.api.invoke(updateCharge, {
            leaseId,
            chargeId: charge.id,
            body: { ...body, version: charge.version },
          })
        : await this.api.invoke(createCharge, { leaseId, body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}
