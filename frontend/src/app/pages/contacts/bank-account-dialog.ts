import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { TranslocoDirective } from '@jsverse/transloco';

import {
  Api,
  BankAccountRequest,
  BankAccountResponse,
  createBankAccount,
  updateBankAccount,
} from '../../api';
import { formatIban, ibanValidator, normalizeIban } from '../../core/forms/iban';
import { SaveFeedback } from '../../core/forms/save-feedback.service';
import { bic, validationMessage } from '../../core/forms/validation-messages';

export interface BankAccountFormData {
  readonly contactId: number;
  readonly account?: BankAccountResponse;
}

export type BankAccountFormResult = BankAccountResponse | 'reload' | undefined;

/** Create or edit a bank account of a contact (requirement 003). */
@Component({
  selector: 'ot-bank-account-dialog',
  imports: [
    ReactiveFormsModule,
    MatDialogModule,
    MatButtonModule,
    MatFormFieldModule,
    MatInputModule,
    TranslocoDirective,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ng-container *transloco="let t">
      <h2 mat-dialog-title>
        {{
          t(data.account ? 'contacts.bankAccounts.editTitle' : 'contacts.bankAccounts.createTitle')
        }}
      </h2>
      <form [formGroup]="form" (ngSubmit)="save()">
        <mat-dialog-content class="content">
          <mat-form-field>
            <mat-label>{{ t('contacts.bankAccounts.iban') }}</mat-label>
            <input matInput formControlName="iban" data-testid="bank-iban" autocomplete="off" />
            @if (message('iban'); as m) {
              <mat-error data-testid="bank-iban-error">{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('contacts.bankAccounts.bic') }}</mat-label>
            <input matInput formControlName="bic" data-testid="bank-bic" autocomplete="off" />
            @if (message('bic'); as m) {
              <mat-error>{{ t(m.key, m.params) }}</mat-error>
            }
          </mat-form-field>
          <mat-form-field>
            <mat-label>{{ t('contacts.bankAccounts.accountHolder') }}</mat-label>
            <input matInput formControlName="accountHolder" />
            <mat-hint>{{ t('contacts.bankAccounts.accountHolderHint') }}</mat-hint>
          </mat-form-field>
        </mat-dialog-content>
        <mat-dialog-actions align="end">
          <button matButton type="button" mat-dialog-close>{{ t('common.cancel') }}</button>
          <button matButton="filled" type="submit" data-testid="bank-save" [disabled]="saving()">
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
      min-width: min(28rem, 80vw);
    }
  `,
})
export class BankAccountDialog {
  private readonly api = inject(Api);
  private readonly feedback = inject(SaveFeedback);
  private readonly dialogRef =
    inject<MatDialogRef<BankAccountDialog, BankAccountFormResult>>(MatDialogRef);
  protected readonly data = inject<BankAccountFormData>(MAT_DIALOG_DATA);

  protected readonly saving = signal(false);
  protected readonly form = new FormGroup({
    iban: new FormControl(formatIban(this.data.account?.iban), {
      nonNullable: true,
      validators: [Validators.required, ibanValidator],
    }),
    bic: new FormControl(this.data.account?.bic ?? '', {
      nonNullable: true,
      validators: [bic],
    }),
    accountHolder: new FormControl(this.data.account?.accountHolder ?? '', {
      nonNullable: true,
      validators: [Validators.maxLength(200)],
    }),
  });

  protected message(field: 'iban' | 'bic') {
    return validationMessage(this.form.controls[field].errors);
  }

  protected async save(): Promise<void> {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    const body: BankAccountRequest = {
      iban: normalizeIban(v.iban),
      ...(v.bic.trim() ? { bic: v.bic.trim().toUpperCase() } : {}),
      ...(v.accountHolder.trim() ? { accountHolder: v.accountHolder.trim() } : {}),
    };
    this.saving.set(true);
    try {
      const { contactId, account } = this.data;
      const saved = account
        ? await this.api.invoke(updateBankAccount, {
            id: contactId,
            accountId: account.id,
            body: { ...body, version: account.version },
          })
        : await this.api.invoke(createBankAccount, { id: contactId, body });
      this.feedback.saved();
      this.dialogRef.close(saved);
    } catch (error) {
      this.feedback.failed(error, this.form, () => this.dialogRef.close('reload'));
    } finally {
      this.saving.set(false);
    }
  }
}
