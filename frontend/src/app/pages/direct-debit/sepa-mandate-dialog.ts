import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';

import { Api, SepaMandateResponse, createMandate, updateMandate } from '../../api';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { formatIban, ibanValidator, normalizeIban } from '../../core/forms/iban';
import { notBlank, validationMessage } from '../../core/forms/validation-messages';
import { DATE_PICKER } from '../../core/forms/datepicker-intl';

export interface SepaMandateDialogData {
  readonly leaseId?: number;
  readonly unitAccountId?: number;
  /** Proposed account holder for a new mandate (the tenants or owners). */
  readonly debtorName?: string;
  readonly mandate?: SepaMandateResponse;
}

/** Record or change a SEPA mandate of a lease or unit account (requirement 181). */
@Component({
  selector: 'ot-sepa-mandate-dialog',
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
        {{
          t(data.mandate ? 'directDebit.mandates.editTitle' : 'directDebit.mandates.createTitle')
        }}
      </h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <mat-form-field>
            <mat-label>{{ t('directDebit.mandates.debtorName') }}</mat-label>
            <input matInput formControlName="debtorName" data-testid="mandate-debtor" />
            @if (message('debtorName'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <div class="row">
            <mat-form-field>
              <mat-label>{{ t('directDebit.mandates.iban') }}</mat-label>
              <input matInput formControlName="iban" data-testid="mandate-iban" />
              @if (message('iban'); as m) {
                <mat-error>{{ t(m.key, m.params) }}</mat-error>
              }
            </mat-form-field>
            <mat-form-field>
              <mat-label>{{ t('directDebit.mandates.bic') }}</mat-label>
              <input matInput formControlName="bic" data-testid="mandate-bic" />
            </mat-form-field>
          </div>
          <mat-form-field>
            <mat-label>{{ t('directDebit.mandates.signedOn') }}</mat-label>
            <input
              [matDatepicker]="pickerSigned"
              matInput
              formControlName="signedOn"
              data-testid="mandate-signed"
            />
            <mat-datepicker-toggle matIconSuffix [for]="pickerSigned" />
            <mat-datepicker #pickerSigned />
          </mat-form-field>
          <p class="hint">{{ t('directDebit.mandates.signedHint') }}</p>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" data-testid="mandate-save" [disabled]="saving()">
            {{ t('common.save') }}
          </button>
        </mat-dialog-actions>
      </form>
    </ng-container>
  `,
})
export class SepaMandateDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<SepaMandateDialog, SepaMandateResponse | 'reload'>>(MatDialogRef);
  protected readonly data = inject<SepaMandateDialogData>(MAT_DIALOG_DATA);

  protected readonly saving = signal(false);
  protected readonly form = new FormGroup({
    debtorName: new FormControl(this.data.mandate?.debtorName ?? this.data.debtorName ?? '', {
      nonNullable: true,
      validators: [Validators.required, notBlank, Validators.maxLength(70)],
    }),
    iban: new FormControl(formatIban(this.data.mandate?.iban), {
      nonNullable: true,
      validators: [Validators.required, ibanValidator],
    }),
    bic: new FormControl(this.data.mandate?.bic ?? '', { nonNullable: true }),
    signedOn: new FormControl(this.data.mandate?.signedOn ?? '', { nonNullable: true }),
  });

  protected message(field: 'debtorName' | 'iban') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const body = {
      debtorName: v.debtorName.trim(),
      iban: normalizeIban(v.iban),
      ...(v.bic.trim() ? { bic: v.bic.trim().toUpperCase() } : {}),
      ...(v.signedOn ? { signedOn: v.signedOn } : {}),
    };
    this.saving.set(true);
    try {
      const { mandate, leaseId, unitAccountId } = this.data;
      const saved = mandate
        ? await this.api.invoke(updateMandate, {
            id: mandate.id,
            body: { ...body, version: mandate.version },
          })
        : await this.api.invoke(createMandate, {
            body: {
              ...body,
              ...(leaseId ? { leaseId } : {}),
              ...(unitAccountId ? { unitAccountId } : {}),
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
